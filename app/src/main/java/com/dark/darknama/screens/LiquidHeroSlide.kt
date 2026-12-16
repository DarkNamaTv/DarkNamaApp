package com.dark.darknama.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.remember
import com.dark.darknama.R
import com.dark.darknama.data.model.HomeSlide
import com.dark.darknama.ui.theme.Liqueed
import com.dark.darknama.ui.theme.liqueedSurface
import com.dark.darknama.utils.BackdropBlur
import com.dark.darknama.utils.PosterCutout
import androidx.compose.ui.res.stringResource
import java.util.Locale

/**
 * Liquid Glass hero: a translucent glass panel with the artwork behind it and the title on the
 * left. The poster's main subject is cut out on-device and stands large on the right, breaking
 * out of the panel's top edge. Without the AI model the plain poster fades in instead.
 */
@Composable
fun LiquidHeroSlide(
    slide: HomeSlide,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val context = LocalContext.current
    val panel = RoundedCornerShape(if (compact) 22.dp else 30.dp)
    // done = finished trying; cutout = null means unavailable (fallback to the plain poster).
    val cutoutState by produceState(CutoutState(false, null), slide.poster) {
        value = CutoutState(true, PosterCutout.get(context, slide.poster)?.asImageBitmap())
    }
    val cutout = cutoutState.bitmap
    val appear by animateFloatAsState(
        targetValue = if (cutoutState.done) 1f else 0f,
        animationSpec = tween(durationMillis = 380),
        label = "hero-appear")

    Box(modifier) {
        // The slider card is a Liqueed glass panel: artwork inside, glass veil and bright rim on top.
        Box(Modifier.matchParentSize()
            .liqueedSurface(panel, Liqueed.Frosted.copy(elevation = if (compact) 12.dp else 18.dp), overContent = true)
            .background(Color.Black.copy(alpha = 0.30f))) {
            // A real Gaussian blur of a 640x360 copy, computed once off the UI thread and cached;
            // it fades in when ready, so there is never a blocky or half-sharp frame.
            val blurred by produceState<android.graphics.Bitmap?>(null, slide.backdrop) {
                value = BackdropBlur.get(context, slide.backdrop)
            }
            val blurredImage = remember(blurred) { blurred?.asImageBitmap() }
            val blurAlpha by animateFloatAsState(if (blurredImage != null) 0.95f else 0f,
                animationSpec = tween(durationMillis = 350), label = "hero-blur")
            blurredImage?.let {
                Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop,
                    alpha = blurAlpha, filterQuality = FilterQuality.High,
                    modifier = Modifier.matchParentSize())
            }
            // One overlay: dark on the left for text, opening up on the right, darker at the foot.
            Box(Modifier.matchParentSize().drawBehind {
                drawRect(Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.82f), 0.55f to Color.Black.copy(alpha = 0.40f),
                    1f to Color.Black.copy(alpha = 0.10f)))
                drawRect(Brush.verticalGradient(
                    0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)))
            })
        }

        // Subject cut-out (or soft-edged poster fallback) on the right.
        if (cutout != null) {
            val aspect = cutout.width.toFloat() / cutout.height.toFloat()
            Image(
                bitmap = cutout, contentDescription = null, contentScale = ContentScale.Fit,
                alignment = Alignment.BottomCenter,
                modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(end = if (compact) 8.dp else 40.dp)
                    .fillMaxHeight().aspectRatio(aspect.coerceIn(0.35f, 1.6f), matchHeightConstraintsFirst = true)
                    .graphicsLayer {
                        // Grows out of the panel's top edge, springing in from the right.
                        val s = if (compact) 1.03f + 0.03f * appear else 1.10f + 0.06f * appear
                        scaleX = s; scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationX = (1f - appear) * 80.dp.toPx()
                        alpha = appear
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        // Feather the foot so the figure melts into the panel instead of ending hard.
                        drawRect(Brush.verticalGradient(0.82f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn)
                    },
                filterQuality = FilterQuality.High
            )
        } else if (cutoutState.done) {
            AsyncImage(model = slide.poster, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topEnd = if (compact) 22.dp else 30.dp,
                        bottomEnd = if (compact) 22.dp else 30.dp))
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = appear
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.Black), startX = 0f, endX = size.width * 0.5f),
                            blendMode = BlendMode.DstIn)
                    })
        }

        Column(
            Modifier.align(Alignment.CenterStart).fillMaxWidth(if (compact) 0.62f else 0.56f)
                .padding(start = if (compact) 16.dp else 32.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
        ) {
            if (slide.imdb > 0) {
                GlassChip {
                    Icon(Icons.Default.Star, contentDescription = null,
                        tint = Color(0xFFFFCA28), modifier = Modifier.size(13.dp))
                    Text(String.format(Locale.getDefault(), "%.1f", slide.imdb),
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(slideTypeLabel(slide)),
                        color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                }
            }
            Text(slide.title, color = Color.White, fontWeight = FontWeight.Bold,
                fontSize = if (compact) 22.sp else 34.sp, lineHeight = if (compact) 26.sp else 38.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (slide.genres.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    slide.genres.take(3).forEach { genre ->
                        GlassChip { Text(genre, color = Color.White, fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }
            if (!compact && slide.summary.isNotBlank()) {
                Text(slide.summary, color = Color.White.copy(alpha = 0.80f), fontSize = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    }
}

private data class CutoutState(val done: Boolean, val bitmap: ImageBitmap?)

@Composable
private fun GlassChip(content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier.liqueedSurface(shape, Liqueed.Control.copy(elevation = 0.dp, sampleBackdrop = false), shadow = false)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
