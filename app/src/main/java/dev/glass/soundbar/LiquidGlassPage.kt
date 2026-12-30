package dev.glass.soundbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquidglass.GlassButton
import dev.liquidglass.GlassButtonGroup
import dev.liquidglass.GlassSlider
import dev.liquidglass.backdrop.backdrops.layerBackdrop
import dev.liquidglass.backdrop.backdrops.rememberCanvasBackdrop
import dev.liquidglass.backdrop.backdrops.rememberLayerBackdrop
import dev.liquidglass.catalog.components.LocalSliderFillToEnd
import dev.liquidglass.coui.CouiToolbar
import dev.liquidglass.ios27.Ios27AndroidDesignBehavior
import dev.liquidglass.ios27.Ios27ListRow
import dev.liquidglass.ios27.Ios27ListSection
import dev.liquidglass.ios27.Ios27PageContent
import dev.liquidglass.ios27.Ios27Tokens
import dev.liquidglass.ios27.LocalIos27PageColors
import kotlinx.coroutines.awaitCancellation
import kotlin.math.abs

/**
 * iOS 27 Liquid Glass appearance page with user-scrollable editorial preview
 * and 3-stop Clear / Balanced / Tinted slider.
 */
@Composable
internal fun LiquidGlassPage(
    dark: Boolean,
    target: LiquidGlassConfigTarget = LiquidGlassConfigTarget.HOOK,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalIos27PageColors.current
    val native = LocalSettingsAppearance.current.native != null
    val systemDensity = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val scrollState = rememberScrollState()
    val pageBackdrop = if (native) null else rememberLayerBackdrop { drawRect(colors.page); drawContent() }

    var settings by remember(target) { mutableStateOf(AppAppearance.readLiquidGlassTarget(context, target)) }
    var tintLevel by remember(target) {
        mutableFloatStateOf(settings.shadeOverlayOpacity.coerceIn(0f, 1f))
    }
    var hasOverride by remember(target) {
        mutableStateOf(AppAppearance.hasFeatureOverride(context, target))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, target) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val refreshed = AppAppearance.readLiquidGlassTarget(context, target)
                settings = refreshed
                tintLevel = refreshed.shadeOverlayOpacity.coerceIn(0f, 1f)
                hasOverride = AppAppearance.hasFeatureOverride(context, target)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var lastDetent by remember { mutableStateOf<Float?>(null) }
    val view = LocalView.current
    val activeOptical = remember(settings) { settings.effectiveOpticalParams(settings.glassStyle) }
    val tintSliderLockedByCustom = activeOptical.overridesOuterTintSlider

    fun applySliderChange(raw: Float) {
        if (tintSliderLockedByCustom) return
        val next = LiquidGlassParams.magneticDragIos27TintLevel(raw)
        val detent = when {
            next == 0.5f -> 0.5f
            next <= LiquidGlassParams.IOS27_LEFT_EDGE_DOT -> 0f
            next >= LiquidGlassParams.IOS27_RIGHT_EDGE_DOT -> 1f
            else -> null
        }
        if (detent != null && detent != lastDetent) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        lastDetent = detent
        tintLevel = next
    }

    fun persistTintLevel(value: Float) {
        if (tintSliderLockedByCustom) return
        val snapped = LiquidGlassParams.releaseSnapIos27TintLevel(value)
        tintLevel = snapped
        val updated = settings.withOuterTintLevel(snapped)
        settings = updated
        AppAppearance.saveLiquidGlassTarget(context, target, updated)
        if (target.feature != null) {
            hasOverride = true
        }
    }

    val title = stringResource(R.string.liquid_glass_page_title)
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
                        Spacer(Modifier.height(14.dp))
                        CompositionLocalProvider(
                            dev.liquidglass.backdrop.LocalBackdropSaturation provides activeOptical.effectiveSaturation,
                        ) {
                            LiquidGlassPreviewCard(
                                optics = InAppGlassOpticalState(
                                    settings.glassStyle, activeOptical, tintLevel, settings.shadeGlassWhiteVeil,
                                    density = LocalDensity.current.density,
                                ),
                                dark = dark,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        LiquidGlassTintSliderCard(
                            value = tintLevel,
                            enabled = !tintSliderLockedByCustom,
                            dark = dark,
                            onValueChange = ::applySliderChange,
                            onValueChangeFinished = { persistTintLevel(tintLevel) },
                            onSelectStop = { stop ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                lastDetent = stop
                                persistTintLevel(stop)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(
                                when {
                                    activeOptical.customBlur && activeOptical.customTint ->
                                        R.string.liquid_glass_tint_disabled_by_both
                                    activeOptical.customBlur -> R.string.liquid_glass_tint_disabled_by_blur
                                    activeOptical.customTint -> R.string.liquid_glass_tint_disabled_by_custom
                                    else -> R.string.liquid_glass_tint_caption
                                },
                            ),
                            color = colors.secondaryLabel,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(Modifier.height(22.dp))
                        val styleLabel = stringResource(R.string.liquid_glass_custom_style_ios27)
                        val presetLabel = settings.activeOpticalPresetLabel(
                            style = settings.glassStyle,
                            defaultLabel = stringResource(R.string.liquid_glass_preset_default),
                            customLabel = stringResource(R.string.liquid_glass_preset_custom),
                        )
                        val actionRows = buildList {
                            add(0)
                            if (target.feature != null && hasOverride) add(1)
                        }
                        Ios27ListSection {
                            SettingsListRows(actionRows) { idx ->
                                when (idx) {
                                    0 -> Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_custom_title),
                                        detail = "$styleLabel · $presetLabel",
                                        onClick = {
                                            context.startActivity(LiquidGlassCustomActivity.createIntent(context, target))
                                        },
                                    )
                                    else -> Ios27ListRow(
                                        title = stringResource(R.string.liquid_glass_reset_to_global),
                                        onClick = {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            val refreshed = AppAppearance.resetFeatureOverride(context, target)
                                            settings = refreshed
                                            tintLevel = refreshed.shadeOverlayOpacity.coerceIn(0f, 1f)
                                            hasOverride = false
                                        },
                                    )
                                }
                            }
                        }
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
            }
        }
    }
}

