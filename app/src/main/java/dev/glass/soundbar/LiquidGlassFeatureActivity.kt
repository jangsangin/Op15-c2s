package dev.glass.soundbar

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import dev.liquidglass.GlassButton
import dev.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.liquidglass.backdrop.backdrops.layerBackdrop
import dev.liquidglass.backdrop.backdrops.rememberCanvasBackdrop
import dev.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.liquidglass.coui.CouiToolbar
import dev.liquidglass.ios27.Ios27AndroidDesignBehavior
import dev.liquidglass.ios27.Ios27ListRow
import dev.liquidglass.ios27.Ios27ListSection
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlin.math.roundToInt

enum class LiquidGlassFeature(val key: String) {
    VOLUME_PANEL("volume"),
    NOTIFICATION("notification"),
    HEADS_UP("heads_up"),
    FLUID_CLOUD("fluid_cloud"),
    CONTROL_CENTER("control_center"),
    LOCKSCREEN("lockscreen"),
    LAUNCHER("launcher"),
    RECENTS("recents");

    companion object {
        fun fromKey(key: String?): LiquidGlassFeature =
            entries.firstOrNull { it.key == key } ?: NOTIFICATION
    }
}

/**
 * Secondary host Activity for per-feature Liquid Glass switch and parameter controls.
 */
class LiquidGlassFeatureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.isForceDarkAllowed = false
        val feature = LiquidGlassFeature.fromKey(intent.getStringExtra(EXTRA_FEATURE))
        setContent {
            val dark = isSystemInDarkTheme()
            SettingsAppearanceHost(this) {
                CompositionLocalProvider(LocalIos27ListTypography provides SettingsListTypography) {
                    SettingsPageTheme(dark) {
                        ConfigureSoundbarSystemBars(this, dark)
                        LiquidGlassFeaturePage(feature = feature, dark = dark, onBack = { finish() })
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_FEATURE = "liquid_glass_feature"

        fun createIntent(context: Context, feature: LiquidGlassFeature): Intent =
            Intent(context, LiquidGlassFeatureActivity::class.java)
                .putExtra(EXTRA_FEATURE, feature.key)
    }
}

@Composable
private fun LiquidGlassFeaturePage(feature: LiquidGlassFeature, dark: Boolean, onBack: () -> Unit) {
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
    var ccPctColorVisible by rememberSaveable { mutableStateOf(false) }
    var ccPctColorRequest by rememberSaveable { mutableIntStateOf(0) }
    fun saveSettings(value: PanelSettings) {
        settings = value
        PanelSettings.save(context, value)
    }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { settings = PanelSettings.local(context) }
        PanelSettings.addLocalListener(listener)
        onDispose { PanelSettings.removeLocalListener(listener) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            postTestHeadsUpNotification(context)
        } else {
            Toast.makeText(context, R.string.test_heads_up_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }
    val triggerTestHeadsUp: () -> Unit = {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            postTestHeadsUpNotification(context)
        } else {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val titleRes = when (feature) {
        LiquidGlassFeature.VOLUME_PANEL -> R.string.volume_panel_title
        LiquidGlassFeature.NOTIFICATION -> R.string.notification_liquid_glass_title
        LiquidGlassFeature.HEADS_UP -> R.string.heads_up_liquid_glass_title
        LiquidGlassFeature.FLUID_CLOUD -> R.string.fluid_cloud_liquid_glass_title
        LiquidGlassFeature.CONTROL_CENTER -> R.string.control_center_liquid_glass_title
        LiquidGlassFeature.LOCKSCREEN -> R.string.lockscreen_liquid_glass_title
        LiquidGlassFeature.LAUNCHER -> R.string.launcher_liquid_glass_title
        LiquidGlassFeature.RECENTS -> R.string.recents_liquid_glass_title
    }
    val title = stringResource(titleRes)
    val backLabel = stringResource(R.string.cd_back)

    Box(
        Modifier.fillMaxSize().background(colors.page)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        Ios27AndroidDesignBehavior(systemDensity) {
            Box(Modifier.fillMaxSize()) {
                val source = if (native) Modifier else Modifier.layerBackdrop(pageBackdrop as LayerBackdrop)
                Box(Modifier.fillMaxSize().background(colors.page).then(source)) {
                    Ios27PageContent(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(top = topInset + 64.dp, bottom = 32.dp),
                    ) {
                        Spacer(Modifier.height(10.dp))
                        val openFeatureGlass: () -> Unit = {
                            context.startActivity(
                                LiquidGlassActivity.createIntent(
                                    context,
                                    LiquidGlassConfigTarget.fromFeature(feature),
                                ),
                            )
                        }
                        when (feature) {
                            LiquidGlassFeature.VOLUME_PANEL -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.volume_panel_title),
                                        checked = settings.liquidGlassMaterial,
                                    ) { saveSettings(settings.copy(liquidGlassMaterial = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                            }
                            LiquidGlassFeature.NOTIFICATION -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.notification_liquid_glass_title),
                                        checked = settings.notificationLiquidGlass,
                                    ) { saveSettings(settings.copy(notificationLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                                ShadeBackdropControlsSection(
                                    settings = settings,
                                    title = stringResource(R.string.shared_shade_backdrop),
                                    onChange = ::saveSettings,
                                )
                            }
                            LiquidGlassFeature.CONTROL_CENTER -> {
                                Ios27ListSection {
                                    val toggleRows = buildList<Int> {
                                        add(0)
                                        if (settings.controlCenterLiquidGlass) {
                                            add(1)
                                            add(2)
                                            add(3)
                                        }
                                    }
                                    SettingsListRows(toggleRows) { idx ->
                                        when (idx) {
                                            0 -> SettingSwitchRow(
                                                title = stringResource(R.string.control_center_liquid_glass_title),
                                                checked = settings.controlCenterLiquidGlass,
                                            ) { saveSettings(settings.copy(controlCenterLiquidGlass = it)) }
                                            1 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_control_center_top_buttons_glass),
                                                checked = settings.controlCenterTopButtonsGlass,
                                            ) { saveSettings(settings.copy(controlCenterTopButtonsGlass = it)) }
                                            2 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_control_center_sliders_and_devices_glass),
                                                checked = settings.controlCenterSlidersAndDevicesGlass,
                                            ) { saveSettings(settings.copy(controlCenterSlidersAndDevicesGlass = it)) }
                                            else -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_control_center_secondary_pages_glass),
                                                checked = settings.controlCenterSecondaryPagesGlass,
                                            ) { saveSettings(settings.copy(controlCenterSecondaryPagesGlass = it)) }
                                        }
                                    }
                                }
                                // These work on the stock material as well.
                                Ios27ListSection(title = stringResource(R.string.section_control_center_light)) {
                                    SettingsListRows(listOf(0, 1, 2)) { idx ->
                                        when (idx) {
                                            0 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_glass_light_spread),
                                                checked = settings.glassLightSpread,
                                            ) { saveSettings(settings.copy(glassLightSpread = it)) }
                                            1 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_slider_sparkles),
                                                checked = settings.sliderSparkles,
                                            ) { saveSettings(settings.copy(sliderSparkles = it)) }
                                            else -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_plane_flight),
                                                checked = settings.planeFlight,
                                            ) { saveSettings(settings.copy(planeFlight = it)) }
                                        }
                                    }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                                ShadeBackdropControlsSection(
                                    settings = settings,
                                    title = stringResource(R.string.shared_shade_backdrop),
                                    onChange = ::saveSettings,
                                )
                                Ios27ListSection(title = stringResource(R.string.section_control_center_header)) {
                                    SettingsListRows(listOf(0, 1)) { idx ->
                                        when (idx) {
                                            0 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_hide_control_center_edit_button),
                                                checked = settings.hideControlCenterEditButton,
                                            ) { saveSettings(settings.copy(hideControlCenterEditButton = it)) }
                                            else -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_hide_control_center_settings_button),
                                                checked = settings.hideControlCenterSettingsButton,
                                            ) { saveSettings(settings.copy(hideControlCenterSettingsButton = it)) }
                                        }
                                    }
                                }
                                var ccPctOpacity by remember(settings.controlCenterPercentageOpacity) {
                                    mutableStateOf(settings.controlCenterPercentageOpacity)
                                }
                                var ccSliderOpacity by remember(settings.controlCenterSliderOpacity) {
                                    mutableStateOf(settings.controlCenterSliderOpacity)
                                }
                                val showCcPctControls = settings.showControlCenterBrightnessPercentage ||
                                    settings.showControlCenterVolumePercentage
                                Ios27ListSection(title = stringResource(R.string.section_control_center_sliders)) {
                                    val ccRows = buildList<Int> {
                                        add(0)
                                        add(1)
                                        if (showCcPctControls) {
                                            add(2)
                                            add(3)
                                            if (settings.controlCenterPercentageColor != null) add(4)
                                        }
                                        add(5)
                                    }
                                    SettingsListRows(ccRows) { idx ->
                                        when (idx) {
                                            0 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_control_center_brightness_percentage),
                                                checked = settings.showControlCenterBrightnessPercentage,
                                            ) { saveSettings(settings.copy(showControlCenterBrightnessPercentage = it)) }
                                            1 -> SettingSwitchRow(
                                                title = stringResource(R.string.switch_control_center_volume_percentage),
                                                checked = settings.showControlCenterVolumePercentage,
                                            ) { saveSettings(settings.copy(showControlCenterVolumePercentage = it)) }
                                            2 -> SettingsSlider(
                                                title = stringResource(
                                                    R.string.slider_control_center_percentage_opacity,
                                                    (ccPctOpacity * 100f).roundToInt(),
                                                ),
                                                value = ccPctOpacity,
                                                defaultValue = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY,
                                                onValueChange = { ccPctOpacity = it },
                                                onValueChangeFinished = {
                                                    saveSettings(settings.copy(controlCenterPercentageOpacity = ccPctOpacity))
                                                },
                                                onReset = {
                                                    ccPctOpacity = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY
                                                    saveSettings(
                                                        settings.copy(
                                                            controlCenterPercentageOpacity = PanelSettings.DEFAULT_VOLUME_PERCENTAGE_OPACITY,
                                                        ),
                                                    )
                                                },
                                            )
                                            3 -> PercentageTextColorRow(
                                                title = stringResource(R.string.row_control_center_percentage_color),
                                                color = settings.controlCenterPercentageColor,
                                                defaultLabel = stringResource(R.string.percentage_color_default_white),
                                                onClick = {
                                                    ccPctColorRequest++
                                                    ccPctColorVisible = true
                                                },
                                            )
                                            4 -> Ios27ListRow(
                                                title = stringResource(R.string.percentage_color_reset),
                                                disclosure = false,
                                                onClick = { saveSettings(settings.copy(controlCenterPercentageColor = null)) },
                                            )
                                            else -> SettingsSlider(
                                                title = stringResource(
                                                    R.string.slider_control_center_opacity,
                                                    (ccSliderOpacity * 100f).roundToInt(),
                                                ),
                                                value = ccSliderOpacity,
                                                defaultValue = PanelSettings.DEFAULT_CONTROL_CENTER_SLIDER_OPACITY,
                                                onValueChange = { ccSliderOpacity = it },
                                                onValueChangeFinished = {
                                                    saveSettings(settings.copy(controlCenterSliderOpacity = ccSliderOpacity))
                                                },
                                                onReset = {
                                                    ccSliderOpacity = PanelSettings.DEFAULT_CONTROL_CENTER_SLIDER_OPACITY
                                                    saveSettings(
                                                        settings.copy(
                                                            controlCenterSliderOpacity = PanelSettings.DEFAULT_CONTROL_CENTER_SLIDER_OPACITY,
                                                        ),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            LiquidGlassFeature.HEADS_UP -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.heads_up_liquid_glass_title),
                                        checked = settings.headsUpLiquidGlass,
                                    ) { saveSettings(settings.copy(headsUpLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    SettingsListRows(listOf(0, 1)) { idx ->
                                        when (idx) {
                                            0 -> Ios27ListRow(
                                                title = stringResource(R.string.liquid_glass_page_title),
                                                detail = featureLiquidGlassDetail(settings, feature),
                                                onClick = openFeatureGlass,
                                            )
                                            else -> Ios27ListRow(
                                                title = stringResource(R.string.test_heads_up_action),
                                                onClick = triggerTestHeadsUp,
                                            )
                                        }
                                    }
                                }
                            }
                            LiquidGlassFeature.FLUID_CLOUD -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.fluid_cloud_liquid_glass_title),
                                        checked = settings.fluidCloudLiquidGlass,
                                    ) { saveSettings(settings.copy(fluidCloudLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    SettingsListRows(listOf(0, 1)) { idx ->
                                        when (idx) {
                                            0 -> Ios27ListRow(
                                                title = stringResource(R.string.liquid_glass_page_title),
                                                detail = featureLiquidGlassDetail(settings, feature),
                                                onClick = openFeatureGlass,
                                            )
                                            else -> SettingSwitchRow(
                                                title = stringResource(R.string.fluid_cloud_top_gradient_title),
                                                checked = settings.fluidCloudTopGradient,
                                            ) { saveSettings(settings.copy(fluidCloudTopGradient = it)) }
                                        }
                                    }
                                }
                            }
                            LiquidGlassFeature.LOCKSCREEN -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.lockscreen_liquid_glass_title),
                                        checked = settings.lockscreenLiquidGlass,
                                    ) { saveSettings(settings.copy(lockscreenLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                            }
                            LiquidGlassFeature.LAUNCHER -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.launcher_liquid_glass_title),
                                        checked = settings.launcherLiquidGlass,
                                    ) { saveSettings(settings.copy(launcherLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                            }
                            LiquidGlassFeature.RECENTS -> {
                                Ios27ListSection {
                                    SettingSwitchRow(
                                        title = stringResource(R.string.recents_liquid_glass_title),
                                        checked = settings.recentsLiquidGlass,
                                    ) { saveSettings(settings.copy(recentsLiquidGlass = it)) }
                                }
                                Ios27ListSection(title = stringResource(R.string.section_liquid_glass_params)) {
                                    Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_page_title),
                                        detail = featureLiquidGlassDetail(settings, feature),
                                        onClick = openFeatureGlass,
                                    )
                                }
                                ShadeBackdropControlsSection(
                                    title = stringResource(R.string.recents_backdrop_title),
                                    settings = settings.copy(
                                        shadeOverlayTone = settings.recentsBackdropTone,
                                        shadeBackdropOpacity = settings.recentsBackdropOpacity,
                                        shadeBlurScale = settings.recentsBackdropBlurScale,
                                    ),
                                ) { backdrop ->
                                    saveSettings(settings.copy(
                                        recentsBackdropTone = backdrop.shadeOverlayTone,
                                        recentsBackdropOpacity = backdrop.shadeBackdropOpacity,
                                        recentsBackdropBlurScale = backdrop.shadeBlurScale,
                                    ))
                                }
                            }
                        }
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
                androidx.compose.runtime.key(ccPctColorRequest) {
                    PercentageTextColorPicker(
                        visible = ccPctColorVisible,
                        initialColor = settings.controlCenterPercentageColor,
                        dark = dark,
                        backdrop = pageBackdrop,
                        onSave = { saveSettings(settings.copy(controlCenterPercentageColor = it)) },
                        onDismiss = { ccPctColorVisible = false },
                    )
                }
            }
        }
    }
}

private const val TEST_HEADS_UP_CHANNEL_ID = "soundbar_heads_up_test"

private fun postTestHeadsUpNotification(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val channel = NotificationChannel(
        TEST_HEADS_UP_CHANNEL_ID,
        context.getString(R.string.test_heads_up_notif_channel),
        NotificationManager.IMPORTANCE_HIGH,
    ).apply {
        enableVibration(true)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }
    nm.createNotificationChannel(channel)
    val launchIntent = Intent(context, LiquidGlassFeatureActivity::class.java).apply {
        putExtra("liquid_glass_feature", LiquidGlassFeature.HEADS_UP.key)
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentIntent = PendingIntent.getActivity(
        context,
        0,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = Notification.Builder(context, TEST_HEADS_UP_CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(context.getString(R.string.test_heads_up_notif_title))
        .setContentText(context.getString(R.string.test_heads_up_notif_body))
        .setCategory(Notification.CATEGORY_MESSAGE)
        .setContentIntent(contentIntent)
        .setAutoCancel(true)
        .build()
    nm.notify((System.currentTimeMillis() and 0x7FFFFFFF).toInt(), notification)
}
