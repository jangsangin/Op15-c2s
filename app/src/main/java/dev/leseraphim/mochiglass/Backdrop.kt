// The ColorOS classes and the capture used here follow ColorGlass (GPL-3.0). See NOTICE.

package dev.leseraphim.mochiglass

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import java.lang.ref.WeakReference

/**
 * The blurred picture behind the shade. ColorOS draws it in a full-screen ScrimView. This records that
 * drawing once per change, and every tile takes its own part of it.
 *
 * The last recording stays usable until the scrim draws again. ColorOS lets the blur amount touch zero
 * while paging between notifications and Control Center without redrawing the scrim, so dropping the
 * recording at that point would leave the tiles with nothing.
 */
internal object Backdrop {
    // A real texture. Replaying the blur itself inside each tile would sample the wrong place.
    private val node = RenderNode("MochiBackdrop").apply { setUseCompositingLayer(true, null) }
    private var scrim: WeakReference<View>? = null
    private var front: WeakReference<View>? = null
    private var amount = 0f
    private var width = 0
    private var height = 0
    private var lastRequest = 0L

    @Volatile private var blurBase: WeakReference<Any>? = null
    @Volatile private var surfaceRect: Rect? = null
    private var blurSource: WeakReference<Drawable>? = null

    private val surfaceLocation = IntArray(2)
    private val hostToGlobal = Matrix()
    private val globalToHost = Matrix()

    @Volatile private var recording = false
    @Volatile private var corrections = 0

    private var lastReason = ""
    private var reasons = 0
    private var lastState = ""

    fun onControllerUpdated(controller: Any) {
        val scrims = Reflect.call(controller, "getScrimController") ?: return
        runCatching { Reflect.call(scrims, "getScrimInFront") as? View }.getOrNull()?.let { front = WeakReference(it) }
        (Reflect.call(scrims, "getScrimBehind") as? View)?.let(::track)
    }

    fun onBlurAmount(extension: Any, value: Float) {
        val view = Reflect.call(extension, "getScrimView") as? View ?: return
        if (isFront(view)) return
        if (scrim?.get() == null) track(view)
        if (scrim?.get() !== view) return
        val returned = amount <= 0.001f && value > 0.001f
        amount = value
        if (returned) view.postInvalidateOnAnimation()
    }

    private fun track(view: View) {
        if (scrim?.get() === view) return
        scrim = WeakReference(view)
        blurBase = null
        blurSource = null
        amount = liveAmount(view)
    }

    private fun isFront(view: View): Boolean {
        if (front?.get() === view) return true
        if (scrim?.get() === view || view.id == View.NO_ID) return false
        return runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() == "scrim_in_front"
    }

    private fun liveAmount(view: View): Float = runCatching {
        val extension = Reflect.call(view, "getExt") ?: return 0f
        val proxy = Reflect.call(extension, "getViewBlurProxy") ?: return 0f
        (Reflect.call(proxy, "getBlurAmount") as? Float)?.takeIf { it.isFinite() } ?: 0f
    }.getOrDefault(0f)

    /** Records what the scrim draws. The scrim still draws itself afterwards. */
    fun onScrimDraw(view: View, canvas: Canvas, drawOriginal: (Canvas) -> Unit) {
        if (scrim?.get() !== view) adopt(view)
        if (scrim?.get() !== view) return
        if (!canvas.isHardwareAccelerated || view.width <= 0 || view.height <= 0) return
        if (view.visibility != View.VISIBLE || view.alpha <= 0.01f) return
        if (amount <= 0.001f) amount = liveAmount(view)
        if (amount <= 0.001f) return
        val source = Reflect.fieldOrNull(view, "mDrawable") as? Drawable ?: return
        if (source.alpha <= 0) return

        view.getLocationInSurface(surfaceLocation)
        surfaceRect = Rect(
            surfaceLocation[0], surfaceLocation[1], surfaceLocation[0] + view.width, surfaceLocation[1] + view.height,
        )
        if (blurSource?.get() !== source || blurBase?.get() == null) {
            blurSource = WeakReference(source)
            blurBase = findBlur(view, source)?.let(::WeakReference)
        }
        val missing = !node.hasDisplayList() || width != view.width || height != view.height
        node.setPosition(0, 0, view.width, view.height)
        val target = node.beginRecording(view.width, view.height)
        recording = true
        try {
            drawOriginal(target)
        } finally {
            recording = false
            node.endRecording()
        }
        width = view.width
        height = view.height
        if (missing) {
            val blur = blurBase?.get()
            val state = "source=${source.javaClass.simpleName} blur=${blur?.javaClass?.simpleName} at=${surfaceRect?.toShortString()}"
            if (state != lastState) {
                lastState = state
                ModuleLog.i("Backdrop recorded ${width}x$height $state")
            }
            Tiles.invalidateAll()
        }
    }