@Composable
private fun LiquidGlassPreviewCard(
    optics: InAppGlassOpticalState,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(11)
    val cardSurface = if (dark) Color(0xFF1F1B18) else Color(0xFFD6D3CF)
    val previewScroll = rememberScrollState()
    val pull = rememberParkPreviewPull(previewScroll)
    val controlHeight = 46.dp
    val controlsInset = 19.dp
    val previewBackdrop = rememberLayerBackdrop {
        drawRect(cardSurface)
        drawContent()
    }
    val photos = remember { ParkPhotoFields() }
    val lightGlass = !dark && optics.style == LiquidGlassStyle.IOS27 && optics.whiteVeil
    val previewStyle = optics.previewGroupStyle()
    val backdropLuma = if (lightGlass && !optics.params.customTint) {
        photos.lumaUnderControls(previewScroll, pull, controlsInset, controlHeight, cardSurface.green)
    } else 1f
    val glassSurfaceColor = optics.surfaceColor(dark, backdropLuma)
    val controlFg = when {
        dark -> Color(0xFFF2F2F7)
        lightGlass -> Color.Black
        else -> Color(0xFF1C1C1E)
    }
    val placeholderColor = when {
        dark -> Color(0xFFAEAEB2)
        lightGlass -> Color.Black.copy(alpha = 0.51f)
        else -> Color(0xFF5A5A5E)
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(cardShape),
    ) {
        ParkPreviewArticle(
            dark = dark,
            photos = photos,
            scroll = previewScroll,
            pull = pull,
            bottomPadding = controlsInset + controlHeight + 25.dp,
            modifier = Modifier
                .fillMaxSize()
                .background(cardSurface)
                .layerBackdrop(previewBackdrop),
        )
        ParkScrollIndicator(previewScroll, pull, dark)

        // Floating Liquid Glass controls over the preview backdrop.
        GlassButtonGroup(
            backdrop = previewBackdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 21.dp, end = 18.dp, bottom = controlsInset),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(
                    onClick = {},
                    modifier = Modifier.size(controlHeight),
                    height = controlHeight,
                    style = previewStyle,
                    surfaceColor = glassSurfaceColor,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    FilterLinesIcon(color = controlFg, modifier = Modifier.size(20.dp))
                }
                GlassButton(
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    height = controlHeight,
                    style = previewStyle,
                    surfaceColor = glassSurfaceColor,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = controlFg,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        if (pull.label.isEmpty()) {
                            Text(
                                text = stringResource(R.string.liquid_glass_preview_search),
                                color = placeholderColor,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal,
                            )
                        } else {
                            MoofLabel(pull.label, pull.revealStart != null, controlFg)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassTintSliderCard(
    value: Float,
    enabled: Boolean,
    dark: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onSelectStop: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalIos27PageColors.current
    val native = LocalSettingsAppearance.current.native != null
    val sliderLabel = stringResource(R.string.liquid_glass_page_title)
    val iconColor = colors.secondaryLabel
    val tickColor = if (colors.label.red < 0.5f) Color(0xFF9E9EA3) else Color(0xFF636366)
    val disabledGrey = if (dark) Color(0xFF636366) else Color(0xFFA8A8AD)

    Box(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(colors.group),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .alpha(if (enabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_liquid_glass_clear),
                contentDescription = stringResource(R.string.liquid_glass_mode_clear),
                tint = iconColor,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectStop(0f) },
                    ),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val dotY = size.height * 0.5f + 10.dp.toPx()
                    val dotRadius = 1.8.dp.toPx()
                    val xs = floatArrayOf(
                        size.width * LiquidGlassParams.IOS27_LEFT_EDGE_DOT,
                        size.width * 0.5f,
                        size.width * LiquidGlassParams.IOS27_RIGHT_EDGE_DOT,
                    )
                    for (x in xs) {
                        drawCircle(
                            color = tickColor,
                            radius = dotRadius,
                            center = Offset(x, dotY),
                        )
                    }
                }
                if (native) {
                    NativeSettingsSlider(
                        title = sliderLabel,
                        value = value,
                        enabled = enabled,
                        onChange = onValueChange,
                        onFinished = onValueChangeFinished,
                    )
                } else {
                    val backdrop = if (colors.group.alpha < 1f) null else rememberCanvasBackdrop {
                        drawRect(colors.group)
                    }
                    val sliderColors = if (enabled) MaterialTheme.colors else MaterialTheme.colors.copy(primary = disabledGrey)
                    val semantics = if (enabled) Modifier.semantics { contentDescription = sliderLabel }
                    else Modifier.clearAndSetSemantics {
                        contentDescription = sliderLabel
                        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                        disabled()
                    }
                    MaterialTheme(colors = sliderColors) {
                        CompositionLocalProvider(LocalSliderFillToEnd provides true) {
                            GlassSlider(
                                value = value,
                                backdrop = backdrop,
                                modifier = Modifier.fillMaxWidth().height(44.dp).then(semantics),
                                onValueChange = { if (enabled) onValueChange(it) },
                                onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                            )
                        }
                    }
                    if (!enabled) {
                        // GlassSlider has no enabled parameter. Hit-test this sibling instead of
                        // the thumb and track without consuming the parent's vertical scroll.
                        Box(Modifier.matchParentSize().pointerInput(Unit) { awaitCancellation() })
                    }
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_liquid_glass_tinted),
                contentDescription = stringResource(R.string.liquid_glass_mode_tinted),
                tint = iconColor,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectStop(1f) },
                    ),
            )
        }
    }
}

@Composable
private fun FilterLinesIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height
        val ys = floatArrayOf(h * 0.28f, h * 0.50f, h * 0.72f)
        val widths = floatArrayOf(w * 0.88f, w * 0.58f, w * 0.30f)
        for (i in 0..2) {
            val half = widths[i] * 0.5f
            drawLine(
                color = color,
                start = Offset(w * 0.5f - half, ys[i]),
                end = Offset(w * 0.5f + half, ys[i]),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}
