package dev.glass.soundbar

import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import dev.liquidglass.GlassButton
import dev.liquidglass.backdrop.backdrops.layerBackdrop
import dev.liquidglass.backdrop.backdrops.rememberCanvasBackdrop
import dev.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.liquidglass.coui.CouiToolbar
import dev.liquidglass.ios27.Ios27AndroidDesignBehavior
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors

/**
 * Secondary host Activity consolidating all Volume Panel settings
 * (tint, adjustments, display, shortcuts, headset modes, and icon colors).
 */
class VolumePanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.isForceDarkAllowed = false
        setContent {
            val dark = isSystemInDarkTheme()
            SettingsAppearanceHost(this) {
                CompositionLocalProvider(LocalIos27ListTypography provides SettingsListTypography) {
                    SettingsPageTheme(dark) {
                        ConfigureSoundbarSystemBars(this, dark)
                        VolumePanelPage(
                            dark = dark,
                            lifecycle = lifecycle,
                            onBack = { finish() },
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun createIntent(context: Context): Intent = Intent(context, VolumePanelActivity::class.java)
    }
}

@Composable
private fun VolumePanelPage(
    dark: Boolean,
    lifecycle: Lifecycle,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalIos27PageColors.current
    val native = LocalSettingsAppearance.current.native != null
    val systemDensity = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val scrollState = rememberScrollState()
    val pageBackdrop = if (native) {
        rememberCanvasBackdrop { drawRect(colors.page) }
    } else {
        rememberLayerBackdrop { drawRect(colors.page); drawContent() }
    }

    var settings by remember { mutableStateOf(PanelSettings.local(context)) }
    var panelAdjustment by rememberSaveable { mutableStateOf(PanelAdjustment.RADIUS) }
    var panelInspectorVisible by rememberSaveable { mutableStateOf(false) }
    var iconColorStream by rememberSaveable { mutableIntStateOf(0) }
    var iconColorVisible by rememberSaveable { mutableStateOf(false) }
    var iconColorRequest by rememberSaveable { mutableIntStateOf(0) }
    var pctColorVisible by rememberSaveable { mutableStateOf(false) }
    var pctColorRequest by rememberSaveable { mutableIntStateOf(0) }

    fun saveSettings(value: PanelSettings) {
        settings = value
        PanelSettings.save(context, value)
    }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { settings = PanelSettings.local(context) }
        PanelSettings.addLocalListener(listener)
        onDispose { PanelSettings.removeLocalListener(listener) }
    }

    val title = stringResource(R.string.volume_panel_title)
    val backLabel = stringResource(R.string.cd_back)

    Box(
        Modifier.fillMaxSize().background(colors.page)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        Ios27AndroidDesignBehavior(systemDensity) {
            Box(Modifier.fillMaxSize()) {
                val source = if (native) Modifier else Modifier.layerBackdrop(pageBackdrop as dev.liquidglass.backdrop.backdrops.LayerBackdrop)
                Box(Modifier.fillMaxSize().background(colors.page).then(source)) {
                    Ios27PageContent(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(top = topInset + 64.dp, bottom = 32.dp),
                    ) {
                        Spacer(Modifier.height(10.dp))
                        VolumePanelDetailContent(
                            settings = settings,
                            lifecycle = lifecycle,
                            onChange = ::saveSettings,
                            onOpenLiquidGlass = {
                                context.startActivity(
                                    LiquidGlassActivity.createIntent(context, LiquidGlassConfigTarget.VOLUME_PANEL),
                                )
                            },
                            onOpenAdjustment = { adjustment ->
                                if (adjustment == PanelAdjustment.TONE) {
                                    context.startActivity(ToneActivity.createIntent(context))
                                } else {
                                    panelAdjustment = adjustment
                                    panelInspectorVisible = true
                                }
                            },
                            onOpenIconColor = { stream ->
                                iconColorStream = stream.ordinal
                                iconColorRequest++
                                iconColorVisible = true
                            },
                            onOpenPercentageColor = {
                                pctColorRequest++
                                pctColorVisible = true
                            },
                        )
                    }
                }
                SettingsTopProgressiveBlur(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    backdrop = if (native) null else pageBackdrop,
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

                SettingsInspector(
                    title = stringResource(panelAdjustment.titleRes),
                    visible = panelInspectorVisible,
                    dark = dark,
                    backdrop = pageBackdrop,
                    onDismiss = { panelInspectorVisible = false },
                ) {
                    androidx.compose.runtime.key(panelAdjustment) {
                        PanelAdjustmentControls(panelAdjustment, settings, ::saveSettings)
                    }
                }
                androidx.compose.runtime.key(iconColorRequest) {
                    val stream = VolumeIconStream.entries[iconColorStream]
                    VolumeIconColorPicker(
                        visible = iconColorVisible,
                        stream = stream,
                        initialColor = stream.color(settings),
                        dark = dark,
                        backdrop = pageBackdrop,
                        onSave = { saveSettings(stream.withColor(settings, it)) },
                        onDismiss = { iconColorVisible = false },
                    )
                }
                androidx.compose.runtime.key(pctColorRequest) {
                    PercentageTextColorPicker(
                        visible = pctColorVisible,
                        initialColor = settings.volumePercentageColor,
                        dark = dark,
                        backdrop = pageBackdrop,
                        onSave = { saveSettings(settings.copy(volumePercentageColor = it)) },
                        onDismiss = { pctColorVisible = false },
                    )
                }
            }
        }
    }
}
