package com.magickamy.liquid.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.magickamy.liquid.R
import com.magickamy.liquid.components.SettingsOptionRow
import com.magickamy.liquid.components.SettingsSectionTitle
import com.magickamy.liquid.components.SettingsStepperRow
import com.magickamy.liquid.components.SettingsSubPage
import com.magickamy.liquid.ui.theme.Button
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.LiqueedCapsule
import com.magickamy.liquid.ui.theme.LiqueedPreset
import com.magickamy.liquid.ui.theme.LiqueedSettings
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.utils.DeviceUtils
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Settings > Liqueed glass: connect the backdrop provider (live blur and edge refraction) and
 * adjust Liqueed's glass parameters. Everything applies instantly to the whole app.
 */
@Composable
fun LiqueedSettingsScreen(navController: NavController?) {
    val context = LocalContext.current
    val params = LiqueedSettings.params

    SettingsSubPage(
        title = stringResource(R.string.liqueed_title),
        navController = navController,
        icon = Icons.Default.AutoAwesome
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // ---------- Live preview ----------
            item(key = "liqueed-preview") {
                LiqueedPreview()
                Spacer(Modifier.height(20.dp))
            }

            // ---------- Backdrop provider ----------
            item(key = "liqueed-backdrop-title") {
                SettingsSectionTitle(stringResource(R.string.liqueed_backdrop_title))
            }
            item(key = "liqueed-backdrop-toggle") {
                SettingsOptionRow(
                    label = stringResource(R.string.liqueed_backdrop_toggle),
                    description = stringResource(R.string.liqueed_backdrop_hint),
                    isSelected = params.backdrop,
                    onSelect = { LiqueedSettings.update(context) { it.copy(backdrop = !it.backdrop) } },
                    focusKey = "liqueed-backdrop"
                )
            }
            item(key = "liqueed-backdrop-status") {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusLine(
                        stringResource(if (params.backdrop) R.string.liqueed_status_connected
                            else R.string.liqueed_status_disconnected), params.backdrop)
                    StatusLine(
                        stringResource(if (LiqueedSettings.blurSupported) R.string.liqueed_blur_ok
                            else R.string.liqueed_blur_unsupported), LiqueedSettings.blurSupported)
                    StatusLine(
                        stringResource(if (LiqueedSettings.refractionSupported) R.string.liqueed_refraction_ok
                            else R.string.liqueed_refraction_unsupported), LiqueedSettings.refractionSupported)
                    Text(stringResource(R.string.liqueed_device_api, android.os.Build.VERSION.RELEASE,
                        android.os.Build.VERSION.SDK_INT),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.liqueed_sharp_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.liqueed_style_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(16.dp))
            }

            // ---------- Presets ----------
            item(key = "liqueed-preset-title") {
                SettingsSectionTitle(stringResource(R.string.liqueed_preset_title))
            }
            LiqueedPreset.entries.forEach { preset ->
                item(key = "liqueed-preset-${preset.name}") {
                    SettingsOptionRow(
                        label = stringResource(when (preset) {
                            LiqueedPreset.DEFAULT -> R.string.liqueed_preset_default
                            LiqueedPreset.CLEAR -> R.string.liqueed_preset_clear
                            LiqueedPreset.FROSTED -> R.string.liqueed_preset_frosted
                            LiqueedPreset.AURORA -> R.string.liqueed_preset_aurora
                            LiqueedPreset.SMOKE -> R.string.liqueed_preset_smoke
                        }),
                        isSelected = params.preset == preset,
                        onSelect = { LiqueedSettings.selectPreset(context, preset) },
                        focusKey = "liqueed-preset-${preset.name}"
                    )
                }
            }
            item(key = "liqueed-preset-space") { Spacer(Modifier.height(16.dp)) }

            // ---------- Parameters ----------
            item(key = "liqueed-params-title") {
                SettingsSectionTitle(stringResource(R.string.liqueed_params_title))
            }
            item(key = "liqueed-blur") {
                LiqueedSliderRow(stringResource(R.string.liqueed_param_blur), params.blur,
                    0f, LiqueedSettings.BLUR_MAX, 0.02f, { percent(it) }, "liqueed-blur") { v ->
                    LiqueedSettings.update(context) { it.copy(blur = v) }
                }
            }
            item(key = "liqueed-refraction") {
                LiqueedSliderRow(stringResource(R.string.liqueed_param_refraction), params.refraction,
                    0f, LiqueedSettings.REFRACTION_MAX, 0.05f, { percent(it) }, "liqueed-refraction") { v ->
                    LiqueedSettings.update(context) { it.copy(refraction = v) }
                }
            }
            item(key = "liqueed-opacity") {
                LiqueedSliderRow(stringResource(R.string.liqueed_param_opacity), params.opacity,
                    0f, LiqueedSettings.OPACITY_MAX, 0.02f, { percent(it) }, "liqueed-opacity") { v ->
                    LiqueedSettings.update(context) { it.copy(opacity = v) }
                }
            }
            item(key = "liqueed-dispersion") {
                LiqueedSliderRow("Edge dispersion", params.dispersion, 0f, 1f, 0.02f,
                    { percent(it) }, "liqueed-dispersion") { v ->
                    LiqueedSettings.update(context) { it.copy(dispersion = v) }
                }
            }
            item(key = "liqueed-thickness") {
                LiqueedSliderRow("Optical thickness", params.opticalThickness, 0f, 1f, 0.02f,
                    { percent(it) }, "liqueed-thickness") { v ->
                    LiqueedSettings.update(context) { it.copy(opticalThickness = v) }
                }
            }
            item(key = "liqueed-perimeter-lens") {
                LiqueedSliderRow("Perimeter lens", params.perimeterLens, 0f, 1f, 0.02f,
                    { percent(it) }, "liqueed-perimeter-lens") { v ->
                    LiqueedSettings.update(context) { it.copy(perimeterLens = v) }
                }
            }
            item(key = "liqueed-swirl") {
                LiqueedSliderRow("Swirl", params.swirl, 0f, 1f, 0.01f,
                    { percent(it) }, "liqueed-swirl") { v ->
                    LiqueedSettings.update(context) { it.copy(swirl = v) }
                }
            }
            item(key = "liqueed-rim") {
                LiqueedSliderRow(stringResource(R.string.liqueed_param_rim), params.rim,
                    LiqueedSettings.RIM_MIN, LiqueedSettings.RIM_MAX, 0.25f,
                    { String.format(Locale.US, "%.2f dp", it) }, "liqueed-rim") { v ->
                    LiqueedSettings.update(context) { it.copy(rim = v) }
                }
            }
            item(key = "liqueed-shadow") {
                LiqueedSliderRow(stringResource(R.string.liqueed_param_shadow), params.shadow,
                    0f, LiqueedSettings.SHADOW_MAX, 0.1f, { percent(it) }, "liqueed-shadow") { v ->
                    LiqueedSettings.update(context) { it.copy(shadow = v) }
                }
            }
            item(key = "liqueed-reset") {
                Spacer(Modifier.height(8.dp))
                SettingsOptionRow(
                    label = stringResource(R.string.liqueed_reset),
                    description = stringResource(R.string.liqueed_reset_hint),
                    isSelected = false,
                    onSelect = { LiqueedSettings.reset(context) },
                    focusKey = "liqueed-reset"
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun percent(value: Float) = "${(value * 100).roundToInt()}%"

@Composable
private fun StatusLine(text: String, ok: Boolean) {
    Text(
        text = (if (ok) "✓  " else "•  ") + text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A small stage that uses the real glass, so each change is visible straight away. */
@Composable
private fun LiqueedPreview() {
    Column(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(28.dp), Liqueed.Default)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.liqueed_preview_title), color = Color.White,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.liqueed_preview_text), color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {}) { Text(stringResource(R.string.liqueed_preview_button)) }
            LiqueedCapsule {
                Icon(Icons.Default.Search, contentDescription = null, tint = Color.White,
                    modifier = Modifier.padding(8.dp).size(22.dp))
                Icon(Icons.Default.Favorite, contentDescription = null, tint = Color.White,
                    modifier = Modifier.padding(8.dp).size(22.dp))
            }
        }
    }
}

/** D-pad: − / + steps. Touch: a normal slider. Both write through [onChange] at once. */
@Composable
private fun LiqueedSliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    format: (Float) -> String,
    focusKey: String,
    onChange: (Float) -> Unit
) {
    fun snap(v: Float) = ((((v - min) / step).roundToInt()) * step + min).coerceIn(min, max)
    if (DeviceUtils.isTv(LocalContext.current)) {
        SettingsStepperRow(
            label = label,
            valueText = format(value),
            onDecrease = { onChange(snap(value - step)) },
            onIncrease = { onChange(snap(value + step)) },
            canDecrease = value > min + step / 4f,
            canIncrease = value < max - step / 4f,
            focusKey = focusKey
        )
    } else {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Text(format(value), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = value.coerceIn(min, max),
                onValueChange = { onChange(it.coerceIn(min, max)) },
                valueRange = min..max,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f))
            )
        }
    }
}
