package dev.glass.soundbar

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.liquidglass.GlassBackdropProvider
import dev.liquidglass.GlassMenuAction
import dev.liquidglass.GlassMenuMaterialScope
import dev.liquidglass.GlassMenuOpticalParams
import dev.liquidglass.GlassMorphMenu
import dev.liquidglass.GlassTheme
import dev.liquidglass.catalog.components.LiquidButtonStyle
import dev.liquidglass.currentGlassHighlight
import dev.liquidglass.ios27.Ios27ListTypography
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27PageHeader
import dev.liquidglass.ios27.Ios27PageSurface
import dev.liquidglass.ios27.Ios27PageTheme
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.isForceDarkAllowed = false
        setContent {
            SettingsAppearanceHost(this) {
                CompositionLocalProvider(LocalIos27ListTypography provides SettingsListTypography) {
                    ActivationPage(this)
                }
            }
        }
    }
}

// ColorOS Settings: COUI preference titles/categories use sans-serif-medium.
internal val SettingsListTypography = Ios27ListTypography(
    title = Ios27Tokens.Type.Body.copy(fontWeight = FontWeight.Medium),
    sectionWeight = FontWeight.Medium,
)

private enum class MainPopupTarget { SETTINGS_MATERIAL, HOOK_MATERIAL, HOOK_FPS }

