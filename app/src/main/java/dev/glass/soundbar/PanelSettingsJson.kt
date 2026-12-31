package dev.glass.soundbar

/** Pure-Kotlin JSON codec for PanelSettings backup/restore (JVM unit-test friendly). */
internal object PanelSettingsJson {
    private const val SCHEMA_VERSION = 1

    private val knownKeys = setOf(
        "enabled", "size", "tint", "tone", "dark_tone",
        "ringer_button", "dnd_button", "headset_button", "hide_labels",
        "show_volume_percentage", "show_collapsed_volume_percentage",
        "show_expanded_volume_percentage", "volume_percentage_opacity",
        "show_control_center_volume_percentage", "show_control_center_brightness_percentage",
        "control_center_percentage_opacity",
        "volume_percentage_color", "control_center_percentage_color",
        "control_center_slider_opacity",
        "radius_scale", "headset_modes", "auto_thin", "left_side",
        "block_app_volume", "portrait_position", "landscape_position",
        "hook_log_level", "border_highlight", "length_scale",
        "media_icon_color", "ringer_icon_color", "alarm_icon_color",
        "notification_icon_color", "call_icon_color",
        "hide_multi_app_volume", "liquid_glass_material", "glass_style",
        "liquid_glass_tint", "native_panel_tint", "native_slider_tint",
        "native_slider_tone", "native_slider_dark_tone",
        "liquid_panel_tone", "liquid_panel_dark_tone",
        "liquid_slider_tint", "liquid_slider_tone", "liquid_slider_dark_tone",
        "dispersion",
        "native_panel_opacity", "native_slider_opacity",
        "liquid_panel_opacity", "liquid_slider_opacity",
        "notification_liquid_glass", "heads_up_liquid_glass", "fluid_cloud_liquid_glass", "fluid_cloud_top_gradient",
        "control_center_liquid_glass", "control_center_top_buttons_glass",
        "control_center_sliders_and_devices_glass", "control_center_secondary_pages_glass",
        "hide_control_center_edit_button", "hide_control_center_settings_button",
        "lockscreen_liquid_glass", "lockscreen_clock_liquid_glass", "launcher_liquid_glass", "recents_liquid_glass",
        "shade_overlay_tone", "shade_overlay_opacity", "shade_blur_scale", "shade_glass_white_veil",
        "shade_backdrop_opacity", "glass_corner_radius_dp", "glass_blur_fps",
        "ios27_preset", "ios27_custom_params", "ios27_saved_presets", "scoped_glass_configs",
        "recents_backdrop_tone", "recents_backdrop_opacity", "recents_backdrop_blur_scale",
        "glass_continuous_corners", "glass_touch_glow", "glass_press_deform", "mochi_glass_engine",
        "mochi_glass_strength", "mochi_adaptive", "mochi_tilt_light", "mochi_materialize",
        "mochi_dark_tint", "glass_light_spread", "slider_sparkles", "plane_flight",
    )

    private val intKeys = setOf(
        "glass_corner_radius_dp", "glass_blur_fps",
        "headset_modes", "hook_log_level",
        "media_icon_color", "ringer_icon_color", "alarm_icon_color",
        "notification_icon_color", "call_icon_color",
        "volume_percentage_color", "control_center_percentage_color",
    )

