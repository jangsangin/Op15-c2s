package dev.glass.soundbar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class ParkSection(
    @DrawableRes val image: Int,
    val aspect: Float,
    @StringRes val title: Int,
    @StringRes val body: Int,
    @StringRes val subtitle: Int? = null,
)

private val sections = listOf(
    ParkSection(
        R.drawable.park_hero, 1164f / 1020f, R.string.liquid_glass_preview_headline,
        R.string.liquid_glass_preview_body, R.string.liquid_glass_preview_subtitle,
    ),
    ParkSection(
        R.drawable.park_architecture, 1060f / 709f,
        R.string.liquid_glass_preview_architecture, R.string.liquid_glass_preview_architecture_body,
    ),
    ParkSection(
        R.drawable.park_pond, 1060f / 707f,
        R.string.liquid_glass_preview_pond, R.string.liquid_glass_preview_pond_body,
    ),
    ParkSection(
        R.drawable.park_rainbow, 1060f / 1183f,
        R.string.liquid_glass_preview_rainbow, R.string.liquid_glass_preview_rainbow_body,
    ),
)

// Sample broad bands once at decode time. Scrolling only reads the table, never the GPU layer.
private class ParkPhoto(bitmap: Bitmap) {
    val image = bitmap.asImageBitmap()
    val bands = FloatArray(64) { row ->
        var sum = 0f
        for (column in 0 until 24) {
            val pixel = Color(bitmap.getPixel(
                (2 * column + 1) * bitmap.width / 48,
                (2 * row + 1) * bitmap.height / 128,
            ))
            sum += 0.2126f * pixel.red + 0.7152f * pixel.green + 0.0722f * pixel.blue
        }
        sum / 24
    }
}

internal class ParkPhotoFields {
    private data class Field(val top: Float, val height: Int, val bands: FloatArray)
    private val fields = mutableStateMapOf<Int, Field>()

    fun place(id: Int, top: Float, height: Int, bands: FloatArray) {
        fields[id] = Field(top, height, bands)
    }

    fun remove(id: Int) {
        fields.remove(id)
    }

    @Composable
    fun lumaUnderControls(scroll: ScrollState, pull: ParkPreviewPull, inset: Dp, height: Dp, paper: Float): Float {
        val density = LocalDensity.current
        val luma by remember(scroll, pull, density, inset, height, paper) {
            val bottomInset = with(density) { inset.toPx() }
            val buttonHeight = with(density) { height.toPx() }
            derivedStateOf {
                val bottom = scroll.value + scroll.viewportSize - bottomInset - pull.offset
                var sum = 0f
                for (i in 0 until 12) {
                    val y = bottom - (i + 0.5f) * buttonHeight / 12
                    val field = fields.values.firstOrNull { y >= it.top && y < it.top + it.height }
                    sum += if (field == null) paper else {
                        val index = ((y - field.top) * field.bands.size / field.height).toInt()
                        field.bands[index.coerceAtMost(field.bands.lastIndex)]
                    }
                }
                sum / 12
            }
        }
        return luma
    }
}

@Composable
private fun ParkImage(
    @DrawableRes resource: Int,
    photos: ParkPhotoFields,
    frame: Modifier,
    inset: Boolean = false,
    onReady: (() -> Unit)? = null,
) {
    val resources = LocalContext.current.resources
    val photo by produceState<ParkPhoto?>(null, resources, resource) {
        value = withContext(Dispatchers.Default) {
            BitmapFactory.decodeResource(resources, resource)?.let(::ParkPhoto)
        }
    }
    val loaded = photo
    if (loaded == null) {
        Spacer(frame)
        return
    }
    DisposableEffect(photos, resource) {
        onReady?.invoke()
        onDispose { photos.remove(resource) }
    }
    val mask = if (inset) Modifier.clip(RoundedCornerShape(21.dp)) else Modifier
    Image(
        bitmap = loaded.image,
        contentDescription = null,
        modifier = frame.onPlaced { coordinates ->
            photos.place(resource, coordinates.positionInParent().y, coordinates.size.height, loaded.bands)
        }.then(mask),
        contentScale = ContentScale.Crop,
    )
}

