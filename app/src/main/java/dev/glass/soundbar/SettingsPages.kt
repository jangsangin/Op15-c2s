package dev.glass.soundbar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import android.view.View
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.liquidglass.ios27.Ios27DisclosureIndicator
import dev.liquidglass.ios27.Ios27ListRow
import dev.liquidglass.ios27.Ios27ListSection
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun featureLiquidGlassDetail(settings: PanelSettings, feature: LiquidGlassFeature): String {
    if (!settings.hasFeatureOverride(feature)) {
        return stringResource(R.string.liquid_glass_follow_global)
    }
    val opacity = settings.forFeature(feature).shadeOverlayOpacity
    return when {
        opacity < 0.48f -> stringResource(R.string.liquid_glass_mode_clear)
        opacity > 0.52f -> stringResource(R.string.liquid_glass_mode_tinted)
        else -> stringResource(R.string.liquid_glass_mode_balanced)
    }
}

@Composable
internal fun VolumePanelDetailContent(
    settings: PanelSettings,
    lifecycle: Lifecycle,
    onChange: (PanelSettings) -> Unit,
    onOpenLiquidGlass: () -> Unit,
    onOpenAdjustment: (PanelAdjustment) -> Unit,
    onOpenIconColor: (VolumeIconStream) -> Unit,
    onOpenPercentageColor: () -> Unit,
) {
    MaterialSection(
        settings = settings,
        onChange = onChange,
        onOpenLiquidGlass = onOpenLiquidGlass,
        onOpenTone = { onOpenAdjustment(PanelAdjustment.TONE) },
    )
    Ios27ListSection(title = stringResource(R.string.section_adjustments)) {
        val adjustments = listOf(PanelAdjustment.RADIUS, PanelAdjustment.LENGTH, PanelAdjustment.POSITION)
        SettingsListRows(adjustments) { adjustment ->
            Ios27ListRow(
                title = stringResource(adjustment.titleRes),
                onClick = { onOpenAdjustment(adjustment) },
            )
        }
    }
    AppearanceSection(
        settings = settings,
        lifecycle = lifecycle,
        onChange = onChange,
        onOpenPercentageColor = onOpenPercentageColor,
    )
    ShortcutsTabContent(
        settings = settings,
        onChange = onChange,
    )
    VolumeIconColorSection(
        settings = settings,
        onReset = {
            onChange(
                settings.copy(
                    mediaIconColor = null,
                    ringerIconColor = null,
                    notificationIconColor = null,
                    alarmIconColor = null,
                    callIconColor = null,
                ),
            )
        },
        onSelect = onOpenIconColor,
    )
}

@Composable
internal fun ShortcutsTabContent(
    settings: PanelSettings,
    onChange: (PanelSettings) -> Unit,
) {
    Ios27ListSection(title = stringResource(R.string.section_shortcuts)) {
        val switches = listOf(
            SwitchSetting(stringResource(R.string.shortcut_ringer), settings.ringerButton) { onChange(settings.copy(ringerButton = it)) },
            SwitchSetting(stringResource(R.string.shortcut_dnd), settings.dndButton) { onChange(settings.copy(dndButton = it)) },
            SwitchSetting(stringResource(R.string.shortcut_headset), settings.headsetButton) { onChange(settings.copy(headsetButton = it)) },
        )
        SettingsListRows(switches) { row ->
            SettingSwitchRow(row.title, row.checked, row.onCheckedChange)
        }
    }
    Ios27ListSection(title = stringResource(R.string.section_headset_modes)) {
        val colors = LocalIos27PageColors.current
        val selectedLabel = stringResource(R.string.cd_selected)
        SettingsListRows(EarphoneMode.entries) { mode ->
            val checked = settings.headsetModes and mode.bit != 0
            Ios27ListRow(
                title = stringResource(mode.titleRes),
                modifier = Modifier.semantics { selected = checked },
                disclosure = false,
                onClick = { onChange(settings.copy(headsetModes = settings.headsetModes xor mode.bit)) },
                trailing = {
                    if (checked) Icon(Icons.Rounded.Check, selectedLabel, tint = colors.accent, modifier = Modifier.size(22.dp))
                },
            )
        }
    }
}

private enum class HomeStatusSectionRow { STATUS, SCOPES }
private enum class ModuleSectionRow { ENABLED, ICON }
private enum class InterfaceSectionRow { MATERIAL, LIQUID_GLASS }
private enum class ConfigSectionRow { EXPORT, IMPORT, RESET }
private enum class LogSectionRow { LEVEL, EXPORT, CLEAR }

private val ScopeReadyColor = Color(0xFF34C759)
private val ScopeWarningColor = Color(0xFFFF9F0A)

private data class ScopeStatusItem(
    val label: String,
    val active: Boolean,
    val required: Boolean,
)

