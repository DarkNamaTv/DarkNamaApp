package com.magickamy.liquid.utils

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Extracts actual glyph pixels from OCR bounds. OCR boxes are used only as search
 * regions; the returned bitmap contains contrast-derived glyph alpha, never opaque
 * rectangular text crops.
 */
internal object PosterTextMask {
    data class Candidate(
        val bitmap: Bitmap,
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int
    )

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun detect(source: Bitmap): List<Candidate> {
        val result = recognizer.process(InputImage.fromBitmap(source, 0)).awaitText()
        return result.textBlocks.mapNotNull { block ->
            val bounds = block.boundingBox ?: return@mapNotNull null
            // Add a small context border so glyph/background contrast can be estimated
            // even when OCR returns a box tightly fitted to a single word.
            val padding = 6
            val left = (bounds.left - padding).coerceIn(0, source.width)
            val top = (bounds.top - padding).coerceIn(0, source.height)
            val right = (bounds.right + padding).coerceIn(left, source.width)
            val bottom = (bounds.bottom + padding).coerceIn(top, source.height)
            if (right - left < 8 || bottom - top < 8) return@mapNotNull null

            val output = Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888)
            val pixels = IntArray((right - left) * (bottom - top))
            source.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
            val elementRects = block.lines.flatMap { line -> line.elements }
                .mapNotNull { it.boundingBox }
                .map {
                    Rect(
                        (it.left - left).coerceIn(0, right - left),
                        (it.top - top).coerceIn(0, bottom - top),
                        (it.right - left).coerceIn(0, right - left),
                        (it.bottom - top).coerceIn(0, bottom - top)
                    )
                }.filter { it.width() >= 2 && it.height() >= 3 }

            if (elementRects.isEmpty()) return@mapNotNull null
            val mask = IntArray(pixels.size)
            var visible = 0
            for (rect in elementRects) {
                val bg = estimateBackground(pixels, right - left, bottom - top, rect)
                for (y in rect.top until rect.bottom) {
                    for (x in rect.left until rect.right) {
                        val index = y * (right - left) + x
                        val color = pixels[index]
                        val dr = ((color shr 16) and 255) - bg[0]
                        val dg = ((color shr 8) and 255) - bg[1]
                        val db = (color and 255) - bg[2]
                        val distance = sqrt((dr * dr + dg * dg + db * db).toFloat())
                        // Suppress local background while retaining anti-aliased glyph edges.
                        val alpha = (((distance - 14f) / 58f).coerceIn(0f, 1f) * 255f).toInt()
                        if (alpha > (mask[index] ushr 24)) {
                            mask[index] = (alpha shl 24) or (color and 0x00FFFFFF)
                        }
                    }
                }
            }
            for (value in mask) if ((value ushr 24) > 24) visible++
            val ratio = visible.toFloat() / mask.size
            // OCR boxes with almost no foreground or broad textured fills are unreliable.
            if (ratio < 0.015f || ratio > 0.72f) return@mapNotNull null
            output.setPixels(mask, 0, right - left, 0, 0, right - left, bottom - top)
            Candidate(output, left, top, right - left, bottom - top)
        }
    }

    private fun estimateBackground(pixels: IntArray, width: Int, height: Int, rect: Rect): IntArray {
        val margin = 3
        val l = (rect.left - margin).coerceAtLeast(0)
        val t = (rect.top - margin).coerceAtLeast(0)
        val r = (rect.right + margin).coerceAtMost(width)
        val b = (rect.bottom + margin).coerceAtMost(height)
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0
        for (y in t until b) {
            for (x in l until r) {
                if (x >= rect.left && x < rect.right && y >= rect.top && y < rect.bottom) continue
                val color = pixels[y * width + x]
                red += (color shr 16) and 255
                green += (color shr 8) and 255
                blue += color and 255
                count++
            }
        }
        if (count == 0) return intArrayOf(127, 127, 127)
        return intArrayOf((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
    }
}

private suspend fun <T> Task<T>.awaitText(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
}
