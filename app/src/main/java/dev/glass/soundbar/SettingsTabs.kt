package dev.glass.soundbar

import android.view.animation.OvershootInterpolator
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquidglass.backdrop.Backdrop
import dev.liquidglass.AnimatedGlassGlyph
import dev.liquidglass.GlassGlyph
import dev.liquidglass.GlassGlyphs
import dev.liquidglass.GlassTab
import dev.liquidglass.GlassTabBar
import dev.liquidglass.GlassTabBarDefaults
import dev.liquidglass.GlassTabBarPreset
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlin.math.roundToInt

internal enum class SettingsTab(
    @param:StringRes val labelRes: Int,
    @param:StringRes val titleRes: Int,
    private val glyphProvider: () -> GlassGlyph,
) {
    HOME(R.string.tab_home, R.string.tab_home_title, { GlassGlyphs.dashboard }),
    PANEL(R.string.tab_panel, R.string.tab_panel_title, { GlassGlyphs.sliders }),
    SETTINGS(R.string.tab_settings, R.string.tab_settings_title, { GlassGlyphs.settings }),
    ;

    fun glyph(): GlassGlyph = glyphProvider()
}

/** Public framework tab bar; the independent action shares its backdrop and theme. */
@Composable
internal fun SettingsTabBar(
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    isLightTheme: Boolean,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalSettingsAppearance.current.native != null) {
        NativeSettingsTabBar(selectedTabIndex, onTabSelected, onRestart, modifier)
        return
    }
    val colors = LocalIos27PageColors.current
    val optical = LocalGlassOpticalState.current
    val dark = !isLightTheme
    val tabButtonStyle = optical.buttonStyle()
    val tabSurfaceColor = optical.tabBarSurfaceColor(dark)
    val tabLensHeight = (24f * optical.params.bevelScale).coerceIn(2f, 40f).dp
    val tabLensAmount = (24f * optical.params.refractionScale).coerceIn(0f, 48f).dp
    val labels = SettingsTab.entries.map { stringResource(it.labelRes) }
    val restartLabel = stringResource(R.string.action_restart_scope)
    GlassTabBar(
        items = labels.map { GlassTab(it) },
        selectedIndex = selectedTabIndex,
        onSelectedIndexChange = onTabSelected,
        backdrop = backdrop,
        darkTheme = dark,
        accentColor = colors.accent,
        surfaceColor = tabSurfaceColor,
        blurRadius = tabButtonStyle.blurRadius,
        lensHeight = tabLensHeight,
        lensAmount = tabLensAmount,
        modifier = modifier.padding(horizontal = 20.dp).widthIn(max = 360.dp).fillMaxWidth(),
        preset = GlassTabBarPreset.MeloX,
        layout = GlassTabBarDefaults.layout(GlassTabBarPreset.MeloX, showSearchButton = true),
        fontFamily = FontFamily.SansSerif,
        searchItem = GlassTab(restartLabel) { iconModifier, _, _ ->
            AnimatedGlassGlyph(GlassGlyphs.refresh, filled = false, color = colors.label, modifier = iconModifier.size(24.dp))
        },
        onSearchClick = onRestart,
        itemContent = { index, color, selected ->
            val tab = SettingsTab.entries[index]
            val active = selected || index == selectedTabIndex || color == colors.accent
            val tint = if (active) colors.accent else colors.secondaryLabel
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedGlassGlyph(tab.glyph(), filled = active, color = tint, modifier = Modifier.size(20.dp))
                Text(
                    labels[index],
                    color = tint,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        },
    )
}

private val tabSettleInterpolator = OvershootInterpolator(1.1f)
private val tabSettleEasing = Easing { tabSettleInterpolator.getInterpolation(it) }

/** Framework QweaTabPageTransition motion, shared with the Theme host. */
@Composable
internal fun SettingsTabPageTransition(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    AnimatedContent(
        targetState = selectedTabIndex,
        modifier = modifier.clipToBounds(),
        transitionSpec = {
            val direction = if (targetState >= initialState) 1 else -1
            val enter = slideInHorizontally(tween(380, easing = tabSettleEasing)) {
                (direction * it * 0.12f).roundToInt()
            } + scaleIn(tween(380, easing = tabSettleEasing), initialScale = 0.985f) +
                fadeIn(tween(180))
            val exit = slideOutHorizontally(tween(380, easing = tabSettleEasing)) {
                (-direction * it * 0.06f).roundToInt()
            } + scaleOut(tween(380, easing = tabSettleEasing), targetScale = 0.992f) +
                fadeOut(tween(160))
            enter togetherWith exit
        },
        label = "SettingsTabPageTransition",
    ) { page ->
        Box(Modifier.fillMaxSize()) { content(page) }
    }
}
