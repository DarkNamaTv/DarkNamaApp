package com.magickamy.liquid.ui.theme

import android.os.Build
import android.view.View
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
