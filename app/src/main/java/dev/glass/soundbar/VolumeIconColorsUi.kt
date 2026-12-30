package dev.glass.soundbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquidglass.backdrop.Backdrop
import dev.liquidglass.ios27.*

@Composable
internal fun VolumeIconColorSection(
    settings: PanelSettings, onReset: () -> Unit, onSelect: (VolumeIconStream) -> Unit,
) {
    val colors = LocalIos27PageColors.current
    Ios27ListSection(title = stringResource(R.string.volume_icon_colors_title)) {
        // Reset belongs to the app settings; the framework picker has its original toolbar.
        SettingsListRows(VolumeIconStream.entries.toList() + listOf(null)) { stream ->
            if (stream == null) {
                Ios27ListRow(title = stringResource(R.string.volume_icon_colors_reset), onClick = onReset)
            } else {
                val color = stream.color(settings)
                val colorLabel = stringResource(
                    if (color == null) R.string.cd_color_system_default else R.string.cd_color_selected,
                )
                Ios27ListRow(title = stringResource(stream.titleRes), onClick = { onSelect(stream) }, trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (color == null) stringResource(R.string.color_system_default) else "#%08X".format(color),
                            color = colors.secondaryLabel, style = Ios27Tokens.Type.Body)
                        Box(Modifier.size(22.dp).background(color?.let(::Color) ?: colors.label, CircleShape)
                            .border(1.dp, colors.separator, CircleShape)
                            .semantics { contentDescription = colorLabel })
                    }
                })
            }
        }
    }
}

/** Only application state and the requested transition; all panel UI stays in the framework port. */
@Composable
internal fun VolumeIconColorPicker(
    visible: Boolean,
    stream: VolumeIconStream,
    initialColor: Int?,
    dark: Boolean,
    backdrop: Backdrop,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val seed = rememberSaveable { initialColor ?: 0xFFAF52DE.toInt() }
    var draft by rememberSaveable { mutableIntStateOf(seed) }
    var grid by rememberSaveable { mutableIntStateOf(initialColor?.let { colorPickerGridIndex(Color(it)) } ?: 75) }
    var swatch by rememberSaveable { mutableIntStateOf(if (initialColor == null) 6 else -1) }
    var opacity by rememberSaveable { mutableFloatStateOf(Color(seed).alpha) }
    val dismiss = {
        if (visible) {
            if (draft != seed) onSave(draft)
            onDismiss()
        }
    }
    Ios27ColorPickerDialog(
        visible = visible,
        file = "12740-35184.json", backdrop = backdrop, colors = LocalIos27PageColors.current, dark = dark,
        selectedGridIndex = grid, selectedSwatchIndex = swatch, opacity = opacity,
        onGridSelected = { if (visible) { grid = it; swatch = -1 } },
        onSwatchSelected = { if (visible) { swatch = it } },
        onOpacityChange = { if (visible) opacity = it },
        initialColor = initialColor?.let(::Color),
        onColorChange = { if (visible) draft = it.toArgb() },
        onDismiss = dismiss,
    )
}

@Composable
internal fun PercentageTextColorRow(
    title: String,
    color: Int?,
    defaultLabel: String,
    onClick: () -> Unit,
) {
    val colors = LocalIos27PageColors.current
    val previewColor = color?.let(::Color) ?: Color.White
    val colorLabel = if (color == null) defaultLabel else stringResource(R.string.cd_color_selected)
    Ios27ListRow(
        title = title,
        onClick = onClick,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (color == null) defaultLabel else "#%08X".format(color),
                    color = colors.secondaryLabel,
                    style = Ios27Tokens.Type.Body,
                )
                Box(
                    Modifier
                        .size(22.dp)
                        .background(previewColor, CircleShape)
                        .border(1.dp, colors.separator, CircleShape)
                        .semantics { contentDescription = colorLabel },
                )
            }
        },
    )
}

@Composable
internal fun PercentageTextColorPicker(
    visible: Boolean,
    initialColor: Int?,
    dark: Boolean,
    backdrop: Backdrop,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val seed = rememberSaveable { initialColor ?: 0xFFFFFFFF.toInt() }
    var draft by rememberSaveable { mutableIntStateOf(seed) }
    var grid by rememberSaveable { mutableIntStateOf(initialColor?.let { colorPickerGridIndex(Color(it)) } ?: 0) }
    var swatch by rememberSaveable { mutableIntStateOf(if (initialColor == null) 6 else -1) }
    var opacity by rememberSaveable { mutableFloatStateOf(Color(seed).alpha) }
    val dismiss = {
        if (visible) {
            if (draft != seed) onSave(draft)
            onDismiss()
        }
    }
    Ios27ColorPickerDialog(
        visible = visible,
        file = "12740-35184.json",
        backdrop = backdrop,
        colors = LocalIos27PageColors.current,
        dark = dark,
        selectedGridIndex = grid,
        selectedSwatchIndex = swatch,
        opacity = opacity,
        onGridSelected = { if (visible) { grid = it; swatch = -1 } },
        onSwatchSelected = { if (visible) { swatch = it } },
        onOpacityChange = { if (visible) opacity = it },
        initialColor = initialColor?.let(::Color),
        onColorChange = { if (visible) draft = it.toArgb() },
        onDismiss = dismiss,
    )
}