@Composable
private fun ActivationPage(activity: MainActivity) {
    val context: Context = activity
    val dark = isSystemInDarkTheme()
    var scopeSnapshot by remember { mutableStateOf(ActivationStatus.cachedSnapshot()) }
    var settings by remember { mutableStateOf(PanelSettings.local(context)) }
    var appGlassSettings by remember { mutableStateOf(AppAppearance.glassSettings(context)) }
    var launcherVisible by remember { mutableStateOf(LauncherIcon.isVisible(context)) }
    var logSizeBytes by remember { mutableLongStateOf(PanelSettings.debugLogSizeBytes(context)) }
    var logInspectorVisible by rememberSaveable { mutableStateOf(false) }
    var restartConfirmVisible by remember { mutableStateOf(false) }
    var resetConfirmVisible by remember { mutableStateOf(false) }
    var clearLogConfirmVisible by remember { mutableStateOf(false) }
    var popupTarget by remember { mutableStateOf<MainPopupTarget?>(null) }
    var popupMountedTarget by remember { mutableStateOf<MainPopupTarget?>(null) }
    var settingsAnchorRect by remember { mutableStateOf(Rect.Zero) }
    var settingsAnchorView by remember { mutableStateOf<View?>(null) }
    var hookMaterialAnchorRect by remember { mutableStateOf(Rect.Zero) }
    var hookMaterialAnchorView by remember { mutableStateOf<View?>(null) }
    var hookFpsAnchorRect by remember { mutableStateOf(Rect.Zero) }
    var hookFpsAnchorView by remember { mutableStateOf<View?>(null) }
    var modalOrigin by remember { mutableStateOf(Offset.Zero) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val activeTab = tab.coerceIn(0, SettingsTab.entries.lastIndex)
    val homeScroll = rememberScrollState()
    val panelScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val selectTab = rememberUpdatedState<(Int) -> Unit> { index ->
        popupTarget = null
        popupMountedTarget = null
        if (index != tab) {
            tab = index
            activity.window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    val onTabSelected = remember { { index: Int -> selectTab.value(index) } }
    val appearance = LocalSettingsAppearance.current
    LaunchedEffect(appearance.native) {
        if (appearance.native != null) popupMountedTarget = null
    }
    fun saveSettings(value: PanelSettings) {
        settings = value
        PanelSettings.save(context, value)
    }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { settings = PanelSettings.local(context) }
        val appGlassListener: () -> Unit = { appGlassSettings = AppAppearance.glassSettings(context) }
        val scopeListener: (ActivationStatus.ScopeSnapshot) -> Unit = { snapshot ->
            activity.runOnUiThread { scopeSnapshot = snapshot }
        }
        PanelSettings.addLocalListener(listener)
        AppAppearance.addGlassListener(appGlassListener)
        ActivationStatus.addSnapshotListener(scopeListener)
        scopeSnapshot = ActivationStatus.cachedSnapshot()
        onDispose {
            PanelSettings.removeLocalListener(listener)
            AppAppearance.removeGlassListener(appGlassListener)
            ActivationStatus.removeSnapshotListener(scopeListener)
        }
    }

    val saveLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = PanelSettings.uri.buildUpon().path("debug-log").build()
                    val input = context.contentResolver.openInputStream(source)
                        ?: error("Unable to open diagnostic snapshot")
                    input.use { stream ->
                        val output = context.contentResolver.openOutputStream(destination, "w")
                            ?: error("Unable to open destination")
                        output.use { stream.copyTo(it) }
                    }
                }
            }
            Toast.makeText(
                context,
                context.getString(if (result.isSuccess) R.string.toast_log_saved else R.string.toast_log_save_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val exportConfigLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        val snapshot = settings
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = PanelSettingsJson.encode(snapshot)
                    val output = context.contentResolver.openOutputStream(destination, "w")
                        ?: error("Unable to open destination")
                    output.bufferedWriter().use { it.write(payload) }
                }
            }
            Toast.makeText(
                context,
                context.getString(if (result.isSuccess) R.string.toast_config_exported else R.string.toast_config_export_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val importConfigLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(source)
                        ?: error("Unable to open source")
                    val text = input.bufferedReader().use { it.readText() }
                    PanelSettingsJson.decode(text).getOrThrow()
                }
            }
            decoded.onSuccess { imported ->
                saveSettings(imported)
                Toast.makeText(context, context.getString(R.string.toast_config_imported), Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, context.getString(R.string.toast_config_import_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            settings = PanelSettings.local(context)
            appGlassSettings = AppAppearance.glassSettings(context)
            while (true) {
                scopeSnapshot = withContext(Dispatchers.IO) { ActivationStatus.refreshSnapshot() }
                logSizeBytes = withContext(Dispatchers.IO) { PanelSettings.debugLogSizeBytes(context) }
                delay(2_000L)
            }
        }
    }

    SettingsPageTheme(dark) {
        ConfigureSoundbarSystemBars(activity, dark)
        SettingsPageScaffold(
            scrollState = when (activeTab) {
                0 -> homeScroll
                1 -> panelScroll
                else -> settingsScroll
            },
            dark = dark,
            onRestart = { restartConfirmVisible = true },
            selectedTabIndex = activeTab,
            onTabSelected = onTabSelected,
            modalContent = { backdrop ->
                HookLogInspector(
                    visible = logInspectorVisible,
                    priority = settings.hookLogLevel,
                    dark = dark,
                    backdrop = backdrop,
                    onDismiss = { logInspectorVisible = false },
                    onLevelSelected = { saveSettings(settings.copy(hookLogLevel = it)) },
                )
                SettingsConfirmDialog(
                    visible = restartConfirmVisible,
                    title = stringResource(R.string.dialog_restart_title),
                    message = stringResource(R.string.dialog_restart_message),
                    confirmText = stringResource(R.string.dialog_restart_confirm),
                    destructive = true,
                    dark = dark,
                    backdrop = backdrop,
                    onDismiss = { restartConfirmVisible = false },
                    onConfirm = {
                        Toast.makeText(context, context.getString(R.string.toast_restart_sent), Toast.LENGTH_SHORT).show()
                        ActivationStatus.requestScopeRestart { ok ->
                            if (!ok) {
                                activity.runOnUiThread {
                                    Toast.makeText(context, context.getString(R.string.toast_restart_failed), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                )
                SettingsConfirmDialog(
                    visible = resetConfirmVisible,
                    title = stringResource(R.string.dialog_reset_title),
                    message = stringResource(R.string.dialog_reset_message),
                    confirmText = stringResource(R.string.dialog_reset_confirm),
                    destructive = true,
                    dark = dark,
                    backdrop = backdrop,
                    onDismiss = { resetConfirmVisible = false },
                    onConfirm = {
                        saveSettings(PanelSettings())
                        Toast.makeText(context, context.getString(R.string.toast_config_reset), Toast.LENGTH_SHORT).show()
                    },
                )
                SettingsConfirmDialog(
                    visible = clearLogConfirmVisible,
                    title = stringResource(R.string.dialog_clear_log_title),
                    message = stringResource(R.string.dialog_clear_log_message),
                    confirmText = stringResource(R.string.dialog_clear_log_confirm),
                    destructive = true,
                    dark = dark,
                    backdrop = backdrop,
                    onDismiss = { clearLogConfirmVisible = false },
                    onConfirm = {
                        scope.launch {
                            val cleared = withContext(Dispatchers.IO) { PanelSettings.clearDebugLog(context) }
                            logSizeBytes = PanelSettings.debugLogSizeBytes(context)
                            Toast.makeText(
                                context,
                                context.getString(if (cleared) R.string.toast_log_cleared else R.string.toast_log_clear_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
                val fpsLabels = GlassBlurFps.entries.map { glassBlurFpsLabel(it) }
                val currentFps = GlassBlurFps.fromFps(settings.glassBlurFps)
                Box(Modifier.fillMaxSize().onGloballyPositioned { modalOrigin = it.positionInWindow() }) {
                    val targetMaterial = appearance.material
                    val onSelectMaterial: (MaterialStyle) -> Unit = { style ->
                        appearance.onMaterialChange(style)
                    }
                    if (appearance.native != null) {
                        NativeMaterialPopupMenu(
                            expanded = popupTarget == MainPopupTarget.SETTINGS_MATERIAL,
                            anchorView = settingsAnchorView,
                            selected = targetMaterial,
                            onSelect = onSelectMaterial,
                            onDismissRequest = { popupTarget = null },
                        )
                        NativeOptionPopupMenu(
                            expanded = popupTarget == MainPopupTarget.HOOK_MATERIAL,
                            anchorView = hookMaterialAnchorView,
                            options = LiquidGlassStyle.entries.map { it.title },
                            selectedIndex = LiquidGlassStyle.entries.indexOf(settings.glassStyle),
                            onSelect = { index ->
                                LiquidGlassStyle.entries.getOrNull(index)?.let { style ->
                                    saveSettings(settings.copy(glassStyle = style))
                                }
                            },
                            onDismissRequest = { popupTarget = null },
                        )
                        NativeOptionPopupMenu(
                            expanded = popupTarget == MainPopupTarget.HOOK_FPS,
                            anchorView = hookFpsAnchorView,
                            options = fpsLabels,
                            selectedIndex = GlassBlurFps.entries.indexOf(currentFps),
                            onSelect = { index ->
                                GlassBlurFps.entries.getOrNull(index)?.let { mode ->
                                    saveSettings(settings.copy(glassBlurFps = mode.fps))
                                }
                            },
                            onDismissRequest = { popupTarget = null },
                        )
                    } else {
                        val settingsActions = MaterialStyle.entries.map { candidate ->
                            GlassMenuAction(
                                text = candidate.title,
                                selected = candidate == targetMaterial,
                                onClick = {
                                    onSelectMaterial(candidate)
                                    popupTarget = null
                                },
                            )
                        }
                        val hookMaterialActions = LiquidGlassStyle.entries.map { candidate ->
                            GlassMenuAction(
                                text = candidate.title,
                                selected = candidate == settings.glassStyle,
                                onClick = {
                                    saveSettings(settings.copy(glassStyle = candidate))
                                    popupTarget = null
                                },
                            )
                        }
                        val hookFpsActions = GlassBlurFps.entries.mapIndexed { idx, candidate ->
                            GlassMenuAction(
                                text = fpsLabels[idx],
                                selected = candidate == currentFps,
                                onClick = {
                                    saveSettings(settings.copy(glassBlurFps = candidate.fps))
                                    popupTarget = null
                                },
                            )
                        }
                        val colors = LocalIos27PageColors.current
                        val optical = LocalGlassOpticalState.current
                        GlassBackdropProvider(backdrop) {
                            GlassMenuMaterialScope(opticalParams = optical.menuOpticalParams(dark)) {
                                GlassMorphMenu(
                                    expanded = popupTarget == MainPopupTarget.SETTINGS_MATERIAL && settingsAnchorRect != Rect.Zero,
                                    anchor = settingsAnchorRect.translate(-modalOrigin),
                                    actions = settingsActions,
                                    dark = dark,
                                    onDismiss = { popupTarget = null },
                                    onReturnComplete = {
                                        if (popupTarget == null && popupMountedTarget == MainPopupTarget.SETTINGS_MATERIAL) {
                                            popupMountedTarget = null
                                        }
                                    },
                                    highlightStyle = currentGlassHighlight(),
                                    sourceSurface = { MaterialPopupValue(targetMaterial, colors.secondaryLabel) },
                                    sourceContent = { MaterialPopupValue(targetMaterial, colors.secondaryLabel) },
                                )
                                GlassMorphMenu(
                                    expanded = popupTarget == MainPopupTarget.HOOK_MATERIAL && hookMaterialAnchorRect != Rect.Zero,
                                    anchor = hookMaterialAnchorRect.translate(-modalOrigin),
                                    actions = hookMaterialActions,
                                    dark = dark,
                                    onDismiss = { popupTarget = null },
                                    onReturnComplete = {
                                        if (popupTarget == null && popupMountedTarget == MainPopupTarget.HOOK_MATERIAL) {
                                            popupMountedTarget = null
                                        }
                                    },
                                    highlightStyle = currentGlassHighlight(),
                                    sourceSurface = { OptionPopupValue(settings.glassStyle.title, colors.secondaryLabel) },
                                    sourceContent = { OptionPopupValue(settings.glassStyle.title, colors.secondaryLabel) },
                                )
                                GlassMorphMenu(
                                    expanded = popupTarget == MainPopupTarget.HOOK_FPS && hookFpsAnchorRect != Rect.Zero,
                                    anchor = hookFpsAnchorRect.translate(-modalOrigin),
                                    actions = hookFpsActions,
                                    dark = dark,
                                    onDismiss = { popupTarget = null },
                                    onReturnComplete = {
                                        if (popupTarget == null && popupMountedTarget == MainPopupTarget.HOOK_FPS) {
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
            },
        ) { topPadding ->
            SettingsTabPageTransition(activeTab, Modifier.fillMaxSize()) { page ->
                Ios27PageContent(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(
                            when (page) {
                                0 -> homeScroll
                                1 -> panelScroll
                                else -> settingsScroll
                            },
                        )
                        .padding(top = topPadding, bottom = 108.dp),
                ) {
                    Ios27PageHeader(stringResource(SettingsTab.entries[page].titleRes), compact = false)
                    when (page) {
                        0 -> HomeTabContent(
                            active = scopeSnapshot.isReady,
                            scopeSnapshot = scopeSnapshot,
                            onRequestScope = {
                                ActivationStatus.requestGameScope(context) { error ->
                                    scope.launch {
                                        scopeSnapshot = withContext(Dispatchers.IO) { ActivationStatus.refreshSnapshot() }
                                        if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onOpenSponsor = { activity.startActivity(SponsorActivity.createIntent(activity)) },
                        )
                        1 -> SystemUiLiquidGlassSection(
                            settings = settings,
                            hideFpsValue = appearance.native == null && popupMountedTarget == MainPopupTarget.HOOK_FPS,
                            onChange = ::saveSettings,
                            onFpsAnchorRect = { hookFpsAnchorRect = it },
                            onFpsAnchorView = { hookFpsAnchorView = it },
                            onFpsAnchorViewRelease = { if (hookFpsAnchorView === it) hookFpsAnchorView = null },
                            onOpenFpsMenu = {
                                if (appearance.native == null && hookFpsAnchorRect != Rect.Zero) {
                                    popupMountedTarget = MainPopupTarget.HOOK_FPS
                                }
                                popupTarget = MainPopupTarget.HOOK_FPS
                            },
                            onOpenLiquidGlass = { activity.startActivity(LiquidGlassActivity.createIntent(activity)) },
                            onOpenVolumePanel = { activity.startActivity(VolumePanelActivity.createIntent(activity)) },
                            onOpenFeature = { feature ->
                                activity.startActivity(LiquidGlassFeatureActivity.createIntent(activity, feature))
                            },
                        )
                        else -> SettingsTabContent(
                            settings = settings,
                            appGlassSettings = appGlassSettings,
                            launcherVisible = launcherVisible,
                            logSizeBytes = logSizeBytes,
                            settingsMaterial = appearance.material,
                            hideMaterialValue = appearance.native == null && popupMountedTarget == MainPopupTarget.SETTINGS_MATERIAL,
                            onChange = ::saveSettings,
                            onLauncherVisibleChange = { visible ->
                                LauncherIcon.setVisible(context, visible)
                                launcherVisible = LauncherIcon.isVisible(context)
                            },
                            onSettingsAnchorRect = { settingsAnchorRect = it },
                            onSettingsAnchorView = { settingsAnchorView = it },
                            onSettingsAnchorViewRelease = { if (settingsAnchorView === it) settingsAnchorView = null },
                            onOpenSettingsMaterialMenu = {
                                if (appearance.native == null && settingsAnchorRect != Rect.Zero) {
                                    popupMountedTarget = MainPopupTarget.SETTINGS_MATERIAL
                                }
                                popupTarget = MainPopupTarget.SETTINGS_MATERIAL
                            },
                            onOpenAppLiquidGlass = {
                                activity.startActivity(
                                    LiquidGlassActivity.createIntent(activity, LiquidGlassConfigTarget.APP),
                                )
                            },
                            onExportConfig = { exportConfigLauncher.launch("colorglass-config.json") },
                            onImportConfig = { importConfigLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            onRequestResetAll = { resetConfirmVisible = true },
                            onOpenLogLevel = { logInspectorVisible = true },
                            onExportLog = { saveLogLauncher.launch("colorglass-debug.log") },
                            onRequestClearLog = { clearLogConfirmVisible = true },
                        )
                    }
                }
            }
        }
    }
}

internal data class InAppGlassOpticalState(
    val style: LiquidGlassStyle = LiquidGlassStyle.IOS27,
    val params: GlassOpticalParams = GlassOpticalParams.DEFAULT,
    val tintLevel: Float = PanelSettings.DEFAULT_TINT_OPACITY,
    val whiteVeil: Boolean = true,
    val density: Float = 1f,
) {
    fun buttonStyle(base: LiquidButtonStyle = LiquidButtonStyle.Default): LiquidButtonStyle {
        return base.copy(
            blurRadius = (params.resolveBlur(style, tintLevel).blurRadius / density).dp,
            lensRadiusX = (base.lensRadiusX.value * params.bevelScale).coerceIn(2f, 32f).dp,
            lensRadiusY = (base.lensRadiusY.value * params.refractionScale).coerceIn(0f, 48f).dp,
        )
    }

    fun previewGroupStyle(): LiquidButtonStyle {
        if (style != LiquidGlassStyle.IOS27) return buttonStyle()
        // LiquidGlass 3.0.0's fusion shader reads X as refraction and Y as bevel.
        // Preserve the previous 19.2 dp shift and 12 dp effective bevel at default settings.
        return LiquidButtonStyle.Default.copy(
            blurRadius = (params.resolveBlur(style, tintLevel).blurRadius / density).dp,
            lensRadiusX = (19.2f * params.refractionScale).dp,
            lensRadiusY = (12f * params.bevelScale / GlassOpticalParams.DEFAULT.bevelScale).dp,
        )
    }

    fun menuOpticalParams(dark: Boolean): GlassMenuOpticalParams {
        val tier = if (style == LiquidGlassStyle.IOS27) {
            LiquidGlassParams.ios27TintProfile(tintLevel, dark, LiquidGlassSurfaceRole.PANEL)
        } else {
            null
        }
        val defaultMenuAlpha = if (dark) 0.63f else 0.55f
        val targetAlpha = params.resolvedTintAlpha(tier?.veilAlpha ?: defaultMenuAlpha * (2f * tintLevel))
        val tintMult = (targetAlpha / defaultMenuAlpha).coerceIn(0f, 1.8f)
        return GlassMenuOpticalParams(
            blurRadiusPx = params.resolveBlur(style, tintLevel).blurRadius.toFloat(),
            tintLuma = tier?.veilR,
            tintAlphaScale = tintMult,
            refractionScale = params.refractionScale.coerceIn(0f, 2f),
            bevelScale = params.bevelScale.coerceIn(0.3f, 3f),
        )
    }

    fun tabBarSurfaceColor(dark: Boolean): Color {
        val surface = surfaceColor(dark)
        if (style != LiquidGlassStyle.IOS27 || !whiteVeil || dark) return surface
        return Color.White.copy(alpha = surface.alpha)
    }

    fun surfaceColor(dark: Boolean, backdropLuma: Float = 1f): Color {
        if (!whiteVeil) return Color.Transparent
        return if (style == LiquidGlassStyle.IOS27) {
            val tier = LiquidGlassParams.ios27TintProfile(tintLevel, dark, LiquidGlassSurfaceRole.BUTTON)
            val alpha = params.resolvedTintAlpha(tier.alphaForBackdrop(backdropLuma))
            Color(tier.veilR, tier.veilG, tier.veilB, alpha.coerceIn(0f, 0.95f))
        } else {
            val baseAlpha = if (dark) 0.14f else 0.22f
            val alpha = params.resolvedTintAlpha(baseAlpha * (2f * tintLevel))
            if (dark) Color(0.13f, 0.13f, 0.13f, alpha) else Color(1f, 1f, 1f, alpha)
        }
    }
}

internal val LocalGlassOpticalState = compositionLocalOf { InAppGlassOpticalState() }

@Composable
internal fun SettingsPageTheme(dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val sliderBlue = if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    var settingsRevision by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { settingsRevision += 1 }
        AppAppearance.addGlassListener(listener)
        onDispose { AppAppearance.removeGlassListener(listener) }
    }
    val appearance = LocalSettingsAppearance.current
    val activeStyle = LiquidGlassStyle.IOS27
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val opticalState = remember(settingsRevision, activeStyle, density) {
        val s = AppAppearance.glassSettings(context)
        InAppGlassOpticalState(
            density = density,
            style = activeStyle,
            params = s.effectiveOpticalParams(activeStyle),
            tintLevel = s.shadeOverlayOpacity,
            whiteVeil = s.shadeGlassWhiteVeil,
        )
    }
    MaterialTheme(
        colors = if (dark) darkColors(primary = sliderBlue) else lightColors(primary = sliderBlue),
    ) {
        Ios27PageTheme(darkTheme = dark, surface = Ios27PageSurface.Grouped) {
            val colors = LocalIos27PageColors.current
            val standard = appearance.material.toGlassStandard()
            CompositionLocalProvider(
                LocalGlassOpticalState provides opticalState,
                dev.liquidglass.backdrop.LocalBackdropSaturation provides opticalState.params.effectiveSaturation,
            ) {
                GlassTheme(
                    standard = standard,
                    darkTheme = dark,
                    accentColor = colors.accent,
                    backgroundColor = colors.page,
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun ConfigureSoundbarSystemBars(activity: ComponentActivity, dark: Boolean) {
    val colors = LocalIos27PageColors.current
    DisposableEffect(activity, dark) {
        val barStyle = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        activity.window.isNavigationBarContrastEnforced = false
        onDispose {}
    }
    DisposableEffect(activity, colors.page) {
        activity.window.setBackgroundDrawable(ColorDrawable(colors.page.toArgb()))
        onDispose {}
    }
}
