// The class names used to recognise Control Center surfaces come from ColorGlass (GPL-3.0). See NOTICE.

package dev.leseraphim.mochiglass

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.min

internal enum class Role { PANEL, BUTTON, SLIDER }

/** Finds the Control Center surfaces and hands them to the glass engine. UI thread only. */
internal object Tiles {
    private const val DEFAULT_RADIUS_DP = 28f

    private class Tile(val host: WeakReference<View>, val proxy: Any, val role: Role, val dialog: Boolean) {
        var tracker: Tracker? = null
        var drawn = false
        var counted = false
    }

    /** Redraws a tile when it moves over the backdrop, which does not invalidate it by itself. */
    private class Tracker(val host: WeakReference<View>, val observer: ViewTreeObserver) : ViewTreeObserver.OnPreDrawListener {
        private val matrix = Matrix()
        private val previous = Matrix()

        override fun onPreDraw(): Boolean {
            val view = host.get() ?: return true
            if (!view.isAttachedToWindow || !view.isShown) return true
            matrix.reset()
            view.transformMatrixToGlobal(matrix)
            if (matrix != previous) {
                previous.set(matrix)
                view.invalidate()
            }
            return true
        }
    }

    private val tiles = WeakHashMap<Drawable, Tile>()
    private val rejected = WeakHashMap<Drawable, Boolean>()
    private val reported = HashSet<String>()

    /** Tiles that have shown glass since SystemUI started. */
    @Volatile var drawnCount = 0
        private set
    private val handler by lazy { Handler(Looper.getMainLooper()) }

    // Media cards outside Quick Settings are left out: the lock screen shows them without the shade backdrop.
    private val controlCenter = arrayOf(
        "com.oplus.systemui.qs.",
        "com.android.systemui.qs.",
        "com.oplus.systemui.plugins.qs.",
        "com.oplus.systemui.common.dialog.",
    )
    private val media = arrayOf(
        "com.oplus.systemui.qs.media.",
        "com.oplus.systemui.media.controls.",
        "com.android.systemui.media.",
        "com.oplus.media.",
    )
    private val excluded = arrayOf(
        "Scrim", "com.oplus.systemui.volume.", "GlobalActions", "Shutdown", "GradientBlurImageView",
        "ClearAll", "OplusCloseAll", "SimpleHeader", "com.oplus.systemui.notification.row.oplusgroup.",
        "FullScreenBanner", "Seedling", "LiveAlert", "FluidCloud",
    )
    private val tileDrawables = arrayOf("MixColorTileDrawable", "MixColorPluginDrawable", "MixColorQsStaticBackground")

    fun invalidateAll() {
        handler.post {
            tiles.values.forEach { it.host.get()?.invalidate() }
        }
    }

    /** Surfaces of one window that glass was drawn on, for touch feedback. */
    fun surfaces(root: View): List<TouchEffects.Surface> = tiles.entries.mapNotNull { (drawable, tile) ->
        val host = tile.host.get()?.takeIf { tile.drawn && it.rootView === root } ?: return@mapNotNull null
        TouchEffects.Surface(drawable, host, tile.role)
    }

    /** Returns true when glass was drawn in place of the stock background. */
    fun draw(drawable: Drawable, canvas: Canvas): Boolean {
        val settings = LiveSettings.current
        if (!settings.glass || GlassEngine.failed || !canvas.isHardwareAccelerated) return false
        val bounds = drawable.bounds
        if (bounds.width() <= 1 || bounds.height() <= 1) return false
        val tile = find(drawable) ?: return false
        val host = tile.host.get() ?: return false

        val density = host.resources.displayMetrics.density.coerceAtLeast(1f)
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        val dark = when (settings.tone) {
            Tone.AUTO -> host.resources.configuration.isNightModeActive
            Tone.DARK -> true
            Tone.LIGHT -> false
        }
        val config = runCatching { Reflect.call(tile.proxy, "getBlurConfig") }.getOrNull()
        val surface = GlassEngine.Surface(
            width = width, height = height,
            radius = radius(tile, config, drawable, width, height, density, settings.radius),
            density = density, dark = dark, thickness = settings.thickness / 100f, strength = settings.strength / 100f,
            tint = TileTint.resolve(TileTint.sample(config, host), tile.role),
            amount = 1f,
            glow = TouchEffects.glowFor(drawable, dark),
        )
        tile.drawn = GlassEngine.draw(drawable, canvas, host, bounds, surface)
        if (tile.drawn) follow(tile, host)
        if (tile.drawn && !tile.counted) {
            tile.counted = true
            drawnCount++
            describe("Glass on ${tile.role}", host, "${bounds.width()}x${bounds.height()}")
        }
        return tile.drawn
    }

