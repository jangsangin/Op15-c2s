/*
 * Adapted in part from AndroidLiquidGlass (https://github.com/Kyant0/AndroidLiquidGlass).
 * Copyright 2025 Kyant
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Modified for ColorGlass: integrated iOS 27 AGSL shader parameters, preset
 * management, and per-feature optical configuration.
 */
package dev.glass.soundbar

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import dev.liquidglass.GlassBackdropProvider
import dev.liquidglass.GlassDialog
import dev.liquidglass.GlassDialogAction
import dev.liquidglass.backdrop.backdrops.LayerBackdrop
import dev.liquidglass.backdrop.backdrops.layerBackdrop
import dev.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.liquidglass.backdrop.drawBackdrop
import dev.liquidglass.backdrop.effects.blur
import dev.liquidglass.backdrop.effects.lens
import dev.liquidglass.backdrop.effects.runtimeShaderEffect
import dev.liquidglass.backdrop.effects.colorControls
import dev.liquidglass.backdrop.highlight.Highlight
import dev.liquidglass.catalog.components.LiquidButton
import dev.liquidglass.catalog.components.LiquidButtonStyle
import dev.liquidglass.ios27.Ios27AndroidDesignBehavior
import dev.liquidglass.ios27.Ios27ListRow
import dev.liquidglass.ios27.Ios27ListSection
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CustomInspectorGroupAlpha = 0.56f

private sealed interface PresetListRow {
    data object Default : PresetListRow
    data object Custom : PresetListRow
    data class Saved(val preset: SavedGlassPreset) : PresetListRow
    data object SaveAction : PresetListRow
}

/**
 * Full-screen Kyant Glass Playground wallpaper + transformable AGSL glass square
 * paired with our app's `SettingsInspector` (HookLogInspector) floating liquid-glass sheet.
 */
