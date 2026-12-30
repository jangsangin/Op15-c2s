package dev.glass.soundbar

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.liquidglass.backdrop.Backdrop
import dev.liquidglass.backdrop.backdrops.rememberCanvasBackdrop
import dev.liquidglass.GlassBackdropProvider
import dev.liquidglass.GlassDialog
import dev.liquidglass.GlassDialogAction
import dev.liquidglass.GlassSlider
import dev.liquidglass.GlassSwitch
import dev.liquidglass.coui.CouiAlertDialog
import dev.liquidglass.ios27.Ios27IndicatorGlyph
import dev.liquidglass.ios27.Ios27IndicatorVariant
import dev.liquidglass.ios27.Ios27ListRow
import dev.liquidglass.ios27.Ios27ListRows
import dev.liquidglass.ios27.Ios27ListSection
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27ListTypography
import dev.liquidglass.ios27.LocalIos27PageColors
import dev.liquidglass.ios27.ios27PressedClickable

internal enum class MaterialPopupTarget { PANEL, SETTINGS }

internal enum class MaterialSectionRow { STYLE, LIQUID_GLASS, TONE, DISPERSION, HIGHLIGHT }

internal enum class PanelAdjustment(@param:StringRes val titleRes: Int) {
    TONE(R.string.row_tone),
    RADIUS(R.string.row_radius),
    LENGTH(R.string.row_length),
    POSITION(R.string.row_position),
}

internal data class SwitchSetting(
    val title: String,
    val checked: Boolean,
    val onCheckedChange: (Boolean) -> Unit,
)