    private fun follow(tile: Tile, host: View) {
        val current = tile.tracker
        if (current != null && current.host.get() === host && current.observer.isAlive) return
        val observer = host.viewTreeObserver
        if (!observer.isAlive) return
        tile.tracker = Tracker(WeakReference(host), observer).also(observer::addOnPreDrawListener)
    }

    private fun radius(
        tile: Tile, config: Any?, drawable: Drawable, width: Float, height: Float, density: Float, chosenDp: Int,
    ): Float {
        val capsule = min(width, height) * 0.5f
        // Dialogs animate their corners while they open, so follow the stock value there.
        if (tile.dialog || tile.role == Role.SLIDER) {
            return (config?.let { stockRadius(it, drawable) } ?: capsule).coerceAtMost(capsule)
        }
        val circle = abs(width - height) <= 6f * density && min(width, height) <= 84f * density
        if (circle) return capsule
        val dp = if (chosenDp > 0) chosenDp.toFloat() else DEFAULT_RADIUS_DP
        return min(dp * density, capsule)
    }

    private fun stockRadius(config: Any, drawable: Drawable): Float? {
        fun positive(value: Any?) = (value as? Float)?.takeIf { it > 0f && it.isFinite() }
        return runCatching { positive(Reflect.call(config, "getCornerRadius")) }.getOrNull()
            ?: runCatching {
                positive(Reflect.call(Reflect.call(config, "getPathProvider")!!, "getCornerRadius", drawable))
            }.getOrNull()
            ?: runCatching {
                (Reflect.call(config, "getCornerRadiusFloatArray") as? FloatArray)?.firstOrNull { it > 0f }
            }.getOrNull()
    }

    private fun find(drawable: Drawable): Tile? {
        tiles[drawable]?.let { return it }
        if (rejected.containsKey(drawable)) return null
        val proxy = runCatching { Reflect.call(drawable, "getViewBlurProxy") }.getOrNull()
        val host = proxy?.let { runCatching { Reflect.call(it, "getView") as? View }.getOrNull() }
        val tile = if (proxy != null && host != null) classify(drawable, proxy, host) else null
        if (tile != null) {
            tiles[drawable] = tile
        } else if (host == null || host.isAttachedToWindow) {
            // Before that its parents are unknown, so decide again on a later frame.
            rejected[drawable] = true
            if (host != null) describe("Not a Control Center tile", host, callbackNames(drawable).joinToString("<"))
            else if (reported.add("no host")) ModuleLog.w("Blur drawable without a view: proxy=${proxy?.javaClass?.name}")
        }
        return tile
    }

    /** Names each kind of surface once, to see how this ROM builds Control Center. */
    private fun describe(result: String, host: View, extra: String) {
        val chain = ancestors(host, 7).joinToString(" < ") { it.javaClass.name.removePrefix("com.oplus.systemui.") }
        if (reported.size < 60 && reported.add("$result $chain")) ModuleLog.i("$result [$extra] $chain")
    }

    private fun classify(drawable: Drawable, proxy: Any, host: View): Tile? {
        val config = runCatching { Reflect.call(proxy, "getBlurConfig") }.getOrNull()
        if (config != null && runCatching { Reflect.fieldOrNull(config, "isFullScreen") }.getOrNull() == true) return null
        val chain = ancestors(host, 7)
        // Highlighted 2x1 tiles have an outer background and an inner icon switch. Only the outer one is glass.
        val outerExists = chain.drop(1).any { view ->
            view.javaClass.name.contains("HighlightTile", ignoreCase = true) &&
                runCatching { Reflect.call(view, "getBackgroundView") as? View }.getOrNull().let { it != null && it !== host }
        }
        if (outerExists) return null
        val role = role(chain.map { it.javaClass.name }, callbackNames(drawable)) ?: return null
        return Tile(WeakReference(host), proxy, role, isDialog(ancestors(host, 8).map { it.javaClass.name }))
    }

    /** Null when the surface is not part of Control Center. [names] starts at the host itself. */
    internal fun role(names: List<String>, callbacks: List<String>): Role? {
        if (names.any { name -> excluded.any { name.contains(it, ignoreCase = true) } }) return null
        if (names.any { it.endsWith(".OplusQSIconView") }) return null
        val marked = callbacks.any { name -> tileDrawables.any(name::contains) }
        if (!marked && names.none { name -> controlCenter.any(name::startsWith) }) return null
        val host = names.first()
        return when {
            host.contains("SeekBar", ignoreCase = true) || host.contains("Slider", ignoreCase = true) -> Role.SLIDER
            isDialog(names) || isMedia(names) -> Role.PANEL
            marked || host.contains("Tile", ignoreCase = true) || host.contains("Button", ignoreCase = true) -> Role.BUTTON
            else -> Role.PANEL
        }
    }