    /** Switches to another scrim when that one blurs the shade and the tracked one is idle. */
    private fun adopt(view: View) {
        val tracked = scrim?.get()
        if (tracked != null && amount > 0.001f && tracked.visibility == View.VISIBLE) return
        if (isFront(view) || view.visibility != View.VISIBLE || view.alpha <= 0.01f) return
        if (liveAmount(view) <= 0.001f) return
        track(view)
        ModuleLog.i("Backdrop now follows ${name(view)}")
    }

    /**
     * Gives the recording and its placement relative to [bounds] of [host]. [area] receives the part
     * it covers. Null means that no usable picture exists yet.
     */
    fun place(host: View, bounds: Rect, matrix: Matrix, area: RectF): RenderNode? {
        val view = scrim?.get()
        val problem = when {
            view == null -> "no scrim"
            view.windowToken == null || view.windowToken !== host.windowToken -> "other window"
            !node.hasDisplayList() -> "nothing recorded"
            width != view.width || height != view.height -> "size changed"
            else -> null
        }
        if (view == null || problem != null) {
            report("$problem amount=$amount host=${host.javaClass.simpleName}")
            view?.let(::request)
            return null
        }
        if (amount <= 0.001f) request(view)
        hostToGlobal.reset()
        host.transformMatrixToGlobal(hostToGlobal)
        if (!hostToGlobal.invert(globalToHost)) return null
        matrix.reset()
        view.transformMatrixToGlobal(matrix)
        matrix.postConcat(globalToHost)
        matrix.postTranslate(-bounds.left.toFloat(), -bounds.top.toFloat())
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        matrix.mapRect(area)
        return node
    }

    /** Asks for a fresh scrim frame, at most ten times a second. */
    private fun request(view: View) {
        val now = SystemClock.uptimeMillis()
        if (now - lastRequest < 100 || liveAmount(view) <= 0.001f) return
        lastRequest = now
        view.postInvalidateOnAnimation()
    }

    private fun report(reason: String) {
        if (reason == lastReason || reasons >= 40) return
        lastReason = reason
        reasons++
        ModuleLog.i("No backdrop, stock tile drawn: $reason")
    }

    private fun name(view: View): String =
        runCatching { view.resources.getResourceEntryName(view.id) }.getOrDefault(view.javaClass.simpleName)

    /** A blur that draws during the recording is the one behind the shade, whatever the scrim wraps it in. */
    fun onBlurDraw(base: Any) {
        if (recording && blurBase?.get() !== base) blurBase = WeakReference(base)
    }

    /** ColorOS hands out the blur of a view here, which can happen before the first recording. */
    fun onBlurCreated(proxy: Any, blur: Any) {
        if (Reflect.call(proxy, "getView") !== scrim?.get()) return
        unwrap(blur, 0)?.let { blurBase = WeakReference(it) }
    }

    /**
     * Tiles replay the recording at their own position, and the blur would take the last one as its own.
     * It then spreads a tile-sized piece of the screen over the whole shade, which looks like a flat colour.
     */
    fun guardPosition(base: Any, rect: Rect) {
        if (base !== blurBase?.get()) return
        val expected = surfaceRect ?: return
        // An empty rectangle tells the blur that it left the screen, so let that through.
        if (rect.width() <= 0 || rect.height() <= 0 || expected.width() <= 0 || expected.height() <= 0) return
        if (rect == expected) return
        if (corrections++ == 0) ModuleLog.i("Blur position kept at ${expected.toShortString()}, was ${rect.toShortString()}")
        rect.set(expected)
    }

    private fun findBlur(view: View, source: Drawable): Any? {
        unwrap(source, 0)?.let { return it }
        val proxy = runCatching { Reflect.call(Reflect.call(view, "getExt")!!, "getViewBlurProxy") }.getOrNull() ?: return null
        val platform = runCatching { Reflect.call(proxy, "getPlatformBlurDrawable") }.getOrNull()
            ?: Reflect.fieldOrNull(proxy, "mPlatformBlurDrawable")
            ?: Reflect.fieldOrNull(proxy, "platformBlurDrawable")
        return unwrap(platform, 0)
    }

    private fun unwrap(candidate: Any?, depth: Int): Any? {
        if (candidate == null || depth > 4) return null
        var type: Class<*>? = candidate.javaClass
        while (type != null) {
            if (type.name == "com.oplus.posteffect.drawable.BaseDrawable") return candidate
            type = type.superclass
        }
        for (getter in arrayOf("getBlurDrawable", "getPlatformBlurDrawable")) {
            unwrap(runCatching { Reflect.call(candidate, getter) }.getOrNull(), depth + 1)?.let { return it }
        }
        for (field in arrayOf("blurDrawable", "platformBlurDrawable", "currentDrawable")) {
            unwrap(runCatching { Reflect.fieldOrNull(candidate, field) }.getOrNull(), depth + 1)?.let { return it }
        }
        return null
    }
}
