package dev.leseraphim.mochiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassOpticsTest {
    private fun input(width: Float, height: Float, radius: Float, dark: Boolean = true, press: Float = 0f) = GlassInput(
        width, height, radius, 3f, dark, 0f, 0.7f, listOf(1f, 1f, 1f, 0.1f), 1f, -30f, -30f, 256, 256, 240f, 230f, 5, 1f,
        pressX = 20f, pressY = 20f, press = press,
    )

    /** An unknown name or a wrong length throws on the device, so check both against the shader source. */
    @Test fun everyShaderUniformGetsAValueOfTheRightLength() {
        val declared = Regex("uniform (float[234]?) (\\w+)(?:\\[(\\d+)])?;").findAll(GlassShader).associate {
            val (type, name, count) = it.destructured
            name to (type.removePrefix("float").toIntOrNull() ?: 1) * (count.toIntOrNull() ?: 1)
        }
        assertTrue(declared.size > 50)
        for (dark in listOf(true, false)) for (press in listOf(0f, 1f)) {
            val values = GlassOptics.uniforms(input(170f, 80f, 28f, dark, press))
            assertEquals(declared, values.mapValues { it.value.size })
            values.forEach { (name, v) -> assertTrue(name, v.all { it.isFinite() }) }
        }
    }

    @Test fun levelsStayBoundedAndFitTheAtlas() {
        for (short in listOf(40f, 64f, 170f, 400f)) {
            val lod = GlassOptics.maxLod(short, 1f, 1f)
            assertTrue(lod in 1..6)
            val used = (1..lod).sumOf { 256 shr it } + 2 * (lod - 1)
            assertTrue(GlassOptics.atlasWidth(256, lod) >= used)
        }
        assertEquals(386, GlassOptics.atlasHeight(256))
    }

    @Test fun capsuleUsesCircularCorners() {
        val corner = GlassOptics.uniforms(input(60f, 60f, 30f)).getValue("uElR")
        assertEquals(1f, corner[1], 0f)
        assertEquals(1f, corner[2], 0f)
    }
}
