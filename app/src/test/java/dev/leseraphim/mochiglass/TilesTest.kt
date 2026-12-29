package dev.leseraphim.mochiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TilesTest {
    private val qs = "com.oplus.systemui.qs.OplusQSPanel"

    @Test fun recognisesControlCenterSurfaces() {
        assertEquals(Role.BUTTON, Tiles.role(listOf("com.oplus.systemui.qs.tileimpl.OplusQSTileView", qs), emptyList()))
        assertEquals(Role.BUTTON, Tiles.role(listOf("android.view.View"), listOf("MixColorTileDrawable")))
        assertEquals(Role.SLIDER, Tiles.role(listOf("com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar", qs), emptyList()))
        assertEquals(Role.PANEL, Tiles.role(listOf("com.oplus.systemui.qs.media.OplusQsMediaPanelView", qs), emptyList()))
        assertEquals(Role.PANEL, Tiles.role(listOf("android.widget.FrameLayout", qs), emptyList()))
    }

    @Test fun leavesEverythingElseAlone() {
        assertNull(Tiles.role(listOf("android.view.View", "com.oplus.systemui.volume.view.OplusVolumeDialogView"), emptyList()))
        assertNull(Tiles.role(listOf("com.android.systemui.scrim.ScrimView"), emptyList()))
        assertNull(Tiles.role(listOf("com.oplus.systemui.qs.OplusQSIconView", qs), emptyList()))
        assertNull(Tiles.role(listOf("com.oplus.systemui.notification.clearall.Button", qs), emptyList()))
        assertNull(Tiles.role(listOf("com.oplus.systemui.media.controls.MediaCard"), emptyList()))
        assertNull(Tiles.role(listOf("android.widget.FrameLayout"), emptyList()))
    }

    @Test fun activeTilesTurnNearlySolid() {
        // Layer colours of ColorOS 17: active is light grey over grey, inactive a dark layer.
        val active = TileTint.resolve(TileTint.over(0x73E6E6E6, 0x40CCCCCC), Role.BUTTON)
        assertTrue(active[3] > 0.8f && active[0] > 0.95f)
        val inactive = TileTint.resolve(0x4D595959, Role.BUTTON)
        assertTrue(inactive[3] < 0.12f)
        assertEquals(0f, TileTint.resolve(0, Role.BUTTON)[3], 0f)
    }

    @Test fun settingsIgnoreUnknownValues() {
        assertEquals(Settings(), Settings.from(emptyMap<String, Any>()))
        val odd = Settings.from(mapOf("thickness" to 900, "radius" to -4, "tone" to "pink", "glass" to "yes"))
        assertEquals(Settings(thickness = 100), odd)
    }
}
