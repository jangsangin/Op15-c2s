package dev.leseraphim.mochiglass

import android.animation.ValueAnimator
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import java.lang.ref.WeakReference
import kotlin.math.hypot

/**
 * Touch response for Control Center glass: a light that follows the finger and a slight lean toward it.
 * It only watches events that already reached a window's root view and never consumes them.
 * Everything here runs on the UI thread.
 */
internal object TouchEffects {
    private const val HOLD_TIMEOUT_MS = 4_000L
    private const val MAX_PRESSES = 4

    /** A visible glass surface that could respond to a touch. */
    internal class Surface(val drawable: Drawable, val host: View, val role: Role)

    private class Press(
        val drawable: Drawable,
        host: View,
        deformed: View?,
        val scrollable: Boolean,
        val motion: TouchMotion,
        val downX: Float,
        val downY: Float,
    ) {
        val host = WeakReference(host)
        val deformed = deformed?.let(::WeakReference)
        val matrix = Matrix()
    }

    private val presses = ArrayList<Press>()
    private var active: Press? = null
    private var root: WeakReference<View>? = null
    private var framePosted = false
    private var lastFrameNanos = 0L
    private val location = IntArray(2)
    private val visible = Rect()
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    // The shade can take over a gesture without telling the root view that the touch ended.
    private val holdTimeout = Runnable { releaseActive() }
    private val frame = Choreographer.FrameCallback(::onFrame)

    fun onDispatch(view: ViewGroup, event: MotionEvent) {
        // Only the root has a non-View parent. Nested groups see the same event again.
        if (view.parent is View) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onDown(view, event)
            MotionEvent.ACTION_MOVE -> if (root?.get() === view) onMove(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (root?.get() === view) releaseActive()
        }
    }

    fun glowFor(drawable: Drawable, night: Boolean): GlassGlow {
        for (i in presses.indices.reversed()) {
            val press = presses[i]
            if (press.drawable !== drawable) continue
            val glow = press.motion.glow(night)
            if (glow === GlassGlow.NONE) return glow
            val bounds = drawable.bounds
            return glow.copy(x = glow.x - bounds.left, y = glow.y - bounds.top)
        }
        return GlassGlow.NONE
    }

    private fun onDown(view: ViewGroup, event: MotionEvent) {
        releaseActive()
        val settings = LiveSettings.current
        if (!settings.glass || !settings.glow && !settings.press) return
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val surface = Tiles.surfaces(view)
            .filter { contains(it.host, event.x, event.y) }
            .minByOrNull { it.host.width.toLong() * it.host.height } ?: return
        val host = surface.host
        val deformed = if (settings.press && surface.role == Role.BUTTON) {
            pressTarget(host)
        } else null
        if (!settings.glow && deformed == null) return

        // Tapping again mid-animation continues it instead of stacking a second one.
        val previous = presses.firstOrNull { it.drawable === surface.drawable }
        val motion = previous?.motion ?: TouchMotion(
            host.resources.displayMetrics.density.coerceAtLeast(1f), settings.glow, deformed != null,
        )
        if (previous != null) presses.remove(previous)
        while (presses.size >= MAX_PRESSES) finish(presses.removeAt(0))
        val press = Press(
            surface.drawable, host, previous?.deformed?.get() ?: deformed,
            scrollable = surface.role != Role.SLIDER,
            motion = motion, downX = event.x, downY = event.y,
        )
        presses.add(press)
        active = press
        root = WeakReference(view)
        host.getLocationInWindow(location)
        motion.press(event.x - location[0], event.y - location[1], host.width.toFloat(), host.height.toFloat())
        armTimeout()
        schedule()
    }

    private fun onMove(event: MotionEvent) {
        val press = active ?: return
        val host = press.host.get() ?: return releaseActive()
        if (press.scrollable) {
            val slop = ViewConfiguration.get(host.context).scaledTouchSlop * 2
            if (hypot(event.x - press.downX, event.y - press.downY) > slop) return releaseActive()
        }
        host.getLocationInWindow(location)
        press.motion.move(event.x - location[0], event.y - location[1])
        armTimeout()
        schedule()
    }

    private fun releaseActive() {
        val press = active ?: return
        active = null
        root = null
        handler.removeCallbacks(holdTimeout)
        press.motion.release()
        schedule()
    }

    private fun armTimeout() {
        handler.removeCallbacks(holdTimeout)
        handler.postDelayed(holdTimeout, HOLD_TIMEOUT_MS)
    }

    private fun schedule() {
        if (framePosted) return
        framePosted = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun onFrame(now: Long) {
        framePosted = false
        val dt = if (lastFrameNanos == 0L) 1f / 120f else ((now - lastFrameNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastFrameNanos = now
        var moving = false
        val iterator = presses.iterator()
        while (iterator.hasNext()) {
            val press = iterator.next()
            val done = runCatching { advance(press, dt) }.onFailure {
                ModuleLog.w("Glass touch effect stopped", it)
            }.getOrDefault(true)
            if (done && !press.motion.held) {
                iterator.remove()
                finish(press)
            } else if (!done) moving = true
        }
        if (moving) schedule() else lastFrameNanos = 0L
    }

    /** Returns true when this press has settled or its view is gone. */
    private fun advance(press: Press, dt: Float): Boolean {
        val host = press.host.get()
        if (host == null || !host.isAttachedToWindow || !host.isShown) {
            if (active === press) releaseActive()
            press.motion.release()
            return true
        }
        val settled = press.motion.step(dt, host.width.toFloat(), host.height.toFloat())
        press.deformed?.get()?.let { applyDeform(it, press) }
        host.invalidate()
        return settled
    }

    private fun applyDeform(view: View, press: Press) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val scale = press.motion.pressScale
        var dx = press.motion.offsetX
        var dy = press.motion.offsetY
        val parent = view.parent as? ViewGroup
        if (parent != null && parent.clipChildren) {
            dx = TouchMotion.fitShift(dx, w, scale, view.left.toFloat(), (parent.width - view.right).toFloat())
            dy = TouchMotion.fitShift(dy, h, scale, view.top.toFloat(), (parent.height - view.bottom).toFloat())
        }
        press.matrix.setScale(scale, scale, w * 0.5f, h * 0.5f)
        press.matrix.postTranslate(dx, dy)
        // Applied on top of scaleX and translationX, which SystemUI animates by itself.
        view.setAnimationMatrix(press.matrix)
    }

    private fun finish(press: Press) {
        runCatching { press.deformed?.get()?.setAnimationMatrix(null) }
        press.host.get()?.invalidate()
    }

    /** The control that owns this background, so its icon and label move with the glass. */
    private fun pressTarget(host: View): View? {
        val limit = host.width.toLong() * host.height * 8 / 5
        var view: View? = host
        repeat(4) {
            val current = view ?: return null
            if (current.width.toLong() * current.height > limit) return null
            // Leave a view alone when a transition is already driving its animation matrix.
            if (current.isClickable || current.isLongClickable) {
                return current.takeIf { it.animationMatrix == null || presses.any { p -> p.deformed?.get() === it } }
            }
            view = current.parent as? View
        }
        return null
    }

    private fun contains(host: View, x: Float, y: Float): Boolean {
        if (!host.isShown || !host.getGlobalVisibleRect(visible) || !visible.contains(x.toInt(), y.toInt())) return false
        var alpha = 1f
        var view: View? = host
        while (view != null) {
            alpha *= view.alpha
            view = view.parent as? View
        }
        return alpha > 0.05f
    }
}
