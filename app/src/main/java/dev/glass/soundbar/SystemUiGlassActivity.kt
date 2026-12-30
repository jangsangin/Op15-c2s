package dev.glass.soundbar

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.liquidglass.GlassBackdropProvider
import dev.liquidglass.GlassButton
import dev.liquidglass.GlassMenuAction
import dev.liquidglass.GlassMenuMaterialScope
import dev.liquidglass.GlassMorphMenu
import dev.liquidglass.backdrop.backdrops.layerBackdrop
import dev.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.liquidglass.coui.CouiToolbar
import dev.liquidglass.currentGlassHighlight
import dev.liquidglass.ios27.Ios27AndroidDesignBehavior
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors

/**
 * Secondary host Activity for SystemUI & Launcher Liquid Glass switches and
 * backdrop overlay/corner radius controls.
 */
class SystemUiGlassActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.isForceDarkAllowed = false
        setContent {
            val dark = isSystemInDarkTheme()
            SettingsAppearanceHost(this) {
                CompositionLocalProvider(LocalIos27ListTypography provides SettingsListTypography) {
                    SettingsPageTheme(dark) {
                        ConfigureSoundbarSystemBars(this, dark)
                        SystemUiGlassPage(dark = dark, onBack = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        fun createIntent(context: Context): Intent = Intent(context, SystemUiGlassActivity::class.java)
    }
}

private enum class SystemUiGlassPopupTarget { FPS }

@Composable
private fun SystemUiGlassPage(dark: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalIos27PageColors.current
    val appearance = LocalSettingsAppearance.current
    val native = appearance.native != null
    val systemDensity = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val scrollState = rememberScrollState()
    val pageBackdrop = if (native) null else rememberLayerBackdrop { drawRect(colors.page); drawContent() }

    var settings by remember { mutableStateOf(PanelSettings.local(context)) }
    var popupTarget by remember { mutableStateOf<SystemUiGlassPopupTarget?>(null) }
    var popupMountedTarget by remember { mutableStateOf<SystemUiGlassPopupTarget?>(null) }
    var fpsAnchorRect by remember { mutableStateOf(Rect.Zero) }
    var fpsAnchorView by remember { mutableStateOf<View?>(null) }
    var modalOrigin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(native) {
        if (native) popupMountedTarget = null
    }
    fun saveSettings(value: PanelSettings) {
        settings = value
        PanelSettings.save(context, value)
    }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { settings = PanelSettings.local(context) }
        PanelSettings.addLocalListener(listener)
        onDispose { PanelSettings.removeLocalListener(listener) }
    }

    val title = stringResource(R.string.section_systemui_liquid_glass)
    val backLabel = stringResource(R.string.cd_back)

    Box(
        Modifier.fillMaxSize().background(colors.page)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        Ios27AndroidDesignBehavior(systemDensity) {
            Box(Modifier.fillMaxSize()) {
                val source = if (pageBackdrop == null) Modifier else Modifier.layerBackdrop(pageBackdrop)
                Box(Modifier.fillMaxSize().background(colors.page).then(source)) {
                    Ios27PageContent(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(top = topInset + 64.dp, bottom = 32.dp),
                    ) {
                        Spacer(Modifier.height(10.dp))
                        SystemUiLiquidGlassSection(
                            settings = settings,
                            hideFpsValue = !native && popupMountedTarget == SystemUiGlassPopupTarget.FPS,
                            onChange = ::saveSettings,
                            onFpsAnchorRect = { fpsAnchorRect = it },
                            onFpsAnchorView = { fpsAnchorView = it },
                            onFpsAnchorViewRelease = { if (fpsAnchorView === it) fpsAnchorView = null },
                            onOpenFpsMenu = {
                                if (!native && fpsAnchorRect != Rect.Zero) {
                                    popupMountedTarget = SystemUiGlassPopupTarget.FPS
                                }
                                popupTarget = SystemUiGlassPopupTarget.FPS
                            },
                            onOpenLiquidGlass = { context.startActivity(LiquidGlassActivity.createIntent(context)) },
                            onOpenVolumePanel = { context.startActivity(VolumePanelActivity.createIntent(context)) },
                            onOpenFeature = { feature ->
                                context.startActivity(LiquidGlassFeatureActivity.createIntent(context, feature))
                            },
                        )
                    }
                }
                SettingsTopProgressiveBlur(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    backdrop = pageBackdrop,
                    scrollState = scrollState,
                    isLightTheme = !dark,
                    surfaceColor = colors.page,
                    appBarHeight = topInset,
                )
                if (native) {
                    CouiToolbar(
                        title = title,
                        onNavigationClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = topInset),
                    )
                } else {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = topInset + 6.dp, start = 16.dp, end = 16.dp)
                            .height(44.dp),
                    ) {
                        GlassButton(
                            onClick = onBack,
                            backdrop = pageBackdrop,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(44.dp)
                                .semantics { contentDescription = backLabel },
                            height = 44.dp,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = null,
                                tint = colors.label,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Text(
                            text = title,
                            color = colors.label,
                            style = Ios27Tokens.Type.Headline,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
                val fpsLabels = GlassBlurFps.entries.map { glassBlurFpsLabel(it) }
                val currentFps = GlassBlurFps.fromFps(settings.glassBlurFps)
                Box(Modifier.fillMaxSize().onGloballyPositioned { modalOrigin = it.positionInWindow() }) {
                    if (native) {
                        NativeOptionPopupMenu(
                            expanded = popupTarget == SystemUiGlassPopupTarget.FPS,
                            anchorView = fpsAnchorView,
                            options = fpsLabels,
                            selectedIndex = GlassBlurFps.entries.indexOf(currentFps),
                            onSelect = { index ->
                                GlassBlurFps.entries.getOrNull(index)?.let { mode ->
                                    saveSettings(settings.copy(glassBlurFps = mode.fps))
                                }
                            },
                            onDismissRequest = { popupTarget = null },
                        )
                    } else if (pageBackdrop != null) {
                        val optical = LocalGlassOpticalState.current
                        val fpsActions = GlassBlurFps.entries.mapIndexed { idx, candidate ->
                            GlassMenuAction(
                                text = fpsLabels[idx],
                                selected = candidate == currentFps,
                                onClick = {
                                    saveSettings(settings.copy(glassBlurFps = candidate.fps))
                                    popupTarget = null
                                },
                            )
                        }
                        GlassBackdropProvider(pageBackdrop) {
                            GlassMenuMaterialScope(opticalParams = optical.menuOpticalParams(dark)) {
                                GlassMorphMenu(
                                    expanded = popupTarget == SystemUiGlassPopupTarget.FPS && fpsAnchorRect != Rect.Zero,
                                    anchor = fpsAnchorRect.translate(-modalOrigin),
                                    actions = fpsActions,
                                    dark = dark,
                                    onDismiss = { popupTarget = null },
                                    onReturnComplete = {
                                        if (popupTarget == null && popupMountedTarget == SystemUiGlassPopupTarget.FPS) {
                                            popupMountedTarget = null
                                        }
                                    },
                                    highlightStyle = currentGlassHighlight(),
                                    sourceSurface = { OptionPopupValue(glassBlurFpsLabel(currentFps), colors.secondaryLabel) },
                                    sourceContent = { OptionPopupValue(glassBlurFpsLabel(currentFps), colors.secondaryLabel) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
