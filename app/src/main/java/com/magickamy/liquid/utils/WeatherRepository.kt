package com.magickamy.liquid.utils

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import com.magickamy.liquid.core.sync.SyncRecorder
import java.util.concurrent.TimeUnit

data class WeatherInfo(val temperature: Int, val code: Int, val isDay: Boolean, val city: String?) {
    /** A compact emoji for the WMO weather code. */
    val emoji: String get() = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "🌤️" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..57 -> "🌦️"
        in 61..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }
}

/**
 * Current weather for the launcher, with no API key: the TV's rough location comes from its
 * public IP address (ipwho.is) and the conditions from Open-Meteo. Both are cached, so the
 * network is touched at most every 30 minutes (and the location once a day).
 */
data class CityResult(val name: String, val region: String?, val country: String?, val latitude: Float, val longitude: Float) {
    val label: String get() = listOfNotNull(name, region?.takeIf { it.isNotBlank() && it != name },
        country?.takeIf { it.isNotBlank() }).joinToString(", ")
}

object WeatherRepository {
    /** Bumped when the location setting changes so the weather card reloads. */
    var changes by mutableIntStateOf(0)
        private set

    private const val PREFS = "launcher_weather"
    private const val WEATHER_TTL_MS = 30 * 60 * 1000L
    private const val LOCATION_TTL_MS = 24 * 60 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun cached(context: Context): WeatherInfo? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("temp")) return null
        return WeatherInfo(p.getInt("temp", 0), p.getInt("code", 0), p.getBoolean("day", true),
            p.getString("city", null))
    }

    /** Returns fresh data when the cache is stale, otherwise the cached value; null if neither. */
    fun refresh(context: Context): WeatherInfo? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - p.getLong("weather_at", 0L) < WEATHER_TTL_MS) return cached(context)

        var lat = p.getFloat("lat", Float.NaN)
        var lon = p.getFloat("lon", Float.NaN)
        var city = p.getString("city", null)
        val manual = p.getString("manual_city", null)
        if (manual != null) {
            lat = p.getFloat("manual_lat", Float.NaN)
            lon = p.getFloat("manual_lon", Float.NaN)
            city = manual
        } else if (lat.isNaN() || lon.isNaN() || now - p.getLong("location_at", 0L) > LOCATION_TTL_MS) {
            val found = locate()
            if (found != null) {
                lat = found.first; lon = found.second; city = found.third
                p.edit().putFloat("lat", lat).putFloat("lon", lon).putString("city", city)
                    .putLong("location_at", now).apply()
            }
        }
        if (lat.isNaN() || lon.isNaN()) return cached(context)

        val body = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code,is_day&timezone=auto") ?: return cached(context)
        return try {
            val current = JSONObject(body).getJSONObject("current")
            val info = WeatherInfo(
                temperature = Math.round(current.getDouble("temperature_2m")).toInt(),
                code = current.getInt("weather_code"),
                isDay = current.optInt("is_day", 1) == 1,
                city = city)
            p.edit().putInt("temp", info.temperature).putInt("code", info.code)
                .putBoolean("day", info.isDay).putString("city", city)
                .putLong("weather_at", now).apply()
            info
        } catch (_: Exception) {
            cached(context)
        }
    }

    /** The city chosen in Settings, or null while the location is automatic. */
    fun manualCity(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("manual_city", null)

    fun setManualCity(context: Context, city: CityResult) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("manual_city", city.name)
            .putFloat("manual_lat", city.latitude).putFloat("manual_lon", city.longitude)
            .putLong("weather_at", 0L).apply()
        changes++
        SyncRecorder.preference(context, "weather", syncPayload(context))
    }

    internal fun notifyChanged() { changes++ }

    fun useAutomaticLocation(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("manual_city").remove("manual_lat").remove("manual_lon")
            .putLong("weather_at", 0L).putLong("location_at", 0L).apply()
        changes++
        SyncRecorder.preference(context, "weather", syncPayload(context))
    }

    internal fun resetSyncedSettings(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("manual_city").remove("manual_lat").remove("manual_lon")
            .putLong("weather_at", 0L).putLong("location_at", 0L).apply()
        changes++
    }

    internal fun syncPayload(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val city = prefs.getString("manual_city", null)
        return JSONObject().put("manual", city != null).put("city", city ?: JSONObject.NULL)
            .put("latitude", if (city != null) prefs.getFloat("manual_lat", 0f).toDouble() else JSONObject.NULL)
            .put("longitude", if (city != null) prefs.getFloat("manual_lon", 0f).toDouble() else JSONObject.NULL)
            .toString()
    }

    internal fun applySynced(context: Context, payload: String) {
        val json = JSONObject(payload)
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("weather_at", 0L)
        if (json.optBoolean("manual") && !json.isNull("city")) {
            edit.putString("manual_city", json.getString("city"))
                .putFloat("manual_lat", json.getDouble("latitude").toFloat())
                .putFloat("manual_lon", json.getDouble("longitude").toFloat())
        } else {
            edit.remove("manual_city").remove("manual_lat").remove("manual_lon").putLong("location_at", 0L)
        }
        edit.apply()
        changes++
    }

    /** City search for the Settings picker (Open-Meteo geocoding, no key). Blocking: call off the main thread. */
    fun searchCities(query: String): List<CityResult> {
        if (query.isBlank()) return emptyList()
        val language = java.util.Locale.getDefault().language.ifBlank { "en" }
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
            java.net.URLEncoder.encode(query.trim(), "UTF-8") + "&count=8&language=$language&format=json"
        val body = get(url) ?: return emptyList()
        return try {
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            (0 until results.length()).map { i ->
                val o = results.getJSONObject(i)
                CityResult(o.getString("name"), o.optString("admin1").ifBlank { null },
                    o.optString("country").ifBlank { null },
                    o.getDouble("latitude").toFloat(), o.getDouble("longitude").toFloat())
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun locate(): Triple<Float, Float, String?>? {
        get("https://ipwho.is/")?.let { json ->
            try {
                val o = JSONObject(json)
                if (o.optBoolean("success", false)) {
                    return Triple(o.getDouble("latitude").toFloat(), o.getDouble("longitude").toFloat(),
                        o.optString("city").ifBlank { null })
                }
            } catch (_: Exception) { }
        }
        get("http://ip-api.com/json/?fields=status,lat,lon,city")?.let { json ->
            try {
                val o = JSONObject(json)
                if (o.optString("status") == "success") {
                    return Triple(o.getDouble("lat").toFloat(), o.getDouble("lon").toFloat(),
                        o.optString("city").ifBlank { null })
                }
            } catch (_: Exception) { }
        }
        return null
    }

    private fun get(url: String): String? = try {
        client.newCall(Request.Builder().url(url).build()).execute().use {
            if (it.isSuccessful) it.body?.string() else null
        }
    } catch (_: Exception) {
        null
    }
}
