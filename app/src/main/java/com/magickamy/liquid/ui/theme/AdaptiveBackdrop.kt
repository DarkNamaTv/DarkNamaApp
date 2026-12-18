package com.magickamy.liquid.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which poster should tint the Liquid Glass background. A focused card wins over the hero
 * banner's current slide, so the glow follows the D-pad and falls back to the banner.
 */
@Stable
class AdaptiveBackdropState {
    var focusedUrl by mutableStateOf<String?>(null)
    var bannerUrl by mutableStateOf<String?>(null)
    val activeUrl: String? get() = focusedUrl ?: bannerUrl
}

val LocalAdaptiveBackdrop = staticCompositionLocalOf<AdaptiveBackdropState?> { null }

data class AdaptiveColors(val primary: Color, val secondary: Color)

/** Picks two dominant, vivid colors from a poster (cached per URL). */
object PosterPalette {
    private val cache = LruCache<String, AdaptiveColors>(128)

    suspend fun colorsFor(context: Context, url: String): AdaptiveColors? {
        cache.get(url)?.let { return it }
        val bitmap = try {
            val request = ImageRequest.Builder(context.applicationContext)
                .data(url).size(96, 144).allowHardware(false).build()
            (context.applicationContext.imageLoader.execute(request) as? SuccessResult)
                ?.drawable?.toBitmap()
        } catch (_: Throwable) {
            null
        } ?: return null
        val colors = withContext(Dispatchers.Default) { extract(bitmap) } ?: return null
        cache.put(url, colors)
        return colors
    }

    private fun extract(source: Bitmap): AdaptiveColors? {
        val small = Bitmap.createScaledBitmap(source, 32, 48, true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val buckets = 12
        val weight = FloatArray(buckets)
        val sumH = FloatArray(buckets)
        val sumS = FloatArray(buckets)
        val sumV = FloatArray(buckets)
        val hsv = FloatArray(3)
        for (p in pixels) {
            android.graphics.Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.22f || hsv[2] < 0.22f) continue
            val w = hsv[1] * hsv[2]
            val b = ((hsv[0] / 360f) * buckets).toInt().coerceIn(0, buckets - 1)
            weight[b] += w
            sumH[b] += hsv[0] * w
            sumS[b] += hsv[1] * w
            sumV[b] += hsv[2] * w
        }
        val first = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[first] <= 0f) {
            // Black-and-white poster: a calm cool grey glow.
            return AdaptiveColors(Color(0xFF7F8796), Color(0xFF4B5262))
        }
        val second = weight.indices
            .filter { val d = kotlin.math.abs(it - first); minOf(d, buckets - d) >= 2 }
            .maxByOrNull { weight[it] }
        fun colorOf(b: Int): Color {
            val h = sumH[b] / weight[b]
            val s = (sumS[b] / weight[b]).coerceIn(0.55f, 0.95f)
            val v = (sumV[b] / weight[b]).coerceIn(0.60f, 0.95f)
            return Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
        }
        val primary = colorOf(first)
        val secondary = if (second != null && weight[second] > weight[first] * 0.25f) {
            colorOf(second)
        } else {
            // Single-hue poster: the companion glow is a shifted, deeper shade of it.
            val h = (sumH[first] / weight[first] + 28f) % 360f
            Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 0.7f, 0.7f)))
        }
        return AdaptiveColors(primary, secondary)
    }
}
