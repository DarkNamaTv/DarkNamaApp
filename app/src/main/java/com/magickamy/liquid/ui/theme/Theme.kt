package com.magickamy.liquid.ui.theme

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.magickamy.liquid.data.model.FontSettings
import com.magickamy.liquid.utils.DeviceUtils
import com.magickamy.liquid.utils.GaussianBlur
import com.magickamy.liquid.utils.LanguageUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

// Set of Material typography styles to start with
fun appTypography(fontFamily: FontFamily?): androidx.compose.material3.Typography {
    return androidx.compose.material3.Typography(
        bodyLarge = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.5.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.25.sp
        ),
        bodySmall = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.4.sp
        ),
        headlineLarge = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 32.sp,
            lineHeight = 40.sp,
            letterSpacing = 0.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 28.sp,
            lineHeight = 36.sp,
            letterSpacing = 0.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            letterSpacing = 0.sp
        ),
        titleLarge = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = 0.sp
        ),
        titleMedium = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.15.sp
        ),
        titleSmall = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp
        ),
        labelLarge = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp
        ),
        labelMedium = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.5.sp
        ),
        labelSmall = TextStyle(
            fontFamily = fontFamily ?: FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.5.sp
        )
    )
}

/** Black/white contrast is equal at luminance ~0.179; choose the stronger side. */
fun contrastingOn(color: Color): Color =
    if (color.luminance() > 0.179f) Color.Black else Color.White

/** Contrast against what is actually visible after a translucent selection fill
 * and themed surface are composited (not against the accent in isolation). */
fun contrastingOver(fill: Color, surface: Color, background: Color): Color =
    contrastingOn(fill.compositeOver(surface.compositeOver(background)))

fun contrastRatio(foreground: Color, background: Color): Float {
    val light = maxOf(foreground.luminance(), background.luminance())
    val dark = minOf(foreground.luminance(), background.luminance())
    return (light + 0.05f) / (dark + 0.05f)
}

/** Keep the saved hue but make primary *text* legible on every app surface. */
fun readableAccent(selected: Color, dark: Boolean, surfaces: List<Color>): Color {
    val target = if (dark) Color.White else Color.Black
    for (step in 0..100) {
        val candidate = lerp(selected, target, step / 100f)
        if (surfaces.all { contrastRatio(candidate, it) >= 4.5f }) return candidate
    }
    return target
}

