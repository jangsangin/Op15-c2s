package dev.glass.soundbar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Specks of light in a slider. They are born along the round walls at its two ends and stream toward the end of
 * the filled part, where they go out. Positions are dp along and across the slider, so the same code serves
 * horizontal and vertical ones.
 */
internal class GlassSparkles(private val random: Random = Random.Default) {
    class Speck(
        var along: Float, var across: Float,
        var speedAlong: Float, val speedAcross: Float,
        val size: Float, val life: Float, val phase: Float,
        /** How eagerly this one heads for the edge. They differ, which draws the stream out. */
        val haste: Float,
    ) {
        var age = 0f

        /** Fades in quickly and out slowly, with a slight twinkle. */
        val alpha: Float
            get() {
                val t = (age / life).coerceIn(0f, 1f)
                val envelope = min(t / 0.08f, (1f - t) / 0.45f).coerceIn(0f, 1f)
                return envelope * (0.75f + 0.25f * sin(phase + age * 8f))
            }
    }

    val specks = ArrayList<Speck>()
    private var owed = 0f

    /**
     * [edge] and [previous] are where the filled part ends, now and in the last frame. With [confined] the fill
     * is opaque and would hide every speck, so all of them stay in the empty part.
     */
    fun step(dt: Float, held: Boolean, edge: Float, previous: Float, length: Float, thickness: Float, confined: Boolean) {
        if (dt <= 0f || length <= 0f || thickness <= 0f) return
        val moved = edge - previous
        val grip = 1f - exp(-dt / 0.16f)
        val iterator = specks.iterator()
        while (iterator.hasNext()) {
            val speck = iterator.next()
            val distance = edge - speck.along
            // One that has arrived goes out soon, so that no line of them collects at the edge.
            speck.age += if (abs(distance) < 7f) dt * 3f else dt
            val wanted = (distance * 1.5f + (if (distance < 0f) -14f else 14f)) * speck.haste
            speck.speedAlong += (wanted - speck.speedAlong) * grip
            speck.along += speck.speedAlong * dt
            // They come from a wide wall and draw slightly together on the way.
            val inward = (thickness * 0.5f - speck.across) * 0.25f
            speck.across += (speck.speedAcross + inward + sin(speck.phase + speck.age * 3.1f) * 7f) * dt
            if (speck.age >= speck.life || speck.along !in 0f..length || speck.across !in 0f..thickness ||
                confined && speck.along < edge
            ) iterator.remove()
        }
        if (!held) {
            owed = 0f
            return
        }
        // Counted by the area the edge passed, so a large slider fills up as densely as a small one.
        owed += abs(moved) * thickness / AREA_MOVED + IDLE_RATE * thickness / 60f * dt
        val limit = (length * thickness / AREA_LIMIT).toInt().coerceIn(40, MAX)
        // Most come from the wall that the edge moves away from.
        val fromFar = if (confined) 1f else if (moved < 0f) 0.74f else if (moved > 0f) 0.42f else 0.5f
        while (owed >= 1f) {
            owed -= 1f
            if (specks.size >= limit) continue
            val far = random.nextFloat() < fromFar
            val across = random.nextFloat() * thickness
            val inset = wallInset(across, thickness, length) + random.nextFloat() * 5f
            val along = if (far) length - inset else inset
            if (confined && along <= edge) continue
            val big = random.nextFloat()
            specks += Speck(
                along = along,
                across = across,
                speedAlong = (edge - along) * (0.2f + random.nextFloat() * 0.6f),
                speedAcross = (random.nextFloat() - 0.5f) * 14f,
                size = 0.35f + big * big * 0.7f,
                life = 0.9f + random.nextFloat() * 1.1f,
                phase = random.nextFloat() * 2f * PI.toFloat(),
                haste = 0.55f + random.nextFloat() * 0.9f,
            )
        }
    }

    fun clear() {
        specks.clear()
        owed = 0f
    }

    companion object {
        const val MAX = 220
        /** At most one speck for each so many square dp. */
        private const val AREA_LIMIT = 115f
        private const val AREA_MOVED = 95f
        private const val IDLE_RATE = 9f

        /** How far the round end curves in at [across]. */
        fun wallInset(across: Float, thickness: Float, length: Float): Float {
            val radius = min(thickness, length) * 0.5f
            val beside = max(max(radius - across, across - (thickness - radius)), 0f).coerceAtMost(radius)
            return radius - sqrt(radius * radius - beside * beside)
        }
    }
}
