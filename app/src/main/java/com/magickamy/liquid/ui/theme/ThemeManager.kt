package com.magickamy.liquid.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import org.json.JSONObject
import com.magickamy.liquid.core.sync.SyncRecorder

class ThemeManager(private val context: Context) {
    companion object {
        var remoteChanges by mutableIntStateOf(0)
            private set
    }
    private val prefs: SharedPreferences = context.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE)

    fun saveThemeSettings(settings: ThemeSettings) {
        prefs.edit {
            putString("theme_mode", settings.themeMode.name)
            putInt("primary_color", supportedThemeColor(settings.primaryColor).toArgb())
            putInt("secondary_color", supportedThemeColor(settings.secondaryColor).toArgb())
            putString("visual_style", settings.style.name)
            putLong("wallpaper_version", settings.wallpaperVersion)
            putString("wallpaper_source", settings.wallpaperSource.name)
            putFloat("wallpaper_blur", settings.wallpaperBlur.coerceIn(0f, 1f))
            putFloat("wallpaper_dim", settings.wallpaperDim.coerceIn(0f, 1f))
            putFloat("glass_transparency", settings.glassTransparency.coerceIn(0f, 1f))
        }
    }

    fun recordThemeSettings(settings: ThemeSettings) {
        SyncRecorder.preference(context, "theme", syncPayload(settings))
    }

    internal fun currentSyncPayload(): String = syncPayload(loadThemeSettings())

    private fun syncPayload(settings: ThemeSettings): String {
        val json = JSONObject()
            .put("theme_mode", settings.themeMode.name)
            .put("primary_color", supportedThemeColor(settings.primaryColor).toArgb())
            .put("secondary_color", supportedThemeColor(settings.secondaryColor).toArgb())
            .put("visual_style", settings.style.name)
            .put("wallpaper_blur", settings.wallpaperBlur.coerceIn(0f, 1f).toDouble())
            .put("wallpaper_dim", settings.wallpaperDim.coerceIn(0f, 1f).toDouble())
            .put("glass_transparency", settings.glassTransparency.coerceIn(0f, 1f).toDouble())
        if (settings.wallpaperSource != WallpaperSource.LOCAL) json.put("wallpaper_source", settings.wallpaperSource.name)
        return json.toString()
    }

    internal fun resetSyncedSettings() {
        prefs.edit {
            putString("theme_mode", ThemeMode.SYSTEM.name)
            putInt("primary_color", defaultPrimaryColor.toArgb())
            putInt("secondary_color", defaultSecondaryColor.toArgb())
            putString("visual_style", VisualStyle.LIQUID_GLASS.name)
            remove("wallpaper_source")
            putFloat("wallpaper_blur", 0.35f)
            putFloat("wallpaper_dim", 0f)
            putFloat("glass_transparency", 0.5f)
        }
        remoteChanges++
    }

    internal fun applySynced(payload: String) {
        val json = JSONObject(payload)
        val mode = ThemeMode.entries.firstOrNull { it.name == json.optString("theme_mode") } ?: ThemeMode.SYSTEM
        val style = VisualStyle.fromStored(json.optString("visual_style"))
        val editor = prefs.edit()
            .putString("theme_mode", mode.name)
            .putInt("primary_color", supportedThemeColor(Color(json.optInt("primary_color", defaultPrimaryColor.toArgb()))).toArgb())
            .putInt("secondary_color", supportedThemeColor(Color(json.optInt("secondary_color", defaultSecondaryColor.toArgb()))).toArgb())
            .putString("visual_style", style.name)
            .putFloat("wallpaper_blur", json.optDouble("wallpaper_blur", 0.35).toFloat().coerceIn(0f, 1f))
            .putFloat("wallpaper_dim", json.optDouble("wallpaper_dim", 0.0).toFloat().coerceIn(0f, 1f))
            .putFloat("glass_transparency", json.optDouble("glass_transparency", 0.5).toFloat().coerceIn(0f, 1f))
        val source = json.optString("wallpaper_source", "")
        if (source.isNotBlank()) editor.putString("wallpaper_source", WallpaperSource.fromStored(source).name)
        editor.apply()
        remoteChanges++
    }

    fun loadThemeSettings(): ThemeSettings {
        // One-time move to the Liquid Glass look for installs that predate it.
        if (!prefs.getBoolean("liquid_glass_applied", false)) {
            prefs.edit {
                putString("visual_style", VisualStyle.LIQUID_GLASS.name)
                putInt("primary_color", defaultPrimaryColor.toArgb())
                putInt("secondary_color", defaultSecondaryColor.toArgb())
                putBoolean("liquid_glass_applied", true)
            }
        }
        val themeModeStr = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        val themeMode = try {
            ThemeMode.valueOf(themeModeStr)
        } catch (e: IllegalArgumentException) {
            ThemeMode.SYSTEM
        }
        
        // getInt throws for older string-based selections. Read the raw values
        // so both an old ARGB and an old color name can be normalized in place.
        val stored = prefs.all
        val (primary, secondary) = normalizeStoredThemeColors(
            stored["primary_color"], stored["secondary_color"]
        ) { primaryArgb, secondaryArgb ->
            prefs.edit {
                putInt("primary_color", primaryArgb)
                putInt("secondary_color", secondaryArgb)
            }
        }
        return ThemeSettings(
            themeMode = themeMode,
            primaryColor = primary,
            secondaryColor = secondary,
            style = VisualStyle.fromStored(prefs.getString("visual_style", null)),
            wallpaperVersion = prefs.getLong("wallpaper_version", 0L),
            wallpaperSource = WallpaperSource.fromStored(prefs.getString("wallpaper_source", null)),
            wallpaperBlur = prefs.getFloat("wallpaper_blur", 0.35f).coerceIn(0f, 1f),
            wallpaperDim = prefs.getFloat("wallpaper_dim", 0f).coerceIn(0f, 1f),
            glassTransparency = prefs.getFloat("glass_transparency", 0.5f).coerceIn(0f, 1f)
        )
    }
}

@Composable
fun rememberThemeManager(): ThemeManager {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember { ThemeManager(context) }
}

@Composable
fun rememberAppThemeSettings(): MutableState<ThemeSettings> {
    val themeManager = rememberThemeManager()
    val settings = remember { mutableStateOf(themeManager.loadThemeSettings()) }
    return settings
}