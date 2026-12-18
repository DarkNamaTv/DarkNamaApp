package com.magickamy.liquid.utils

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.magickamy.liquid.ui.theme.WallpaperSource
import com.magickamy.liquid.ui.theme.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Keyless online wallpaper services. The picture is downloaded once, down-scaled into the same
 * private wallpaper file as a photo you pick yourself, and replaced about once a day.
 *  - Bing: the daily "image of the day"
 *  - Wallhaven: a random pick from this month's most popular 16:9 wallpapers (safe content only)
 *  - Picsum: a random photograph
 */
object OnlineWallpaper {
    private const val PREFS = "launcher_wallpaper"
    private const val RETRY_AFTER_FAILURE_MS = 10L * 60 * 1000
    private const val MAX_BYTES = 20L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS).build()

    /** Bumped when the timer changes so the running schedule restarts. */
    var changes by mutableIntStateOf(0)
        private set

    /** Minutes between automatic wallpaper changes; 0 = only when you ask for a new one. */
    fun intervalMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("interval_min", 1440)

    fun setIntervalMinutes(context: Context, minutes: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("interval_min", minutes.coerceIn(0, 10_080)).apply()
        changes++
    }

    fun isDue(context: Context, source: WallpaperSource): Boolean {
        if (!source.isOnline) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val minutes = intervalMinutes(context)
        val now = System.currentTimeMillis()
        val last = prefs.getLong("last_fetch", 0L)
        // The very first download always happens, even when the timer is "manual only".
        if (last == 0L) return now - prefs.getLong("last_attempt", 0L) > RETRY_AFTER_FAILURE_MS
        if (minutes <= 0) return false
        return now - last > minutes * 60_000L && now - prefs.getLong("last_attempt", 0L) > RETRY_AFTER_FAILURE_MS
    }

    /** Downloads and stores a wallpaper. Returns true when the stored wallpaper changed. */
    suspend fun fetch(context: Context, source: WallpaperSource): Boolean = withContext(Dispatchers.IO) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("last_attempt", System.currentTimeMillis()).apply()
        try {
            if (source == WallpaperSource.BING) bingDaily = intervalMinutes(context) >= 1440
            val url = imageUrl(source) ?: return@withContext false
            val file = File(context.cacheDir, "wallpaper_download.bin")
            val request = Request.Builder().url(url).header("User-Agent", "Liquid-Launcher").build()
            val saved = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                if (body.contentLength() > MAX_BYTES) return@use false
                file.outputStream().use { out -> body.byteStream().copyTo(out) }
                true
            }
            if (!saved) return@withContext false
            val ok = WallpaperStore.import(context, Uri.fromFile(file))
            file.delete()
            if (ok) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("last_fetch", System.currentTimeMillis()).apply()
            }
            ok
        } catch (_: Throwable) {
            false
        }
    }

    /** With a daily timer Bing shows today's photo; faster timers rotate through its recent ones. */
    @Volatile private var bingDaily = true

    private fun imageUrl(source: WallpaperSource): String? = when (source) {
        WallpaperSource.BING -> {
            val json = get("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-US")
            val base = json?.let {
                val images = JSONObject(it).getJSONArray("images")
                images.getJSONObject(if (bingDaily) 0 else (0 until images.length()).random()).getString("urlbase")
            }
            base?.let { "https://www.bing.com${it}_1920x1080.jpg" }
        }
        WallpaperSource.WALLHAVEN -> {
            val page = (1..3).random()
            val json = get("https://wallhaven.cc/api/v1/search?categories=100&purity=100" +
                "&atleast=1920x1080&ratios=16x9&sorting=toplist&topRange=1M&page=$page")
            val data = json?.let { JSONObject(it).optJSONArray("data") }
            if (data != null && data.length() > 0) {
                data.getJSONObject((0 until data.length()).random()).getString("path")
            } else null
        }
        WallpaperSource.PICSUM -> "https://picsum.photos/1920/1080"
        WallpaperSource.LOCAL -> null
    }

    private fun get(url: String): String? = try {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Liquid-Launcher").build())
            .execute().use { if (it.isSuccessful) it.body?.string() else null }
    } catch (_: Exception) {
        null
    }
}
