package com.magickamy.liquid.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.magickamy.liquid.R
import com.magickamy.liquid.components.SettingsColorSwatch
import com.magickamy.liquid.components.SettingsOptionRow
import com.magickamy.liquid.components.SettingsSectionTitle
import com.magickamy.liquid.components.SettingsSliderRow
import com.magickamy.liquid.components.SettingsSubPage
import com.magickamy.liquid.ui.theme.ThemeManager
import com.magickamy.liquid.ui.theme.ThemeMode
import com.magickamy.liquid.ui.theme.ThemeSettings
import com.magickamy.liquid.ui.theme.VisualStyle
import com.magickamy.liquid.ui.theme.WallpaperSource
import com.magickamy.liquid.ui.theme.WallpaperStore
import com.magickamy.liquid.screens.NumberChoiceDialog
import com.magickamy.liquid.utils.OnlineWallpaper
import com.magickamy.liquid.utils.PosterCutout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.magickamy.liquid.ui.theme.defaultSecondaryColor
import com.magickamy.liquid.ui.theme.colorOptions
import com.magickamy.liquid.ui.theme.colorOptionNames
import com.magickamy.liquid.ui.theme.defaultPrimaryColor

/**
 * Full-page Theme settings (theme mode + primary colour).
 *
 * Replaces the previous inline drop-down card so that it can be
 * navigated comfortably with an Android TV remote.
 */
