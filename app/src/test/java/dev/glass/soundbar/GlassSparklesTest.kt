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

    @Test fun draggingGivesOffMoreThanHolding() {
        val still = GlassSparkles(Random(1))
        val moving = GlassSparkles(Random(1))
        var edge = 10f
        repeat(60) {
            still.step(dt, true, 10f, 10f, 200f, 60f)
            moving.step(dt, true, edge + 2f, edge, 200f, 60f)
            edge += 2f
        }
        assertTrue(still.specks.isNotEmpty())
        assertTrue(moving.specks.size > still.specks.size * 2)
    }

    @Test fun specksStayInsideAndEnd() {
        val sparkles = GlassSparkles(Random(2))
        var edge = 0f
        repeat(2_000) {
            val next = if (it % 200 < 100) 200f else 0f
            sparkles.step(dt, true, next, edge, 200f, 60f)
            edge = next
            assertTrue(sparkles.specks.size <= GlassSparkles.MAX)
            assertTrue(sparkles.specks.all { s -> s.along in 0f..200f && s.across in 0f..60f && s.alpha in 0f..1f })
        }
        repeat(240) { sparkles.step(dt, false, edge, edge, 200f, 60f) }
        assertTrue(sparkles.specks.isEmpty())
    }
}
