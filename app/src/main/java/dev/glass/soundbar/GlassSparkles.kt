package dev.glass.soundbar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Specks of light that leave the moving edge of a slider. Positions are dp along and across the slider,
 * so the same code serves horizontal and vertical ones.
 */
internal class GlassSparkles(private val random: Random = Random.Default) {
    class Speck(
        var along: Float, var across: Float,
        val speedAlong: Float, val speedAcross: Float,
        val size: Float, val life: Float, val phase: Float,
    ) {
        var age = 0f

        /** Fades in quickly and out slowly, with a slight twinkle. */
        val alpha: Float
            get() {
                val t = (age / life).coerceIn(0f, 1f)
                val envelope = min(t / 0.15f, (1f - t) / 0.6f).coerceIn(0f, 1f)
                return envelope * (0.7f + 0.3f * sin(phase + age * 9f))
            }
    }

    val specks = ArrayList<Speck>()
    private var owed = 0f

    /** [edge] and [previous] are where the filled part ends, now and in the last frame. */
    fun step(dt: Float, held: Boolean, edge: Float, previous: Float, length: Float, thickness: Float) {
        val iterator = specks.iterator()
        while (iterator.hasNext()) {
            val speck = iterator.next()
            speck.age += dt
            speck.along += speck.speedAlong * dt
            speck.across += speck.speedAcross * dt
            if (speck.age >= speck.life || speck.along !in 0f..length || speck.across !in 0f..thickness) iterator.remove()
        }
        if (!held || dt <= 0f || length <= 0f || thickness <= 0f) {
            owed = 0f
            return
        }
        val moved = edge - previous
        // A resting finger still gives off a few specks. A fast one leaves a trail.
        owed += (IDLE_RATE + min(abs(moved) / dt * PER_DP, MOVING_RATE)) * dt
        while (owed >= 1f) {
            owed -= 1f
            if (specks.size >= MAX) continue
            val drift = (moved / dt * 0.12f).coerceIn(-40f, 40f)
            specks += Speck(
                along = (previous + moved * random.nextFloat()).coerceIn(0f, length),
                across = random.nextFloat() * thickness,
                speedAlong = (random.nextFloat() - 0.5f) * 70f + drift,
                speedAcross = (random.nextFloat() - 0.5f) * 22f,
                size = 0.45f + random.nextFloat() * 0.75f,
                life = 0.7f + random.nextFloat() * 0.9f,
                phase = random.nextFloat() * 2f * PI.toFloat(),
            )
        }
    }

    fun clear() {
        specks.clear()
        owed = 0f
    }

    companion object {
        const val MAX = 70
        private const val IDLE_RATE = 10f
        private const val MOVING_RATE = 70f
        private const val PER_DP = 0.35f
    }
}