@Composable
internal fun LiquidGlassCustomPage(
    dark: Boolean,
    target: LiquidGlassConfigTarget = LiquidGlassConfigTarget.HOOK,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = LocalIos27PageColors.current
    val glass = LocalSettingsAppearance.current.liquidGlass
    val native = LocalSettingsAppearance.current.native != null
    val systemDensity = LocalDensity.current
    val animationScope = rememberCoroutineScope()
    val offsetAnimation = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val zoomAnimation = remember { Animatable(1f) }
    val rotationAnimation = remember { Animatable(0f) }

    var settings by remember(target) { mutableStateOf(AppAppearance.readLiquidGlassTarget(context, target)) }
    val selectedStyle = LiquidGlassStyle.IOS27
    var activePresetKey by remember(selectedStyle, settings) {
        mutableStateOf(settings.activeOpticalPresetKey(selectedStyle))
    }
    var activeParams by remember(selectedStyle, settings) {
        mutableStateOf(settings.effectiveOpticalParams(selectedStyle))
    }
    var saveDialogVisible by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    fun selectPresetKey(key: String) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val updated = settings.withOpticalPresetKey(selectedStyle, key)
        settings = updated
        activePresetKey = updated.activeOpticalPresetKey(selectedStyle)
        activeParams = updated.effectiveOpticalParams(selectedStyle)
        AppAppearance.saveLiquidGlassTarget(context, target, updated)
    }

    fun previewCustomParams(next: GlassOpticalParams) {
        val clamped = next.clamped()
        activePresetKey = GlassOpticalPreset.CUSTOM.key
        activeParams = clamped
    }

    fun persistCustomParams(next: GlassOpticalParams) {
        val clamped = next.clamped()
        val updated = settings.withCustomOpticalParams(selectedStyle, clamped)
        settings = updated
        activePresetKey = GlassOpticalPreset.CUSTOM.key
        activeParams = clamped
        AppAppearance.saveLiquidGlassTarget(context, target, updated)
    }

    fun saveNamedPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val updated = settings.withSavedOpticalPreset(selectedStyle, trimmed, activeParams)
        settings = updated
        activePresetKey = updated.activeOpticalPresetKey(selectedStyle)
        activeParams = updated.effectiveOpticalParams(selectedStyle)
        AppAppearance.saveLiquidGlassTarget(context, target, updated)
        saveDialogVisible = false
        presetNameInput = ""
    }

    fun deleteSavedPreset(id: String) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val updated = settings.withoutSavedOpticalPreset(selectedStyle, id)
        settings = updated
        activePresetKey = updated.activeOpticalPresetKey(selectedStyle)
        activeParams = updated.effectiveOpticalParams(selectedStyle)
        AppAppearance.saveLiquidGlassTarget(context, target, updated)
    }

    val backLabel = stringResource(R.string.cd_back)
    val sheetTitle = stringResource(R.string.liquid_glass_custom_title)
    val deletePresetCd = stringResource(R.string.liquid_glass_delete_preset)
    val unifiedRadiusDp = LiquidGlassParams.unifiedSystemUiCornerRadius(
        role = LiquidGlassSurfaceRole.PANEL,
        width = 256f,
        height = 256f,
        density = 1f,
        radiusDp = settings.glassCornerRadiusDp,
    ) ?: 36f
    val backdrop = rememberLayerBackdrop()
    val sheetBackdrop = rememberLayerBackdrop()

    val content: @Composable androidx.compose.foundation.layout.BoxWithConstraintsScope.() -> Unit = {
        val sheetMaxHeight = (maxHeight * 0.52f).coerceIn(280.dp, 460.dp)

        // 1. Full-screen Kyant wallpaper backdrop
        Image(
            painter = painterResource(R.drawable.wallpaper_light),
            contentDescription = null,
            modifier = Modifier
                .layerBackdrop(backdrop)
                .fillMaxSize(),
            contentScale = ContentScale.Crop,
        )

        // 2. Transformable 232.dp AGSL Liquid Glass preview square using outer unified corner radius
        Box(
            Modifier
                .statusBarsPadding()
                .padding(top = 62f.dp)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedRectangle(unifiedRadiusDp.dp) },
                    effects = {
                        val w = size.width
                        val h = size.height
                        val d = density.coerceAtLeast(1f)
                        val radiusPx = (unifiedRadiusDp * d).coerceAtMost(min(w, h) * 0.5f)
                        val opacityScale = settings.glassOpacityScale()

                        val blurPx = activeParams.blurRadius.toFloat()
                        if (blurPx > 0.5f) {
                            blur(blurPx)
                        }

                        val spec = LiquidGlassParams.ios27Spec(
                            role = LiquidGlassSurfaceRole.PANEL,
                            night = dark,
                            tone = 0f,
                            tintEnabled = settings.shadeGlassWhiteVeil,
                            opacityScale = opacityScale,
                        )
                        val tier = LiquidGlassParams.ios27TintProfile(
                            settings.shadeOverlayOpacity,
                            dark,
                            LiquidGlassSurfaceRole.PANEL,
                        )
                        val turns = LiquidGlassParams.menuRimTurns(w, h, radiusPx)
                        val shine = spec.menuRimShine * activeParams.rimScale
                        val veilAlpha = if (settings.shadeGlassWhiteVeil) {
                            activeParams.resolvedTintAlpha(tier.veilAlpha)
                        } else {
                            0f
                        }
                        val contrast = if (settings.shadeGlassWhiteVeil) activeParams.adaptiveTintContrast(dark) else 0f

                        runtimeShaderEffect(
                            key = "SoundbarPlaygroundIos27",
                            shaderString = LiquidGlassIos27Shader,
                            uniformShaderName = "content",
                        ) {
                            setFloatUniform("uSize", w, h)
                            setFloatUniform("uRadius", radiusPx.coerceAtLeast(0f))
                            setFloatUniform("uDensity", d)
                            setFloatUniform("uRefractionPx", spec.refractionDp * d * activeParams.refractionScale)
                            setFloatUniform("uBevelPx", spec.bevelDp * d * activeParams.bevelScale)
                            setFloatUniform("uSaturation", activeParams.effectiveSaturation)
                            setFloatUniform("uBrightness", (spec.brightness * activeParams.depthOrBrightness).coerceIn(0.6f, 1.5f))
                            setFloatUniform("uColorContrast", activeParams.glowOrContrast.coerceIn(0f, 2f))
                            setFloatUniform("uTint", tier.veilR, tier.veilG, tier.veilB, veilAlpha)
                            setFloatUniform("uContrast", contrast)
                            setFloatUniform("uBlackVeilAlpha", 0f)
                            setFloatUniform("uRim", spec.rim * activeParams.rimScale, spec.rimWidthDp * activeParams.rimWidthScale, spec.rimTail, spec.rimFocus)
                            setFloatUniform("uRimAdded", spec.rimAdded * activeParams.rimScale)
                            setFloatUniform("uHairline", spec.hairline * activeParams.rimScale, spec.hairlineSide * activeParams.rimScale)
                            setFloatUniform(
                                "uMenuRim",
                                spec.menuRimSide * activeParams.rimScale,
                                spec.menuRimCorner * activeParams.rimScale,
                                spec.menuRimFlat * activeParams.rimScale,
                                spec.menuRimShine * activeParams.rimScale,
                            )
                            setFloatUniform("uShineTurns0", turns[0], turns[1], turns[2], turns[3])
                            setFloatUniform("uShineTurns1", turns[4], turns[5], turns[6], turns[7])
                            setFloatUniform("uShineLit0", shine, shine * 0.68f, shine * 0.48f, shine * 0.38f)
                            setFloatUniform("uShineLit1", shine * 0.17f, shine * 0.07f, shine * 0.03f, 0f)
                            setFloatUniform("uHighlight", 1f)
                            setFloatUniform("uAmount", 1f)
                            setFloatUniform(
                                "uDispersion",
                                LiquidGlassParams.effectiveDispersion(
                                    LiquidGlassSurfaceRole.PANEL,
                                    settings.dispersion,
                                    activeParams.dispersionScale,
                                ),
                            )
                            setFloatUniform("uRimColor", 1f, 1f, 1f, 0f)
                        }
                    },
                    highlight = { Highlight.Plain },
                    layerBlock = {
                        val offset = offsetAnimation.value
                        val zoom = zoomAnimation.value
                        val rotation = rotationAnimation.value
                        translationX = offset.x
                        translationY = offset.y
                        scaleX = zoom
                        scaleY = zoom
                        rotationZ = rotation
                    },
                )
                .pointerInput(animationScope) {
                    fun Offset.rotateBy(angle: Float): Offset {
                        val angleInRadians = angle * (PI / 180)
                        val cos = cos(angleInRadians)
                        val sin = sin(angleInRadians)
                        return Offset((x * cos - y * sin).toFloat(), (x * sin + y * cos).toFloat())
                    }

                    detectTransformGestures { _, pan, gestureZoom, gestureRotate ->
                        val offset = offsetAnimation.value
                        val zoom = zoomAnimation.value
                        val rotation = rotationAnimation.value

                        val targetZoom = (zoom * gestureZoom).coerceIn(0.45f, 2.2f)
                        val targetRotation = rotation + gestureRotate
                        val targetOffset = offset + pan.rotateBy(targetRotation) * targetZoom

                        animationScope.launch {
                            offsetAnimation.snapTo(targetOffset)
                            zoomAnimation.snapTo(targetZoom)
                            rotationAnimation.snapTo(targetRotation)
                        }
                    }
                }
                .size(232f.dp)
                .align(Alignment.TopCenter),
        )

        // 3. Top bar: Back button
        Box(
            Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(44.dp)
                .align(Alignment.TopCenter),
        ) {
            LiquidButton(
                onClick = onBack,
                backdrop = backdrop,
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.CenterStart)
                    .semantics { contentDescription = backLabel },
                buttonHeight = 44.dp,
                contentPadding = PaddingValues(0.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
        }

        // 4. Floating inspector panel matching HookLogInspector (SettingsInspector / GlassBottomSheet)
        Ios27AndroidDesignBehavior(systemDensity) {
            val sheetShape = RoundedRectangle(36.dp)
            val sheetModifier = if (glass && !native) {
                val panelTier = LiquidGlassParams.ios27TintProfile(settings.shadeOverlayOpacity, dark, LiquidGlassSurfaceRole.PANEL)
                val sheetBlurPx = activeParams.blurRadius.toFloat()
                val sheetTintAlpha = if (activeParams.customTint) {
                    activeParams.tintAlphaScale.coerceIn(0.08f, 0.95f)
                } else {
                    (panelTier.veilAlpha + 0.34f).coerceIn(0.18f, 0.88f)
                }
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .widthIn(max = Ios27Tokens.ReadableWidth.dp)
                    .fillMaxWidth()
                    .heightIn(max = sheetMaxHeight)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { sheetShape },
                        effects = {
                            colorControls(saturation = activeParams.effectiveSaturation)
                            blur(sheetBlurPx)
                            lens(
                                (16f * activeParams.bevelScale).coerceIn(2f, 32f).dp.toPx(),
                                (32f * activeParams.refractionScale).coerceIn(0f, 48f).dp.toPx(),
                            )
                        },
                        highlight = { Highlight.Plain },
                        exportedBackdrop = sheetBackdrop,
                        onDrawSurface = {
                            drawRect(
                                if (dark) Color(0xFF212121).copy(alpha = sheetTintAlpha)
                                else Color(0xFFFBFBFB).copy(alpha = sheetTintAlpha),
                            )
                        },
                    )
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .widthIn(max = Ios27Tokens.ReadableWidth.dp)
                    .fillMaxWidth()
                    .heightIn(max = sheetMaxHeight)
                    .clip(RoundedCornerShape(32.dp))
                    .background(colors.page)
            }

            Box(modifier = sheetModifier) {
                val inspectorColors = colors.copy(group = colors.group.copy(alpha = CustomInspectorGroupAlpha))
                val savedCustom = settings.savedCustomOpticalParams(selectedStyle)
                val hasSavedCustom = savedCustom != GlassOpticalParams.DEFAULT
                val savedPresets = remember(selectedStyle, settings) { settings.savedOpticalPresets(selectedStyle) }
                val presetRows = remember(savedPresets) {
                    buildList {
                        add(PresetListRow.Default)
                        add(PresetListRow.Custom)
                        savedPresets.forEach { add(PresetListRow.Saved(it)) }
                        add(PresetListRow.SaveAction)
                    }
                }
                val paramDefs = remember(selectedStyle, settings.shadeOverlayOpacity, dark) {
                    opticalSliderDefs(selectedStyle, settings.shadeOverlayOpacity, dark)
                }

                CompositionLocalProvider(LocalIos27PageColors provides inspectorColors) {
                    val sheetContent: @Composable () -> Unit = {
                        Ios27PageContent(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp, bottom = 16.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Ios27ListSection(title = stringResource(R.string.liquid_glass_custom_section_presets)) {
                                SettingsListRows(presetRows) { row ->
                                    when (row) {
                                        PresetListRow.Default -> {
                                            val checked = activePresetKey == GlassOpticalPreset.DEFAULT.key
                                            Ios27ListRow(
                                                title = stringResource(R.string.liquid_glass_preset_default),
                                                modifier = Modifier.semantics { selected = checked },
                                                disclosure = false,
                                                onClick = { selectPresetKey(GlassOpticalPreset.DEFAULT.key) },
                                                trailing = {
                                                    if (checked) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = colors.accent,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                },
                                            )
                                        }

                                        PresetListRow.Custom -> {
                                            val checked = activePresetKey == GlassOpticalPreset.CUSTOM.key
                                            Ios27ListRow(
                                                title = stringResource(R.string.liquid_glass_preset_custom),
                                                subtitle = if (hasSavedCustom && !checked) {
                                                    stringResource(R.string.liquid_glass_custom_saved_hint)
                                                } else {
                                                    null
                                                },
                                                modifier = Modifier.semantics { selected = checked },
                                                disclosure = false,
                                                onClick = { selectPresetKey(GlassOpticalPreset.CUSTOM.key) },
                                                trailing = {
                                                    if (checked) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = colors.accent,
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                },
                                            )
                                        }

                                        is PresetListRow.Saved -> {
                                            val checked = activePresetKey == row.preset.presetKey
                                            Ios27ListRow(
                                                title = row.preset.name,
                                                modifier = Modifier.semantics { selected = checked },
                                                disclosure = false,
                                                onClick = { selectPresetKey(row.preset.presetKey) },
                                                trailing = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        if (checked) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = colors.accent,
                                                                modifier = Modifier.size(22.dp),
                                                            )
                                                        }
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = deletePresetCd,
                                                            tint = colors.secondaryLabel,
                                                            modifier = Modifier
                                                                .size(20.dp)
                                                                .clickable(
                                                                    interactionSource = remember { MutableInteractionSource() },
                                                                    indication = null,
                                                                ) { deleteSavedPreset(row.preset.id) },
                                                        )
                                                    }
                                                },
                                            )
                                        }

                                        PresetListRow.SaveAction -> {
                                            Ios27ListRow(
                                                title = stringResource(R.string.liquid_glass_save_preset),
                                                disclosure = false,
                                                onClick = {
                                                    presetNameInput = ""
                                                    saveDialogVisible = true
                                                },
                                                trailing = {
                                                    Text(
                                                        text = stringResource(R.string.liquid_glass_save_preset_confirm),
                                                        color = colors.accent,
                                                        style = Ios27Tokens.Type.Body,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            Ios27ListSection(title = stringResource(R.string.liquid_glass_custom_section_params)) {
                                SettingsListRows(paramDefs) { def ->
                                    val current = def.getter(activeParams)
                                    val normalized = ((current - def.min) / (def.max - def.min)).coerceIn(0f, 1f)
                                    val defaultNormalized = ((def.defaultValue - def.min) / (def.max - def.min)).coerceIn(0f, 1f)
                                    val displayValue = if (def.labelRes == R.string.liquid_glass_param_blur) {
                                        "${current.roundToInt()} px"
                                    } else "${(current * 100f).roundToInt()}%"
                                    val label = "${stringResource(def.labelRes)} · $displayValue"
                                    SettingsSlider(
                                        title = label,
                                        value = normalized,
                                        defaultValue = defaultNormalized,
                                        canReset = normalized != defaultNormalized || def.isOverridden(activeParams),
                                        onValueChange = { frac ->
                                            val mapped = def.min + frac.coerceIn(0f, 1f) * (def.max - def.min)
                                            previewCustomParams(def.setter(activeParams, mapped))
                                        },
                                        onValueChangeFinished = { persistCustomParams(activeParams) },
                                        onReset = { persistCustomParams(def.resetter(activeParams)) },
                                    )
                                }
                            }
                        }
                    }

                    if (native || !glass) {
                        sheetContent()
                    } else {
                        GlassBackdropProvider(sheetBackdrop) { sheetContent() }
                    }
                }

                if (!native) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = 6.dp)
                            .size(58.dp, 4.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(Color(0xFFCCCCCC)),
                    )
                }

                Text(
                    text = sheetTitle,
                    color = colors.label,
                    style = Ios27Tokens.Type.Headline,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 24.dp),
                )
            }
        }

        // 5. Save Preset Name Dialog
        val cancelText = stringResource(R.string.dialog_cancel)
        val saveText = stringResource(R.string.liquid_glass_save_preset_confirm)
        val dialogTitle = stringResource(R.string.liquid_glass_save_preset_title)
        val placeholderText = stringResource(R.string.liquid_glass_save_preset_placeholder)

        GlassBackdropProvider(backdrop) {
            GlassDialog(
                visible = saveDialogVisible,
                dark = dark,
                title = dialogTitle,
                onDismissRequest = { saveDialogVisible = false },
                actions = listOf(
                    GlassDialogAction(cancelText, onClick = { saveDialogVisible = false }),
                    GlassDialogAction(saveText, onClick = { saveNamedPreset(presetNameInput) }),
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (presetNameInput.isEmpty()) {
                        Text(
                            text = placeholderText,
                            color = colors.secondaryLabel,
                            style = Ios27Tokens.Type.Body,
                        )
                    }
                    BasicTextField(
                        value = presetNameInput,
                        onValueChange = { if (it.length <= 24) presetNameInput = it.replace("\n", "") },
                        singleLine = true,
                        textStyle = Ios27Tokens.Type.Body.copy(color = colors.label),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    CompositionLocalProvider(dev.liquidglass.backdrop.LocalBackdropSaturation provides activeParams.effectiveSaturation) {
        BoxWithConstraints(Modifier.fillMaxSize(), content = content)
    }
}

private data class OpticalSliderDef(
    val labelRes: Int,
    val min: Float,
    val max: Float,
    val defaultValue: Float,
    val getter: (GlassOpticalParams) -> Float,
    val setter: (GlassOpticalParams, Float) -> GlassOpticalParams,
    val resetter: (GlassOpticalParams) -> GlassOpticalParams = { p -> setter(p, defaultValue) },
    val isOverridden: (GlassOpticalParams) -> Boolean = { false },
)

private fun opticalSliderDefs(
    style: LiquidGlassStyle,
    tintLevel: Float,
    dark: Boolean,
): List<OpticalSliderDef> {
    val linkedBlur = LiquidGlassParams.linkedBlurRadius(tintLevel).toFloat()
    val linkedTintAlpha = LiquidGlassParams.ios27TintProfile(tintLevel, dark, LiquidGlassSurfaceRole.PANEL).veilAlpha
    return listOf(
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_blur,
        min = 1f,
        max = 80f,
        defaultValue = linkedBlur,
        getter = { it.blurRadius.toFloat() },
        setter = { p, v -> p.copy(blurRadius = v.roundToInt(), customBlur = true) },
        resetter = { it.resetBlur().resolveBlur(style, tintLevel) },
        isOverridden = { it.customBlur },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_refraction,
        min = 0f,
        max = 2f,
        defaultValue = 1f,
        getter = { it.refractionScale },
        setter = { p, v -> p.copy(refractionScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_bevel,
        min = 0.3f,
        max = 3f,
        defaultValue = 1.6f,
        getter = { it.bevelScale },
        setter = { p, v -> p.copy(bevelScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_dispersion,
        min = 0f,
        max = 1.5f,
        defaultValue = 0f,
        getter = { it.dispersionScale },
        setter = { p, v -> p.copy(dispersionScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_saturation,
        min = 0.5f,
        max = 1.8f,
        defaultValue = 1f,
        getter = { it.saturationScale },
        setter = { p, v -> p.copy(saturationScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_tint_alpha,
        min = 0f,
        max = 0.95f,
        defaultValue = linkedTintAlpha,
        getter = { it.resolvedTintAlpha(linkedTintAlpha) },
        setter = { p, v -> p.copy(tintAlphaScale = v, customTint = true) },
        resetter = GlassOpticalParams::linkedTint,
        isOverridden = { it.customTint },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_rim,
        min = 0f,
        max = 2f,
        defaultValue = 1f,
        getter = { it.rimScale },
        setter = { p, v -> p.copy(rimScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_rim_width,
        min = 0.4f,
        max = 2.2f,
        defaultValue = 1f,
        getter = { it.rimWidthScale },
        setter = { p, v -> p.copy(rimWidthScale = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_brightness,
        min = 0.80f,
        max = 1.25f,
        defaultValue = 1f,
        getter = { it.depthOrBrightness },
        setter = { p, v -> p.copy(depthOrBrightness = v) },
    ),
    OpticalSliderDef(
        labelRes = R.string.liquid_glass_param_contrast,
        min = 0f,
        max = 2f,
        defaultValue = 1f,
        getter = { it.glowOrContrast },
        setter = { p, v -> p.copy(glowOrContrast = v) },
    ),
)
}
