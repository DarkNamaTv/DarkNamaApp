package com.magickamy.liquid.utils

import android.content.Context
import android.graphics.Bitmap
import android.os.Process
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * A real Gaussian blur of a high-resolution copy of the artwork, computed once per image off the
 * UI thread (three box-blur passes approximate a Gaussian closely) and kept in memory. Drawing
 * the finished bitmap costs nothing, so the hero can be as blurry as we like on a weak TV chip.
 */
object BackdropBlur {
    private const val WIDTH = 640
    private const val HEIGHT = 360
    /** Gaussian sigma in pixels of the 640x360 copy (~3.5% of the width: a deep, creamy blur). */
    private const val SIGMA = 22f

    private val cache = LruCache<String, Bitmap>(10)
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }.apply { name = "backdrop-blur" }
    }.asCoroutineDispatcher()

    suspend fun get(context: Context, url: String): Bitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }
        val app = context.applicationContext
        return withContext(worker) {
            cache.get(url)?.let { return@withContext it }
            val source = try {
                val request = ImageRequest.Builder(app).data(url).size(WIDTH, HEIGHT)
                    .allowHardware(false).bitmapConfig(Bitmap.Config.ARGB_8888).build()
                (app.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
            } catch (_: Throwable) {
                null
            } ?: return@withContext null
            val blurred = try { gaussian(source) } catch (_: Throwable) { null }
            if (blurred != null) cache.put(url, blurred)
            blurred
        }
    }

    private fun gaussian(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        // Box width for 3 passes: sqrt(12*sigma^2/3 + 1); radius is half of it.
        val radius = max(1, ((Math.sqrt(12.0 * SIGMA * SIGMA / 3.0 + 1.0) - 1.0) / 2.0).toInt())
        val channels = Array(3) { c ->
            val shift = 16 - 8 * c
            IntArray(w * h) { (px[it] shr shift) and 0xFF }
        }
        val tmp = IntArray(w * h)
        for (channel in channels) {
            repeat(3) {
                boxH(channel, tmp, w, h, radius)
                boxV(tmp, channel, w, h, radius)
            }
        }
        for (i in px.indices) {
            px[i] = (0xFF shl 24) or (channels[0][i] shl 16) or (channels[1][i] shl 8) or channels[2][i]
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun boxH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val size = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (k in -r..r) sum += src[row + min(w - 1, max(0, k))]
            for (x in 0 until w) {
                dst[row + x] = sum / size
                sum += src[row + min(w - 1, x + r + 1)] - src[row + max(0, x - r)]
            }
        }
    }

    private fun boxV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val size = 2 * r + 1
        for (x in 0 until w) {
            var sum = 0
            for (k in -r..r) sum += src[min(h - 1, max(0, k)) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = sum / size
                sum += src[min(h - 1, y + r + 1) * w + x] - src[max(0, y - r) * w + x]
            }
        }
    }
}
