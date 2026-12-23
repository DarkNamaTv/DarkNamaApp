package com.magickamy.liquid.ui.theme

import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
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
import com.magickamy.liquid.utils.DeviceUtils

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
    val chromaticAberration: Float = 0.10f,
    val opticalThickness: Float = 0.86f,
    val perimeterLensStrength: Float = 0.82f,
    val swirl: Float = 0f,
    val borderWidth: Dp = 1.dp,
    val surfaceAlpha: Float = 0.20f,
    val elevation: Dp = 16.dp,
    /** False for small or image-covered surfaces (cards, chips) that gain nothing from sampling. */
    val sampleBackdrop: Boolean = true
) {
    init {
        require(blurStrength in 0f..1f) { "blurStrength must be in 0..1" }
        require(refractionStrength in 0f..1f) { "refractionStrength must be in 0..1" }
        require(chromaticAberration in 0f..1f && opticalThickness in 0f..1f && perimeterLensStrength in 0f..1f && swirl in 0f..1f)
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
    val sampling = backdrop != null && backdrop.view === LocalView.current &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (t.blurStrength > 0f || t.refractionStrength > 0f)
    val surfacePosition = remember { mutableStateOf(Offset.Zero) }
    val renderLayer = if (sampling) rememberGraphicsLayer() else null
    val stageLayer = if (sampling) rememberGraphicsLayer() else null

    val tracked = if (sampling) this.onGloballyPositioned { surfacePosition.value = it.positionInRoot() } else this
    val lifted = if (shadow && !isTv && t.elevation > 0.dp)
        tracked.shadow(t.elevation, shape, ambientColor = t.shadow, spotColor = t.shadow)
    else tracked

    // Do not clip the modifier before recording the padded backdrop crop. An outer clip is
    // inherited by GraphicsLayer.record and removes the pixels outside the capsule silhouette,
    // which are exactly the pixels the convex lens must refract.
    return lifted.drawWithCache {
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
        val rimStroke = Stroke(width = t.borderWidth.toPx() * 2f)
        val veil = if (overContent) 0.55f else 1f

        val blurPx = t.blurStrength * 24.dp.toPx()
        val refractionPx = t.refractionStrength * minOf(size.width, size.height) * 0.24f
        val margin = ceil(maxOf(refractionPx, 2f) + blurPx * 3f + 4f).toInt()
        val paddedSize = IntSize(
            width = size.width.roundToInt() + margin * 2,
            height = size.height.roundToInt() + margin * 2,
        )
        val refraction = if (sampling && refractionPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            LiqueedRefraction(blurPx) else null
        val blurEffect = if (sampling && refraction == null && blurPx > 0f)
            BlurEffect(blurPx, blurPx, TileMode.Clamp) else null

        // A new effect is needed only when the sampled bounds change. Surfaces away from the
        // backdrop's edges keep the same bounds while scrolling, so the effect is reused.
        var lensBounds: Rect? = null
        var lensEffect: androidx.compose.ui.graphics.RenderEffect? = null

        onDrawWithContent {
            val contentScope = this
            if (renderLayer != null && stageLayer != null && backdrop != null) {
                val source = backdrop.layer
                val surfaceInBackdrop = surfacePosition.value - backdrop.position
                val outside = surfaceInBackdrop.x + size.width < 0f ||
                    surfaceInBackdrop.y + size.height < 0f ||
                    surfaceInBackdrop.x > source.size.width ||
                    surfaceInBackdrop.y > source.size.height
                if (source.size != IntSize.Zero && !outside) {
                    val backdropInLayer = Offset(
                        (margin - surfaceInBackdrop.x).roundToInt().toFloat(),
                        (margin - surfaceInBackdrop.y).roundToInt().toFloat(),
                    )
                    renderLayer.record(this, layoutDirection, paddedSize) {
                        translate(backdropInLayer.x, backdropInLayer.y) {
                            drawLayer(source)
                        }
                    }
                    renderLayer.topLeft = IntOffset.Zero

                    if (refraction != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val sampleMin = Offset(
                            maxOf(backdropInLayer.x, 0f) + 0.5f,
                            maxOf(backdropInLayer.y, 0f) + 0.5f,
                        )
                        val sampleMax = Offset(
                            minOf(backdropInLayer.x + source.size.width, paddedSize.width.toFloat()) - 0.5f,
                            minOf(backdropInLayer.y + source.size.height, paddedSize.height.toFloat()) - 0.5f,
                        )
                        val bounds = Rect(sampleMin, sampleMax)
                        if (lensEffect == null || bounds != lensBounds) {
                            lensBounds = bounds
                            lensEffect = refraction.createEffect(
                                originX = margin.toFloat(),
                                originY = margin.toFloat(),
                                width = size.width,
                                height = size.height,
                                cornerRadius = cornerPx,
                                refractionPx = refractionPx,
                                chromaticPx = (t.chromaticAberration * minOf(size.width, size.height) * 0.10f).coerceAtMost(2.5f),
                                opticalThickness = t.opticalThickness,
                                perimeterLens = t.perimeterLensStrength,
                                swirl = t.swirl,
                                edgeBandPx = (minOf(size.width, size.height) * 0.36f).coerceAtLeast(12f),
                                sampleMinX = sampleMin.x,
                                sampleMinY = sampleMin.y,
                                sampleMaxX = sampleMax.x,
                                sampleMaxY = sampleMax.y,
                            )
                        }
                        renderLayer.renderEffect = lensEffect
                    } else {
                        renderLayer.renderEffect = blurEffect
                    }

                    // RenderEffect output is staged offscreen before the final capsule clip.
                    // This preserves the padded source outside the shape for edge sampling.
                    stageLayer.compositingStrategy = CompositingStrategy.Offscreen
                    stageLayer.record(this, layoutDirection, paddedSize) {
                        drawLayer(renderLayer)
                    }
                    clipPath(path) {
                        translate(-margin.toFloat(), -margin.toFloat()) {
                            drawLayer(stageLayer)
                        }
                    }
                }
            }

            if (!overContent) {
                drawPath(path, brush = fill)
                drawPath(path, brush = sheen)
            }
            clipPath(path) { contentScope.drawContent() }
            if (overContent) {
                drawPath(path, brush = fill, alpha = veil)
                drawPath(path, brush = sheen)
            }
            clipPath(path) { drawPath(path, brush = rim, style = rimStroke) }
        }
    }
}

/**
 * AGSL lens mapping for the complete rounded-rectangle perimeter. The backdrop crop is padded
 * and clamped to its real bounds, so rays can sample outside the glass without reading transparent
 * pixels. The stage layer keeps the outer pixels alive until after the RenderEffect has completed.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiqueedRefraction(private val blurPx: Float) {
    private val shader = android.graphics.RuntimeShader(SOURCE)

    /**
     * RuntimeShader uniforms are snapshotted when RenderEffect is created on Android.
     * Always set every uniform first and then create a fresh effect; mutating the shader
     * after effect creation does not update an already attached RenderEffect.
     */
    fun createEffect(
        originX: Float, originY: Float, width: Float, height: Float,
        cornerRadius: Float, refractionPx: Float, chromaticPx: Float,
        opticalThickness: Float, perimeterLens: Float, swirl: Float, edgeBandPx: Float,
        sampleMinX: Float, sampleMinY: Float, sampleMaxX: Float, sampleMaxY: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("uSurfaceOrigin", originX, originY)
        shader.setFloatUniform("uSurfaceSize", width, height)
        shader.setFloatUniform("uCornerRadius", cornerRadius)
        shader.setFloatUniform("uRefractionPx", refractionPx)
        shader.setFloatUniform("uChromaticPx", chromaticPx)
        shader.setFloatUniform("uOpticalThickness", opticalThickness)
        shader.setFloatUniform("uPerimeterLens", perimeterLens)
        shader.setFloatUniform("uSwirl", swirl)
        shader.setFloatUniform("uEdgeBandPx", edgeBandPx)
        shader.setFloatUniform("uSampleMin", sampleMinX, sampleMinY)
        shader.setFloatUniform("uSampleMax", sampleMaxX, sampleMaxY)

        val bend = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "background")
        val combined = if (blurPx > 0f) {
            android.graphics.RenderEffect.createChainEffect(
                bend,
                android.graphics.RenderEffect.createBlurEffect(
                    blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP
                )
            )
        } else bend
        return combined.asComposeRenderEffect()
    }

    private companion object {
        const val SOURCE = """
        uniform shader background;
        uniform float2 uSurfaceOrigin;
        uniform float2 uSurfaceSize;
        uniform float2 uSampleMin;
        uniform float2 uSampleMax;
        uniform float uCornerRadius;
        uniform float uRefractionPx;
        uniform float uChromaticPx;
        uniform float uOpticalThickness;
        uniform float uPerimeterLens;
        uniform float uSwirl;
        uniform float uEdgeBandPx;

        float2 clampBackdropCoord(float2 point) {
            return clamp(point, uSampleMin, uSampleMax);
        }

        float roundedRectDistance(float2 point, float2 halfSize, float radius) {
            float2 q = abs(point) - (halfSize - float2(radius));
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
        }

        float2 roundedRectNormal(float2 point, float2 halfSize, float radius) {
            float2 q = abs(point) - (halfSize - float2(radius));
            float2 outside = max(q, 0.0);
            float outsideLength = length(outside);
            if (outsideLength > 0.001) return sign(point) * (outside / outsideLength);
            if (q.x > q.y) return float2(sign(point.x), 0.0);
            return float2(0.0, sign(point.y));
        }

        half4 main(float2 fragCoord) {
            float2 localPoint = fragCoord - (uSurfaceOrigin + uSurfaceSize * 0.5);
            float2 halfSize = uSurfaceSize * 0.5;
            float distanceToEdge = roundedRectDistance(localPoint, halfSize, uCornerRadius);
            float insideDistance = max(-distanceToEdge, 0.0);
            float edgeBand = max(uEdgeBandPx, 1.0);
            float2 normal = roundedRectNormal(localPoint, halfSize, uCornerRadius);
            float bevel = max(edgeBand * 0.45, 1.0);
            float depth = clamp(insideDistance / bevel, 0.0, 1.0);
            float lensProfile = (1.0 - depth) * (1.0 - depth);
            float displacement = uRefractionPx * uOpticalThickness * uPerimeterLens * lensProfile *
                (1.0 - smoothstep(0.0, edgeBand, insideDistance));
            float2 tangent = float2(-normal.y, normal.x);
            float2 samplePoint = clampBackdropCoord(
                fragCoord + normal * displacement + tangent * displacement * uSwirl * 1.2
            );
            half4 baseSample = background.eval(samplePoint);
            float fringe = uChromaticPx * lensProfile * uOpticalThickness;
            if (fringe > 0.2) {
                half4 redSample = background.eval(clampBackdropCoord(samplePoint + normal * fringe));
                half4 blueSample = background.eval(clampBackdropCoord(samplePoint - normal * fringe));
                baseSample.rgb = half3(
                    mix(baseSample.r, redSample.r, 0.5),
                    baseSample.g,
                    mix(baseSample.b, blueSample.b, 0.5)
                );
            }
            return baseSample;
        }
        """
    }
}