    private fun isMedia(names: List<String>) = names.any { name ->
        media.any(name::startsWith) || arrayOf("MediaPanel", "MediaViewHolder", "MediaCarousel", "MediaDetail").any(name::contains)
    }

    private fun isDialog(names: List<String>) = names.any { name ->
        arrayOf("ViewDialog", "QSDetail", "QsDetail", "DetailDialog", "SystemUiDialog").any(name::contains) ||
            name.startsWith("com.oplus.systemui.viewdialog.") || name.startsWith("com.oplus.systemui.common.dialog.")
    }

    private fun ancestors(view: View, limit: Int): List<View> = buildList {
        var current: Any? = view
        while (current is View && size < limit) {
            add(current)
            current = current.parent
        }
    }

    private fun callbackNames(drawable: Drawable): List<String> = buildList {
        var callback: Drawable.Callback? = drawable.callback
        while (callback is Drawable && size < 5) {
            add(callback.javaClass.simpleName)
            callback = callback.callback
        }
    }

    /** The stock edge light would sit on top of the mochi highlights. */
    fun hidesStockLight(view: View?): Boolean {
        if (!hidesStockLight() || view == null) return false
        val names = ancestors(view, 7).map { it.javaClass.name }
        return names.none { name -> excluded.any { name.contains(it, ignoreCase = true) } } &&
            names.any { name -> controlCenter.any(name::startsWith) }
    }

    fun hidesStockLight(): Boolean = LiveSettings.current.glass && GlassEngine.active && !GlassEngine.failed
}

/** The colour a tile adds to the glass, which tells an active tile from an inactive one. */
internal object TileTint {
    fun sample(config: Any?, host: View): Int {
        if (config != null) {
            val mix = runCatching { Reflect.call(config, "getPlatformMixConfig") }.getOrNull()
            val mixed = mix?.let(::mixColor) ?: 0
            if (mixed ushr 24 != 0) return mixed
            val plain = runCatching { Reflect.call(config, "getBlurColor") as? Int }.getOrNull() ?: 0
            if (plain ushr 24 != 0) return plain
        }
        return host.backgroundTintList?.let { it.getColorForState(host.drawableState, it.defaultColor) } ?: 0
    }

    private fun mixColor(mix: Any): Int {
        for (getter in arrayOf("getForegroundShaderParam", "getBackgroundShaderParam", "getMixColor")) {
            val layers = runCatching { Reflect.call(mix, getter) }.getOrNull() ?: continue
            fun layer(name: String) = runCatching { Reflect.call(layers, name) as? Int }.getOrNull() ?: 0
            val color = over(layer("getTopLayerColor"), layer("getBottomLayerColor"))
            if (color ushr 24 != 0) return color
        }
        return runCatching { Reflect.call(mix, "getPlaceHolderColor") as? Int }.getOrNull() ?: 0
    }

    /**
     * ColorOS lays about 60% light grey over active tiles and at most a mid grey over inactive ones.
     * Active tiles become nearly solid white, everything else keeps only a hint of its colour.
     */
    fun resolve(color: Int, role: Role): FloatArray {
        val alpha = (color ushr 24) / 255f
        if (alpha <= 0f) return floatArrayOf(1f, 1f, 1f, 0f)
        val r = ((color ushr 16) and 255) / 255f
        val g = ((color ushr 8) and 255) / 255f
        val b = (color and 255) / 255f
        val base = (alpha * 0.18f).coerceIn(0f, 0.12f)
        if (role == Role.PANEL) return floatArrayOf(r, g, b, base)
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val active = ((luma - 0.62f) / 0.24f).coerceIn(0f, 1f) * ((alpha - 0.20f) / 0.20f).coerceIn(0f, 1f)
        val strength = base + (0.96f - base) * active
        if (active <= 0.5f || maxOf(r, g, b) - minOf(r, g, b) >= 0.12f) return floatArrayOf(r, g, b, strength)
        return floatArrayOf(r + (1f - r) * active, g + (1f - g) * active, b + (1f - b) * active, strength)
    }

    fun over(top: Int, bottom: Int): Int {
        val ta = (top ushr 24) / 255f
        val ba = (bottom ushr 24) / 255f
        if (ta <= 0f) return bottom
        if (ba <= 0f) return top
        val alpha = ta + ba * (1f - ta)
        fun channel(shift: Int): Int {
            val t = (top ushr shift) and 255
            val b = (bottom ushr shift) and 255
            return ((t * ta + b * ba * (1f - ta)) / alpha).toInt().coerceIn(0, 255) shl shift
        }
        return ((alpha * 255f).toInt() shl 24) or channel(16) or channel(8) or channel(0)
    }
}