@Composable
internal fun ParkPreviewArticle(
    dark: Boolean,
    photos: ParkPhotoFields,
    scroll: ScrollState,
    pull: ParkPreviewPull,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val ink = if (dark) Color(0xFFF2F2F7) else Color.Black
    val margin = 15.dp
    val revealed = pull.revealStart != null
    Box(modifier.nestedScroll(pull).verticalScroll(scroll, flingBehavior = pull, overscrollEffect = null)) {
        // Keep photo coordinates relative to the article, independent of the viewport offset.
        Column(Modifier.fillMaxWidth().offset { IntOffset(0, pull.offset.roundToInt()) }) {
            for (section in sections) {
                val hero = section.subtitle != null
                val frame = Modifier.fillMaxWidth()
                    .padding(horizontal = if (hero) 0.dp else margin)
                    .aspectRatio(section.aspect)
                ParkImage(section.image, photos, frame, inset = !hero)
                Column(Modifier.padding(horizontal = margin).padding(top = 22.dp)) {
                    Text(
                        stringResource(section.title), color = ink, fontWeight = FontWeight.Bold,
                        fontSize = if (hero) 25.sp else 18.sp,
                        lineHeight = if (hero) 34.sp else 24.sp,
                    )
                    section.subtitle?.let {
                        Text(
                            stringResource(it), fontSize = 25.sp, lineHeight = 34.sp,
                            color = if (dark) Color(0xFF98989D) else Color(0xFF6E6B69),
                        )
                    }
                    Spacer(Modifier.height(if (hero) 10.dp else 8.dp))
                    Text(stringResource(section.body), color = ink, fontSize = 15.sp, lineHeight = 21.sp)
                }
                if (section != sections.last()) Spacer(Modifier.height(21.dp))
            }
            if (revealed) {
                Spacer(Modifier.height(14.dp))
                ParkImage(
                    R.drawable.park_moof, photos, Modifier.fillMaxWidth().aspectRatio(1f),
                    onReady = pull::onPhotoReady,
                )
            } else {
                Spacer(Modifier.height(bottomPadding))
            }
        }
    }
}

// Both displacement and Apple-style blue-to-coral gradient travel across the same continuous text mask.
private const val MOOF_WAVE = """
    uniform shader content;
    uniform float progress;
    uniform float widthPx;
    uniform float amplitude;
    uniform float brightness;

    float3 moofPalette(float t) {
        float3 c0 = float3(0.24, 0.51, 0.96);
        float3 c1 = float3(0.41, 0.28, 0.84);
        float3 c2 = float3(0.74, 0.22, 0.64);
        float3 c3 = float3(0.91, 0.27, 0.44);
        float3 c4 = float3(0.95, 0.46, 0.29);
        float3 a = mix(c0, c1, smoothstep(0.00, 0.28, t));
        float3 b = mix(a, c2, smoothstep(0.28, 0.56, t));
        float3 c = mix(b, c3, smoothstep(0.56, 0.78, t));
        return mix(c, c4, smoothstep(0.78, 1.00, t));
    }

    half4 main(float2 p) {
        float x = clamp(p.x / widthPx, 0.0, 1.0);
        float phase = clamp((progress - 0.29 * x) / 0.71, 0.0, 1.0);
        float crest = sin(3.14159265 * phase);
        float4 glyph = float4(content.eval(p + float2(0.0, amplitude * crest * crest)));
        float band = clamp(x + (progress - 0.5) * 0.35, 0.0, 1.0);
        float3 rgb = moofPalette(band) * brightness;
        float amount = smoothstep(0.0, 0.24, phase) * (1.0 - smoothstep(0.76, 1.0, phase));
        return half4(mix(glyph.rgb, rgb * glyph.a, amount), glyph.a);
    }
"""

@Composable
internal fun MoofLabel(label: String, revealed: Boolean, foreground: Color) {
    val sweep = remember { Animatable(0f) }
    val wave = remember { RuntimeShader(MOOF_WAVE) }
    LaunchedEffect(revealed) {
        if (revealed) sweep.animateTo(1f, tween(760, easing = LinearEasing))
    }
    Text(
        text = label,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = foreground,
        maxLines = 1,
        modifier = Modifier.graphicsLayer {
            val t = sweep.value
            renderEffect = if (t > 0f && t < 1f && size.width > 0f) {
                wave.setFloatUniform("progress", t)
                wave.setFloatUniform("widthPx", size.width)
                wave.setFloatUniform("amplitude", 6.dp.toPx())
                wave.setFloatUniform("brightness", if (foreground.red > 0.5f) 1f else 0.88f)
                RenderEffect.createRuntimeShaderEffect(wave, "content").asComposeRenderEffect()
            } else null
        }.padding(vertical = 7.dp),
    )
}

@Composable
internal fun ParkScrollIndicator(scroll: ScrollState, pull: ParkPreviewPull, dark: Boolean) {
    val visible = scroll.isScrollInProgress
    val opacity = animateFloatAsState(
        if (visible) 0.36f else 0f,
        animationSpec = if (visible) tween(70) else tween(200, delayMillis = 250),
        label = "Park scroll indicator",
    )
    Canvas(Modifier.fillMaxSize()) {
        if (opacity.value <= 0f || scroll.maxValue <= 0) return@Canvas
        val inset = 28.dp.toPx()
        val track = size.height - 2 * inset
        if (track <= 0f) return@Canvas
        val normal = track * scroll.viewportSize / (scroll.viewportSize + scroll.maxValue.toFloat())
        val length = (normal - kotlin.math.abs(pull.offset)).coerceAtLeast(4.dp.toPx())
        val top = inset + (track - length) * scroll.value / scroll.maxValue
        val x = size.width - 4.dp.toPx()
        drawLine(
            color = (if (dark) Color.White else Color.Black).copy(alpha = opacity.value),
            start = Offset(x, top), end = Offset(x, top + length),
            strokeWidth = 2.8.dp.toPx(), cap = StrokeCap.Round,
        )
    }
}
