package com.magickamy.liquid.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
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
 * Two engines are tried in order:
 *  1. Google's subject segmentation (best quality; needs Google Play services), and
 *  2. ML Kit's bundled person segmentation, which ships inside the APK and also works on TVs
 *     without Google Play services (people on posters only).
 *
 * The raw mask is rough, so the result is up-scaled 2x, pulled in slightly (to drop the light
 * halo of the old background), feathered and re-contrasted for a soft, clean edge. Cut-outs are
 * cached on disk and in memory, so each poster is processed only once. Everything runs on one
 * background-priority thread so it never competes with the UI for the TV's weak CPU.
 */
object PosterCutout {
    private const val RETRY_AFTER_MS = 60_000L
    private const val CACHE_VERSION = "v3"
    private const val MAX_EDGE = 1500

    private val memory = LruCache<String, Bitmap>(6)
    private val failedAt = HashMap<String, Long>()
    private val mutex = Mutex()
    private var segmenter: SubjectSegmenter? = null
    private var personSegmenter: Segmenter? = null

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
                        if (cut != null) status = "Working (Google subject model)"
                    } catch (e: Throwable) {
                        subjectError = e
                    }
                    if (cut == null) {
                        try {
                            cut = finish(segmentPerson(source))
                            if (cut != null) status = "Working (built-in person model)"
                        } catch (e: Throwable) {
                            if (subjectError == null) subjectError = e
                        }
                    }
                    if (cut == null) {
                        status = "No cutout: " + (subjectError?.let {
                            (it.message ?: it.javaClass.simpleName).take(90)
                        } ?: "no clear subject in this poster")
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

    private suspend fun segment(source: Bitmap): Bitmap? {
        val client = segmenter ?: SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        ).also { segmenter = it }
        val result = client.process(InputImage.fromBitmap(source, 0)).awaitResult()
        return result.foregroundBitmap
    }

    /** Bundled model: no Google Play services needed. Keeps people, hides the background. */
    private suspend fun segmentPerson(source: Bitmap): Bitmap? {
        val client = personSegmenter ?: Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
        ).also { personSegmenter = it }
        val mask = client.process(InputImage.fromBitmap(source, 0)).awaitResult()
        val w = mask.width
        val h = mask.height
        val buffer = mask.buffer
        buffer.rewind()
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val confidence = buffer.float
                if (x >= source.width || y >= source.height) continue
                val alpha = ((confidence - 0.35f) / 0.40f).coerceIn(0f, 1f)
                val index = y * source.width + x
                pixels[index] = (pixels[index] and 0x00FFFFFF) or ((alpha * 255f).toInt() shl 24)
            }
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        return out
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
        a = erode(a, w, h, 2)
        a = boxBlur(a, w, h, 3)
        a = boxBlur(a, w, h, 3)
        for (i in px.indices) {
            val t = ((a[i] - 0.12f) / 0.76f).coerceIn(0f, 1f)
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
        // A tiny subject (a logo, a stray object) makes a poor hero image.
        if (cropW.toLong() * cropH < w.toLong() * h / 12) return null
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