@Composable
internal fun HomeTabContent(
    active: Boolean,
    scopeSnapshot: ActivationStatus.ScopeSnapshot,
    onRequestScope: () -> Unit,
    onOpenSponsor: () -> Unit,
) {
    val allScopesReady = scopeSnapshot.systemUi && scopeSnapshot.systemFramework &&
        scopeSnapshot.gameSpace && scopeSnapshot.launcher
    Ios27ListSection(title = stringResource(R.string.section_module)) {
        val colors = LocalIos27PageColors.current
        SettingsListRows(HomeStatusSectionRow.entries) { row ->
            when (row) {
                HomeStatusSectionRow.STATUS -> {
                    val statusTextRes: Int
                    val dotColor: Color
                    val textColor: Color
                    val clickable: Boolean
                    when {
                        active -> {
                            statusTextRes = R.string.status_ready
                            dotColor = ScopeReadyColor
                            textColor = colors.secondaryLabel
                            clickable = false
                        }
                        !scopeSnapshot.connected && scopeSnapshot.connecting -> {
                            statusTextRes = R.string.status_connecting
                            dotColor = colors.secondaryLabel
                            textColor = colors.secondaryLabel
                            clickable = false
                        }
                        !scopeSnapshot.connected -> {
                            statusTextRes = R.string.status_disconnected
                            dotColor = ScopeWarningColor
                            textColor = ScopeWarningColor
                            clickable = true
                        }
                        else -> {
                            statusTextRes = R.string.status_missing_scope
                            dotColor = ScopeWarningColor
                            textColor = ScopeWarningColor
                            clickable = true
                        }
                    }
                    Ios27ListRow(
                        title = stringResource(R.string.row_lsposed),
                        onClick = if (clickable) onRequestScope else null,
                        disclosure = clickable,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(statusTextRes),
                                    color = textColor,
                                    style = Ios27Tokens.Type.Body,
                                )
                            }
                        },
                    )
                }
                HomeStatusSectionRow.SCOPES -> {
                    if (!scopeSnapshot.connected) {
                        Ios27ListRow(
                            title = stringResource(R.string.row_scope_details),
                            detail = stringResource(
                                if (scopeSnapshot.connecting) R.string.status_connecting else R.string.scope_disconnected,
                            ),
                            onClick = if (scopeSnapshot.connecting) null else onRequestScope,
                            disclosure = !scopeSnapshot.connecting,
                        )
                    } else {
                        HomeScopeStatusRow(
                            scopeSnapshot = scopeSnapshot,
                            allScopesReady = allScopesReady,
                            onRequestScope = onRequestScope,
                        )
                    }
                }
            }
        }
    }
    Ios27ListSection(title = stringResource(R.string.section_support)) {
        Ios27ListRow(
            title = stringResource(R.string.row_sponsor),
            onClick = onOpenSponsor,
        )
    }
    Ios27ListSection(title = stringResource(R.string.section_about)) {
        val context = LocalContext.current
        val colors = LocalIos27PageColors.current
        val deviceModel = remember { resolveDeviceModelLabel() }
        SettingsListRows(
            listOf(
                AboutRow.Info(stringResource(R.string.about_module_version), BuildConfig.VERSION_NAME),
                AboutRow.Info(stringResource(R.string.about_system), "Android ${Build.VERSION.RELEASE}"),
                AboutRow.Info(stringResource(R.string.about_system_version), Build.DISPLAY.removePrefix("${Build.MODEL}_")),
                AboutRow.Info(stringResource(R.string.about_device_model), deviceModel),
                AboutRow.Link(stringResource(R.string.about_project_repo), detail = "GitHub", url = PROJECT_REPO_URL),
                AboutRow.Link(stringResource(R.string.about_check_updates), detail = "Releases", url = PROJECT_RELEASES_URL),
                AboutRow.Link(stringResource(R.string.about_lsposed_repo), url = LSPOSED_REPO_URL),
            ),
        ) { row ->
            when (row) {
                is AboutRow.Info -> Ios27ListRow(
                    title = row.title,
                    trailing = {
                        Text(
                            row.value,
                            color = colors.secondaryLabel,
                            style = Ios27Tokens.Type.Body,
                            textAlign = TextAlign.End,
                            modifier = Modifier.widthIn(max = 200.dp),
                        )
                    },
                )
                is AboutRow.Link -> Ios27ListRow(
                    title = row.title,
                    detail = row.detail,
                    onClick = { openExternalUrl(context, row.url) },
                )
            }
        }
    }
}

private const val PROJECT_REPO_URL = "https://github.com/SUlTlUS/ColorGlass"
private const val PROJECT_RELEASES_URL = "https://github.com/SUlTlUS/ColorGlass/releases"
private const val LSPOSED_REPO_URL = "https://modules.lsposed.org/module/io.github.sultlus.colorglass"

