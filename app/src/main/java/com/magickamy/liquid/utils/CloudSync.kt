package com.magickamy.liquid.utils

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Keeps your preferences in your own Google Drive, as one small file named "liquid-settings.json".
 * The "drive.file" permission only reaches files this app created, never the rest of your Drive.
 * Sign in on any TV and your look comes with you.
 * What syncs: theme, colors, glass and blur levels, wallpaper source, profile name, weather
 * city and slider source. Never synced: the wallpaper image itself, history and tokens.
 */
object CloudSync {
    private const val FILE_NAME = "liquid-settings.json"
    private const val DRIVE = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"

    /** prefs file -> the keys that sync */
    private val SYNCED: Map<String, Set<String>> = mapOf(
        "theme_prefs" to setOf("theme_mode", "primary_color", "secondary_color", "visual_style",
            "wallpaper_blur", "glass_transparency", "wallpaper_source"),
        "launcher_profile" to setOf("display_name"),
        "launcher_weather" to setOf("manual_city", "manual_lat", "manual_lon"),
        "launcher_home" to setOf("banner_source")
    )

    /** Bumped after settings were restored from the cloud; observers reload what they show. */
    var restored by mutableIntStateOf(0)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()

    /** Upload a few seconds after the last change (no-op unless signed in with Drive access). */
    fun schedulePush(context: Context) {
        val app = context.applicationContext
        if (!GoogleAuth.hasDrive(app)) return
        pending?.cancel()
        pending = scope.launch {
            delay(4_000)
            push(app)
        }
    }

    /** After a fresh sign-in: restore the cloud copy if there is one, otherwise upload this TV's. */
    fun onSignedIn(context: Context) {
        val app = context.applicationContext
        scope.launch {
            if (!pull(app)) push(app)
        }
    }

    /** Returns true if cloud settings existed and were applied. */
    suspend fun pull(context: Context): Boolean {
        val token = GoogleAuth.accessToken(context) ?: return false
        return try {
            val id = findFileId(token) ?: return false
            val body = request(Request.Builder().url("$DRIVE/$id?alt=media")
                .header("Authorization", "Bearer $token").build()) ?: return false
            apply(context, JSONObject(body))
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun push(context: Context): Boolean {
        val token = GoogleAuth.accessToken(context) ?: return false
        return try {
            val id = findFileId(token) ?: createFile(token) ?: return false
            val payload = collect(context).toString().toRequestBody("application/json".toMediaType())
            request(Request.Builder().url("$UPLOAD/$id?uploadType=media")
                .header("Authorization", "Bearer $token").patch(payload).build()) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun findFileId(token: String): String? {
        val url = DRIVE.toHttpUrl().newBuilder()
            .addQueryParameter("q", "name = '$FILE_NAME' and trashed = false")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("fields", "files(id)")
            .build()
        // A failed lookup must not look like "no file yet", or every error would add a duplicate.
        val body = request(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
            ?: throw IOException("Drive lookup failed")
        val files = JSONObject(body).optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private fun createFile(token: String): String? {
        val meta = JSONObject().put("name", FILE_NAME).put("mimeType", "application/json")
        val body = request(Request.Builder().url(DRIVE)
            .header("Authorization", "Bearer $token")
            .post(meta.toString().toRequestBody("application/json".toMediaType())).build()) ?: return null
        return JSONObject(body).optString("id").ifBlank { null }
    }

    private fun request(request: Request): String? =
        client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }

    private fun collect(context: Context): JSONObject {
        val root = JSONObject().put("v", 1).put("updated", System.currentTimeMillis())
        for ((file, keys) in SYNCED) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val section = JSONObject()
            for (key in keys) {
                val (type, value) = when (val v = prefs.all[key]) {
                    is String -> "s" to v
                    is Int -> "i" to v
                    is Long -> "l" to v
                    is Float -> "f" to v.toDouble()
                    is Boolean -> "b" to v
                    else -> continue
                }
                section.put(key, JSONObject().put("t", type).put("v", value))
            }
            root.put(file, section)
        }
        return root
    }

    private fun apply(context: Context, root: JSONObject) {
        for ((file, keys) in SYNCED) {
            val section = root.optJSONObject(file) ?: continue
            val edit = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for (key in keys) {
                val entry = section.optJSONObject(key) ?: continue
                when (entry.optString("t")) {
                    "s" -> edit.putString(key, entry.getString("v"))
                    "i" -> edit.putInt(key, entry.getInt("v"))
                    "l" -> edit.putLong(key, entry.getLong("v"))
                    "f" -> edit.putFloat(key, entry.getDouble("v").toFloat())
                    "b" -> edit.putBoolean(key, entry.getBoolean("v"))
                }
            }
            edit.apply()
        }
        // A manual weather city was restored: force a refresh next time.
        context.getSharedPreferences("launcher_weather", Context.MODE_PRIVATE).edit().putLong("weather_at", 0L).apply()
        WeatherRepository.notifyChanged()
        HomeSettings.notifyChanged()
        restored++
    }
}