@Composable
fun DarkNamaTheme(
    themeSettings: ThemeSettings = ThemeSettings(),
    fontSettings: FontSettings = FontSettings(),
    // Keep the player video unoccluded; it only needs the scheme and visual-style local.
    showStyleBackdrop: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    // The user's Liqueed glass settings must be loaded before any surface reads them.
    remember(context) { LiqueedSettings.ensureLoaded(context) }
    // Neon uses a dark base regardless of the light/system mode; the other
    // styles retain the user's chosen light/dark preference.
    val darkTheme = themeSettings.style == VisualStyle.NEON_GLASS ||
        themeSettings.style == VisualStyle.LIQUID_GLASS || when (themeSettings.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    
    // Recreate on locale toggle; no sizes/line heights/letter spacing change.
    val fontFamily = FontManager.loadFontFamily(context, fontSettings,
        LanguageUtils.getSavedLanguage(context))
    
    // The colour scheme is always derived from the user's selected primary
    // colour (including the first, default swatch).
    //
    // NOTE: previously, picking the default colour fell through to Android 12+
    // dynamic (wallpaper-based) colours, which made the "Default theme" option
    // look random / broken. The dynamic branch has been removed so the default
    // theme is now deterministic and matches the app's brand colour.
    val style = themeSettings.style
    val liquid = style == VisualStyle.LIQUID_GLASS
    // Panel opacity: ~0.82 (nearly solid) down to ~0.26 (very clear) as transparency rises.
    val glassAlpha = 0.82f - 0.56f * themeSettings.glassTransparency.coerceIn(0f, 1f)
    val background = if (darkTheme) when (style) {
        VisualStyle.DEFAULT -> Color(0xFF121212)
        VisualStyle.GLASS -> Color(0xFF101624)
        VisualStyle.NEON_GLASS -> Color(0xFF060919)
        VisualStyle.LIQUID_GLASS -> Color(0xFF0D0F12)
    } else if (style == VisualStyle.GLASS) Color(0xFFE5EEFA) else Color(0xFFFFFBFE)
    val surface = if (darkTheme) when (style) {
        VisualStyle.DEFAULT -> Color(0xFF1E1E1E)
        VisualStyle.GLASS -> Color(0xCC273249)
        VisualStyle.NEON_GLASS -> Color(0xBF142039)
        VisualStyle.LIQUID_GLASS -> Color(0xFF24272D).copy(alpha = glassAlpha)
    } else if (style == VisualStyle.GLASS) Color(0xDCF7FAFF) else Color(0xFFFFFBFE)
    val surfaceVariant = if (darkTheme) when (style) {
        VisualStyle.DEFAULT -> Color(0xFF2D2D2D)
        VisualStyle.GLASS -> Color(0xD4384560)
        VisualStyle.NEON_GLASS -> Color(0xD41C2A49)
        VisualStyle.LIQUID_GLASS -> Color(0xFF353A42).copy(alpha = glassAlpha * 0.9f)
    } else if (style == VisualStyle.GLASS) Color(0xD3DAE7F5) else Color(0xFFE7E0EC)
    // Persist the actual swatch; derive a legible shade only for rendering text and controls.
    val primary = readableAccent(themeSettings.primaryColor, darkTheme,
        listOf(background, surface, surfaceVariant))
    val secondary = if (style == VisualStyle.DEFAULT) primary else readableAccent(
        themeSettings.secondaryColor, darkTheme, listOf(background, surface, surfaceVariant))
    val baseScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = contrastingOn(primary),
            primaryContainer = primary.copy(alpha = 0.30f),
            onPrimaryContainer = Color.White,
            secondary = secondary,
            onSecondary = contrastingOn(secondary),
            tertiary = Pink80,
            background = background,
            surface = surface,
            surfaceVariant = surfaceVariant,
            onTertiary = Color.White,
            onBackground = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = if (liquid) Color(0xFFD8DCE3) else Color(0xFFE0E5F2)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = contrastingOn(primary),
            primaryContainer = primary.copy(alpha = 0.20f),
            onPrimaryContainer = Color(0xFF1C1B1F),
            secondary = secondary,
            onSecondary = contrastingOn(secondary),
            tertiary = Pink40,
            background = background,
            surface = surface,
            surfaceVariant = surfaceVariant,
            onTertiary = Color.White,
            onBackground = Color(0xFF1C1B1F),
            onSurface = Color(0xFF1C1B1F),
            onSurfaceVariant = if (style == VisualStyle.GLASS) Color(0xFF3E475A) else Color(0xFF49454F)
        )
    }
    // Menus, dialogs and text fields read the surfaceContainer* roles: keep them warm and
    // almost-solid so text stays legible, and give outlines a soft glass-edge tone.
    val colorScheme = if (liquid) baseScheme.copy(
        outline = Color.White.copy(alpha = 0.28f),
        outlineVariant = Color.White.copy(alpha = 0.14f),
        surfaceContainerLowest = Color(0xE6101216),
        surfaceContainerLow = Color(0xE61A1D22),
        surfaceContainer = Color(0xEB23272D),
        surfaceContainerHigh = Color(0xF02D3239),
        surfaceContainerHighest = Color(0xF0383E46)
    ) else baseScheme
    
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val barColor = when (style) {
                VisualStyle.DEFAULT -> colorScheme.primary
                VisualStyle.LIQUID_GLASS -> Color.Transparent
                else -> colorScheme.background
            }
            window.statusBarColor = barColor.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
                barColor.luminance() > 0.5f
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = if (liquid) liquidShapes else Shapes(),
        typography = appTypography(fontFamily)
    ) {
        // Both setContent activities use this theme. Supply the background's content
        // color without drawing a new layer over the glass backdrop or player video.
        CompositionLocalProvider(
            LocalVisualStyle provides style,
            LocalContentColor provides colorScheme.onBackground
        ) {
            if (style == VisualStyle.DEFAULT || !showStyleBackdrop) content()
            else if (liquid) LiquidBackdrop(themeSettings, content)
            else StyleBackdrop(style, content)
        }
    }
}

/** A single blurred accent layer, never a per-card backdrop blur. No blur on TV/low-RAM/API <31. */
@Composable
private fun StyleBackdrop(style: VisualStyle, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !lowRam && !DeviceUtils.isTv(context)
    Box(modifier = Modifier.fillMaxSize().background(
        Brush.linearGradient(listOf(colors.background,
            lerp(colors.background, colors.primary, if (style == VisualStyle.NEON_GLASS) 0.17f else 0.10f),
            lerp(colors.background, colors.secondary, 0.12f), colors.background))
    )) {
        if (canBlur) {
            val glow = if (style == VisualStyle.NEON_GLASS) {
                val transition = rememberInfiniteTransition(label = "neonBackdrop")
                val alpha by transition.animateFloat(0.12f, 0.26f,
                    animationSpec = infiniteRepeatable(tween(3200), RepeatMode.Reverse),
                    label = "neonGlow")
                alpha
            } else 0.12f
            Box(Modifier.matchParentSize().blur(28.dp).background(
                Brush.radialGradient(listOf(colors.primary.copy(alpha = glow),
                    colors.secondary.copy(alpha = glow / 2), Color.Transparent),
                    center = Offset(250f, 400f), radius = 900f)
            ))
        }
        content()
    }
}

/** Softer, larger corners for the Liquid Glass look (cards, dialogs, menus, sheets). */
private val liquidShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

/**
 * Liquid Glass backdrop: a warm ambient glow, or the user's wallpaper on top of it. Panels
 * everywhere else are translucent, so this one layer is what shows through them.
 */