private sealed interface AboutRow {
    data class Info(val title: String, val value: String) : AboutRow
    data class Link(val title: String, val detail: String? = null, val url: String) : AboutRow
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        Toast.makeText(context, R.string.toast_open_link_failed, Toast.LENGTH_SHORT).show()
    }
}

internal fun formatDeviceModelLabel(
    manufacturer: String,
    model: String,
    marketName: String?,
): String {
    val cleanManufacturer = manufacturer.trim()
    val cleanModel = model.trim()
    val fallback = listOf(cleanManufacturer, cleanModel).filter { it.isNotEmpty() }.joinToString(" ")
    val cleanMarketName = marketName?.trim().orEmpty()
    if (cleanMarketName.isEmpty() || cleanMarketName.equals(cleanModel, ignoreCase = true)) {
        return fallback
    }
    return if (cleanModel.isNotEmpty() && !cleanMarketName.contains(cleanModel, ignoreCase = true)) {
        "$cleanMarketName ($cleanModel)"
    } else {
        cleanMarketName
    }
}

private fun readSystemProperty(key: String): String? = runCatching {
    val clazz = Class.forName("android.os.SystemProperties")
    clazz.getMethod("get", String::class.java).invoke(null, key) as? String
}.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

private fun resolveDeviceModelLabel(): String {
    val model = Build.MODEL.orEmpty()
    val marketName = readSystemProperty("ro.vendor.oplus.market.name")
        ?: readSystemProperty("ro.vendor.oplus.market.enname")
    return formatDeviceModelLabel(
        manufacturer = Build.MANUFACTURER.orEmpty(),
        model = model,
        marketName = marketName,
    )
}

@Composable
private fun HomeScopeStatusRow(
    scopeSnapshot: ActivationStatus.ScopeSnapshot,
    allScopesReady: Boolean,
    onRequestScope: () -> Unit,
) {
    val colors = LocalIos27PageColors.current
    val items = listOf(
        ScopeStatusItem(stringResource(R.string.scope_systemui), scopeSnapshot.systemUi, required = true),
        ScopeStatusItem(stringResource(R.string.scope_system), scopeSnapshot.systemFramework, required = true),
        ScopeStatusItem(stringResource(R.string.scope_games), scopeSnapshot.gameSpace, required = false),
        ScopeStatusItem(stringResource(R.string.scope_launcher), scopeSnapshot.launcher, required = false),
    )
    val readyCount = items.count { it.active }
    val clickModifier = if (allScopesReady) Modifier else Modifier.clickable(onClick = onRequestScope)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .padding(horizontal = Ios27Tokens.RowPadding.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.row_scope_details),
                color = colors.label,
                style = LocalIos27ListTypography.current.title,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$readyCount/${items.size}",
                color = if (allScopesReady) ScopeReadyColor else colors.secondaryLabel,
                style = Ios27Tokens.Type.Subheadline,
            )
            if (!allScopesReady) {
                Spacer(Modifier.width(4.dp))
                Ios27DisclosureIndicator()
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScopeStatusPill(items[0], Modifier.weight(1f))
            ScopeStatusPill(items[1], Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScopeStatusPill(items[2], Modifier.weight(1f))
            ScopeStatusPill(items[3], Modifier.weight(1f))
        }
    }
}

