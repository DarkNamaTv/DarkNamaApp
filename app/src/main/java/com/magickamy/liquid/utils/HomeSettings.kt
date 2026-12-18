package com.magickamy.liquid.utils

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

    // ----- hero slider speed -----
    /** Seconds each hero slide stays up; 0 turns auto-advance off. */
    fun bannerIntervalSeconds(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("banner_interval_s", 5)

    fun bannerIntervalMs(context: Context): Long = bannerIntervalSeconds(context) * 1000L

    fun setBannerIntervalSeconds(context: Context, seconds: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("banner_interval_s", seconds.coerceIn(0, 600)).apply()
        changes++
    }

    // ----- order of the Home rows -----
    const val ROW_CONTINUE = "continue"
    const val ROW_NEW = "new"
    const val ROW_YOUTUBE = "youtube"
    const val ROW_APPS = "apps"
    private val DEFAULT_ROWS = listOf(ROW_CONTINUE, ROW_NEW, ROW_YOUTUBE, ROW_APPS)

    fun rowOrder(context: Context): List<String> {
        val saved = (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("row_order", null) ?: "").split(",").filter { it in DEFAULT_ROWS }.distinct()
        // A row added in a later version simply joins the end.
        return saved + DEFAULT_ROWS.filter { it !in saved }
    }

    fun setRowOrder(context: Context, order: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("row_order", order.joinToString(",")).apply()
        changes++
    }

    internal fun notifyChanged() { changes++ }
}
