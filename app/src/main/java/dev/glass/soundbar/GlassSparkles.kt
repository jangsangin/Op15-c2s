package dev.glass.soundbar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Specks of light around the moving end of a slider's filled part. Drawing the slider back leaves a dense
 * cloud in the space it clears, and that cloud streams after the edge. Positions are dp along and across the
 * slider, so the same code serves horizontal and vertical ones.
 */
internal class GlassSparkles(private val random: Random = Random.Default) {
    class Speck(
        var along: Float, var across: Float,
        var speedAlong: Float, var speedAcross: Float,
        val size: Float, val life: Float, val phase: Float,
        /** How closely this one follows the edge. They differ, which draws the cloud out into a trail. */
        var follow: Float,
    ) {
        var age = 0f

        /** Fades in quickly and out slowly, with a slight twinkle. */
        val alpha: Float
            get() {
                val t = (age / life).coerceIn(0f, 1f)
                val envelope = min(t / 0.06f, (1f - t) / 0.5f).coerceIn(0f, 1f)
                return envelope * (0.75f + 0.25f * sin(phase + age * 8f))
            }
    }

    val specks = ArrayList<Speck>()
    private var owed = 0f
    private var pull = 0f

    /**
     * [edge] and [previous] are where the filled part ends, now and in the last frame. With [confined] the fill
     * is opaque and would hide every speck, so all of them stay in the empty part.
     */
    fun step(dt: Float, held: Boolean, edge: Float, previous: Float, length: Float, thickness: Float, confined: Boolean) {
        if (dt <= 0f || length <= 0f || thickness <= 0f) return
        val moved = edge - previous
        val speed = (moved / dt).coerceIn(-MAX_SPEED, MAX_SPEED)
        // The pull outlasts the finger a little, so the cloud still flows on after a stop.
        pull = if (abs(speed) > abs(pull)) speed else pull + (speed - pull) * (1f - exp(-dt / 0.28f))
        val grip = 1f - exp(-dt / 0.09f)
        val iterator = specks.iterator()
        while (iterator.hasNext()) {
            val speck = iterator.next()
            speck.age += dt
            val near = exp(-abs(speck.along - edge) / 130f)
            speck.speedAlong += (pull * speck.follow * near - speck.speedAlong) * grip
            speck.along += (speck.speedAlong + sin(speck.phase + speck.age * 2.3f) * 5f) * dt
            speck.across += (speck.speedAcross + sin(speck.phase * 1.7f + speck.age * 3.1f) * 7f) * dt
            if (confined && speck.along < edge) {
                if (moved > 0f) {
                    // The rising fill swallows most of them and throws the others ahead, each at its own speed.
                    if (random.nextFloat() < 0.6f) {
                        iterator.remove()
                        continue
                    }
                    speck.follow = 1.05f + random.nextFloat() * 1.3f
                    speck.speedAlong = speed * speck.follow
                } else {
                    // One that catches up with the edge drifts off again instead of piling up there.
                    speck.follow = 0f
                    speck.speedAlong = 15f + random.nextFloat() * 60f
                }
                speck.along = edge + random.nextFloat() * min(4f, length - edge)
            }
            if (speck.age >= speck.life || speck.along !in 0f..length || speck.across !in 0f..thickness) iterator.remove()
        }
        if (!held) {
            owed = 0f
            return
        }
        val back = moved < 0f
        // Counted by the area that was cleared, so a large slider fills up as densely as a small one.
        owed += abs(moved) * thickness / (if (back || !confined) AREA_BACK else AREA_FORWARD) + IDLE_RATE * thickness / 60f * dt
        val limit = (length * thickness / AREA_LIMIT).toInt().coerceIn(60, MAX)
        while (owed >= 1f) {
            owed -= 1f
            if (specks.size >= limit) continue
            // These run ahead of the edge, so they have to keep up with it.
            val ahead = !confined && random.nextFloat() < 0.38f
            val along = when {
                // Mostly over the strip the edge passed, and some on its other side.
                ahead -> edge + (if (back) -1f else 1f) * random.nextFloat() * 34f
                !confined && !back -> edge - random.nextFloat() * (moved + 14f)
                back -> edge + random.nextFloat() * (-moved + 14f)
                else -> edge + random.nextFloat() * 10f
            }
            if (along !in 0f..length) continue
            val big = random.nextFloat()
            specks += Speck(
                along = along,
                across = random.nextFloat() * thickness,
                speedAlong = speed * (if (ahead) 0.8f + random.nextFloat() * 0.4f else 0.2f + random.nextFloat() * 0.5f),
                speedAcross = (random.nextFloat() - 0.5f) * 16f,
                size = 0.35f + big * big * 0.7f,
                life = 0.9f + random.nextFloat() * 1.2f,
                phase = random.nextFloat() * 2f * PI.toFloat(),
                follow = if (ahead) 0.85f + random.nextFloat() * 0.45f else 0.12f + random.nextFloat() * 0.68f,
            )
        }
    }

    fun clear() {
        specks.clear()
        owed = 0f
        pull = 0f
    }

    companion object {
        const val MAX = 220
        /** One speck for each so many square dp. */
        private const val AREA_LIMIT = 115f
        private const val AREA_BACK = 95f
        private const val AREA_FORWARD = 230f
        private const val IDLE_RATE = 9f
        private const val MAX_SPEED = 900f
    }
}