@Composable
private fun ScopeStatusPill(item: ScopeStatusItem, modifier: Modifier = Modifier) {
    val colors = LocalIos27PageColors.current
    val backgroundColor = when {
        item.active -> ScopeReadyColor.copy(alpha = 0.13f)
        item.required -> ScopeWarningColor.copy(alpha = 0.14f)
        else -> colors.separator.copy(alpha = 0.35f)
    }
    val iconTint = when {
        item.active -> ScopeReadyColor
        item.required -> ScopeWarningColor
        else -> colors.secondaryLabel
    }
    val textColor = when {
        item.active -> colors.label
        item.required -> ScopeWarningColor
        else -> colors.secondaryLabel
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (item.active) Icons.Rounded.Check else Icons.Rounded.Close,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = item.label,
            color = textColor,
            style = Ios27Tokens.Type.Footnote,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SettingsTabContent(
    settings: PanelSettings,
    appGlassSettings: PanelSettings,
    launcherVisible: Boolean,
    logSizeBytes: Long,
    settingsMaterial: MaterialStyle,
    hideMaterialValue: Boolean,
    onChange: (PanelSettings) -> Unit,
    onLauncherVisibleChange: (Boolean) -> Unit,
    onSettingsAnchorRect: (Rect) -> Unit,
    onSettingsAnchorView: (View) -> Unit,
    onSettingsAnchorViewRelease: (View) -> Unit,
    onOpenSettingsMaterialMenu: () -> Unit,
    onOpenAppLiquidGlass: () -> Unit,
    onExportConfig: () -> Unit,
    onImportConfig: () -> Unit,
    onRequestResetAll: () -> Unit,
    onOpenLogLevel: () -> Unit,
    onExportLog: () -> Unit,
    onRequestClearLog: () -> Unit,
) {
    val context = LocalContext.current
    Ios27ListSection(title = stringResource(R.string.section_module)) {
        SettingsListRows(ModuleSectionRow.entries) { row ->
            when (row) {
                ModuleSectionRow.ENABLED -> SettingSwitchRow(stringResource(R.string.row_enable_module), settings.enabled) {
                    onChange(settings.copy(enabled = it))
                }
                ModuleSectionRow.ICON -> SettingSwitchRow(stringResource(R.string.row_show_launcher_icon), launcherVisible, onLauncherVisibleChange)
            }
        }
    }
    val appLiquidGlassDetail = when {
        appGlassSettings.shadeOverlayOpacity < 0.48f -> stringResource(R.string.liquid_glass_mode_clear)
        appGlassSettings.shadeOverlayOpacity > 0.52f -> stringResource(R.string.liquid_glass_mode_tinted)
        else -> stringResource(R.string.liquid_glass_mode_balanced)
    }
    Ios27ListSection(title = stringResource(R.string.section_interface)) {
        SettingsListRows(InterfaceSectionRow.entries) { row ->
            when (row) {
                InterfaceSectionRow.MATERIAL -> MaterialPopupRow(
                    selected = settingsMaterial,
                    hideValue = hideMaterialValue,
                    onAnchorRect = onSettingsAnchorRect,
                    onAnchorView = onSettingsAnchorView,
                    onAnchorViewRelease = onSettingsAnchorViewRelease,
                    onClick = onOpenSettingsMaterialMenu,
                )
                InterfaceSectionRow.LIQUID_GLASS -> Ios27ListRow(
                    title = stringResource(R.string.liquid_glass_page_title),
                    detail = appLiquidGlassDetail,
                    onClick = onOpenAppLiquidGlass,
                )
            }
        }
    }
    Ios27ListSection(title = stringResource(R.string.section_config)) {
        SettingsListRows(ConfigSectionRow.entries) { row ->
            when (row) {
                ConfigSectionRow.EXPORT -> Ios27ListRow(
                    title = stringResource(R.string.row_export_config),
                    onClick = onExportConfig,
                )
                ConfigSectionRow.IMPORT -> Ios27ListRow(
                    title = stringResource(R.string.row_import_config),
                    onClick = onImportConfig,
                )
                ConfigSectionRow.RESET -> Ios27ListRow(
                    title = stringResource(R.string.row_reset_all),
                    onClick = onRequestResetAll,
                )
            }
        }
    }
    Ios27ListSection(title = stringResource(R.string.section_logs)) {
        val logSizeLabel = if (logSizeBytes <= 0L) {
            stringResource(R.string.log_empty)
        } else {
            Formatter.formatShortFileSize(context, logSizeBytes)
        }
        SettingsListRows(LogSectionRow.entries) { row ->
            when (row) {
                LogSectionRow.LEVEL -> Ios27ListRow(
                    title = stringResource(R.string.row_hook_log_level),
                    detail = stringResource(HookLogLevel.fromPriority(settings.hookLogLevel).titleRes),
                    onClick = onOpenLogLevel,
                )
                LogSectionRow.EXPORT -> Ios27ListRow(
                    title = stringResource(R.string.row_export_log),
                    detail = logSizeLabel,
                    onClick = onExportLog,
                )
                LogSectionRow.CLEAR -> Ios27ListRow(
                    title = stringResource(R.string.row_clear_log),
                    onClick = if (logSizeBytes > 0L) onRequestClearLog else null,
                    disclosure = logSizeBytes > 0L,
                )
            }
        }
    }
}

@Composable
private fun MaterialSection(
    settings: PanelSettings,
    onChange: (PanelSettings) -> Unit,
    onOpenLiquidGlass: () -> Unit,
    onOpenTone: () -> Unit,
) {
    val toneDetail = when {
        !settings.panelTintEnabled() && !settings.sliderTintEnabled() -> stringResource(R.string.tone_off)
        !settings.panelTintEnabled() -> stringResource(R.string.tone_slider_only)
        !settings.sliderTintEnabled() -> stringResource(R.string.tone_panel_only)
        else -> null
    }
    val rows = buildList {
        add(MaterialSectionRow.LIQUID_GLASS)
        add(MaterialSectionRow.TONE)
        if (settings.materialStyle() == MaterialStyle.COLOR_OS_17) add(MaterialSectionRow.HIGHLIGHT)
    }
    Ios27ListSection(title = stringResource(R.string.section_material)) {
        SettingsListRows(rows) { row ->
            when (row) {
                MaterialSectionRow.LIQUID_GLASS -> Ios27ListRow(
                    title = stringResource(R.string.liquid_glass_page_title),
                    detail = featureLiquidGlassDetail(settings, LiquidGlassFeature.VOLUME_PANEL),
                    onClick = onOpenLiquidGlass,
                )
                MaterialSectionRow.TONE -> Ios27ListRow(
                    title = stringResource(R.string.row_tone),
                    detail = toneDetail,
                    onClick = onOpenTone,
                )
                MaterialSectionRow.HIGHLIGHT -> SettingSwitchRow(
                    title = stringResource(R.string.row_border_highlight),
                    checked = settings.borderHighlight,
                ) { onChange(settings.copy(borderHighlight = it)) }
                else -> Unit
            }
        }
    }
}

private enum class SystemUiGlassSwitchRow {
    VOLUME_PANEL, NOTIFICATION, HEADS_UP, FLUID_CLOUD, CONTROL_CENTER, LOCKSCREEN, LAUNCHER, RECENTS
}
private enum class SystemUiGlassParamRow { BLUR_FPS, LIQUID_GLASS, RADIUS }
private enum class GlassMotionRow(val needsMochi: Boolean = false) {
    CONTINUOUS_CORNERS, TOUCH_GLOW, PRESS_DEFORM, MOCHI_ENGINE,
    MOCHI_STRENGTH(true), MOCHI_DARK_TINT(true), MOCHI_CLEAR_FOLDERS(true), MOCHI_ADAPTIVE(true), MOCHI_TILT(true), MOCHI_MATERIALIZE(true),
}
private enum class ShadeBackdropRow { SHADE_TONE, SHADE_OPACITY, SHADE_BLUR }

@Composable
internal fun glassBlurFpsLabel(mode: GlassBlurFps): String = when (mode) {
    GlassBlurFps.STATIC -> stringResource(R.string.blur_fps_static)
    GlassBlurFps.FPS_30 -> stringResource(R.string.blur_fps_30)
    GlassBlurFps.FPS_60 -> stringResource(R.string.blur_fps_60)
    GlassBlurFps.FPS_120 -> stringResource(R.string.blur_fps_120)
}

@Composable
internal fun SystemUiLiquidGlassSection(
    settings: PanelSettings,
    hideFpsValue: Boolean = false,
    onChange: (PanelSettings) -> Unit,
    onFpsAnchorRect: (Rect) -> Unit = {},
    onFpsAnchorView: (View) -> Unit = {},
    onFpsAnchorViewRelease: (View) -> Unit = {},
    onOpenFpsMenu: () -> Unit = {},
    onOpenLiquidGlass: () -> Unit,
    onOpenVolumePanel: () -> Unit,
    onOpenFeature: (LiquidGlassFeature) -> Unit,
) {
    var radiusDp by remember(settings.glassCornerRadiusDp) { mutableStateOf(settings.glassCornerRadiusDp) }
    var mochiStrength by remember(settings.mochiGlassStrength) { mutableStateOf(settings.mochiGlassStrength) }
    var mochiDarkTint by remember(settings.mochiDarkTint) { mutableStateOf(settings.mochiDarkTint) }
    Ios27ListSection(title = stringResource(R.string.section_liquid_glass_switches)) {
        SettingsListRows(SystemUiGlassSwitchRow.entries) { row ->
            when (row) {
                SystemUiGlassSwitchRow.VOLUME_PANEL -> SettingSwitchDetailRow(
                    title = stringResource(R.string.volume_panel_title),
                    checked = settings.liquidGlassMaterial,
                    onCheckedChange = { onChange(settings.copy(liquidGlassMaterial = it)) },
                    onClick = onOpenVolumePanel,
                )
                SystemUiGlassSwitchRow.NOTIFICATION -> SettingSwitchDetailRow(
                    title = stringResource(R.string.notification_liquid_glass_title),
                    checked = settings.notificationLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(notificationLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.NOTIFICATION) },
                )
                SystemUiGlassSwitchRow.HEADS_UP -> SettingSwitchDetailRow(
                    title = stringResource(R.string.heads_up_liquid_glass_title),
                    checked = settings.headsUpLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(headsUpLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.HEADS_UP) },
                )
                SystemUiGlassSwitchRow.FLUID_CLOUD -> SettingSwitchDetailRow(
                    title = stringResource(R.string.fluid_cloud_liquid_glass_title),
                    checked = settings.fluidCloudLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(fluidCloudLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.FLUID_CLOUD) },
                )
                SystemUiGlassSwitchRow.CONTROL_CENTER -> SettingSwitchDetailRow(
                    title = stringResource(R.string.control_center_liquid_glass_title),
                    checked = settings.controlCenterLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(controlCenterLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.CONTROL_CENTER) },
                )
                SystemUiGlassSwitchRow.LOCKSCREEN -> SettingSwitchDetailRow(
                    title = stringResource(R.string.lockscreen_liquid_glass_title),
                    checked = settings.lockscreenLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(lockscreenLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.LOCKSCREEN) },
                )
                SystemUiGlassSwitchRow.LAUNCHER -> SettingSwitchDetailRow(
                    title = stringResource(R.string.launcher_liquid_glass_title),
                    checked = settings.launcherLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(launcherLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.LAUNCHER) },
                )
                SystemUiGlassSwitchRow.RECENTS -> SettingSwitchDetailRow(
                    title = stringResource(R.string.recents_liquid_glass_title),
                    checked = settings.recentsLiquidGlass,
                    onCheckedChange = { onChange(settings.copy(recentsLiquidGlass = it)) },
                    onClick = { onOpenFeature(LiquidGlassFeature.RECENTS) },
                )
            }
        }
    }
    val liquidGlassDetail = when {
        settings.shadeOverlayOpacity < 0.48f -> stringResource(R.string.liquid_glass_mode_clear)
        settings.shadeOverlayOpacity > 0.52f -> stringResource(R.string.liquid_glass_mode_tinted)
        else -> stringResource(R.string.liquid_glass_mode_balanced)
    }
    val currentFps = GlassBlurFps.fromFps(settings.glassBlurFps)
    Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
        SettingsListRows(SystemUiGlassParamRow.entries) { row ->
            when (row) {
                SystemUiGlassParamRow.BLUR_FPS -> OptionPopupRow(
                    title = stringResource(R.string.row_glass_blur_fps),
                    valueText = glassBlurFpsLabel(currentFps),
                    hideValue = hideFpsValue,
                    onAnchorRect = onFpsAnchorRect,
                    onAnchorView = onFpsAnchorView,
                    onAnchorViewRelease = onFpsAnchorViewRelease,
                    onClick = onOpenFpsMenu,
                )
                SystemUiGlassParamRow.LIQUID_GLASS -> Ios27ListRow(
                    title = stringResource(R.string.liquid_glass_page_title),
                    detail = liquidGlassDetail,
                    onClick = onOpenLiquidGlass,
                )
                SystemUiGlassParamRow.RADIUS -> SettingsSlider(
                    title = if (radiusDp == 0) stringResource(R.string.glass_corner_radius_title)
                        else stringResource(R.string.glass_corner_radius_value, radiusDp),
                    value = radiusDp.toFloat() / PanelSettings.MAX_GLASS_RADIUS_DP,
                    defaultValue = 0f,
                    onValueChange = { radiusDp = (it.coerceIn(0f, 1f) * PanelSettings.MAX_GLASS_RADIUS_DP).roundToInt() },
                    onValueChangeFinished = { onChange(settings.copy(glassCornerRadiusDp = radiusDp)) },
                    onReset = {
                        radiusDp = 0
                        onChange(settings.copy(glassCornerRadiusDp = 0))
                    },
                )
            }
        }
    }
    Ios27ListSection(title = stringResource(R.string.section_glass_ios_effects)) {
        SettingsListRows(GlassMotionRow.entries.filter { !it.needsMochi || settings.mochiGlassEngine }) { row ->
            when (row) {
                GlassMotionRow.CONTINUOUS_CORNERS -> SettingSwitchRow(
                    title = stringResource(R.string.switch_glass_continuous_corners),
                    checked = settings.glassContinuousCorners,
                ) { onChange(settings.copy(glassContinuousCorners = it)) }
                GlassMotionRow.TOUCH_GLOW -> SettingSwitchRow(
                    title = stringResource(R.string.switch_glass_touch_glow),
                    checked = settings.glassTouchGlow,
                ) { onChange(settings.copy(glassTouchGlow = it)) }
                GlassMotionRow.PRESS_DEFORM -> SettingSwitchRow(
                    title = stringResource(R.string.switch_glass_press_deform),
                    checked = settings.glassPressDeform,
                ) { onChange(settings.copy(glassPressDeform = it)) }
                GlassMotionRow.MOCHI_ENGINE -> SettingSwitchRow(
                    title = stringResource(R.string.switch_mochi_glass_engine),
                    checked = settings.mochiGlassEngine,
                ) { onChange(settings.copy(mochiGlassEngine = it)) }
                GlassMotionRow.MOCHI_CLEAR_FOLDERS -> SettingSwitchRow(
                    title = stringResource(R.string.switch_mochi_clear_folders),
                    checked = settings.mochiClearFolders,
                ) { onChange(settings.copy(mochiClearFolders = it)) }
                GlassMotionRow.MOCHI_ADAPTIVE -> SettingSwitchRow(
                    title = stringResource(R.string.switch_mochi_adaptive),
                    checked = settings.mochiAdaptive,
                ) { onChange(settings.copy(mochiAdaptive = it)) }
                GlassMotionRow.MOCHI_TILT -> SettingSwitchRow(
                    title = stringResource(R.string.switch_mochi_tilt_light),
                    checked = settings.mochiTiltLight,
                ) { onChange(settings.copy(mochiTiltLight = it)) }
                GlassMotionRow.MOCHI_MATERIALIZE -> SettingSwitchRow(
                    title = stringResource(R.string.switch_mochi_materialize),
                    checked = settings.mochiMaterialize,
                ) { onChange(settings.copy(mochiMaterialize = it)) }
                GlassMotionRow.MOCHI_DARK_TINT -> SettingsSlider(
                    title = stringResource(R.string.slider_mochi_dark_tint, (mochiDarkTint * 100f).roundToInt()),
                    value = mochiDarkTint,
                    defaultValue = PanelSettings.DEFAULT_MOCHI_DARK_TINT,
                    onValueChange = { mochiDarkTint = it.coerceIn(0f, 1f) },
                    onValueChangeFinished = { onChange(settings.copy(mochiDarkTint = mochiDarkTint)) },
                    onReset = {
                        mochiDarkTint = PanelSettings.DEFAULT_MOCHI_DARK_TINT
                        onChange(settings.copy(mochiDarkTint = PanelSettings.DEFAULT_MOCHI_DARK_TINT))
                    },
                )
                GlassMotionRow.MOCHI_STRENGTH -> SettingsSlider(
                    title = stringResource(R.string.slider_mochi_glass_strength, (mochiStrength * 100f).roundToInt()),
                    value = mochiStrength,
                    defaultValue = PanelSettings.DEFAULT_MOCHI_STRENGTH,
                    onValueChange = { mochiStrength = it.coerceIn(0f, 1f) },
                    onValueChangeFinished = { onChange(settings.copy(mochiGlassStrength = mochiStrength)) },
                    onReset = {
                        mochiStrength = PanelSettings.DEFAULT_MOCHI_STRENGTH
                        onChange(settings.copy(mochiGlassStrength = PanelSettings.DEFAULT_MOCHI_STRENGTH))
                    },
                )
            }
        }
    }
}

