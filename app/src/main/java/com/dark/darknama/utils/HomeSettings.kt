package com.dark.darknama.utils

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Launcher Home preferences (kept in their own prefs file so they sync cleanly). */
object HomeSettings {
    private const val PREFS = "launcher_home"

    /** Where the hero slider gets its banners. */
    enum class BannerSource { LATEST, YOUTUBE_SUGGESTED, YOUTUBE_SUBSCRIPTIONS }

    /** Bumped whenever a setting changes (or is restored from the cloud) so the UI reloads. */
    var changes by mutableIntStateOf(0)
        private set

    fun bannerSource(context: Context): BannerSource {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("banner_source", null)
        return BannerSource.entries.firstOrNull { it.name == stored } ?: BannerSource.LATEST
    }

    fun setBannerSource(context: Context, source: BannerSource) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("banner_source", source.name).apply()
        changes++
        CloudSync.schedulePush(context)
    }

    internal fun notifyChanged() { changes++ }
}
