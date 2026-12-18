package com.magickamy.liquid.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Process
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/**
 * On-device "AI" subject cut-out for posters.
 *
 * Google ML Kit's multi-subject segmentation identifies independent people, pets and objects.
 * The strongest single candidate is selected automatically for the hero banner.
 *
 * The raw mask is refined conservatively to preserve thin details, feathered and cropped. Cut-outs are
 * cached on disk and in memory, so each poster is processed only once. Everything runs on one
 * background-priority thread so it never competes with the UI for the TV's weak CPU.
 */
object PosterCutout {
    private const val RETRY_AFTER_MS = 60_000L
    private const val CACHE_VERSION = "v5"
    private const val MAX_EDGE = 1500
    private const val MIN_SUBJECT_AREA = 0.008f

    private val memory = LruCache<String, Bitmap>(6)
    private val failedAt = HashMap<String, Long>()
    private val mutex = Mutex()
    private var segmenter: SubjectSegmenter? = null

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }.apply { name = "poster-cutout" }
    }.asCoroutineDispatcher()

    /** Human-readable result of the latest attempt, shown in Settings for troubleshooting. */
    var status by mutableStateOf("Not used yet")
        private set

    /** Lets the next poster try again right away (e.g. after the model finished downloading). */
    fun resetFailures() {
        synchronized(failedAt) { failedAt.clear() }
        status = "Not used yet"
    }

    suspend fun get(context: Context, url: String): Bitmap? {
        if (url.isBlank()) return null
        memory.get(url)?.let { return it }
        val app = context.applicationContext
        return mutex.withLock {
            memory.get(url)?.let { return@withLock it }
            withContext(worker) {
                val dir = File(app.cacheDir, "cutouts").apply { mkdirs() }
                val file = File(dir, "${sha(url)}_$CACHE_VERSION.png")
                val saved = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
                if (saved != null) {
                    memory.put(url, saved)
                    return@withContext saved
                }
                val last = synchronized(failedAt) { failedAt[url] }
                if (last != null && System.currentTimeMillis() - last < RETRY_AFTER_MS) {
                    return@withContext null
                }
                val source = try { loadPoster(app, url) } catch (_: Throwable) { null }
                var cut: Bitmap? = null
                if (source != null) {
                    var subjectError: Throwable? = null
                    try {
                        cut = finish(segment(source))
                        if (cut != null) status = "Working (subjects + OCR text composition)"
                    } catch (e: Throwable) {
                        subjectError = e
                    }
                    if (cut == null) {
                        status = "No cutout: " + (subjectError?.let {
                            (it.message ?: it.javaClass.simpleName).take(90)
                        } ?: "no suitable subject in this poster")
                    }
                } else {
                    status = "Poster image could not be loaded"
                }
                if (cut == null) {
                    synchronized(failedAt) { failedAt[url] = System.currentTimeMillis() }
                    null
                } else {
                    memory.put(url, cut)
                    runCatching {
                        file.outputStream().use { cut.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    cut
                }
            }
        }
    }

    private suspend fun loadPoster(context: Context, url: String): Bitmap? {
        val request = ImageRequest.Builder(context).data(url)
            .size(800, 1200).allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888).build()
        return (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
    }

    /**
     * Request independent subject masks and keep one best hero candidate.
     * The old implementation requested only a combined foreground bitmap, which could merge
     * unrelated poster elements and offered no way to choose the dominant subject.
     */
    private suspend fun segment(source: Bitmap): Bitmap? {
        val subjectOptions = SubjectSegmenterOptions.SubjectResultOptions.Builder()
            .enableSubjectBitmap()
            .build()
        val options = SubjectSegmenterOptions.Builder()
            .enableMultipleSubjects(subjectOptions)
            .enableForegroundBitmap()
            .build()
        val client = segmenter ?: SubjectSegmentation.getClient(options).also { segmenter = it }
        val result = client.process(InputImage.fromBitmap(source, 0)).awaitResult()

        data class Part(
            val bitmap: Bitmap, val left: Int, val top: Int,
            val width: Int, val height: Int, val score: Float
        )
        val parts = mutableListOf<Part>()
        val subjectParts = mutableListOf<Part>()

        result.subjects.forEach { subject ->
            val bitmap = subject.bitmap ?: return@forEach
            val area = subject.width.toFloat() * subject.height / (source.width.toFloat() * source.height)
            if (area < MIN_SUBJECT_AREA) return@forEach
            val centerX = (subject.startX + subject.width / 2f) / source.width
            val centerY = (subject.startY + subject.height / 2f) / source.height
            val dx = centerX - 0.5f
            val dy = centerY - 0.5f
            val distance = kotlin.math.sqrt(dx * dx + dy * dy) / 0.7072f
            val score = kotlin.math.sqrt(area.coerceIn(0f, 1f)) * 0.78f +
                (1f - distance.coerceIn(0f, 1f)) * 0.22f
            val part = Part(bitmap, subject.startX, subject.startY, subject.width, subject.height, score)
            parts += part
            subjectParts += part
        }

        // OCR contributes glyph-shaped masks, not rectangular crops. Nearby lettering
        // can therefore become part of the same visual subject as a person or object.
        runCatching { PosterTextMask.detect(source) }.getOrDefault(emptyList()).forEach { text ->
            val area = text.width.toFloat() * text.height / (source.width.toFloat() * source.height)
            val centerX = (text.left + text.width / 2f) / source.width
            val centerY = (text.top + text.height / 2f) / source.height
            val dx = centerX - 0.5f
            val dy = centerY - 0.5f
            val distance = kotlin.math.sqrt(dx * dx + dy * dy) / 0.7072f
            val score = kotlin.math.sqrt(area.coerceIn(0f, 1f)) * 0.88f +
                (1f - distance.coerceIn(0f, 1f)) * 0.12f
            parts += Part(text.bitmap, text.left, text.top, text.width, text.height, score)
        }

        // If ML Kit exposes only its combined mask, crop its alpha bounds and use that
        // as the anchor so OCR can still be composed with the person/object.
        if (subjectParts.isEmpty()) {
            result.foregroundBitmap?.let { foreground ->
                alphaBounds(foreground)?.let { bounds ->
                    val cropped = Bitmap.createBitmap(foreground, bounds.left, bounds.top, bounds.width(), bounds.height())
                    subjectParts += Part(cropped, bounds.left, bounds.top, bounds.width(), bounds.height(), 1f)
                }
            }
        }
        if (parts.isEmpty() && subjectParts.isEmpty()) return result.foregroundBitmap
        // Anchor on a detected person/object whenever possible; text-only posters use OCR as anchor.
        val primary = (subjectParts.ifEmpty { parts }).maxByOrNull { it.score } ?: return result.foregroundBitmap
        val joinDistance = max(48f, max(source.width, source.height) * 0.18f)
        fun gap(a: Part, b: Part): Float {
            val dx = max(0, max(a.left - (b.left + b.width), b.left - (a.left + a.width)))
            val dy = max(0, max(a.top - (b.top + b.height), b.top - (a.top + a.height)))
            return kotlin.math.sqrt((dx * dx + dy * dy).toFloat())
        }
        val related = (parts + primary).distinct().filter { it === primary || gap(primary, it) <= joinDistance }
        val composite = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(composite)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        related.forEach { part ->
            canvas.drawBitmap(part.bitmap, part.left.toFloat(), part.top.toFloat(), paint)
        }
        return composite
    }

    private fun alphaBounds(bitmap: Bitmap): android.graphics.Rect? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if ((pixels[y * width + x] ushr 24) > 24) {
                    left = min(left, x)
                    top = min(top, y)
                    right = max(right, x)
                    bottom = max(bottom, y)
                }
            }
        }
        return if (right < left || bottom < top) null
        else android.graphics.Rect(left, top, right + 1, bottom + 1)
    }

    /** Up-scale, soften the edge, then crop to the subject. */
    private fun finish(raw: Bitmap?): Bitmap? {
        raw ?: return null
        val longEdge = max(raw.width, raw.height)
        val scale = min(2f, MAX_EDGE.toFloat() / longEdge)
        val scaled = if (scale > 1.05f) {
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
        } else raw
        return trim(feather(scaled))
    }

    /**
     * Edge refinement on the alpha channel only: erode ~2px (removes the old background's halo),
     * blur twice (a soft, roughly gaussian feather) and re-contrast so the inside stays solid.
     */
    private fun feather(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        var a = FloatArray(w * h) { (px[it] ushr 24) / 255f }
        // Avoid aggressive erosion: it destroys hair, thin limbs and fine object details.
        a = erode(a, w, h, 1)
        a = boxBlur(a, w, h, 2)
        for (i in px.indices) {
            val t = ((a[i] - 0.06f) / 0.88f).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            px[i] = (px[i] and 0x00FFFFFF) or ((smooth * 255f).toInt() shl 24)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun erode(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(a.size)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var m = 1f
                for (k in max(0, x - r)..min(w - 1, x + r)) if (a[row + k] < m) m = a[row + k]
                tmp[row + x] = m
            }
        }
        val out = FloatArray(a.size)
        for (x in 0 until w) {
            for (y in 0 until h) {
                var m = 1f
                for (k in max(0, y - r)..min(h - 1, y + r)) if (tmp[k * w + x] < m) m = tmp[k * w + x]
                out[y * w + x] = m
            }
        }
        return out
    }

    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(a.size)
        val size = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -r..r) sum += a[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / size
                sum += a[row + (x + r + 1).coerceIn(0, w - 1)] - a[row + (x - r).coerceIn(0, w - 1)]
            }
        }
        val out = FloatArray(a.size)
        for (x in 0 until w) {
            var sum = 0f
            for (k in -r..r) sum += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / size
                sum += tmp[(y + r + 1).coerceIn(0, h - 1) * w + x] - tmp[(y - r).coerceIn(0, h - 1) * w + x]
            }
        }
        return out
    }

    /** Crops transparent margins so the subject can be sized and aligned boldly. */
    private fun trim(bitmap: Bitmap?): Bitmap? {
        bitmap ?: return null
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((pixels[y * w + x] ushr 24) > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        // Keep smaller meaningful objects/logos; reject only isolated segmentation noise.
        if (cropW.toLong() * cropH < w.toLong() * h * MIN_SUBJECT_AREA) return null
        return Bitmap.createBitmap(bitmap, minX, minY, cropW, cropH)
    }

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}
