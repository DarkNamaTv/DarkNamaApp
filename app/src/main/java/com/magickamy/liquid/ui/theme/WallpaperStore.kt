package com.magickamy.liquid.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import kotlin.math.max

/**
 * Keeps one user-chosen wallpaper as a private, down-scaled JPEG so it never depends on
 * the original picker URI (which may expire) and stays cheap to decode on every launch.
 */
object WallpaperStore {
    private const val FILE_NAME = "glass_wallpaper.jpg"
    private const val MAX_EDGE = 1920

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    /** Decodes the stored wallpaper, or null when none was chosen / it can't be read. */
    fun load(context: Context): Bitmap? = try {
        file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }
    } catch (_: Throwable) {
        null
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }

    /** Copies [uri] into private storage. Returns true when the wallpaper was replaced. */
    fun import(context: Context, uri: Uri): Boolean = try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            false
        } else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sample
                })
            }
            val rotation = resolver.openInputStream(uri)?.use { exifRotation(it) } ?: 0
            if (decoded == null) {
                false
            } else {
                val scale = MAX_EDGE.toFloat() / max(decoded.width, decoded.height)
                val matrix = Matrix().apply {
                    if (scale < 1f) postScale(scale, scale)
                    if (rotation != 0) postRotate(rotation.toFloat())
                }
                val finalBitmap = Bitmap.createBitmap(
                    decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                val target = file(context)
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                temp.outputStream().use { finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                if (target.exists()) target.delete()
                temp.renameTo(target)
            }
        }
    } catch (_: Throwable) {
        false
    }

    private fun exifRotation(stream: java.io.InputStream): Int = try {
        when (ExifInterface(stream).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Throwable) {
        0
    }
}
