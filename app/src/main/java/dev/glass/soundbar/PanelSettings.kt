package dev.glass.soundbar

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

internal enum class MaterialStyle(val key: String, val title: String) {
    COLOR_OS_17("coloros17", "ColorOS 17"),
    IOS_27("ios27", "iOS 27");

    companion object {
        fun fromKey(key: String?): MaterialStyle =
            entries.firstOrNull { it.key == key } ?: IOS_27
    }
}

internal enum class LiquidGlassStyle(val key: String, val title: String) {
    IOS27("ios27", "iOS 27");

    companion object {
        fun fromKey(key: String?): LiquidGlassStyle =
            entries.firstOrNull { it.key == key } ?: IOS27
    }
}

internal enum class GlassBlurFps(val fps: Int, val postEffectFrequency: Int) {
    STATIC(0, -1),
    FPS_30(30, 4),
    FPS_60(60, 2),
    FPS_120(120, 1);

    companion object {
        fun fromFps(fps: Int): GlassBlurFps =
            entries.firstOrNull { it.fps == fps } ?: FPS_60
    }
}

internal data class ScopedGlassConfig(
    val tintLevel: Float,
    val ios27Preset: String,
    val ios27CustomParams: String,
) {
    companion object {
        fun encodeMap(map: Map<String, ScopedGlassConfig>): String {
            if (map.isEmpty()) return ""
            return map.entries.joinToString("\n") { (key, cfg) ->
                listOf(
                    key,
                    cfg.tintLevel.coerceIn(0f, 1f).toString(),
                    cfg.ios27Preset,
                    cfg.ios27CustomParams,
                ).joinToString("\t")
            }
        }

        fun decodeMap(raw: String?): Map<String, ScopedGlassConfig> {
            if (raw.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<String, ScopedGlassConfig>()
            for (line in raw.split('\n')) {
                if (line.isBlank()) continue
                val parts = line.split('\t')
                if (parts.size < 4) continue
                val key = parts[0].trim()
                if (key.isEmpty()) continue
                val tint = parts[1].toFloatOrNull()?.coerceIn(0f, 1f) ?: PanelSettings.DEFAULT_TINT_OPACITY
                // Support legacy 6-field entries (key, tint, p26, c26, p27, c27).
                val (preset27, custom27) = if (parts.size >= 6) {
                    parts[4] to parts[5]
                } else {
                    parts[2] to parts[3]
                }
                out[key] = ScopedGlassConfig(
                    tintLevel = tint,
                    ios27Preset = GlassOpticalPreset.normalizeKey(preset27),
                    ios27CustomParams = custom27,
                )
            }
            return out
        }
    }
}

internal data class PanelSettings(
    val enabled: Boolean = true,
    val size: Float = 1f,
    val tint: Float = 0.22f,
    val tone: Float = 0f,
    val ringerButton: Boolean = true,
    val dndButton: Boolean = true,
    val headsetButton: Boolean = true,
    val hideLabels: Boolean = false,
    val showCollapsedVolumePercentage: Boolean = false,
    val showExpandedVolumePercentage: Boolean = false,
    val volumePercentageOpacity: Float = DEFAULT_VOLUME_PERCENTAGE_OPACITY,
    val showControlCenterVolumePercentage: Boolean = false,
    val showControlCenterBrightnessPercentage: Boolean = false,
    val controlCenterPercentageOpacity: Float = DEFAULT_VOLUME_PERCENTAGE_OPACITY,
    val volumePercentageColor: Int? = null,
    val controlCenterPercentageColor: Int? = null,
    val controlCenterSliderOpacity: Float = DEFAULT_CONTROL_CENTER_SLIDER_OPACITY,
    val radiusScale: Float = 1f,
    val darkTone: Float = tone,
    val headsetModes: Int = 14,
    val autoThin: Boolean = true,
    val leftSide: Boolean = false,
    val blockAppVolume: Boolean = false,
    val portraitPosition: Float = 0f,
    val landscapePosition: Float = 0f,
    val hookLogLevel: Int = Log.INFO,
    val borderHighlight: Boolean = true,
    val lengthScale: Float = 1f,
    val mediaIconColor: Int? = null,
    val ringerIconColor: Int? = null,
    val alarmIconColor: Int? = null,
    val notificationIconColor: Int? = null,
    val hideMultiAppVolume: Boolean = false,
    val callIconColor: Int? = null,
    val liquidGlassMaterial: Boolean = false,
    val glassStyle: LiquidGlassStyle = LiquidGlassStyle.IOS27,
    val liquidGlassTint: Boolean = true,
    val nativePanelTint: Boolean = true,
    val nativeSliderTint: Boolean = true,
    val nativeSliderTone: Float = 0f,
    val nativeSliderDarkTone: Float = 0f,
    val liquidPanelTone: Float = 0f,
    val liquidPanelDarkTone: Float = 0f,
    val liquidSliderTint: Boolean = true,
    val liquidSliderTone: Float = 0f,
    val liquidSliderDarkTone: Float = 0f,
    val dispersion: Float = DEFAULT_DISPERSION,
    val nativePanelOpacity: Float = DEFAULT_TINT_OPACITY,
    val nativeSliderOpacity: Float = DEFAULT_TINT_OPACITY,
    val liquidPanelOpacity: Float = DEFAULT_TINT_OPACITY,
    val liquidSliderOpacity: Float = DEFAULT_TINT_OPACITY,
    val notificationLiquidGlass: Boolean = false,
    val headsUpLiquidGlass: Boolean = false,
    val fluidCloudLiquidGlass: Boolean = false,
    val fluidCloudTopGradient: Boolean = true,
    val controlCenterLiquidGlass: Boolean = false,
    val controlCenterTopButtonsGlass: Boolean = true,
    val controlCenterSlidersAndDevicesGlass: Boolean = true,
    val controlCenterSecondaryPagesGlass: Boolean = true,
    val hideControlCenterEditButton: Boolean = false,
    val hideControlCenterSettingsButton: Boolean = false,
    val lockscreenLiquidGlass: Boolean = false,
    val lockscreenClockLiquidGlass: Boolean = false,
    val launcherLiquidGlass: Boolean = false,
    val recentsLiquidGlass: Boolean = false,
    val shadeOverlayTone: Float = 0f,
    val shadeOverlayOpacity: Float = DEFAULT_TINT_OPACITY,
    val shadeBlurScale: Float = DEFAULT_TINT_OPACITY,
    val shadeGlassWhiteVeil: Boolean = true,
    // Older builds also used the glass tint slider for the full-screen backdrop.
    val shadeBackdropOpacity: Float = DEFAULT_TINT_OPACITY,
    val glassCornerRadiusDp: Int = 0, // Zero keeps each surface's default radius.
    val glassBlurFps: Int = 60,
    val ios27Preset: String = GlassOpticalPreset.DEFAULT.key,
    val ios27CustomParams: String = "",
    val ios27SavedPresets: String = "",
    val scopedGlassConfigs: String = "",
    val recentsBackdropTone: Float = 0f,
    val recentsBackdropOpacity: Float = DEFAULT_TINT_OPACITY,
    val recentsBackdropBlurScale: Float = DEFAULT_TINT_OPACITY,
    val glassContinuousCorners: Boolean = false,
    val glassTouchGlow: Boolean = false,
    val glassPressDeform: Boolean = false,
    /** Always on in this build. A stored or imported "off" is ignored, since no switch could turn it on again. */
    val mochiGlassEngine: Boolean = true,
    val mochiGlassStrength: Float = DEFAULT_MOCHI_STRENGTH,
    // Experiments on top of the mochi engine.
    val mochiAdaptive: Boolean = false,
    val mochiTiltLight: Boolean = false,
    val mochiMaterialize: Boolean = false,
    val mochiDarkTint: Float = DEFAULT_MOCHI_DARK_TINT,
    val glassLightSpread: Boolean = false,
    val sliderSparkles: Boolean = false,
    val planeFlight: Boolean = false,
) {
    fun hasFeatureOverride(feature: LiquidGlassFeature): Boolean =
        ScopedGlassConfig.decodeMap(scopedGlassConfigs).containsKey(feature.key)

    fun forFeature(feature: LiquidGlassFeature): PanelSettings {
        val cfg = ScopedGlassConfig.decodeMap(scopedGlassConfigs)[feature.key] ?: return this
        return copy(
            shadeOverlayOpacity = cfg.tintLevel.coerceIn(0f, 1f),
            ios27Preset = cfg.ios27Preset,
            ios27CustomParams = cfg.ios27CustomParams,
        )
    }

    fun withFeatureConfig(feature: LiquidGlassFeature, updated: PanelSettings): PanelSettings {
        val map = ScopedGlassConfig.decodeMap(scopedGlassConfigs).toMutableMap()
        map[feature.key] = ScopedGlassConfig(
            tintLevel = updated.shadeOverlayOpacity.coerceIn(0f, 1f),
            ios27Preset = GlassOpticalPreset.normalizeKey(updated.ios27Preset),
            ios27CustomParams = updated.ios27CustomParams,
        )
        return copy(
            ios27SavedPresets = updated.ios27SavedPresets,
            scopedGlassConfigs = ScopedGlassConfig.encodeMap(map),
        )
    }

    fun withoutFeatureConfig(feature: LiquidGlassFeature): PanelSettings {
        val map = ScopedGlassConfig.decodeMap(scopedGlassConfigs).toMutableMap()
        if (map.remove(feature.key) == null) return this
        return copy(scopedGlassConfigs = ScopedGlassConfig.encodeMap(map))
    }
    fun activeOpticalPresetKey(style: LiquidGlassStyle = LiquidGlassStyle.IOS27): String =
        GlassOpticalPreset.normalizeKey(ios27Preset)

    fun savedOpticalPresets(style: LiquidGlassStyle = LiquidGlassStyle.IOS27): List<SavedGlassPreset> =
        SavedGlassPreset.decodeList(ios27SavedPresets)

    fun opticalPreset(style: LiquidGlassStyle = LiquidGlassStyle.IOS27): GlassOpticalPreset =
        GlassOpticalPreset.fromKey(activeOpticalPresetKey(style))

    fun savedCustomOpticalParams(style: LiquidGlassStyle = LiquidGlassStyle.IOS27): GlassOpticalParams =
        GlassOpticalParams.decode(ios27CustomParams)

    fun effectiveOpticalParams(style: LiquidGlassStyle = LiquidGlassStyle.IOS27): GlassOpticalParams {
        return presetOpticalParams(style).resolveBlur(style, shadeOverlayOpacity)
            .copy(continuousCorners = glassContinuousCorners, mochiEngine = mochiGlassEngine, mochiStrength = if (mochiGlassEngine) mochiGlassStrength else 0f)
            .copy(
                mochiAdaptive = mochiGlassEngine && mochiAdaptive,
                mochiTiltLight = mochiGlassEngine && mochiTiltLight,
                mochiMaterialize = mochiGlassEngine && mochiMaterialize,
                mochiDarkTint = if (mochiGlassEngine) mochiDarkTint else 0f,
            )
    }

    private fun presetOpticalParams(style: LiquidGlassStyle): GlassOpticalParams {
        val key = activeOpticalPresetKey(style)
        if (key == GlassOpticalPreset.CUSTOM.key) {
            return savedCustomOpticalParams(style)
        }
        GlassOpticalPreset.savedId(key)?.let { savedId ->
            savedOpticalPresets(style).firstOrNull { it.id == savedId }?.let { return it.params }
        }
        return GlassOpticalParams.DEFAULT
    }

    // Ignore late slider callbacks while either parameter is controlled manually.
    fun withOuterTintLevel(level: Float): PanelSettings {
        if (presetOpticalParams(glassStyle).overridesOuterTintSlider) return this
        return copy(shadeOverlayOpacity = level.coerceIn(0f, 1f))
    }

    fun activeOpticalPresetLabel(
        style: LiquidGlassStyle = LiquidGlassStyle.IOS27,
        defaultLabel: String,
        customLabel: String,
    ): String {
        val key = activeOpticalPresetKey(style)
        if (key == GlassOpticalPreset.CUSTOM.key) return customLabel
        GlassOpticalPreset.savedId(key)?.let { savedId ->
            savedOpticalPresets(style).firstOrNull { it.id == savedId }?.let { return it.name }
        }
        return defaultLabel
    }

    fun withOpticalPresetKey(style: LiquidGlassStyle = LiquidGlassStyle.IOS27, key: String): PanelSettings =
        copy(ios27Preset = GlassOpticalPreset.normalizeKey(key))

    fun withOpticalPreset(style: LiquidGlassStyle = LiquidGlassStyle.IOS27, preset: GlassOpticalPreset): PanelSettings =
        withOpticalPresetKey(style, preset.key)

    fun withCustomOpticalParams(style: LiquidGlassStyle = LiquidGlassStyle.IOS27, params: GlassOpticalParams): PanelSettings =
        copy(ios27Preset = GlassOpticalPreset.CUSTOM.key, ios27CustomParams = params.clamped().encode())

    fun withSavedOpticalPreset(
        style: LiquidGlassStyle = LiquidGlassStyle.IOS27,
        name: String,
        params: GlassOpticalParams,
        id: String = System.currentTimeMillis().toString(36),
    ): PanelSettings {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return this
        val existing = savedOpticalPresets(style).toMutableList()
        val existingIdx = existing.indexOfFirst { it.name.equals(trimmed, ignoreCase = true) }
        val entry = if (existingIdx >= 0) {
            existing[existingIdx].copy(name = trimmed, params = params.clamped()).also { existing[existingIdx] = it }
        } else {
            SavedGlassPreset(id = id, name = trimmed, params = params.clamped()).also { existing.add(it) }
        }
        return copy(ios27SavedPresets = SavedGlassPreset.encodeList(existing), ios27Preset = entry.presetKey)
    }

    fun withoutSavedOpticalPreset(style: LiquidGlassStyle = LiquidGlassStyle.IOS27, id: String): PanelSettings {
        val filtered = savedOpticalPresets(style).filterNot { it.id == id }
        val encoded = SavedGlassPreset.encodeList(filtered)
        val wasActive = GlassOpticalPreset.savedId(activeOpticalPresetKey(style)) == id
        val nextKey = if (wasActive) GlassOpticalPreset.DEFAULT.key else activeOpticalPresetKey(style)
        return copy(ios27SavedPresets = encoded, ios27Preset = nextKey)
    }
    fun isNight(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Whether the light effects may run. */
    val lightAllowed: Boolean get() = enabled

    val lightsWanted: Boolean get() = lightAllowed && (glassLightSpread || sliderSparkles)

    fun panelTintEnabled(): Boolean = if (liquidGlassMaterial) liquidGlassTint else nativePanelTint

    fun sliderTintEnabled(): Boolean = if (liquidGlassMaterial) liquidSliderTint else nativeSliderTint

    fun panelTintOpacity(): Float = (if (liquidGlassMaterial) liquidPanelOpacity else nativePanelOpacity).coerceIn(0f, 1f)

    fun sliderTintOpacity(): Float = (if (liquidGlassMaterial) liquidSliderOpacity else nativeSliderOpacity).coerceIn(0f, 1f)

    fun glassOpacityScale(): Float = shadeOverlayOpacity.coerceIn(0f, 1f) * 2f

    fun panelTintAlphaScale(): Float = panelTintOpacity() * 2f

    fun sliderTintAlphaScale(): Float = sliderTintOpacity() * 2f

    fun panelToneFor(context: Context): Float {
        val night = isNight(context)
        return if (liquidGlassMaterial) {
            if (night) liquidPanelDarkTone else liquidPanelTone
        } else {
            if (night) darkTone else tone
        }
    }

    fun sliderToneFor(context: Context): Float {
        val night = isNight(context)
        return if (liquidGlassMaterial) {
            if (night) liquidSliderDarkTone else liquidSliderTone
        } else {
            if (night) nativeSliderDarkTone else nativeSliderTone
        }
    }

    fun materialStyle(): MaterialStyle =
        if (!liquidGlassMaterial) MaterialStyle.COLOR_OS_17 else MaterialStyle.IOS_27

    fun withMaterialStyle(style: MaterialStyle): PanelSettings = when (style) {
        MaterialStyle.COLOR_OS_17 -> copy(liquidGlassMaterial = false)
        MaterialStyle.IOS_27 -> copy(liquidGlassMaterial = true, glassStyle = LiquidGlassStyle.IOS27)
    }

    fun diagnosticSummary(): String {
        val enabledFeatures = buildList {
            if (liquidGlassMaterial) add("volume")
            if (notificationLiquidGlass) add("notification")
            if (headsUpLiquidGlass) add("heads_up")
            if (fluidCloudLiquidGlass) add("fluid_cloud")
            if (controlCenterLiquidGlass) add("control_center")
            if (lockscreenLiquidGlass) add("lockscreen")
            if (lockscreenClockLiquidGlass) add("lockscreen_clock")
            if (launcherLiquidGlass) add("launcher")
            if (recentsLiquidGlass) add("recents")
        }
        val overrides = ScopedGlassConfig.decodeMap(scopedGlassConfigs).keys.sorted()
        return "moduleEnabled=$enabled, features=${enabledFeatures.ifEmpty { listOf("none") }.joinToString(",")}, " +
            "blurFps=${glassBlurFps}Hz, radiusDp=$glassCornerRadiusDp, " +
            "overrides=${overrides.ifEmpty { listOf("none") }.joinToString(",")}"
    }

    fun toneFor(context: Context): Float = panelToneFor(context)

    fun positionFor(context: Context): Float =
        if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            landscapePosition
        } else portraitPosition

    companion object {
        const val DEFAULT_DISPERSION = 0f
        const val DEFAULT_TINT_OPACITY = 0.5f
        const val DEFAULT_MOCHI_STRENGTH = 0.7f
        const val DEFAULT_MOCHI_DARK_TINT = 0.5f
        const val DEFAULT_VOLUME_PERCENTAGE_OPACITY = 1f
        const val DEFAULT_CONTROL_CENTER_SLIDER_OPACITY = 1f
        const val MAX_GLASS_RADIUS_DP = 48
        val uri: Uri by lazy { Uri.parse("content://${BuildConfig.APPLICATION_ID}.settings/config") }
        private var remote: SharedPreferences? = null
        @Volatile private var remoteCache: PanelSettings? = null
        private val remoteListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            remoteCache = null
        }
        private var lastRead: PanelSettings? = null
        @Volatile private var lastProviderReadUptimeMs: Long = 0L
        private val localListeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

        fun addLocalListener(listener: () -> Unit) {
            localListeners.addIfAbsent(listener)
        }

        fun removeLocalListener(listener: () -> Unit) {
            localListeners.remove(listener)
        }

        fun connectRemote(preferences: SharedPreferences) {
            remote?.let { runCatching { it.unregisterOnSharedPreferenceChangeListener(remoteListener) } }
            remote = preferences
            remoteCache = null
            runCatching { preferences.registerOnSharedPreferenceChangeListener(remoteListener) }
            ModuleDebugLog.bind(preferences)
        }

        fun read(context: Context): PanelSettings {
            if (remote != null) {
                remoteCache?.let { return it }
                runCatching { remote?.all?.takeIf { it["configured"] == true }?.let(::fromValues) }
                    .onFailure { ModuleDebugLog.e("GlassSoundbar", "LSPosed settings read failed", it) }
                    .getOrNull()?.let {
                        remoteCache = it
                        return remember(context, it)
                    }
            }
            val cached = lastRead
            val now = android.os.SystemClock.uptimeMillis()
            if (cached != null && now - lastProviderReadUptimeMs < 500L) {
                return cached
            }
            lastProviderReadUptimeMs = now
            val providerValue = runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) PanelSettings(
                        c.getInt(0) != 0, c.getFloat(1), c.getFloat(2), c.getFloat(3),
                        c.getInt(4) != 0, c.getInt(5) != 0, c.getInt(6) != 0,
                        c.getColumnIndex("hide_labels").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("show_collapsed_volume_percentage").let {
                            if (it >= 0) c.getInt(it) != 0
                            else c.getColumnIndex("show_volume_percentage").let { legacy -> legacy >= 0 && c.getInt(legacy) != 0 }
                        },
                        c.getColumnIndex("show_expanded_volume_percentage").let {
                            if (it >= 0) c.getInt(it) != 0
                            else c.getColumnIndex("show_volume_percentage").let { legacy -> legacy >= 0 && c.getInt(legacy) != 0 }
                        },
                        c.getColumnIndex("volume_percentage_opacity").let {
                            if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_VOLUME_PERCENTAGE_OPACITY
                        },
                        c.getColumnIndex("show_control_center_volume_percentage").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("show_control_center_brightness_percentage").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("control_center_percentage_opacity").let {
                            if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_VOLUME_PERCENTAGE_OPACITY
                        },
                        c.getColumnIndex("volume_percentage_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("control_center_percentage_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("control_center_slider_opacity").let {
                            if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_CONTROL_CENTER_SLIDER_OPACITY
                        },
                        c.getColumnIndex("radius_scale").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else 1f },
                        c.getColumnIndex("dark_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else c.getFloat(3) },
                        c.getColumnIndex("headset_modes").let { if (it >= 0) c.getInt(it) and 15 else 14 },
                        c.getColumnIndex("auto_thin").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("left_side").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("block_app_volume").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("portrait_position").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("landscape_position").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("hook_log_level").let { if (it >= 0) c.getInt(it) else Log.INFO },
                        c.getColumnIndex("border_highlight").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("length_scale").let { if (it >= 0) c.getFloat(it).coerceIn(0.8f, 1.2f) else 1f },
                        c.getColumnIndex("media_icon_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("ringer_icon_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("alarm_icon_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("notification_icon_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("hide_multi_app_volume").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("call_icon_color").let { if (it >= 0 && !c.isNull(it)) c.getInt(it) else null },
                        c.getColumnIndex("liquid_glass_material").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("glass_style").let { if (it >= 0) LiquidGlassStyle.fromKey(c.getString(it)) else LiquidGlassStyle.IOS27 },
                        c.getColumnIndex("liquid_glass_tint").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("native_panel_tint").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("native_slider_tint").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("native_slider_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("native_slider_dark_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("liquid_panel_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("liquid_panel_dark_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("liquid_slider_tint").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("liquid_slider_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("liquid_slider_dark_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("dispersion").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_DISPERSION },
                        c.getColumnIndex("native_panel_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("native_slider_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("liquid_panel_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("liquid_slider_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("notification_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("heads_up_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("fluid_cloud_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("fluid_cloud_top_gradient").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("control_center_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("control_center_top_buttons_glass").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("control_center_sliders_and_devices_glass").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("control_center_secondary_pages_glass").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("hide_control_center_edit_button").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("hide_control_center_settings_button").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("lockscreen_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("lockscreen_clock_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("launcher_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("recents_liquid_glass").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("shade_overlay_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("shade_overlay_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("shade_blur_scale").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("shade_glass_white_veil").let { it < 0 || c.getInt(it) != 0 },
                        c.getColumnIndex("shade_backdrop_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("glass_corner_radius_dp").let { if (it >= 0) c.getInt(it).coerceIn(0, MAX_GLASS_RADIUS_DP) else 0 },
                        c.getColumnIndex("glass_blur_fps").let { if (it >= 0) GlassBlurFps.fromFps(c.getInt(it)).fps else 60 },
                        c.getColumnIndex("ios27_preset").let { if (it >= 0) GlassOpticalPreset.normalizeKey(c.getString(it)) else GlassOpticalPreset.DEFAULT.key },
                        c.getColumnIndex("ios27_custom_params").let { if (it >= 0) c.getString(it) ?: "" else "" },
                        c.getColumnIndex("ios27_saved_presets").let { if (it >= 0) c.getString(it) ?: "" else "" },
                        c.getColumnIndex("scoped_glass_configs").let { if (it >= 0) c.getString(it) ?: "" else "" },
                        c.getColumnIndex("recents_backdrop_tone").let { if (it >= 0) c.getFloat(it).coerceIn(-1f, 1f) else 0f },
                        c.getColumnIndex("recents_backdrop_opacity").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("recents_backdrop_blur_scale").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_TINT_OPACITY },
                        c.getColumnIndex("glass_continuous_corners").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("glass_touch_glow").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("glass_press_deform").let { it >= 0 && c.getInt(it) != 0 },
                        true, // mochi_glass_engine
                        c.getColumnIndex("mochi_glass_strength").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_MOCHI_STRENGTH },
                        c.getColumnIndex("mochi_adaptive").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("mochi_tilt_light").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("mochi_materialize").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("mochi_dark_tint").let { if (it >= 0) c.getFloat(it).coerceIn(0f, 1f) else DEFAULT_MOCHI_DARK_TINT },
                        c.getColumnIndex("glass_light_spread").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("slider_sparkles").let { it >= 0 && c.getInt(it) != 0 },
                        c.getColumnIndex("plane_flight").let { it >= 0 && c.getInt(it) != 0 },
                    ) else null
                }
            }.onFailure { ModuleDebugLog.e("GlassSoundbar", "Panel settings provider unavailable; retaining saved settings", it) }.getOrNull()
            if (providerValue != null) return remember(context, providerValue)
            return lastRead ?: fromValues(context.getSharedPreferences("soundbar_config_snapshot", Context.MODE_PRIVATE).all)
                .also { lastRead = it; ModuleDebugLog.setLevel(it.hookLogLevel) }
        }

        private fun remember(context: Context, value: PanelSettings): PanelSettings {
            ModuleDebugLog.setLevel(value.hookLogLevel)
            if (lastRead != value) {
                write(context.getSharedPreferences("soundbar_config_snapshot", Context.MODE_PRIVATE), value)
                lastRead = value
            }
            return value
        }

        fun fromValues(p: Map<String, *>): PanelSettings {
            val legacyShowPct = p["show_volume_percentage"] as? Boolean ?: false
            return PanelSettings(
            p["enabled"] as? Boolean ?: true, p["size"] as? Float ?: 1f,
            p["tint"] as? Float ?: 0.22f, (p["tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            p["ringer_button"] as? Boolean ?: true, p["dnd_button"] as? Boolean ?: true,
            p["headset_button"] as? Boolean ?: true, p["hide_labels"] as? Boolean ?: false,
            p["show_collapsed_volume_percentage"] as? Boolean ?: legacyShowPct,
            p["show_expanded_volume_percentage"] as? Boolean ?: legacyShowPct,
            (p["volume_percentage_opacity"] as? Float ?: DEFAULT_VOLUME_PERCENTAGE_OPACITY).coerceIn(0f, 1f),
            p["show_control_center_volume_percentage"] as? Boolean ?: false,
            p["show_control_center_brightness_percentage"] as? Boolean ?: false,
            (p["control_center_percentage_opacity"] as? Float ?: DEFAULT_VOLUME_PERCENTAGE_OPACITY).coerceIn(0f, 1f),
            p["volume_percentage_color"] as? Int,
            p["control_center_percentage_color"] as? Int,
            (p["control_center_slider_opacity"] as? Float ?: DEFAULT_CONTROL_CENTER_SLIDER_OPACITY).coerceIn(0f, 1f),
            (p["radius_scale"] as? Float ?: 1f).coerceIn(0f, 1f),
            (p["dark_tone"] as? Float ?: p["tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["headset_modes"] as? Int ?: 14) and 15,
            p["auto_thin"] as? Boolean ?: true,
            p["left_side"] as? Boolean ?: false,
            p["block_app_volume"] as? Boolean ?: false,
            (p["portrait_position"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["landscape_position"] as? Float ?: 0f).coerceIn(-1f, 1f),
            HookLogLevel.fromPriority(p["hook_log_level"] as? Int ?: Log.INFO).priority,
            p["border_highlight"] as? Boolean ?: true,
            (p["length_scale"] as? Float ?: 1f).coerceIn(0.8f, 1.2f),
            p["media_icon_color"] as? Int,
            p["ringer_icon_color"] as? Int,
            p["alarm_icon_color"] as? Int,
            p["notification_icon_color"] as? Int,
            p["hide_multi_app_volume"] as? Boolean ?: false,
            p["call_icon_color"] as? Int,
            p["liquid_glass_material"] as? Boolean ?: false,
            LiquidGlassStyle.fromKey(p["glass_style"] as? String),
            p["liquid_glass_tint"] as? Boolean ?: true,
            p["native_panel_tint"] as? Boolean ?: true,
            p["native_slider_tint"] as? Boolean ?: true,
            (p["native_slider_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["native_slider_dark_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["liquid_panel_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["liquid_panel_dark_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            p["liquid_slider_tint"] as? Boolean ?: true,
            (p["liquid_slider_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["liquid_slider_dark_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["dispersion"] as? Float ?: DEFAULT_DISPERSION).coerceIn(0f, 1f),
            (p["native_panel_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["native_slider_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["liquid_panel_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["liquid_slider_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            p["notification_liquid_glass"] as? Boolean ?: false,
            p["heads_up_liquid_glass"] as? Boolean ?: false,
            p["fluid_cloud_liquid_glass"] as? Boolean ?: false,
            p["fluid_cloud_top_gradient"] as? Boolean ?: true,
            p["control_center_liquid_glass"] as? Boolean ?: false,
            p["control_center_top_buttons_glass"] as? Boolean ?: true,
            p["control_center_sliders_and_devices_glass"] as? Boolean ?: true,
            p["control_center_secondary_pages_glass"] as? Boolean ?: true,
            p["hide_control_center_edit_button"] as? Boolean ?: false,
            p["hide_control_center_settings_button"] as? Boolean ?: false,
            p["lockscreen_liquid_glass"] as? Boolean ?: false,
            p["lockscreen_clock_liquid_glass"] as? Boolean ?: false,
            p["launcher_liquid_glass"] as? Boolean ?: false,
            p["recents_liquid_glass"] as? Boolean ?: false,
            (p["shade_overlay_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["shade_overlay_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["shade_blur_scale"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            p["shade_glass_white_veil"] as? Boolean ?: true,
            (p["shade_backdrop_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["glass_corner_radius_dp"] as? Int ?: 0).coerceIn(0, MAX_GLASS_RADIUS_DP),
            GlassBlurFps.fromFps(p["glass_blur_fps"] as? Int ?: 60).fps,
            GlassOpticalPreset.normalizeKey(p["ios27_preset"] as? String),
            p["ios27_custom_params"] as? String ?: "",
            p["ios27_saved_presets"] as? String ?: "",
            p["scoped_glass_configs"] as? String ?: "",
            (p["recents_backdrop_tone"] as? Float ?: 0f).coerceIn(-1f, 1f),
            (p["recents_backdrop_opacity"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            (p["recents_backdrop_blur_scale"] as? Float ?: DEFAULT_TINT_OPACITY).coerceIn(0f, 1f),
            p["glass_continuous_corners"] as? Boolean ?: false,
            p["glass_touch_glow"] as? Boolean ?: false,
            p["glass_press_deform"] as? Boolean ?: false,
            true, // mochi_glass_engine
            (p["mochi_glass_strength"] as? Float ?: DEFAULT_MOCHI_STRENGTH).coerceIn(0f, 1f),
            p["mochi_adaptive"] as? Boolean ?: false,
            p["mochi_tilt_light"] as? Boolean ?: false,
            p["mochi_materialize"] as? Boolean ?: false,
            (p["mochi_dark_tint"] as? Float ?: DEFAULT_MOCHI_DARK_TINT).coerceIn(0f, 1f),
            p["glass_light_spread"] as? Boolean ?: false,
            p["slider_sparkles"] as? Boolean ?: false,
            p["plane_flight"] as? Boolean ?: false,
        )
        }

        fun local(context: Context): PanelSettings {
            return fromValues(context.getSharedPreferences("panel", Context.MODE_PRIVATE).all)
        }

        fun debugLogSizeBytes(context: Context): Long {
            val hookBytes = runCatching {
                File(context.filesDir, "colorglass-debug.log").takeIf { it.exists() }?.length() ?: 0L
            }.getOrDefault(0L)
            val appBytes = runCatching { AppDiagnosticStore(context.filesDir).sizeBytes() }.getOrDefault(0L)
            return hookBytes + appBytes
        }

        fun clearDebugLog(context: Context): Boolean = runCatching {
            context.contentResolver.call(uri, "clear_debug_log", null, null) != null
        }.getOrDefault(false)

        fun save(context: Context, settings: PanelSettings) {
            write(context.getSharedPreferences("panel", Context.MODE_PRIVATE), settings)
            ActivationStatus.publish(settings)
            context.contentResolver.notifyChange(uri, null)
            localListeners.forEach { runCatching { it() } }
        }

        fun write(preferences: SharedPreferences, settings: PanelSettings) {
            check(preferences.edit()
                .putBoolean("configured", true)
                .putBoolean("enabled", settings.enabled)
                .putFloat("size", settings.size)
                .putFloat("tint", settings.tint)
                .putFloat("tone", settings.tone.coerceIn(-1f, 1f))
                .putFloat("dark_tone", settings.darkTone.coerceIn(-1f, 1f))
                .putInt("headset_modes", settings.headsetModes and 15)
                .putBoolean("auto_thin", settings.autoThin)
                .putBoolean("left_side", settings.leftSide)
                .putBoolean("block_app_volume", settings.blockAppVolume)
                .putBoolean("hide_multi_app_volume", settings.hideMultiAppVolume)
                .putBoolean("liquid_glass_material", settings.liquidGlassMaterial)
                .putString("glass_style", settings.glassStyle.key)
                .putBoolean("liquid_glass_tint", settings.liquidGlassTint)
                .putBoolean("native_panel_tint", settings.nativePanelTint)
                .putBoolean("native_slider_tint", settings.nativeSliderTint)
                .putFloat("native_slider_tone", settings.nativeSliderTone.coerceIn(-1f, 1f))
                .putFloat("native_slider_dark_tone", settings.nativeSliderDarkTone.coerceIn(-1f, 1f))
                .putFloat("liquid_panel_tone", settings.liquidPanelTone.coerceIn(-1f, 1f))
                .putFloat("liquid_panel_dark_tone", settings.liquidPanelDarkTone.coerceIn(-1f, 1f))
                .putBoolean("liquid_slider_tint", settings.liquidSliderTint)
                .putFloat("liquid_slider_tone", settings.liquidSliderTone.coerceIn(-1f, 1f))
                .putFloat("liquid_slider_dark_tone", settings.liquidSliderDarkTone.coerceIn(-1f, 1f))
                .putFloat("dispersion", settings.dispersion.coerceIn(0f, 1f))
                .putFloat("native_panel_opacity", settings.nativePanelOpacity.coerceIn(0f, 1f))
                .putFloat("native_slider_opacity", settings.nativeSliderOpacity.coerceIn(0f, 1f))
                .putFloat("liquid_panel_opacity", settings.liquidPanelOpacity.coerceIn(0f, 1f))
                .putFloat("liquid_slider_opacity", settings.liquidSliderOpacity.coerceIn(0f, 1f))
                .putBoolean("notification_liquid_glass", settings.notificationLiquidGlass)
                .putBoolean("heads_up_liquid_glass", settings.headsUpLiquidGlass)
                .putBoolean("fluid_cloud_liquid_glass", settings.fluidCloudLiquidGlass)
                .putBoolean("fluid_cloud_top_gradient", settings.fluidCloudTopGradient)
                .putBoolean("control_center_liquid_glass", settings.controlCenterLiquidGlass)
                .putBoolean("control_center_top_buttons_glass", settings.controlCenterTopButtonsGlass)
                .putBoolean("control_center_sliders_and_devices_glass", settings.controlCenterSlidersAndDevicesGlass)
                .putBoolean("control_center_secondary_pages_glass", settings.controlCenterSecondaryPagesGlass)
                .putBoolean("hide_control_center_edit_button", settings.hideControlCenterEditButton)
                .putBoolean("hide_control_center_settings_button", settings.hideControlCenterSettingsButton)
                .putBoolean("lockscreen_liquid_glass", settings.lockscreenLiquidGlass)
                .putBoolean("lockscreen_clock_liquid_glass", settings.lockscreenClockLiquidGlass)
                .putBoolean("launcher_liquid_glass", settings.launcherLiquidGlass)
                .putBoolean("recents_liquid_glass", settings.recentsLiquidGlass)
                .putFloat("shade_overlay_tone", settings.shadeOverlayTone.coerceIn(-1f, 1f))
                .putFloat("shade_overlay_opacity", settings.shadeOverlayOpacity.coerceIn(0f, 1f))
                .putFloat("shade_blur_scale", settings.shadeBlurScale.coerceIn(0f, 1f))
                .putBoolean("shade_glass_white_veil", settings.shadeGlassWhiteVeil)
                .putFloat("shade_backdrop_opacity", settings.shadeBackdropOpacity.coerceIn(0f, 1f))
                .putInt("glass_corner_radius_dp", settings.glassCornerRadiusDp.coerceIn(0, MAX_GLASS_RADIUS_DP))
                .putInt("glass_blur_fps", GlassBlurFps.fromFps(settings.glassBlurFps).fps)
                .putString("ios27_preset", settings.ios27Preset)
                .putString("ios27_custom_params", settings.ios27CustomParams)
                .putString("ios27_saved_presets", settings.ios27SavedPresets)
                .putString("scoped_glass_configs", settings.scopedGlassConfigs)
                .putFloat("recents_backdrop_tone", settings.recentsBackdropTone.coerceIn(-1f, 1f))
                .putFloat("recents_backdrop_opacity", settings.recentsBackdropOpacity.coerceIn(0f, 1f))
                .putFloat("recents_backdrop_blur_scale", settings.recentsBackdropBlurScale.coerceIn(0f, 1f))
                .putBoolean("glass_continuous_corners", settings.glassContinuousCorners)
                .putBoolean("glass_touch_glow", settings.glassTouchGlow)
                .putBoolean("glass_press_deform", settings.glassPressDeform)
                .putBoolean("mochi_glass_engine", settings.mochiGlassEngine)
                .putFloat("mochi_glass_strength", settings.mochiGlassStrength.coerceIn(0f, 1f))
                .putBoolean("mochi_adaptive", settings.mochiAdaptive)
                .putBoolean("mochi_tilt_light", settings.mochiTiltLight)
                .putBoolean("mochi_materialize", settings.mochiMaterialize)
                .putFloat("mochi_dark_tint", settings.mochiDarkTint.coerceIn(0f, 1f))
                .putBoolean("glass_light_spread", settings.glassLightSpread)
                .putBoolean("slider_sparkles", settings.sliderSparkles)
                .putBoolean("plane_flight", settings.planeFlight)
                .putFloat("portrait_position", settings.portraitPosition.coerceIn(-1f, 1f))
                .putFloat("landscape_position", settings.landscapePosition.coerceIn(-1f, 1f))
                .putInt("hook_log_level", settings.hookLogLevel)
                .putBoolean("border_highlight", settings.borderHighlight)
                .putFloat("length_scale", settings.lengthScale.coerceIn(0.8f, 1.2f))
                .putBoolean("ringer_button", settings.ringerButton)
                .putBoolean("dnd_button", settings.dndButton)
                .putBoolean("headset_button", settings.headsetButton)
                .putBoolean("hide_labels", settings.hideLabels)
                .putBoolean("show_collapsed_volume_percentage", settings.showCollapsedVolumePercentage)
                .putBoolean("show_expanded_volume_percentage", settings.showExpandedVolumePercentage)
                .putFloat("volume_percentage_opacity", settings.volumePercentageOpacity.coerceIn(0f, 1f))
                .putBoolean("show_control_center_volume_percentage", settings.showControlCenterVolumePercentage)
                .putBoolean("show_control_center_brightness_percentage", settings.showControlCenterBrightnessPercentage)
                .putFloat("control_center_percentage_opacity", settings.controlCenterPercentageOpacity.coerceIn(0f, 1f))
                .putFloat("control_center_slider_opacity", settings.controlCenterSliderOpacity.coerceIn(0f, 1f))
                .apply {
                    if (settings.volumePercentageColor == null) remove("volume_percentage_color")
                    else putInt("volume_percentage_color", settings.volumePercentageColor)
                    if (settings.controlCenterPercentageColor == null) remove("control_center_percentage_color")
                    else putInt("control_center_percentage_color", settings.controlCenterPercentageColor)
                }
                .putFloat("radius_scale", settings.radiusScale.coerceIn(0f, 1f))
                .apply {
                    VolumeIconStream.entries.forEach { stream ->
                        val color = stream.color(settings)
                        if (color == null) remove(stream.key) else putInt(stream.key, color)
                    }
                }
                .commit()) { "Unable to persist panel settings" }
        }
    }
}

internal object ActivationStatus : XposedServiceHelper.OnServiceListener {
    data class ScopeSnapshot(
        val connected: Boolean,
        val systemUi: Boolean,
        val systemFramework: Boolean,
        val gameSpace: Boolean,
        val launcher: Boolean = false,
        val connecting: Boolean = false,
    ) {
        val isReady: Boolean get() = connected && systemUi && systemFramework
    }

    private const val CONNECT_GRACE_MS = 1_900L

    @Volatile private var service: XposedService? = null
    @Volatile private var connectStartedAtMs = 0L
    @Volatile private var serviceDied = false
    @Volatile private var lastSnapshot = disconnectedSnapshot(connecting = false)
    private val snapshotListeners = CopyOnWriteArrayList<(ScopeSnapshot) -> Unit>()
    private val scopeRequestPending = AtomicBoolean(false)
    private val requiredScopes = listOf("com.android.systemui", "system")
    private lateinit var appContext: Context

    internal fun disconnectedSnapshot(connecting: Boolean): ScopeSnapshot = ScopeSnapshot(
        connected = false,
        systemUi = false,
        systemFramework = false,
        gameSpace = false,
        launcher = false,
        connecting = connecting,
    )

    internal fun snapshotFromScopes(scopes: Collection<String>): ScopeSnapshot = ScopeSnapshot(
        connected = true,
        systemUi = scopes.contains("com.android.systemui"),
        systemFramework = scopes.contains("system"),
        gameSpace = scopes.contains(GameMultiAppVolume.packageName),
        launcher = scopes.contains("com.android.launcher"),
        connecting = false,
    )

    private fun isWithinConnectGrace(): Boolean {
        val started = connectStartedAtMs
        return started > 0L && !serviceDied && SystemClock.uptimeMillis() - started < CONNECT_GRACE_MS
    }

    private fun publishSnapshot(next: ScopeSnapshot): ScopeSnapshot {
        val changed = lastSnapshot != next
        lastSnapshot = next
        if (changed) {
            snapshotListeners.forEach { listener -> runCatching { listener(next) } }
        }
        return next
    }

    fun addSnapshotListener(listener: (ScopeSnapshot) -> Unit) {
        snapshotListeners.addIfAbsent(listener)
    }

    fun removeSnapshotListener(listener: (ScopeSnapshot) -> Unit) {
        snapshotListeners.remove(listener)
    }

    fun connectToManager(context: Context) {
        appContext = context.applicationContext
        connectStartedAtMs = SystemClock.uptimeMillis()
        serviceDied = false
        publishSnapshot(disconnectedSnapshot(connecting = true))
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        this.service = service
        serviceDied = false
        val snapshot = refreshSnapshot()
        Log.i("GlassSoundbar", "LSPosed manager connected; ready=${snapshot.isReady} scopes=${formatSnapshot(snapshot)}")
        publish(PanelSettings.local(appContext))
    }

    override fun onServiceDied(service: XposedService) {
        if (this.service === service) {
            this.service = null
            serviceDied = true
            scopeRequestPending.set(false)
            publishSnapshot(disconnectedSnapshot(connecting = false))
            Log.w("GlassSoundbar", "LSPosed manager service disconnected")
        }
    }

    fun cachedSnapshot(): ScopeSnapshot {
        val current = lastSnapshot
        if (current.connected) return current
        val connecting = isWithinConnectGrace()
        return if (current.connecting == connecting) current else current.copy(connecting = connecting)
    }

    fun refreshSnapshot(): ScopeSnapshot {
        val manager = service
            ?: return publishSnapshot(disconnectedSnapshot(connecting = isWithinConnectGrace()))
        val scopes = try {
            manager.scope
        } catch (t: Throwable) {
            Log.w("GlassSoundbar", "LSPosed activation query failed", t)
            // Keep the last connected state on transient IPC errors; onServiceDied clears dead binders.
            val current = lastSnapshot
            if (current.connected && service === manager) return current
            return publishSnapshot(disconnectedSnapshot(connecting = isWithinConnectGrace()))
        }
        if (service !== manager) {
            return publishSnapshot(disconnectedSnapshot(connecting = isWithinConnectGrace()))
        }
        return publishSnapshot(snapshotFromScopes(scopes))
    }

    fun isReady(): Boolean = cachedSnapshot().isReady

    fun requestScope(context: Context, onResult: (String?) -> Unit) {
        requestScopes(context, requiredScopes, onResult)
    }

    fun hasGameScope(): Boolean = cachedSnapshot().gameSpace

    fun hasLauncherScope(): Boolean = cachedSnapshot().launcher

    fun scopeSnapshot(): ScopeSnapshot = cachedSnapshot()

    fun requestGameScope(context: Context, onResult: (String?) -> Unit) {
        requestScopes(context, requiredScopes + GameMultiAppVolume.packageName + "com.android.launcher", onResult)
    }

    private fun requestScopes(context: Context, scopes: List<String>, onResult: (String?) -> Unit) {
        val manager = service
        if (manager == null) {
            openManager(context, onResult)
            return
        }
        if (!scopeRequestPending.compareAndSet(false, true)) return
        runCatching {
            manager.requestScope(scopes, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(scope: List<String>) {
                    scopeRequestPending.set(false)
                    val latest = refreshSnapshot()
                    val allApproved = latest.connected && scopes.all { target ->
                        when (target) {
                            "com.android.systemui" -> latest.systemUi
                            "system" -> latest.systemFramework
                            GameMultiAppVolume.packageName -> latest.gameSpace
                            "com.android.launcher" -> latest.launcher
                            else -> scope.contains(target)
                        }
                    }
                    if (allApproved) onResult(null) else {
                        onResult(context.getString(R.string.scope_request_confirm_hint))
                        openManager(context, onResult)
                    }
                }
                override fun onScopeRequestFailed(message: String) {
                    scopeRequestPending.set(false)
                    onResult(context.getString(R.string.scope_request_failed_reason, message))
                }
            })
        }.onFailure {
            scopeRequestPending.set(false)
            Log.e("GlassSoundbar", "LSPosed scope request failed", it)
            onResult(context.getString(R.string.scope_request_failed))
        }
    }

    private fun formatSnapshot(snapshot: ScopeSnapshot): String = buildList {
        if (snapshot.systemUi) add("com.android.systemui")
        if (snapshot.systemFramework) add("system")
        if (snapshot.gameSpace) add(GameMultiAppVolume.packageName)
        if (snapshot.launcher) add("com.android.launcher")
    }.joinToString().ifEmpty { "none" }

    private fun openManager(context: Context, onResult: (String?) -> Unit) {
        runCatching {
            val packages = context.packageManager
            val intent = packages.getLaunchIntentForPackage("org.lsposed.manager")
                ?: packages.getLaunchIntentForPackage("com.android.shell")
                ?: packages.getPackageInfo(
                    "com.android.shell",
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()),
                ).activities?.firstOrNull { it.exported && it.enabled && it.processName == it.packageName }
                    ?.let { Intent(Intent.ACTION_MAIN).setClassName(it.packageName, it.name) }
                ?: error("LSPosed manager entry unavailable")
            intent.categories?.toList()?.forEach(intent::removeCategory)
            intent.addCategory("org.lsposed.manager.LAUNCH_MANAGER")
            intent.data = Uri.parse("module://${context.packageName}:${android.os.Process.myUid() / 100000}")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            onResult(null)
        }.onFailure {
            Log.e("GlassSoundbar", "Unable to open LSPosed module scope", it)
            onResult(context.getString(R.string.lsposed_open_failed))
        }
    }

    fun scopeSummary(): String = runCatching { service?.scope?.sorted()?.joinToString() }.getOrNull() ?: "manager unavailable"

    fun publish(settings: PanelSettings) {
        val manager = service ?: return
        runCatching { PanelSettings.write(manager.getRemotePreferences("panel"), settings) }
            .onFailure { Log.e("GlassSoundbar", "LSPosed settings publish failed", it) }
    }

    fun requestScopeRestart(onResult: (Boolean) -> Unit = {}) {
        Thread {
            val snapshot = refreshSnapshot()
            val ok = runCatching {
                val root = ProcessBuilder("su").redirectErrorStream(true).start()
                root.outputStream.bufferedWriter().use { writer ->
                    writer.write("killall com.android.systemui\n")
                    if (snapshot.gameSpace) {
                        writer.write("killall com.oplus.games\n")
                    }
                    if (snapshot.launcher) {
                        writer.write("killall com.android.launcher\n")
                    }
                    writer.write("exit\n")
                    writer.flush()
                }
                val result = root.waitFor()
                android.util.Log.i("GlassSoundbar", "Root scope restart finished: exit=$result")
                result == 0
            }.onFailure {
                android.util.Log.e("GlassSoundbar", "Root scope restart failed", it)
            }.getOrDefault(false)
            onResult(ok)
        }.start()
    }

}

class SoundbarApplication : android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        AppCrashDiagnostics.install(this)
        ActivationStatus.connectToManager(this)
    }
}

private const val DEBUG_EXPORT_SNAPSHOT_PREFIX = "colorglass-debug-export-"
private const val DEBUG_EXPORT_SNAPSHOT_SUFFIX = ".log"
private const val DEBUG_EXPORT_SNAPSHOT_MAX_AGE_MS = 24L * 60 * 60 * 1000

class SettingsProvider : ContentProvider() {
    private val debugLock = Any()
    private val debugFile: File get() = File(context!!.filesDir, "colorglass-debug.log")
    private val exportHeader: ByteArray
        get() {
            val settings = PanelSettings.local(context!!)
            val exportedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            return ("ColorGlass diagnostics\n" +
                "Exporting app build: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.APPLICATION_ID}]\n" +
                "Exported at: $exportedAt\n" +
                "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
                "System: Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}); ${android.os.Build.DISPLAY}\n" +
                "Configured hook log level: ${HookLogLevel.fromPriority(settings.hookLogLevel).name}\n" +
                "LSPosed configured scopes: ${ActivationStatus.scopeSummary()}\n" +
                "Active configuration: ${settings.diagnosticSummary()}\n" +
                "Each [v... proc=... pid=...] tag identifies the code loaded in the logging process.\n" +
                "The exporting app version does not prove the hooked processes loaded that version.\n" +
                "Untagged entries are legacy records; their module version is unknown.\n\n").toByteArray(Charsets.UTF_8)
        }

    override fun onCreate(): Boolean {
        runCatching { cleanupStaleExportSnapshots(context!!.cacheDir) }
        return true
    }

    private fun cleanupStaleExportSnapshots(cacheDir: File) {
        val cutoff = System.currentTimeMillis() - DEBUG_EXPORT_SNAPSHOT_MAX_AGE_MS
        cacheDir.listFiles { file ->
            file.isFile &&
                file.name.startsWith(DEBUG_EXPORT_SNAPSHOT_PREFIX) &&
                file.name.endsWith(DEBUG_EXPORT_SNAPSHOT_SUFFIX) &&
                file.lastModified() < cutoff
        }?.forEach { runCatching { it.delete() } }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        args: Array<out String>?,
        sort: String?,
    ): Cursor {
        if (uri.lastPathSegment == "debug-log") {
            check(isOwnCaller() || hasReadGrant(uri)) { "Debug log metadata requires a URI read grant" }
            if (!debugFile.exists()) debugFile.writeText("No hook diagnostic events have been recorded yet.\n")
            val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            return MatrixCursor(columns).apply {
                val row = Array<Any?>(columns.size) { index ->
                    when (columns[index]) {
                        OpenableColumns.DISPLAY_NAME -> "colorglass-debug.log"
                        OpenableColumns.SIZE -> debugFile.length() + exportHeader.size
                        else -> null
                    }
                }
                addRow(row)
            }
        }
        check(isOwnCaller() || isHookProcessCaller()) { "Only the module app or system hook processes can read settings" }
        val settings = PanelSettings.local(context!!)
        return MatrixCursor(arrayOf("enabled", "size", "tint", "tone", "ringer_button", "dnd_button", "headset_button", "hide_labels", "show_collapsed_volume_percentage", "show_expanded_volume_percentage", "volume_percentage_opacity", "show_control_center_volume_percentage", "show_control_center_brightness_percentage", "control_center_percentage_opacity", "volume_percentage_color", "control_center_percentage_color", "control_center_slider_opacity", "radius_scale", "dark_tone", "headset_modes", "auto_thin", "left_side", "block_app_volume", "portrait_position", "landscape_position", "hook_log_level", "border_highlight", "length_scale") + VolumeIconStream.entries.map { it.key } + listOf("hide_multi_app_volume", "liquid_glass_material", "glass_style", "liquid_glass_tint", "native_panel_tint", "native_slider_tint", "native_slider_tone", "native_slider_dark_tone", "liquid_panel_tone", "liquid_panel_dark_tone", "liquid_slider_tint", "liquid_slider_tone", "liquid_slider_dark_tone", "dispersion", "native_panel_opacity", "native_slider_opacity", "liquid_panel_opacity", "liquid_slider_opacity", "notification_liquid_glass", "heads_up_liquid_glass", "fluid_cloud_liquid_glass", "fluid_cloud_top_gradient", "control_center_liquid_glass", "control_center_top_buttons_glass", "control_center_sliders_and_devices_glass", "control_center_secondary_pages_glass", "hide_control_center_edit_button", "hide_control_center_settings_button", "lockscreen_liquid_glass", "lockscreen_clock_liquid_glass", "launcher_liquid_glass", "recents_liquid_glass", "shade_overlay_tone", "shade_overlay_opacity", "shade_blur_scale", "shade_glass_white_veil", "shade_backdrop_opacity", "glass_corner_radius_dp", "glass_blur_fps", "ios27_preset", "ios27_custom_params", "ios27_saved_presets", "scoped_glass_configs", "recents_backdrop_tone", "recents_backdrop_opacity", "recents_backdrop_blur_scale", "glass_continuous_corners", "glass_touch_glow", "glass_press_deform", "mochi_glass_engine", "mochi_glass_strength", "mochi_adaptive", "mochi_tilt_light", "mochi_materialize", "mochi_dark_tint", "glass_light_spread", "slider_sparkles", "plane_flight")).apply {
            addRow(arrayOf<Any?>(
                if (settings.enabled) 1 else 0, settings.size, settings.tint, settings.tone,
                if (settings.ringerButton) 1 else 0, if (settings.dndButton) 1 else 0,
                if (settings.headsetButton) 1 else 0,
                if (settings.hideLabels) 1 else 0,
                if (settings.showCollapsedVolumePercentage) 1 else 0,
                if (settings.showExpandedVolumePercentage) 1 else 0,
                settings.volumePercentageOpacity,
                if (settings.showControlCenterVolumePercentage) 1 else 0,
                if (settings.showControlCenterBrightnessPercentage) 1 else 0,
                settings.controlCenterPercentageOpacity,
                settings.volumePercentageColor,
                settings.controlCenterPercentageColor,
                settings.controlCenterSliderOpacity,
                settings.radiusScale,
                settings.darkTone,
                settings.headsetModes,
                if (settings.autoThin) 1 else 0,
                if (settings.leftSide) 1 else 0,
                if (settings.blockAppVolume) 1 else 0,
                settings.portraitPosition,
                settings.landscapePosition,
                settings.hookLogLevel,
                if (settings.borderHighlight) 1 else 0,
                settings.lengthScale,
                settings.mediaIconColor, settings.ringerIconColor, settings.notificationIconColor, settings.alarmIconColor,
                settings.callIconColor,
                if (settings.hideMultiAppVolume) 1 else 0,
                if (settings.liquidGlassMaterial) 1 else 0,
                settings.glassStyle.key,
                if (settings.liquidGlassTint) 1 else 0,
                if (settings.nativePanelTint) 1 else 0,
                if (settings.nativeSliderTint) 1 else 0,
                settings.nativeSliderTone,
                settings.nativeSliderDarkTone,
                settings.liquidPanelTone,
                settings.liquidPanelDarkTone,
                if (settings.liquidSliderTint) 1 else 0,
                settings.liquidSliderTone,
                settings.liquidSliderDarkTone,
                settings.dispersion,
                settings.nativePanelOpacity,
                settings.nativeSliderOpacity,
                settings.liquidPanelOpacity,
                settings.liquidSliderOpacity,
                if (settings.notificationLiquidGlass) 1 else 0,
                if (settings.headsUpLiquidGlass) 1 else 0,
                if (settings.fluidCloudLiquidGlass) 1 else 0,
                if (settings.fluidCloudTopGradient) 1 else 0,
                if (settings.controlCenterLiquidGlass) 1 else 0,
                if (settings.controlCenterTopButtonsGlass) 1 else 0,
                if (settings.controlCenterSlidersAndDevicesGlass) 1 else 0,
                if (settings.controlCenterSecondaryPagesGlass) 1 else 0,
                if (settings.hideControlCenterEditButton) 1 else 0,
                if (settings.hideControlCenterSettingsButton) 1 else 0,
                if (settings.lockscreenLiquidGlass) 1 else 0,
                if (settings.lockscreenClockLiquidGlass) 1 else 0,
                if (settings.launcherLiquidGlass) 1 else 0,
                if (settings.recentsLiquidGlass) 1 else 0,
                settings.shadeOverlayTone,
                settings.shadeOverlayOpacity,
                settings.shadeBlurScale,
                if (settings.shadeGlassWhiteVeil) 1 else 0,
                settings.shadeBackdropOpacity,
                settings.glassCornerRadiusDp,
                settings.glassBlurFps,
                settings.ios27Preset,
                settings.ios27CustomParams,
                settings.ios27SavedPresets,
                settings.scopedGlassConfigs,
                settings.recentsBackdropTone,
                settings.recentsBackdropOpacity,
                settings.recentsBackdropBlurScale,
                if (settings.glassContinuousCorners) 1 else 0,
                if (settings.glassTouchGlow) 1 else 0,
                if (settings.glassPressDeform) 1 else 0,
                if (settings.mochiGlassEngine) 1 else 0,
                settings.mochiGlassStrength,
                if (settings.mochiAdaptive) 1 else 0,
                if (settings.mochiTiltLight) 1 else 0,
                if (settings.mochiMaterialize) 1 else 0,
                settings.mochiDarkTint,
                if (settings.glassLightSpread) 1 else 0,
                if (settings.sliderSparkles) 1 else 0,
                if (settings.planeFlight) 1 else 0,
            ))
        }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
        return 0
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "clear_debug_log") {
            check(isOwnCaller()) { "Only the module app can clear diagnostics" }
            synchronized(debugLock) {
                if (debugFile.exists()) debugFile.delete()
                AppDiagnosticStore(context!!.filesDir).clear()
            }
            return Bundle()
        }
        check(isHookProcessCaller()) { "Only system hook processes can append module diagnostics" }
        if (method != "append_debug_log") return null
        val entry = extras?.getString("entry")?.takeLast(32 * 1024) ?: return null
        synchronized(debugLock) {
            if (debugFile.length() + entry.length * 3 > 512 * 1024) {
                val file = RandomAccessFile(debugFile, "rw")
                val keep = minOf(256 * 1024L, file.length())
                file.seek(file.length() - keep)
                val tail = ByteArray(keep.toInt())
                file.readFully(tail)
                val firstLine = tail.indexOf('\n'.code.toByte()) + 1
                file.setLength(0)
                file.write(tail, firstLine, tail.size - firstLine)
                file.close()
            }
            FileOutputStream(debugFile, true).bufferedWriter().use { it.append(entry) }
        }
        return Bundle()
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        check(mode == "r" && (isOwnCaller() || hasReadGrant(uri))) {
            "Debug log is read-only and requires an app or URI read grant"
        }
        // Export a snapshot so concurrent appends cannot mix the header and history.
        val snapshot = File.createTempFile(
            DEBUG_EXPORT_SNAPSHOT_PREFIX,
            DEBUG_EXPORT_SNAPSHOT_SUFFIX,
            context!!.cacheDir,
        )
        try {
            synchronized(debugLock) {
                snapshot.outputStream().use { output ->
                    output.write(exportHeader)
                    if (debugFile.exists()) debugFile.inputStream().use { it.copyTo(output) }
                    else output.write("No hook diagnostic events have been recorded yet.\n".toByteArray())
                    AppDiagnosticStore(context!!.filesDir).export(output)
                }
            }
            return ParcelFileDescriptor.open(snapshot, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            // Android keeps the open descriptor readable after unlinking the file.
            snapshot.delete()
        }
    }

    private fun hasReadGrant(uri: Uri): Boolean =
        context!!.checkCallingUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun isOwnCaller(): Boolean = Binder.getCallingUid() == android.os.Process.myUid()

    private fun isHookProcessCaller(): Boolean {
        val uid = Binder.getCallingUid()
        return uid == android.os.Process.SYSTEM_UID ||
            context!!.packageManager.getPackagesForUid(uid)?.any {
                it == "com.android.systemui" || it == GameMultiAppVolume.packageName || it == "com.android.launcher"
            } == true
    }

    override fun getType(uri: Uri) = if (uri.lastPathSegment == "debug-log") "text/plain" else "vnd.android.cursor.item/vnd.glass.config"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
