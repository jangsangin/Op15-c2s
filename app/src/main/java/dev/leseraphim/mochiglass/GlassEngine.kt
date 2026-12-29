package dev.leseraphim.mochiglass

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Draws Control Center surfaces with the mochi glass optics. The shade backdrop is captured around
 * each surface, reduced into smaller and smoother levels, and handed to one shader. RenderNodes with
 * an effect keep their own texture, so an unchanged surface costs nothing but the final copy.
 */
internal object GlassEngine {
    // The shade backdrop is already blurred, so one texel per dp is enough.
    private const val SCALE = 1f

    /** Everything about a surface that the caller already resolved. Lengths are pixels. */
    class Surface(
        val width: Float,
        val height: Float,
        val radius: Float,
        val density: Float,
        val dark: Boolean,
        val thickness: Float,
        val strength: Float,
        val tint: FloatArray,
        val amount: Float,
        val glow: GlassGlow,
    )

    private class Nodes {
        val levels = ArrayList<RenderNode>()
        val glass = RenderNode("MochiGlass")
        val matrix = Matrix()
        var captured = false
        var input: GlassInput? = null
        var levelKey: List<Float>? = null
    }

    private val nodes = WeakHashMap<Drawable, Nodes>()
    private val scrimMatrix = Matrix()
    private val scrimRect = RectF()
    @Volatile var failed = false
        private set
    /** True once glass has reached the screen. */
    @Volatile var active = false
        private set

    private val downShader by lazy { RuntimeShader(MochiDownShader) }
    private val glassShader by lazy { RuntimeShader(GlassShader) }

    fun prewarm() {
        runCatching { downShader; glassShader }.onFailure(::fail)
    }

    private fun fail(error: Throwable) {
        failed = true
        ModuleLog.e("Glass engine stopped, stock tiles are back", error)
    }

    /** Returns false when the stock background should be drawn. */
    fun draw(drawable: Drawable, canvas: Canvas, host: android.view.View, bounds: Rect, surface: Surface): Boolean {
        if (failed) return false
        val backdrop = Backdrop.place(host, bounds, scrimMatrix, scrimRect)
        if (backdrop == null) return false
        return runCatching { drawGlass(nodes.getOrPut(drawable) { Nodes() }, canvas, bounds, surface, backdrop) }
            .onFailure(::fail).getOrDefault(false)
    }

    private fun drawGlass(state: Nodes, canvas: Canvas, bounds: Rect, s: Surface, backdrop: RenderNode): Boolean {
        val density = s.density
        val shortEdge = min(s.width, s.height) / density
        val pad = GlassOptics.reach(shortEdge) * density
        // Never look past the backdrop. Empty pixels there would turn into black edges.
        val left = max(-pad, scrimRect.left)
        val top = max(-pad, scrimRect.top)
        val right = min(s.width + pad, scrimRect.right)
        val bottom = min(s.height + pad, scrimRect.bottom)
        val toTexel = SCALE / density
        val validWidth = (right - left) * toTexel
        val validHeight = (bottom - top) * toTexel
        if (validWidth < 4f || validHeight < 4f) return false

        val maxLod = GlassOptics.maxLod(shortEdge, s.thickness, SCALE)
        val align = 1 shl maxLod
        val backWidth = (ceil(validWidth).toInt() + align - 1) / align * align
        val backHeight = (ceil(validHeight).toInt() + align - 1) / align * align

        val glowScale = 0.85f * if (s.dark) 0.22f else 0.30f
        val input = GlassInput(
            width = s.width / density, height = s.height / density, radius = s.radius / density, density = density,
            dark = s.dark, thickness = s.thickness, strength = s.strength, tint = s.tint.toList(), amount = s.amount,
            originX = left / density, originY = top / density,
            backWidth = backWidth, backHeight = backHeight, validWidth = validWidth, validHeight = validHeight,
            maxLod = maxLod, scale = SCALE,
            pressX = s.glow.x / density, pressY = s.glow.y / density,
            press = (s.glow.strength / glowScale).coerceIn(0f, 1f),
        )
        capture(state, input, left, top, toTexel, backdrop)

        if (state.input != input || !state.glass.hasDisplayList()) {
            for ((name, values) in GlassOptics.uniforms(input)) glassShader.setFloatUniform(name, values)
            state.glass.setRenderEffect(RenderEffect.createRuntimeShaderEffect(glassShader, "content"))
            state.input = input
        }
        val width = max(ceil(s.width).toInt(), GlassOptics.atlasWidth(backWidth, maxLod))
        val height = max(ceil(s.height).toInt(), GlassOptics.atlasHeight(backHeight))
        state.glass.setPosition(bounds.left, bounds.top, bounds.left + width, bounds.top + height)
        canvas.save()
        canvas.clipRect(bounds)
        canvas.drawRenderNode(state.glass)
        canvas.restore()
        if (!active) {
            active = true
            ModuleLog.i("Glass is drawing; levels=$maxLod backdrop=${backWidth}x$backHeight")
        }
        return true
    }

