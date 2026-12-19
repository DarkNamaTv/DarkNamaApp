package com.magickamy.liquid.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo

/** User-selected orientation policy for the mobile app. */
object OrientationSettings {
    enum class Mode { AUTO, PORTRAIT, LANDSCAPE }

    private const val PREFS = "display_preferences"
    private const val KEY_MODE = "orientation_mode"

    fun mode(context: Context): Mode {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, Mode.PORTRAIT.name)
        return Mode.entries.firstOrNull { it.name == stored } ?: Mode.PORTRAIT
    }

    fun setMode(context: Context, mode: Mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, mode.name).apply()
        apply(context, mode)
    }

    fun apply(activity: Activity) = apply(activity, mode(activity))

    private fun apply(context: Context, mode: Mode) {
        var current = context
        while (current !is Activity && current is ContextWrapper) current = current.baseContext
        val activity = current as? Activity ?: return
        if (DeviceUtils.isTv(activity)) return
        activity.requestedOrientation = when (mode) {
            Mode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            Mode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Mode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }
}
