package com.dark.darknama.ui.theme

import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader as PlatformShader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** What the glass samples: one recorded layer of the app's background (wallpaper, glow). */
@Stable
class LiqueedBackdropState(val layer: GraphicsLayer, val view: View) {
    var position by mutableStateOf(Offset.Zero)
        internal set
}

val LocalLiqueedBackdrop = compositionLocalOf<LiqueedBackdropState?> { null }

/**
 * The backdrop provider (Liqueed's `LiquidGlassBackdrop`, adapted for DarkNama).
 *
 * The [background] slot is recorded once into a graphics layer; Liqueed glass surfaces inside
 * [content] replay it behind themselves. Only the background slot is sampled, never posters or
 * other content. Turning [enabled] off keeps the same layout (so nothing in the app restarts)
 * and simply stops recording and providing the layer.
 */
@Composable
fun LiqueedBackdropHost(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val layer = rememberGraphicsLayer()
    val view = LocalView.current
    val state = remember(layer, view) { LiqueedBackdropState(layer, view) }
    val live = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(modifier = modifier.onGloballyPositioned { state.position = it.positionInRoot() }) {
        Box(
            modifier = Modifier.fillMaxSize().then(
                if (live) Modifier.drawWithContent {
                    val captureSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                    if (captureSize.width > 0 && captureSize.height > 0) {
                        // Draw into the GraphicsLayer's canvas, not the outer window canvas.
                        // Calling drawContent() on the outer scope while record{} is active leaves
                        // the recorded layer transparent even though the background appears onscreen.
                        val contentScope = this
                        layer.record(this, layoutDirection, captureSize) {
                            val layerCanvas = drawContext.canvas
                            val windowCanvas = contentScope.drawContext.canvas
                            contentScope.drawContext.canvas = layerCanvas
                            try {
                                contentScope.drawContent()
                            } finally {
                                contentScope.drawContext.canvas = windowCanvas
                            }
                        }
                        drawLayer(layer)
                    } else {
                        drawContent()
                    }
                } else Modifier),
            content = background
        )
        CompositionLocalProvider(LocalLiqueedBackdrop provides (if (live) state else null)) {
            Box(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}

/**
 * Liqueed's AGSL refraction: samples the backdrop at a point pushed outwards along the surface
 * edge normal, inside a band near the rim, so the rim bends what is behind it. Chained with a
 * blur. Android 13+ only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiqueedRefraction(blurPx: Float) {
    private val shader = RuntimeShader(SOURCE)
    val effect: androidx.compose.ui.graphics.RenderEffect = run {
        val bend = PlatformRenderEffect.createRuntimeShaderEffect(shader, "background")
        val combined = if (blurPx > 0f) {
            PlatformRenderEffect.createChainEffect(bend,
                PlatformRenderEffect.createBlurEffect(blurPx, blurPx, PlatformShader.TileMode.DECAL))
        } else bend
        combined.asComposeRenderEffect()
    }

    fun update(originX: Float, originY: Float, width: Float, height: Float,
               cornerRadius: Float, refractionPx: Float, edgeBandPx: Float) {
        shader.setFloatUniform("uSurfaceOrigin", originX, originY)
        shader.setFloatUniform("uSurfaceSize", width, height)
        shader.setFloatUniform("uCornerRadius", cornerRadius)
        shader.setFloatUniform("uRefractionPx", refractionPx)
        shader.setFloatUniform("uEdgeBandPx", edgeBandPx)
    }

    private companion object {
        const val SOURCE = """
        uniform shader background;
        uniform float2 uSurfaceOrigin;
        uniform float2 uSurfaceSize;
        uniform float uCornerRadius;
        uniform float uRefractionPx;
        uniform float uEdgeBandPx;

        float roundedRectDistance(float2 point, float2 halfSize, float radius) {
            float2 q = abs(point) - (halfSize - float2(radius));
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
        }

        float2 roundedRectNormal(float2 point, float2 halfSize, float radius) {
            float2 q = abs(point) - (halfSize - float2(radius));
            float2 outside = max(q, 0.0);
            float outsideLength = length(outside);
            if (outsideLength > 0.001) {
                return sign(point) * (outside / outsideLength);
            }
            if (q.x > q.y) {
                return float2(sign(point.x), 0.0);
            }
            return float2(0.0, sign(point.y));
        }

        half4 main(float2 fragCoord) {
            float2 localPoint = fragCoord - (uSurfaceOrigin + uSurfaceSize * 0.5);
            float2 halfSize = uSurfaceSize * 0.5;
            float distanceToEdge = roundedRectDistance(localPoint, halfSize, uCornerRadius);
            float insideDistance = max(-distanceToEdge, 0.0);
            float edgeWeight = 1.0 - smoothstep(0.0, max(uEdgeBandPx, 1.0), insideDistance);
            float2 normal = roundedRectNormal(localPoint, halfSize, uCornerRadius);
            float displacement = uRefractionPx * edgeWeight;
            float2 samplePoint = fragCoord + normal * displacement;
            return background.eval(samplePoint);
        }
        """
    }
}