@Composable
internal fun ShadeBackdropControlsSection(
    settings: PanelSettings,
    title: String? = null,
    onChange: (PanelSettings) -> Unit,
) {
    var shadeTone by remember(settings.shadeOverlayTone) {
        mutableStateOf(settings.shadeOverlayTone)
    }
    var shadeOpacity by remember(settings.shadeBackdropOpacity) {
        mutableStateOf(settings.shadeBackdropOpacity)
    }
    var shadeBlur by remember(settings.shadeBlurScale) {
        mutableStateOf(settings.shadeBlurScale)
    }
    Ios27ListSection(title = title) {
        SettingsListRows(ShadeBackdropRow.entries) { row ->
            when (row) {
                ShadeBackdropRow.SHADE_TONE -> SettingsSlider(
                    title = stringResource(R.string.shade_overlay_tone_title),
                    value = (shadeTone + 1f) / 2f,
                    onValueChange = { shadeTone = it * 2f - 1f },
                    onValueChangeFinished = { onChange(settings.copy(shadeOverlayTone = shadeTone)) },
                    onReset = {
                        shadeTone = 0f
                        onChange(settings.copy(shadeOverlayTone = 0f))
                    },
                )
                ShadeBackdropRow.SHADE_OPACITY -> SettingsSlider(
                    title = "${stringResource(R.string.shade_overlay_opacity_title)} · ${(shadeOpacity * 100f).roundToInt()}%",
                    value = shadeOpacity,
                    defaultValue = PanelSettings.DEFAULT_TINT_OPACITY,
                    onValueChange = { shadeOpacity = it },
                    onValueChangeFinished = { onChange(settings.copy(shadeBackdropOpacity = shadeOpacity)) },
                    onReset = {
                        shadeOpacity = PanelSettings.DEFAULT_TINT_OPACITY
                        onChange(settings.copy(shadeBackdropOpacity = PanelSettings.DEFAULT_TINT_OPACITY))
                    },
                )
                ShadeBackdropRow.SHADE_BLUR -> SettingsSlider(
                    title = "${stringResource(R.string.shade_blur_scale_title)} · ${(shadeBlur * 100f).roundToInt()}%",
                    value = shadeBlur,
                    defaultValue = PanelSettings.DEFAULT_TINT_OPACITY,
                    onValueChange = { shadeBlur = it },
                    onValueChangeFinished = { onChange(settings.copy(shadeBlurScale = shadeBlur)) },
                    onReset = {
                        shadeBlur = PanelSettings.DEFAULT_TINT_OPACITY
                        onChange(settings.copy(shadeBlurScale = PanelSettings.DEFAULT_TINT_OPACITY))
                    },
                )
            }
        }
    }
}

