package com.magickamy.liquid.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush

/**
 * A loading shimmer that reads its animated offset only while drawing, so a screen full of
 * placeholders redraws each frame without recomposing or re-measuring anything.
 */
@Composable
internal fun shimmerFill(travel: Float, bandWidth: Float, bandHeight: Float): Modifier {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val offset = transition.animateFloat(-travel, travel,
        infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "shimmerOffset")
    val scheme = MaterialTheme.colorScheme
    val stops = remember(scheme.surfaceVariant, scheme.onSurface) {
        listOf(scheme.surfaceVariant, scheme.onSurface.copy(alpha = 0.16f), scheme.surfaceVariant)
    }
    return Modifier.drawBehind {
        val x = offset.value
        drawRect(Brush.linearGradient(stops, start = Offset(x, 0f), end = Offset(x + bandWidth, bandHeight)))
    }
}
