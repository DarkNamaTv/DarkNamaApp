package com.dark.darknama.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dark.darknama.utils.DeviceUtils

/**
 * Liqueed design language (https://github.com/Magickamy/Liqueed), ported into DarkNama.
 *
 * One shared glass material: a translucent diagonal fill, a soft vertical sheen and a bright,
 * light-catching rim, with a gentle shadow underneath. Content always stays crisp above the glass.
 * Like Liqueed without a backdrop provider, this is the fallback material (no live refraction).
 */
@Immutable
data class LiqueedTokens(
    val tint: Color = Color(0xFFB9D7FF),
    val highlight: Color = Color.White,
    val edge: Color = Color.White.copy(alpha = 0.58f),
    val shadow: Color = Color(0xFF07152D).copy(alpha = 0.32f),
    val radius: Dp = 28.dp,
    val blurStrength: Float = 0.22f,
    val refractionStrength: Float = 0.35f,
    val borderWidth: Dp = 1.dp,
    val surfaceAlpha: Float = 0.20f,
    val elevation: Dp = 16.dp,
    /** False for small or image-covered surfaces (cards, chips) that gain nothing from sampling. */
    val sampleBackdrop: Boolean = true
) {
    init {
        require(blurStrength in 0f..1f) { "blurStrength must be in 0..1" }
        require(refractionStrength in 0f..1f) { "refractionStrength must be in 0..1" }
        require(surfaceAlpha in 0f..1f) { "surfaceAlpha must be in 0..1" }
    }
}

/** Liqueed's presets (same values as the library) plus the sizes DarkNama's small controls use. */
object Liqueed {
    val Default = LiqueedTokens()
    val Clear = LiqueedTokens(blurStrength = 0.08f, surfaceAlpha = 0.12f)
    val Frosted = LiqueedTokens(blurStrength = 0.30f, surfaceAlpha = 0.26f)
    val Aurora = LiqueedTokens(
        tint = Color(0xFFB7A7FF), highlight = Color(0xFFFFE6F5),
        edge = Color(0xFFDCEBFF).copy(alpha = 0.72f), refractionStrength = 0.52f, surfaceAlpha = 0.22f)
    val Smoke = LiqueedTokens(tint = Color(0xFF17243A), surfaceAlpha = 0.38f)

    /** Small controls: lower shadow, same material. */
    val Control = Default.copy(elevation = 8.dp)
    /** Cards inside scrolling rows: clear glass, light shadow. */
    val Card = Clear.copy(surfaceAlpha = 0.14f, elevation = 10.dp, sampleBackdrop = false)
    /** A tinted glass pill, for selected states. */
    fun accent(color: Color, alpha: Float = 0.50f) =
        Default.copy(tint = color, surfaceAlpha = alpha, elevation = 0.dp, sampleBackdrop = false)

    val CapsuleShape = RoundedCornerShape(50)
}

/**
 * The Liqueed glass surface. By default the glass sits *under* the content (buttons, bars,
 * weather card). Set [overContent] when the content is an image (slider, posters): the glass is
 * then laid *over* it as a light veil, so the artwork shows through.
 *
 * Tokens are first adjusted by the user's Liqueed settings ([LiqueedSettings]). When the backdrop
 * provider is connected, the surface replays the wallpaper behind it, blurred (Android 12+) and
 * bent at the rim by the refraction shader (Android 13+); otherwise it uses the plain glass material.
 * Shadows are skipped on TV, like the rest of DarkNama's glass.
 */