@Composable
private fun LiquidBackdrop(settings: ThemeSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val hasWallpaper = settings.wallpaperVersion != 0L

    // The focused poster (or the hero banner's slide) tints the glow; colors ease between posters.
    val adaptive = remember { AdaptiveBackdropState() }
    val activeUrl = adaptive.activeUrl
    var colors by remember { mutableStateOf<AdaptiveColors?>(null) }
    LaunchedEffect(activeUrl) {
        if (activeUrl != null) {
            delay(260) // skip posters the D-pad only passes over
            PosterPalette.colorsFor(context, activeUrl)?.let { colors = it }
        }
    }
    val glowA = animateColorAsState(colors?.primary ?: accent,
        animationSpec = tween(500), label = "liquid-glow-a")
    val glowB = animateColorAsState(colors?.secondary ?: Color(0xFFFFB46B),
        animationSpec = tween(500), label = "liquid-glow-b")
    // A custom wallpaper stays the star: the poster glow is a lighter wash over it.
    val strength = if (hasWallpaper) 0.55f else 1f

    CompositionLocalProvider(LocalAdaptiveBackdrop provides adaptive) {
        // The background layers are the Liqueed backdrop: when the provider is connected in Settings,
        // glass surfaces sample them (blur and refraction). Everything else is drawn above, unsampled.
        LiqueedBackdropHost(
            enabled = LiqueedSettings.params.backdrop,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            background = {
                Box(Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF191C21), Color(0xFF090B0E))))
                })
                if (hasWallpaper) {
                    WallpaperLayer(settings.wallpaperVersion, settings.wallpaperBlur, settings.wallpaperDim)
                }
                Box(Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.radialGradient(
                        listOf(glowA.value.copy(alpha = 0.40f * strength), Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.10f),
                        radius = size.maxDimension * 0.72f))
                    drawRect(Brush.radialGradient(
                        listOf(glowB.value.copy(alpha = 0.30f * strength), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.86f),
                        radius = size.maxDimension * 0.62f))
                })
            },
            content = { content() }
        )
    }
}

/** The chosen wallpaper with a Gaussian blur of strength [blur] (0..1). The blur is computed
 * once per setting off the UI thread, so scrolling costs nothing extra, even on a weak TV chip. */
@Composable
private fun WallpaperLayer(version: Long, blur: Float, dim: Float) {
    val context = LocalContext.current
    val screen = LocalConfiguration.current
    val source by produceState<Bitmap?>(null, version) {
        value = withContext(Dispatchers.IO) { WallpaperStore.load(context) }
    }
    val original = source ?: return
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(original, blur, screen.screenWidthDp, screen.screenHeightDp) {
        shown = withContext(Dispatchers.Default) {
            blurWallpaper(original, blur, screen.screenWidthDp, screen.screenHeightDp)
        }
    }
    val bitmap = shown ?: return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
                // Slight zoom keeps the edges outside the screen.
                .graphicsLayer { scaleX = WALLPAPER_ZOOM; scaleY = WALLPAPER_ZOOM }
        )
        // Keep the existing readability gradient and blend the adjustable black overlay.
        // At 1f the wallpaper is fully black.
        val dimAmount = dim.coerceIn(0f, 1f)
        fun dimmed(base: Float) = 1f - (1f - base) * (1f - dimAmount)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            Color.Black.copy(alpha = dimmed(0.40f)),
            Color.Black.copy(alpha = dimmed(0.18f)),
            Color.Black.copy(alpha = dimmed(0.50f))))))
    }
}

private const val WALLPAPER_ZOOM = 1.12f

/**
 * Gaussian blur whose strength is measured on screen (sigma up to 28dp), whatever the picture's
 * resolution. A blurred picture has no fine detail, so it is first scaled down until sigma is only
 * a few pixels; that keeps the exact Gaussian pass fast, and the upscale is invisible.
 */
private fun blurWallpaper(source: Bitmap, blur: Float, screenWidthDp: Int, screenHeightDp: Int): Bitmap {
    if (blur < 0.02f) return source
    // How many dp one source pixel covers once cropped to fill the screen.
    val dpPerPixel = max(screenWidthDp.toFloat() / source.width,
        screenHeightDp.toFloat() / source.height) * WALLPAPER_ZOOM
    val sigmaInSource = blur * 28f / dpPerPixel
    val width = (source.width * 6f / sigmaInSource).roundToInt()
        .coerceIn(64, 960).coerceAtMost(source.width)
    val height = max(1, (source.height.toFloat() * width / source.width).roundToInt())

    var small = source
    while (small.width >= width * 2 && small.height >= height * 2) {
        small = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
    }
    small = Bitmap.createScaledBitmap(small, width, height, true)

    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    val blurred = GaussianBlur.apply(pixels, width, height, sigmaInSource * width / source.width)
    return Bitmap.createBitmap(blurred, width, height, Bitmap.Config.ARGB_8888)
}
