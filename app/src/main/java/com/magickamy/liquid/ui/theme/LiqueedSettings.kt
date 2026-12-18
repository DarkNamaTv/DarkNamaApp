package com.magickamy.liquid.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The colour palettes Liqueed ships, selectable in Settings > Liqueed glass. */
enum class LiqueedPreset(val tokens: LiqueedTokens) {
    DEFAULT(Liqueed.Default), CLEAR(Liqueed.Clear), FROSTED(Liqueed.Frosted),
    AURORA(Liqueed.Aurora), SMOKE(Liqueed.Smoke)
}

/** Everything the user can change. The numbers are Liqueed's own defaults until moved. */
@Immutable
data class LiqueedParams(
    /** Connect the backdrop provider: glass samples the wallpaper (live blur and refraction). */
    val backdrop: Boolean = true,
    val preset: LiqueedPreset = LiqueedPreset.DEFAULT,
    val blur: Float = 0.05f,
    val refraction: Float = 1.0f,
    val opacity: Float = 0.05f,
    val dispersion: Float = 1.0f,
    val opticalThickness: Float = 1.0f,
    val perimeterLens: Float = 1.0f,
    val swirl: Float = 0.35f,
    /** Rim (border) width in dp. */
    val rim: Float = 1f,
    /** Shadow depth, as a multiple of each surface's own elevation. */
    val shadow: Float = 1f
)

/**
 * User-adjustable Liqueed parameters, applied to every glass surface at draw time. They scale each
 * surface's own value (a "clear" card stays clearer than a "frosted" bar), so moving a slider
 * changes the whole app's glass together. Changes take effect immediately.
 */
object LiqueedSettings {
    private const val PREFS = "liqueed_glass"

    const val BLUR_MAX = 1f
    const val REFRACTION_MAX = 1f
    const val OPACITY_MAX = 0.8f
    const val DISPERSION_MAX = 1f
    const val OPTICAL_THICKNESS_MAX = 1f
    const val PERIMETER_LENS_MAX = 1f
    const val SWIRL_MAX = 1f
    const val RIM_MIN = 0.5f
    const val RIM_MAX = 3f
    const val SHADOW_MAX = 2f

    var params by mutableStateOf(LiqueedParams())
        private set
    private var loaded = false

    /** Live blur needs Android 12, edge refraction (the AGSL shader) Android 13. */
    val blurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val refractionSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun ensureLoaded(context: Context): Boolean {
        if (!loaded) {
            loaded = true
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = LiqueedParams()
            val applyRequestedProfile = prefs.getInt("optical_profile_version", 0) < 2
            val preset = LiqueedPreset.entries.firstOrNull { it.name == prefs.getString("preset", null) } ?: d.preset
            params = LiqueedParams(
                backdrop = prefs.getBoolean("backdrop_optical_v2", true),
                preset = preset,
                blur = if (applyRequestedProfile) d.blur else prefs.getFloat("blur", d.blur).coerceIn(0f, BLUR_MAX),
                refraction = if (applyRequestedProfile) d.refraction else prefs.getFloat("refraction", d.refraction).coerceIn(0f, REFRACTION_MAX),
                opacity = if (applyRequestedProfile) d.opacity else prefs.getFloat("opacity", d.opacity).coerceIn(0f, OPACITY_MAX),
                dispersion = if (applyRequestedProfile) d.dispersion else prefs.getFloat("dispersion", d.dispersion).coerceIn(0f, DISPERSION_MAX),
                opticalThickness = if (applyRequestedProfile) d.opticalThickness else prefs.getFloat("opticalThickness", d.opticalThickness).coerceIn(0f, OPTICAL_THICKNESS_MAX),
                perimeterLens = if (applyRequestedProfile) d.perimeterLens else prefs.getFloat("perimeterLens", d.perimeterLens).coerceIn(0f, PERIMETER_LENS_MAX),
                swirl = if (applyRequestedProfile) d.swirl else prefs.getFloat("swirl", d.swirl).coerceIn(0f, SWIRL_MAX),
                rim = prefs.getFloat("rim", d.rim).coerceIn(RIM_MIN, RIM_MAX),
                shadow = prefs.getFloat("shadow", d.shadow).coerceIn(0f, SHADOW_MAX))
            if (applyRequestedProfile) {
                prefs.edit().putInt("optical_profile_version", 2)
                    .putFloat("blur", d.blur).putFloat("refraction", d.refraction).putFloat("opacity", d.opacity)
                    .putFloat("dispersion", d.dispersion).putFloat("opticalThickness", d.opticalThickness)
                    .putFloat("perimeterLens", d.perimeterLens).putFloat("swirl", d.swirl).apply()
            }
        }
        return true
    }

    fun update(context: Context, change: (LiqueedParams) -> LiqueedParams) {
        ensureLoaded(context)
        val next = change(params)
        params = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("backdrop", next.backdrop).putBoolean("backdrop_optical_v2", next.backdrop).putString("preset", next.preset.name)
            .putFloat("blur", next.blur).putFloat("refraction", next.refraction)
            .putFloat("opacity", next.opacity).putFloat("dispersion", next.dispersion)
            .putFloat("opticalThickness", next.opticalThickness).putFloat("perimeterLens", next.perimeterLens)
            .putFloat("swirl", next.swirl).putFloat("rim", next.rim)
            .putFloat("shadow", next.shadow).apply()
    }

    /** Picking a preset also moves the sliders to that preset's own values. */
    fun selectPreset(context: Context, preset: LiqueedPreset) = update(context) {
        val t = preset.tokens
        it.copy(preset = preset, blur = t.blurStrength, refraction = t.refractionStrength,
            opacity = t.surfaceAlpha, dispersion = t.chromaticAberration,
            opticalThickness = t.opticalThickness, perimeterLens = t.perimeterLensStrength,
            swirl = t.swirl, rim = 1f, shadow = 1f)
    }

    /** Back to Liqueed's defaults; the backdrop connection is left as it is. */
    fun reset(context: Context) = update(context) { LiqueedParams(backdrop = it.backdrop) }

    /** Applies the user's settings to one surface's tokens. */
    internal fun resolve(t: LiqueedTokens, p: LiqueedParams): LiqueedTokens {
        val base = Liqueed.Default
        val palette = p.preset.tokens
        // Default-coloured surfaces follow the chosen palette; tinted ones (accent pills) keep theirs.
        val recolor = t.tint == base.tint && t.highlight == base.highlight
        fun scaled(value: Float, setting: Float, default: Float) =
            (value * (if (default > 0f) setting / default else 1f)).coerceIn(0f, 1f)
        return t.copy(
            tint = if (recolor) palette.tint else t.tint,
            highlight = if (recolor) palette.highlight else t.highlight,
            edge = if (recolor) palette.edge else t.edge,
            shadow = if (recolor) palette.shadow else t.shadow,
            blurStrength = scaled(t.blurStrength, p.blur, base.blurStrength),
            refractionStrength = scaled(t.refractionStrength, p.refraction, base.refractionStrength),
            surfaceAlpha = p.opacity.coerceIn(0f, 1f),
            chromaticAberration = p.dispersion,
            opticalThickness = p.opticalThickness,
            perimeterLensStrength = p.perimeterLens,
            swirl = p.swirl,
            borderWidth = t.borderWidth * p.rim,
            elevation = t.elevation * p.shadow)
    }
}