    fun encode(settings: PanelSettings): String {
        val entries = linkedMapOf<String, Any?>(
            "schema_version" to SCHEMA_VERSION,
            "enabled" to settings.enabled,
            "size" to settings.size,
            "tint" to settings.tint,
            "tone" to settings.tone,
            "dark_tone" to settings.darkTone,
            "ringer_button" to settings.ringerButton,
            "dnd_button" to settings.dndButton,
            "headset_button" to settings.headsetButton,
            "hide_labels" to settings.hideLabels,
            "show_collapsed_volume_percentage" to settings.showCollapsedVolumePercentage,
            "show_expanded_volume_percentage" to settings.showExpandedVolumePercentage,
            "volume_percentage_opacity" to settings.volumePercentageOpacity,
            "show_control_center_volume_percentage" to settings.showControlCenterVolumePercentage,
            "show_control_center_brightness_percentage" to settings.showControlCenterBrightnessPercentage,
            "control_center_percentage_opacity" to settings.controlCenterPercentageOpacity,
            "volume_percentage_color" to settings.volumePercentageColor,
            "control_center_percentage_color" to settings.controlCenterPercentageColor,
            "control_center_slider_opacity" to settings.controlCenterSliderOpacity,
            "radius_scale" to settings.radiusScale,
            "headset_modes" to settings.headsetModes,
            "auto_thin" to settings.autoThin,
            "left_side" to settings.leftSide,
            "block_app_volume" to settings.blockAppVolume,
            "portrait_position" to settings.portraitPosition,
            "landscape_position" to settings.landscapePosition,
            "hook_log_level" to settings.hookLogLevel,
            "border_highlight" to settings.borderHighlight,
            "length_scale" to settings.lengthScale,
            "media_icon_color" to settings.mediaIconColor,
            "ringer_icon_color" to settings.ringerIconColor,
            "alarm_icon_color" to settings.alarmIconColor,
            "notification_icon_color" to settings.notificationIconColor,
            "call_icon_color" to settings.callIconColor,
            "hide_multi_app_volume" to settings.hideMultiAppVolume,
            "liquid_glass_material" to settings.liquidGlassMaterial,
            "glass_style" to settings.glassStyle.key,
            "liquid_glass_tint" to settings.liquidGlassTint,
            "native_panel_tint" to settings.nativePanelTint,
            "native_slider_tint" to settings.nativeSliderTint,
            "native_slider_tone" to settings.nativeSliderTone,
            "native_slider_dark_tone" to settings.nativeSliderDarkTone,
            "liquid_panel_tone" to settings.liquidPanelTone,
            "liquid_panel_dark_tone" to settings.liquidPanelDarkTone,
            "liquid_slider_tint" to settings.liquidSliderTint,
            "liquid_slider_tone" to settings.liquidSliderTone,
            "liquid_slider_dark_tone" to settings.liquidSliderDarkTone,
            "dispersion" to settings.dispersion,
            "native_panel_opacity" to settings.nativePanelOpacity,
            "native_slider_opacity" to settings.nativeSliderOpacity,
            "liquid_panel_opacity" to settings.liquidPanelOpacity,
            "liquid_slider_opacity" to settings.liquidSliderOpacity,
            "notification_liquid_glass" to settings.notificationLiquidGlass,
            "heads_up_liquid_glass" to settings.headsUpLiquidGlass,
            "fluid_cloud_liquid_glass" to settings.fluidCloudLiquidGlass,
            "fluid_cloud_top_gradient" to settings.fluidCloudTopGradient,
            "control_center_liquid_glass" to settings.controlCenterLiquidGlass,
            "control_center_top_buttons_glass" to settings.controlCenterTopButtonsGlass,
            "control_center_sliders_and_devices_glass" to settings.controlCenterSlidersAndDevicesGlass,
            "control_center_secondary_pages_glass" to settings.controlCenterSecondaryPagesGlass,
            "hide_control_center_edit_button" to settings.hideControlCenterEditButton,
            "hide_control_center_settings_button" to settings.hideControlCenterSettingsButton,
            "lockscreen_liquid_glass" to settings.lockscreenLiquidGlass,
            "lockscreen_clock_liquid_glass" to settings.lockscreenClockLiquidGlass,
            "launcher_liquid_glass" to settings.launcherLiquidGlass,
            "recents_liquid_glass" to settings.recentsLiquidGlass,
            "shade_overlay_tone" to settings.shadeOverlayTone,
            "shade_overlay_opacity" to settings.shadeOverlayOpacity,
            "shade_blur_scale" to settings.shadeBlurScale,
            "shade_glass_white_veil" to settings.shadeGlassWhiteVeil,
            "shade_backdrop_opacity" to settings.shadeBackdropOpacity,
            "glass_corner_radius_dp" to settings.glassCornerRadiusDp,
            "glass_blur_fps" to settings.glassBlurFps,
            "ios27_preset" to settings.ios27Preset,
            "ios27_custom_params" to settings.ios27CustomParams,
            "ios27_saved_presets" to settings.ios27SavedPresets,
            "scoped_glass_configs" to settings.scopedGlassConfigs,
            "recents_backdrop_tone" to settings.recentsBackdropTone,
            "recents_backdrop_opacity" to settings.recentsBackdropOpacity,
            "recents_backdrop_blur_scale" to settings.recentsBackdropBlurScale,
            "glass_continuous_corners" to settings.glassContinuousCorners,
            "glass_touch_glow" to settings.glassTouchGlow,
            "glass_press_deform" to settings.glassPressDeform,
            "mochi_glass_engine" to settings.mochiGlassEngine,
            "mochi_glass_strength" to settings.mochiGlassStrength,
            "mochi_adaptive" to settings.mochiAdaptive,
            "mochi_tilt_light" to settings.mochiTiltLight,
            "mochi_materialize" to settings.mochiMaterialize,
            "mochi_dark_tint" to settings.mochiDarkTint,
            "glass_light_spread" to settings.glassLightSpread,
            "slider_sparkles" to settings.sliderSparkles,
            "plane_flight" to settings.planeFlight,
        )
        return buildString {
            append("{\n")
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val (key, value) = iterator.next()
                append("  \"").append(escape(key)).append("\": ").append(formatValue(value))
                if (iterator.hasNext()) append(',')
                append('\n')
            }
            append('}')
        }
    }

    fun decode(json: String): Result<PanelSettings> = runCatching {
        val map = Parser(json).parseObject()
        require(map.keys.any { it in knownKeys }) { "No recognized soundbar configuration keys" }
        val normalized = HashMap<String, Any?>(map.size)
        for ((key, value) in map) {
            normalized[key] = when (value) {
                is Number -> if (key in intKeys) value.toInt() else value.toFloat()
                else -> value
            }
        }
        PanelSettings.fromValues(normalized)
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun formatValue(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> value.toString()
        is Int -> value.toString()
        is Float -> if (value.isFinite()) value.toString() else "0.0"
        is String -> "\"${escape(value)}\""
        else -> "\"${escape(value.toString())}\""
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                skipWs()
                require(pos == src.length) { "Unexpected trailing characters" }
                return out
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                val value = parseValue()
                out[key] = value
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        break
                    }
                    else -> error("Expected ',' or '}' at position $pos")
                }
            }
            skipWs()
            require(pos == src.length) { "Unexpected trailing characters at $pos" }
            return out
        }

        private fun parseValue(): Any? = when (peek()) {
            '"' -> parseString()
            't' -> { expectLiteral("true"); true }
            'f' -> { expectLiteral("false"); false }
            'n' -> { expectLiteral("null"); null }
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected token at position $pos")
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    require(pos < src.length) { "Unterminated escape sequence" }
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            require(pos + 4 <= src.length) { "Invalid unicode escape" }
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Invalid escape '\\$esc'")
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            var isFloat = false
            while (pos < src.length) {
                val ch = src[pos]
                if (ch in '0'..'9') {
                    pos++
                } else if (ch == '.' || ch == 'e' || ch == 'E' || ((ch == '+' || ch == '-') && pos > start && (src[pos - 1] == 'e' || src[pos - 1] == 'E'))) {
                    isFloat = true
                    pos++
                } else {
                    break
                }
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun expect(ch: Char) {
            require(pos < src.length && src[pos] == ch) { "Expected '$ch' at position $pos" }
            pos++
        }

        private fun expectLiteral(lit: String) {
            require(src.startsWith(lit, pos)) { "Expected '$lit' at position $pos" }
            pos += lit.length
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