    private fun capture(state: Nodes, g: GlassInput, left: Float, top: Float, toTexel: Float, backdrop: RenderNode) {
        val key = listOf(g.backWidth.toFloat(), g.backHeight.toFloat(), g.validWidth, g.validHeight, g.maxLod.toFloat())
        // Anything discarded has to be recorded again, not only what changed size.
        val resized = state.levelKey != key || state.levels.size != g.maxLod + 1 ||
            !state.levels.all { it.hasDisplayList() } || !state.glass.hasDisplayList()
        scrimMatrix.postTranslate(-left, -top)
        scrimMatrix.postScale(toTexel, toTexel)
        // Changes inside the backdrop node reach these nodes by themselves. Only its placement needs a new recording.
        if (!resized && state.captured && state.matrix == scrimMatrix) return
        while (state.levels.size <= g.maxLod) {
            state.levels.add(RenderNode("MochiLevel${state.levels.size}").apply { setUseCompositingLayer(true, null) })
        }
        while (state.levels.size > g.maxLod + 1) state.levels.removeAt(state.levels.lastIndex).discardDisplayList()

        val base = state.levels[0]
        base.setPosition(0, 0, g.backWidth, g.backHeight)
        val first = base.beginRecording(g.backWidth, g.backHeight)
        try {
            first.concat(scrimMatrix)
            first.drawRenderNode(backdrop)
        } finally {
            base.endRecording()
        }
        if (resized) {
            for (i in 1..g.maxLod) recordLevel(state, g, i)
            recordAtlas(state, g)
        }
        state.matrix.set(scrimMatrix)
        state.captured = true
        state.levelKey = key
    }

    private fun recordLevel(state: Nodes, g: GlassInput, i: Int) {
        val width = g.backWidth shr i
        val height = g.backHeight shr i
        val node = state.levels[i]
        node.setPosition(0, 0, width, height)
        val canvas = node.beginRecording(width, height)
        try {
            canvas.scale(0.5f, 0.5f)
            canvas.drawRenderNode(state.levels[i - 1])
        } finally {
            node.endRecording()
        }
        // Pixels past the captured area are empty. The first level replaces them with the last valid ones.
        val validX = if (i == 1) floor(g.validWidth * 0.5f) else width.toFloat()
        val validY = if (i == 1) floor(g.validHeight * 0.5f) else height.toFloat()
        downShader.setFloatUniform("uValid", max(0.5f, min(validX, width.toFloat()) - 0.5f), max(0.5f, min(validY, height.toFloat()) - 0.5f))
        node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(downShader, "content"))
    }

    private fun recordAtlas(state: Nodes, g: GlassInput) {
        val width = max(ceil(g.width * g.density).toInt(), GlassOptics.atlasWidth(g.backWidth, g.maxLod))
        val height = max(ceil(g.height * g.density).toInt(), GlassOptics.atlasHeight(g.backHeight))
        val canvas = state.glass.beginRecording(width, height)
        try {
            canvas.drawRenderNode(state.levels[0])
            var x = 0f
            for (i in 1..g.maxLod) {
                canvas.save()
                canvas.translate(x, g.backHeight + 2f)
                canvas.drawRenderNode(state.levels[i])
                canvas.restore()
                x += (g.backWidth shr i) + 2f
            }
        } finally {
            state.glass.endRecording()
        }
    }

}
