package dev.glass.soundbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GlassSparklesTest {
    private val dt = 1f / 120f

    @Test fun settingsAreOffByDefaultAndRoundTrip() {
        val defaults = PanelSettings()
        assertFalse(defaults.glassLightSpread || defaults.sliderSparkles)
        val on = defaults.copy(glassLightSpread = true, sliderSparkles = true)
        assertEquals(on, PanelSettingsJson.decode(PanelSettingsJson.encode(on)).getOrThrow())
    }

    @Test fun drawingBackFillsTheClearedSpace() {
        val still = GlassSparkles(Random(1))
        val back = GlassSparkles(Random(1))
        var edge = 180f
        repeat(60) {
            still.step(dt, true, 180f, 180f, 200f, 60f, confined = true)
            back.step(dt, true, edge - 2f, edge, 200f, 60f, confined = true)
            edge -= 2f
        }
        assertTrue(still.specks.isNotEmpty())
        assertTrue(back.specks.size > 60 && back.specks.size > still.specks.size * 4)
    }

    @Test fun theCloudFollowsTheEdge() {
        val sparkles = GlassSparkles(Random(3))
        var edge = 180f
        repeat(30) {
            sparkles.step(dt, true, edge - 2f, edge, 200f, 60f, confined = true)
            edge -= 2f
        }
        val watched = sparkles.specks.filter { it.along > edge + 20f }.associateWith { it.along }
        repeat(20) {
            sparkles.step(dt, true, edge - 2f, edge, 200f, 60f, confined = true)
            edge -= 2f
        }
        val shift = watched.map { (speck, before) -> speck.along - before }.average()
        assertTrue("moved $shift", shift < -5.0)
    }

    @Test fun aTranslucentFillShowsSpecksOnBothSides() {
        for (direction in listOf(-2f, 2f)) {
            val sparkles = GlassSparkles(Random(4))
            var edge = 100f - direction * 30f
            repeat(45) {
                sparkles.step(dt, true, edge + direction, edge, 200f, 60f, confined = false)
                edge += direction
            }
            assertTrue(sparkles.specks.count { it.along < edge } > 15)
            assertTrue(sparkles.specks.count { it.along > edge } > 15)
        }
    }

    @Test fun specksStayInsideAndEnd() {
        for (confined in listOf(true, false)) {
            val sparkles = GlassSparkles(Random(2))
            var edge = 0f
            repeat(2_000) {
                val phase = it % 200
                val next = if (phase < 100) phase * 2f else 400f - phase * 2f
                sparkles.step(dt, true, next, edge, 200f, 60f, confined)
                edge = next
                assertTrue(sparkles.specks.size <= GlassSparkles.MAX)
                assertTrue(sparkles.specks.all { s -> s.along in 0f..200f && s.across in 0f..60f && s.alpha in 0f..1f })
                if (confined) assertTrue(sparkles.specks.all { s -> s.along >= edge })
            }
            repeat(300) { sparkles.step(dt, false, edge, edge, 200f, 60f, confined) }
            assertTrue(sparkles.specks.isEmpty())
        }
    }
}