@Composable
fun ThemeSettingsScreen(
    navController: NavController?,
    onThemeSettingsChanged: (ThemeSettings) -> Unit = {}
) {
    val context = LocalContext.current
    val themeManager = remember { ThemeManager(context) }
    var themeSettings by remember { mutableStateOf(themeManager.loadThemeSettings()) }

    val colorRows = remember { colorOptions.withIndex().chunked(6) }

    fun update(newSettings: ThemeSettings) {
        themeSettings = newSettings
        themeManager.saveThemeSettings(newSettings)
        onThemeSettingsChanged(newSettings)
    }

    val scope = rememberCoroutineScope()
    var showWallpaperTimer by remember { mutableStateOf(false) }
    if (showWallpaperTimer) {
        NumberChoiceDialog(
            title = stringResource(R.string.wallpaper_timer_title),
            presets = listOf(0, 5, 15, 30, 60, 180, 360, 720, 1440).map { wallpaperIntervalLabel(it) to it },
            current = OnlineWallpaper.intervalMinutes(context),
            customHint = stringResource(R.string.wallpaper_timer_custom_hint),
            customMin = 1, customMax = 10_080,
            onSelect = { OnlineWallpaper.setIntervalMinutes(context, it) },
            onDismiss = { showWallpaperTimer = false }
        )
    }
    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { WallpaperStore.import(context, uri) }
            if (saved) update(themeSettings.copy(wallpaperVersion = System.currentTimeMillis(),
                wallpaperSource = WallpaperSource.LOCAL))
            else Toast.makeText(context, R.string.wallpaper_failed, Toast.LENGTH_SHORT).show()
        }
    }

    SettingsSubPage(
        title = stringResource(R.string.theme_settings),
        navController = navController,
        icon = Icons.Default.FormatColorFill
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            // ---------- Theme mode ----------
            item(key = "theme-mode-title") {
                SettingsSectionTitle(stringResource(R.string.theme_mode))
            }
            item(key = "theme-mode-light") {
                SettingsOptionRow(
                    label = stringResource(R.string.theme_light),
                    isSelected = themeSettings.themeMode == ThemeMode.LIGHT,
                    onSelect = { update(themeSettings.copy(themeMode = ThemeMode.LIGHT)) }
                )
            }
            item(key = "theme-mode-dark") {
                SettingsOptionRow(
                    label = stringResource(R.string.theme_dark),
                    isSelected = themeSettings.themeMode == ThemeMode.DARK,
                    onSelect = { update(themeSettings.copy(themeMode = ThemeMode.DARK)) }
                )
            }
            item(key = "theme-mode-system") {
                SettingsOptionRow(
                    label = stringResource(R.string.theme_system),
                    isSelected = themeSettings.themeMode == ThemeMode.SYSTEM,
                    onSelect = { update(themeSettings.copy(themeMode = ThemeMode.SYSTEM)) }
                )
            }

            item(key = "theme-mode-space") { Spacer(modifier = Modifier.height(20.dp)) }
            item(key = "theme-style-title") { SettingsSectionTitle(stringResource(R.string.theme_style)) }
            items(VisualStyle.entries, key = { "theme-style-${it.name}" }) { style ->
                SettingsOptionRow(
                    label = stringResource(when (style) {
                        VisualStyle.DEFAULT -> R.string.style_default
                        VisualStyle.GLASS -> R.string.style_glass
                        VisualStyle.NEON_GLASS -> R.string.style_neon_glass
                        VisualStyle.LIQUID_GLASS -> R.string.style_liquid_glass
                    }),
                    description = stringResource(when (style) {
                        VisualStyle.DEFAULT -> R.string.style_default_hint
                        VisualStyle.GLASS -> R.string.style_glass_hint
                        VisualStyle.NEON_GLASS -> R.string.style_neon_glass_hint
                        VisualStyle.LIQUID_GLASS -> R.string.style_liquid_glass_hint
                    }),
                    isSelected = themeSettings.style == style,
                    onSelect = { update(themeSettings.copy(style = style)) }
                )
            }
            item(key = "theme-style-space") { Spacer(modifier = Modifier.height(24.dp)) }

            // ---------- Liquid Glass: wallpaper, blur and transparency ----------
            if (themeSettings.style == VisualStyle.LIQUID_GLASS) {
                item(key = "theme-wallpaper-title") {
                    SettingsSectionTitle(stringResource(R.string.wallpaper_title))
                }
                item(key = "theme-wallpaper-choose") {
                    SettingsOptionRow(
                        label = stringResource(R.string.wallpaper_choose),
                        description = stringResource(R.string.wallpaper_choose_hint),
                        isSelected = false,
                        onSelect = {
                            try {
                                wallpaperPicker.launch(PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } catch (_: Exception) {
                                Toast.makeText(context, R.string.wallpaper_failed,
                                    Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
                // Online wallpapers (no account needed): downloaded once, refreshed about daily.
                item(key = "theme-wallpaper-online-title") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSectionTitle(stringResource(R.string.wallpaper_online_title))
                }
                listOf(
                    WallpaperSource.BING to R.string.wallpaper_source_bing,
                    WallpaperSource.WALLHAVEN to R.string.wallpaper_source_wallhaven,
                    WallpaperSource.PICSUM to R.string.wallpaper_source_picsum
                ).forEach { (source, label) ->
                    item(key = "theme-wallpaper-$source") {
                        SettingsOptionRow(
                            label = stringResource(label),
                            isSelected = themeSettings.wallpaperSource == source,
                            onSelect = {
                                update(themeSettings.copy(wallpaperSource = source))
                                scope.launch {
                                    val ok = OnlineWallpaper.fetch(context, source)
                                    if (ok) update(themeSettings.copy(wallpaperSource = source,
                                        wallpaperVersion = System.currentTimeMillis()))
                                    else Toast.makeText(context, R.string.wallpaper_online_failed,
                                        Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
                if (themeSettings.wallpaperSource.isOnline) {
                    item(key = "theme-wallpaper-timer") {
                        val minutes = OnlineWallpaper.intervalMinutes(context)
                        SettingsOptionRow(
                            label = stringResource(R.string.wallpaper_timer_title),
                            description = wallpaperIntervalLabel(minutes),
                            isSelected = false,
                            onSelect = { showWallpaperTimer = true }
                        )
                    }
                    item(key = "theme-wallpaper-refresh") {
                        SettingsOptionRow(
                            label = stringResource(R.string.wallpaper_online_refresh),
                            isSelected = false,
                            onSelect = {
                                scope.launch {
                                    val ok = OnlineWallpaper.fetch(context, themeSettings.wallpaperSource)
                                    if (ok) update(themeSettings.copy(wallpaperVersion = System.currentTimeMillis()))
                                    else Toast.makeText(context, R.string.wallpaper_online_failed,
                                        Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
                if (themeSettings.wallpaperVersion != 0L) {
                    item(key = "theme-wallpaper-remove") {
                        SettingsOptionRow(
                            label = stringResource(R.string.wallpaper_remove),
                            isSelected = false,
                            onSelect = {
                                WallpaperStore.clear(context)
                                update(themeSettings.copy(wallpaperVersion = 0L,
                                    wallpaperSource = WallpaperSource.LOCAL))
                            }
                        )
                    }
                    item(key = "theme-wallpaper-blur") {
                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsSliderRow(
                            label = stringResource(R.string.wallpaper_blur),
                            value = themeSettings.wallpaperBlur,
                            onValueChange = { update(themeSettings.copy(wallpaperBlur = it)) },
                            focusKey = "theme-wallpaper-blur"
                        )
                    }
                    item(key = "theme-wallpaper-dim") {
                        SettingsSliderRow(
                            label = stringResource(R.string.wallpaper_dim),
                            value = themeSettings.wallpaperDim,
                            onValueChange = { update(themeSettings.copy(wallpaperDim = it)) },
                            focusKey = "theme-wallpaper-dim"
                        )
                    }
                }
                item(key = "theme-cutout-status") {
                    SettingsOptionRow(
                        label = stringResource(R.string.cutout_title),
                        description = stringResource(R.string.cutout_retry_hint, PosterCutout.status),
                        isSelected = false,
                        onSelect = {
                            PosterCutout.resetFailures()
                            Toast.makeText(context, PosterCutout.status, Toast.LENGTH_SHORT).show()
                        }
                    )
                }
                item(key = "theme-glass-transparency") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSliderRow(
                        label = stringResource(R.string.glass_transparency),
                        value = themeSettings.glassTransparency,
                        onValueChange = { update(themeSettings.copy(glassTransparency = it)) },
                        focusKey = "theme-glass-transparency"
                    )
                }
                item(key = "theme-wallpaper-space") { Spacer(modifier = Modifier.height(24.dp)) }
            }

            // ---------- Primary colour ----------
            item(key = "theme-primary-title") {
                SettingsSectionTitle(stringResource(R.string.primary_color))
            }

            // Ten named swatches in two RTL-aware rows of five, without reordering saved choices.
            items(count = colorRows.size, key = { "theme-primary-row-$it" }) { rowIndex ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    colorRows[rowIndex].forEach { (index, color) ->
                        val name = stringResource(colorOptionNames[index])
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SettingsColorSwatch(
                                color = color,
                                isSelected = themeSettings.primaryColor == color,
                                onSelect = { update(themeSettings.copy(primaryColor = color)) },
                                focusKey = "theme-primary-${color.toArgb()}",
                                label = name,
                                accessibilityLabel = "${stringResource(R.string.primary_color)}: $name"
                            )
                        }
                    }
                }
            }

            item(key = "theme-primary-space") { Spacer(modifier = Modifier.height(24.dp)) }
            item(key = "theme-secondary-title") { SettingsSectionTitle(stringResource(R.string.secondary_color)) }
            items(count = colorRows.size, key = { "theme-secondary-row-$it" }) { rowIndex ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    colorRows[rowIndex].forEach { (index, color) ->
                        val name = stringResource(colorOptionNames[index])
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SettingsColorSwatch(color, themeSettings.secondaryColor == color,
                                onSelect = { update(themeSettings.copy(secondaryColor = color)) },
                                focusKey = "theme-secondary-${color.toArgb()}",
                                label = name,
                                accessibilityLabel = "${stringResource(R.string.secondary_color)}: $name")
                        }
                    }
                }
            }
            item(key = "theme-style-reset") {
                SettingsOptionRow(
                    label = stringResource(R.string.theme_reset_style),
                    isSelected = false,
                    onSelect = { update(themeSettings.copy(style = ThemeSettings().style,
                        primaryColor = defaultPrimaryColor, secondaryColor = defaultSecondaryColor)) }
                )
            }
            item(key = "theme-bottom-hint") {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.theme_color_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

/** "Every 30 minutes", "Every 3 hours", "Daily"... for the wallpaper timer. */
@Composable
private fun wallpaperIntervalLabel(minutes: Int): String = when {
    minutes <= 0 -> stringResource(R.string.wallpaper_timer_manual)
    minutes == 1440 -> stringResource(R.string.wallpaper_timer_daily)
    minutes % 60 == 0 -> stringResource(R.string.wallpaper_timer_hours, minutes / 60)
    else -> stringResource(R.string.wallpaper_timer_minutes, minutes)
}