@Composable
internal fun PanelAdjustmentControls(
    adjustment: PanelAdjustment,
    settings: PanelSettings,
    onChange: (PanelSettings) -> Unit,
) {
    // Dragging only recomposes this group. Persist once on release instead of
    // blocking every drag frame with preferences, LSPosed IPC and notifyChange.
    var panelTone by remember(settings.liquidGlassMaterial, settings.tone, settings.liquidPanelTone) {
        mutableStateOf(if (settings.liquidGlassMaterial) settings.liquidPanelTone else settings.tone)
    }
    var panelDarkTone by remember(settings.liquidGlassMaterial, settings.darkTone, settings.liquidPanelDarkTone) {
        mutableStateOf(if (settings.liquidGlassMaterial) settings.liquidPanelDarkTone else settings.darkTone)
    }
    var sliderTone by remember(settings.liquidGlassMaterial, settings.nativeSliderTone, settings.liquidSliderTone) {
        mutableStateOf(if (settings.liquidGlassMaterial) settings.liquidSliderTone else settings.nativeSliderTone)
    }
    var sliderDarkTone by remember(settings.liquidGlassMaterial, settings.nativeSliderDarkTone, settings.liquidSliderDarkTone) {
        mutableStateOf(if (settings.liquidGlassMaterial) settings.liquidSliderDarkTone else settings.nativeSliderDarkTone)
    }
    var panelOpacity by remember(settings.liquidGlassMaterial, settings.nativePanelOpacity, settings.liquidPanelOpacity) {
        mutableStateOf(settings.panelTintOpacity())
    }
    var sliderOpacity by remember(settings.liquidGlassMaterial, settings.nativeSliderOpacity, settings.liquidSliderOpacity) {
        mutableStateOf(settings.sliderTintOpacity())
    }
    var radiusScale by remember(settings.radiusScale) { mutableStateOf(settings.radiusScale) }
    var lengthScale by remember(settings.lengthScale) { mutableStateOf(settings.lengthScale) }
    var portraitPosition by remember(settings.portraitPosition) { mutableStateOf(settings.portraitPosition) }
    var landscapePosition by remember(settings.landscapePosition) { mutableStateOf(settings.landscapePosition) }
    when (adjustment) {
        PanelAdjustment.TONE -> {
            val isLiquid = settings.liquidGlassMaterial
            val modeLabel = stringResource(if (isLiquid) R.string.mode_liquid_glass else R.string.mode_native_material)
            val panelEnabled = settings.panelTintEnabled()
            val sliderEnabled = settings.sliderTintEnabled()
            Ios27ListSection(title = stringResource(R.string.tone_section_panel, modeLabel)) {
                val rows = if (panelEnabled) listOf(0, 1, 2, 3) else listOf(0)
                SettingsListRows(rows) { row ->
                    when (row) {
                        0 -> SettingSwitchRow(stringResource(R.string.row_enable_tint), panelEnabled) { enabled ->
                            onChange(if (isLiquid) settings.copy(liquidGlassTint = enabled) else settings.copy(nativePanelTint = enabled))
                        }
                        1 -> SettingsSlider(
                            title = stringResource(R.string.slider_opacity),
                            value = panelOpacity,
                            defaultValue = PanelSettings.DEFAULT_TINT_OPACITY,
                            onValueChange = { panelOpacity = it },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidPanelOpacity = panelOpacity) else settings.copy(nativePanelOpacity = panelOpacity))
                            },
                            onReset = {
                                panelOpacity = PanelSettings.DEFAULT_TINT_OPACITY
                                onChange(
                                    if (isLiquid) settings.copy(liquidPanelOpacity = PanelSettings.DEFAULT_TINT_OPACITY)
                                    else settings.copy(nativePanelOpacity = PanelSettings.DEFAULT_TINT_OPACITY),
                                )
                            },
                        )
                        2 -> SettingsSlider(
                            title = stringResource(R.string.slider_light_mode),
                            value = (panelTone + 1f) / 2f,
                            onValueChange = { panelTone = it * 2f - 1f },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidPanelTone = panelTone) else settings.copy(tone = panelTone))
                            },
                            onReset = {
                                panelTone = 0f
                                onChange(if (isLiquid) settings.copy(liquidPanelTone = 0f) else settings.copy(tone = 0f))
                            },
                        )
                        else -> SettingsSlider(
                            title = stringResource(R.string.slider_dark_mode),
                            value = (panelDarkTone + 1f) / 2f,
                            onValueChange = { panelDarkTone = it * 2f - 1f },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidPanelDarkTone = panelDarkTone) else settings.copy(darkTone = panelDarkTone))
                            },
                            onReset = {
                                panelDarkTone = 0f
                                onChange(if (isLiquid) settings.copy(liquidPanelDarkTone = 0f) else settings.copy(darkTone = 0f))
                            },
                        )
                    }
                }
            }
            Ios27ListSection(title = stringResource(R.string.tone_section_slider, modeLabel)) {
                val rows = if (sliderEnabled) listOf(0, 1, 2, 3) else listOf(0)
                SettingsListRows(rows) { row ->
                    when (row) {
                        0 -> SettingSwitchRow(stringResource(R.string.row_enable_tint), sliderEnabled) { enabled ->
                            onChange(if (isLiquid) settings.copy(liquidSliderTint = enabled) else settings.copy(nativeSliderTint = enabled))
                        }
                        1 -> SettingsSlider(
                            title = stringResource(R.string.slider_opacity),
                            value = sliderOpacity,
                            defaultValue = PanelSettings.DEFAULT_TINT_OPACITY,
                            onValueChange = { sliderOpacity = it },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidSliderOpacity = sliderOpacity) else settings.copy(nativeSliderOpacity = sliderOpacity))
                            },
                            onReset = {
                                sliderOpacity = PanelSettings.DEFAULT_TINT_OPACITY
                                onChange(
                                    if (isLiquid) settings.copy(liquidSliderOpacity = PanelSettings.DEFAULT_TINT_OPACITY)
                                    else settings.copy(nativeSliderOpacity = PanelSettings.DEFAULT_TINT_OPACITY),
                                )
                            },
                        )
                        2 -> SettingsSlider(
                            title = stringResource(R.string.slider_light_mode),
                            value = (sliderTone + 1f) / 2f,
                            onValueChange = { sliderTone = it * 2f - 1f },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidSliderTone = sliderTone) else settings.copy(nativeSliderTone = sliderTone))
                            },
                            onReset = {
                                sliderTone = 0f
                                onChange(if (isLiquid) settings.copy(liquidSliderTone = 0f) else settings.copy(nativeSliderTone = 0f))
                            },
                        )
                        else -> SettingsSlider(
                            title = stringResource(R.string.slider_dark_mode),
                            value = (sliderDarkTone + 1f) / 2f,
                            onValueChange = { sliderDarkTone = it * 2f - 1f },
                            onValueChangeFinished = {
                                onChange(if (isLiquid) settings.copy(liquidSliderDarkTone = sliderDarkTone) else settings.copy(nativeSliderDarkTone = sliderDarkTone))
                            },
                            onReset = {
                                sliderDarkTone = 0f
                                onChange(if (isLiquid) settings.copy(liquidSliderDarkTone = 0f) else settings.copy(nativeSliderDarkTone = 0f))
                            },
                        )
                    }
                }
            }
        }
        PanelAdjustment.RADIUS -> Ios27ListSection {
            SettingsSlider(
                title = stringResource(R.string.slider_panel_radius),
                value = radiusScale,
                defaultValue = 1f,
                onValueChange = { radiusScale = it },
                onValueChangeFinished = { onChange(settings.copy(radiusScale = radiusScale)) },
                onReset = { radiusScale = 1f; onChange(settings.copy(radiusScale = 1f)) },
            )
        }
        PanelAdjustment.LENGTH -> Ios27ListSection {
            SettingsSlider(
                title = stringResource(R.string.slider_volume_length),
                value = ((lengthScale - 1f) / 0.4f + 0.5f).coerceIn(0f, 1f),
                onValueChange = { lengthScale = 1f + (it - 0.5f) * 0.4f },
                onValueChangeFinished = { onChange(settings.copy(lengthScale = lengthScale)) },
                onReset = { lengthScale = 1f; onChange(settings.copy(lengthScale = 1f)) },
            )
        }
        PanelAdjustment.POSITION -> Ios27ListSection {
            SettingsListRows(listOf(false, true)) { landscape ->
                if (landscape) {
                    SettingsSlider(
                        title = stringResource(R.string.slider_landscape_position),
                        value = (landscapePosition + 1f) / 2f,
                        onValueChange = { landscapePosition = it * 2f - 1f },
                        onValueChangeFinished = { onChange(settings.copy(landscapePosition = landscapePosition)) },
                        onReset = { landscapePosition = 0f; onChange(settings.copy(landscapePosition = 0f)) },
                    )
                } else {
                    SettingsSlider(
                        title = stringResource(R.string.slider_portrait_position),
                        value = (portraitPosition + 1f) / 2f,
                        onValueChange = { portraitPosition = it * 2f - 1f },
                        onValueChangeFinished = { onChange(settings.copy(portraitPosition = portraitPosition)) },
                        onReset = { portraitPosition = 0f; onChange(settings.copy(portraitPosition = 0f)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun OptionPopupValue(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = text,
            style = Ios27Tokens.Type.Body,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
        Ios27IndicatorGlyph(
            variant = Ios27IndicatorVariant.PopupMenu,
            color = color,
        )
    }
}

@Composable
internal fun OptionPopupRow(
    title: String,
    valueText: String,
    hideValue: Boolean = false,
    onAnchorRect: (Rect) -> Unit,
    onAnchorView: (View) -> Unit,
    onAnchorViewRelease: (View) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalIos27PageColors.current
    val nativeSession = LocalSettingsAppearance.current.native
    Ios27ListRow(
        title = title,
        disclosure = false,
        onClick = onClick,
        trailing = {
            Box(
                modifier = Modifier.onGloballyPositioned { onAnchorRect(it.boundsInWindow()) },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.runtime.key(nativeSession) {
                    AndroidView(
                        factory = { View(nativeSession?.context ?: it) },
                        modifier = Modifier.matchParentSize(),
                        update = onAnchorView,
                        onRelease = onAnchorViewRelease,
                    )
                }
                OptionPopupValue(
                    text = valueText,
                    color = colors.secondaryLabel,
                    modifier = Modifier.graphicsLayer { alpha = if (hideValue) 0f else 1f },
                )
            }
        },
    )
}

@Composable
internal fun MaterialPopupValue(selected: MaterialStyle, color: Color, modifier: Modifier = Modifier) {
    OptionPopupValue(text = selected.title, color = color, modifier = modifier)
}

@Composable
internal fun MaterialPopupRow(
    selected: MaterialStyle,
    hideValue: Boolean = false,
    onAnchorRect: (Rect) -> Unit,
    onAnchorView: (View) -> Unit,
    onAnchorViewRelease: (View) -> Unit,
    onClick: () -> Unit,
) {
    OptionPopupRow(
        title = stringResource(R.string.row_material),
        valueText = selected.title,
        hideValue = hideValue,
        onAnchorRect = onAnchorRect,
        onAnchorView = onAnchorView,
        onAnchorViewRelease = onAnchorViewRelease,
        onClick = onClick,
    )
}

@Composable
internal fun SettingsSlider(
    title: String,
    value: Float,
    defaultValue: Float = 0.5f,
    canReset: Boolean = value != defaultValue,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = LocalIos27PageColors.current
    Column(verticalArrangement = Arrangement.spacedBy((-8).dp)) {
        Ios27ListRow(title = title, trailing = {
            Text(
                text = stringResource(if (!canReset) R.string.slider_default else R.string.slider_reset),
                style = Ios27Tokens.Type.Body,
                color = if (!canReset) colors.secondaryLabel else colors.accent,
                modifier = Modifier.ios27PressedClickable(
                    shape = RectangleShape,
                    enabled = canReset,
                    onClick = onReset,
                ),
            )
        })
        if (LocalSettingsAppearance.current.native != null) {
            NativeSettingsSlider(title, value, onValueChange, onValueChangeFinished)
        } else {
            val backdrop = if (colors.group.alpha < 1f) null else rememberCanvasBackdrop { drawRect(colors.group) }
            GlassSlider(
                value = value,
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Ios27Tokens.RowPadding.dp)
                    .heightIn(min = Ios27Tokens.RowHeight.dp)
                    .semantics { contentDescription = title },
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )
        }
    }
}

@Composable
internal fun <T> SettingsListRows(
    items: List<T>,
    showSeparator: (Int) -> Boolean = { true },
    row: @Composable (T) -> Unit,
) {
    val separator = LocalIos27PageColors.current.separator
    // Keep framework row geometry and first/last corner masks. Center the 2dp
    // divider on the shared row edge instead of painting it inside the next row.
    Ios27ListRows(items.withIndex().toList(), showSeparator = { false }) { (index, item) ->
        Box(Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            if (index > 0 && showSeparator(index)) {
                val inset = Ios27Tokens.SeparatorInset.dp.toPx()
                val thickness = Ios27Tokens.SeparatorRenderHeight.dp.toPx()
                drawRect(
                    separator,
                    topLeft = Offset(inset, -thickness / 2f),
                    size = Size((size.width - 2f * inset).coerceAtLeast(0f), thickness),
                )
            }
        }) {
            row(item)
        }
    }
}

@Composable
internal fun SettingSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = LocalIos27PageColors.current
    if (LocalSettingsAppearance.current.native != null) {
        val view = LocalView.current
        Ios27ListRow(
            title,
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onCheckedChange(!checked)
            },
            disclosure = false,
            trailing = { NativeSettingsSwitch(title, checked, onCheckedChange, interactive = false) },
        )
        return
    }
    val backdrop = if (colors.group.alpha < 1f) null else rememberCanvasBackdrop { drawRect(colors.group) }
    val light = colors.page != Ios27Tokens.PageDark
    Ios27ListRow(title, trailing = {
        GlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            backdrop = backdrop,
            darkTheme = !light,
            modifier = Modifier.semantics { contentDescription = title },
        )
    })
}