@Composable
private fun AppearanceSection(
    settings: PanelSettings,
    lifecycle: Lifecycle,
    onChange: (PanelSettings) -> Unit,
    onOpenPercentageColor: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val blockAppHint = stringResource(R.string.toast_block_app_volume_hint)
    var gameScopeReady by remember { mutableStateOf(ActivationStatus.cachedSnapshot().gameSpace) }
    DisposableEffect(Unit) {
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val listener: (ActivationStatus.ScopeSnapshot) -> Unit = { snapshot ->
            mainHandler.post { gameScopeReady = snapshot.gameSpace }
        }
        ActivationStatus.addSnapshotListener(listener)
        gameScopeReady = ActivationStatus.cachedSnapshot().gameSpace
        onDispose { ActivationStatus.removeSnapshotListener(listener) }
    }
    LaunchedEffect(gameScopeReady, lifecycle) {
        if (gameScopeReady) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (!gameScopeReady) {
                gameScopeReady = withContext(Dispatchers.IO) { ActivationStatus.refreshSnapshot().gameSpace }
                if (gameScopeReady) break
                delay(2_000L)
            }
        }
    }
    var pctOpacity by remember(settings.volumePercentageOpacity) {
        mutableStateOf(settings.volumePercentageOpacity)
    }
    Ios27ListSection(title = stringResource(R.string.section_display)) {
        val showPctControls = settings.showCollapsedVolumePercentage || settings.showExpandedVolumePercentage
        val items = buildList<Any> {
            add(SwitchSetting(stringResource(R.string.switch_disable_auto_thin), !settings.autoThin) { onChange(settings.copy(autoThin = !it)) })
            add(SwitchSetting(stringResource(R.string.switch_hide_labels), settings.hideLabels) { onChange(settings.copy(hideLabels = it)) })
            add(SwitchSetting(stringResource(R.string.switch_show_collapsed_volume_percentage), settings.showCollapsedVolumePercentage) { onChange(settings.copy(showCollapsedVolumePercentage = it)) })
            add(SwitchSetting(stringResource(R.string.switch_show_expanded_volume_percentage), settings.showExpandedVolumePercentage) { onChange(settings.copy(showExpandedVolumePercentage = it)) })
            if (showPctControls) {
                add("pct_opacity")
                add("pct_color")
                if (settings.volumePercentageColor != null) add("pct_color_reset")
            }
            add(SwitchSetting(stringResource(R.string.switch_hide_multi_app), settings.hideMultiAppVolume) { onChange(settings.copy(hideMultiAppVolume = it)) })
            add(SwitchSetting(stringResource(R.string.switch_left_side), settings.leftSide) { onChange(settings.copy(leftSide = it)) })
            add(SwitchSetting(stringResource(R.string.switch_block_app_volume), settings.blockAppVolume) {
                onChange(settings.copy(blockAppVolume = it))
                if (it) Toast.makeText(context, blockAppHint, Toast.LENGTH_LONG).show()
            })
        }
        SettingsListRows(items) { row ->
            when (row) {
                is SwitchSetting -> SettingSwitchRow(row.title, row.checked, row.onCheckedChange)
                "pct_opacity" -> SettingsSlider(
                    title = stringResource(R.string.slider_volume_percentage_opacity, (pctOpacity * 100f).roundToInt()),
                    value = pctOpacity,
                    defaultValue = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY,
                    onValueChange = { pctOpacity = it },
                    onValueChangeFinished = { onChange(settings.copy(volumePercentageOpacity = pctOpacity)) },
                    onReset = {
                        pctOpacity = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY
                        onChange(settings.copy(volumePercentageOpacity = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY))
                    },
                )
                "pct_color" -> PercentageTextColorRow(
                    title = stringResource(R.string.row_volume_percentage_color),
                    color = settings.volumePercentageColor,
                    defaultLabel = stringResource(R.string.percentage_color_default_white),
                    onClick = onOpenPercentageColor,
                )
                else -> Ios27ListRow(
                    title = stringResource(R.string.percentage_color_reset),
                    disclosure = false,
                    onClick = { onChange(settings.copy(volumePercentageColor = null)) },
                )
            }
        }
    }
    if (!gameScopeReady) {
        Ios27ListSection(title = stringResource(R.string.section_game_volume)) {
            Ios27ListRow(
                title = stringResource(R.string.row_grant_game_scope),
                detail = stringResource(R.string.detail_grant_game_scope),
                onClick = {
                    ActivationStatus.requestGameScope(context) { error ->
                        scope.launch {
                            gameScopeReady = withContext(Dispatchers.IO) { ActivationStatus.refreshSnapshot().gameSpace }
                            if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                        }
                    }
                },
            )
        }
    }
}
