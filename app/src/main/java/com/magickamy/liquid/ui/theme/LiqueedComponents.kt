package com.magickamy.liquid.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Drop-in replacement for Material's `Button`. In the Liquid Glass style it renders as a Liqueed
 * glass capsule (springy press, tinted by the button's container color); in every other style it
 * is exactly Material's button. Import this instead of `androidx.compose.material3.Button`.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit
) {
    if (LocalVisualStyle.current != VisualStyle.LIQUID_GLASS) {
        androidx.compose.material3.Button(
            onClick = onClick, modifier = modifier, enabled = enabled, shape = shape, colors = colors,
            elevation = elevation, border = border, contentPadding = contentPadding,
            interactionSource = interactionSource, content = content)
        return
    }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "liqueed-press")
    // Plain (surfaceVariant) buttons become clear glass; colored ones (accent, red…) tint the glass.
    val scheme = MaterialTheme.colorScheme
    val container = colors.containerColor
    val neutral = container == scheme.surfaceVariant || container == scheme.surface ||
        container == Color.Transparent
    val tokens = if (neutral) Liqueed.Control else Liqueed.accent(container, 0.62f).copy(elevation = 8.dp)
    val content0 = if (neutral) Color.White else colors.contentColor
    Row(
        modifier = modifier
            .graphicsLayer { scaleX = press; scaleY = press }
            .alpha(if (enabled) 1f else 0.52f)
            .defaultMinSize(minWidth = 58.dp, minHeight = 44.dp)
            .liqueedSurface(shape, tokens)
            .clickable(interactionSource = source, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides content0) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
        }
    }
}

/**
 * Drop-in replacement for Material's `IconButton`: a round Liqueed glass disc in the Liquid Glass
 * style, Material's own button otherwise.
 */
@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit
) {
    if (LocalVisualStyle.current != VisualStyle.LIQUID_GLASS) {
        androidx.compose.material3.IconButton(
            onClick = onClick, modifier = modifier, enabled = enabled, colors = colors,
            interactionSource = interactionSource, content = content)
        return
    }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "liqueed-icon-press")
    val tint = if (colors.contentColor == Color.Unspecified) LocalContentColor.current else colors.contentColor
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = press; scaleY = press }
            .alpha(if (enabled) 1f else 0.52f)
            .size(40.dp)
            .liqueedSurface(CircleShape, Liqueed.Control.copy(elevation = 6.dp))
            .clickable(interactionSource = source, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides tint, content = content)
    }
}

/** A Liqueed glass capsule that groups small controls (the top-right shortcuts, page dots). */
@Composable
fun LiqueedCapsule(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 4.dp, vertical = 3.dp),
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier.liqueedSurface(CircleShape, Liqueed.Control).padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