@Composable
internal fun SettingSwitchDetailRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val colors = LocalIos27PageColors.current
    val native = LocalSettingsAppearance.current.native != null
    val view = LocalView.current
    val backdrop = if (native || colors.group.alpha < 1f) null else rememberCanvasBackdrop { drawRect(colors.group) }
    val light = colors.page != Ios27Tokens.PageDark
    val togglePadInteraction = remember { MutableInteractionSource() }
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Row(
                modifier = Modifier
                    .ios27PressedClickable(
                        shape = RectangleShape,
                        role = Role.Button,
                        onClick = onClick,
                    )
                    .padding(
                        start = Ios27Tokens.RowPadding.dp,
                        end = 10.dp,
                        top = Ios27Tokens.RowVerticalPadding.dp,
                        bottom = Ios27Tokens.RowVerticalPadding.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = colors.label,
                    style = LocalIos27ListTypography.current.title,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Ios27Tokens.TrailingGap.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.secondaryLabel,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(colors.separator),
            )
            if (native) {
                Box(
                    modifier = Modifier
                        .toggleable(
                            value = checked,
                            interactionSource = togglePadInteraction,
                            indication = null,
                            role = Role.Switch,
                            onValueChange = { next ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onCheckedChange(next)
                            },
                        )
                        .semantics { contentDescription = title }
                        .padding(
                            start = 10.dp,
                            end = Ios27Tokens.RowPadding.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    NativeSettingsSwitch(title, checked, onCheckedChange, interactive = false)
                }
            } else {
                Box(
                    modifier = Modifier
                        .clickable(
                            interactionSource = togglePadInteraction,
                            indication = null,
                            role = null,
                            onClick = { onCheckedChange(!checked) },
                        )
                        .clearAndSetSemantics {},
                )
                Box(
                    modifier = Modifier.padding(
                        start = 10.dp,
                        end = Ios27Tokens.RowPadding.dp,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSwitch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        backdrop = backdrop,
                        darkTheme = !light,
                        modifier = Modifier.semantics { contentDescription = title },
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val minRowHeightPx = Ios27Tokens.RowHeight.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val dividerPlaceable = measurables[1].measure(loose)
        val switchConstraints = if (native) {
            loose.copy(minHeight = minRowHeightPx.coerceAtMost(constraints.maxHeight))
        } else {
            loose
        }
        val switchMeasure = measurables[if (native) 2 else 3].measure(switchConstraints)
        val rightWidth = switchMeasure.width
        val leftMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - dividerPlaceable.width - rightWidth).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val leftMinHeight = maxOf(minRowHeightPx, switchMeasure.height, dividerPlaceable.height, constraints.minHeight)
            .coerceAtMost(constraints.maxHeight)
        val leftPlaceable = measurables[0].measure(
            loose.copy(
                minWidth = if (constraints.hasBoundedWidth) leftMaxWidth else 0,
                maxWidth = leftMaxWidth,
                minHeight = leftMinHeight,
            ),
        )
        val rowWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            leftPlaceable.width + dividerPlaceable.width + rightWidth
        }
        val rowHeight = maxOf(minRowHeightPx, leftPlaceable.height, switchMeasure.height, dividerPlaceable.height)
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        val dividerX = leftPlaceable.width
        val switchX = dividerX + dividerPlaceable.width
        if (native) {
            layout(rowWidth, rowHeight) {
                leftPlaceable.placeRelative(0, (rowHeight - leftPlaceable.height) / 2)
                dividerPlaceable.placeRelative(dividerX, (rowHeight - dividerPlaceable.height) / 2)
                switchMeasure.placeRelative(switchX, (rowHeight - switchMeasure.height) / 2)
            }
        } else {
            val rightTapPadPlaceable = measurables[2].measure(Constraints.fixed(rightWidth, rowHeight))
            layout(rowWidth, rowHeight) {
                leftPlaceable.placeRelative(0, (rowHeight - leftPlaceable.height) / 2)
                dividerPlaceable.placeRelative(dividerX, (rowHeight - dividerPlaceable.height) / 2)
                rightTapPadPlaceable.placeRelative(switchX, 0)
                switchMeasure.placeRelative(switchX, (rowHeight - switchMeasure.height) / 2)
            }
        }
    }
}

@Composable
internal fun SettingsConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmText: String,
    destructive: Boolean,
    dark: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelText = stringResource(R.string.dialog_cancel)
    if (LocalSettingsAppearance.current.native != null) {
        CouiAlertDialog(
            visible = visible,
            title = title,
            message = message,
            onDismissRequest = onDismiss,
            positiveText = confirmText,
            onPositiveClick = {
                onDismiss()
                onConfirm()
            },
            negativeText = cancelText,
            onNegativeClick = onDismiss,
            blurBackground = true,
        )
        return
    }
    val colors = LocalIos27PageColors.current
    GlassBackdropProvider(backdrop) {
        GlassDialog(
            visible = visible,
            dark = dark,
            title = title,
            onDismissRequest = onDismiss,
            destructive = destructive,
            actions = listOf(
                GlassDialogAction(cancelText, onClick = onDismiss),
                GlassDialogAction(confirmText, onClick = {
                    onDismiss()
                    onConfirm()
                }),
            ),
        ) {
            Text(
                text = message,
                style = Ios27Tokens.Type.Body,
                color = colors.secondaryLabel,
            )
        }
    }
}