@Composable
fun Modifier.liqueedSurface(
    shape: Shape = RoundedCornerShape(28.dp),
    tokens: LiqueedTokens = Liqueed.Default,
    shadow: Boolean = true,
    overContent: Boolean = false
): Modifier {
    val isTv = DeviceUtils.isTv(LocalContext.current)
    val params = LiqueedSettings.params
    val t = remember(tokens, params) { LiqueedSettings.resolve(tokens, params) }
    val backdrop = if (!overContent && t.sampleBackdrop) LocalLiqueedBackdrop.current else null
    // A dialog is its own window: its coordinates do not line up with the backdrop, so it falls back.
    val sampling = backdrop != null && backdrop.view === LocalView.current &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (t.blurStrength > 0f || t.refractionStrength > 0f)
    val surfacePosition = remember { mutableStateOf(Offset.Zero) }
    val renderLayer = if (sampling) rememberGraphicsLayer() else null

    val tracked = if (sampling) this.onGloballyPositioned { surfacePosition.value = it.positionInRoot() } else this
    val lifted = if (shadow && !isTv && t.elevation > 0.dp)
        tracked.shadow(t.elevation, shape, ambientColor = t.shadow, spotColor = t.shadow)
    else tracked
    return lifted.clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = when (outline) {
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Generic -> outline.path
        }
        val cornerPx = (if (outline is Outline.Rounded) outline.roundRect.topLeftCornerRadius.x else 0f)
            .coerceAtMost(minOf(size.width, size.height) * 0.5f)
        val tintAlpha = (t.surfaceAlpha + t.blurStrength * 0.12f).coerceIn(0f, 1f)
        val edgeAlpha = (0.34f + t.refractionStrength * 0.24f).coerceIn(0f, 1f)
        val fill = Brush.linearGradient(
            0.0f to t.highlight.copy(alpha = 0.30f),
            0.22f to t.tint.copy(alpha = tintAlpha),
            0.68f to t.tint.copy(alpha = (tintAlpha * 0.62f).coerceIn(0f, 1f)),
            1.0f to Color.White.copy(alpha = 0.075f))
        val sheen = Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.16f),
            0.14f to Color.White.copy(alpha = 0.035f),
            0.52f to Color.Transparent,
            1.0f to t.shadow.copy(alpha = 0.18f))
        val rim = Brush.linearGradient(listOf(
            t.highlight.copy(alpha = 0.94f), t.edge.copy(alpha = edgeAlpha),
            Color.White.copy(alpha = 0.20f), t.highlight.copy(alpha = 0.58f)))
        // The outline is clipped to the shape, so a stroke twice as wide leaves exactly one border width inside.
        val rimStroke = Stroke(width = t.borderWidth.toPx() * 2f)
        val veil = if (overContent) 0.55f else 1f

        // Backdrop pipeline (only while connected): blur, plus edge refraction on Android 13+.
        val blurPx = t.blurStrength * 24.dp.toPx()
        val refractionPx = t.refractionStrength * 22f
        val pad = ceil(blurPx * 2f + refractionPx + 4f).toInt()
        val refraction = if (sampling && refractionPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            LiqueedRefraction(blurPx) else null
        val blurEffect = if (sampling && refraction == null && blurPx > 0f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null

        onDrawWithContent {
            if (renderLayer != null && backdrop != null) {
                val source = backdrop.layer
                if (source.size != IntSize.Zero) {
                    // A per-surface layer just a little bigger than the surface keeps the blur cheap.
                    val width = size.width.roundToInt() + pad * 2
                    val height = size.height.roundToInt() + pad * 2
                    val surfaceInBackdrop = surfacePosition.value - backdrop.position
                    renderLayer.record(this, layoutDirection, IntSize(width, height)) {
                        translate(left = pad - surfaceInBackdrop.x, top = pad - surfaceInBackdrop.y) {
                            drawLayer(source)
                        }
                    }
                    renderLayer.topLeft = IntOffset(-pad, -pad)
                    if (refraction != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        refraction.update(pad.toFloat(), pad.toFloat(), size.width, size.height,
                            cornerPx, refractionPx, (cornerPx * 0.72f).coerceAtLeast(10f))
                        renderLayer.renderEffect = refraction.effect
                    } else {
                        renderLayer.renderEffect = blurEffect
                    }
                    drawLayer(renderLayer)
                }
            }
            if (!overContent) {
                drawPath(path, brush = fill)
                drawPath(path, brush = sheen)
            }
            drawContent()
            if (overContent) {
                drawPath(path, brush = fill, alpha = veil)
                drawPath(path, brush = sheen)
            }
            drawPath(path, brush = rim, style = rimStroke)
        }
    }
}
