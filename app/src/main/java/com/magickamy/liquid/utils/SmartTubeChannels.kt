package com.magickamy.liquid.utils

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.magickamy.liquid.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One SmartTube home channel (Recommended, Subscriptions or History) and its videos. */
data class SmartTubeRow(val channelId: Long, val title: String, val videos: List<YouTubeVideo>)

/**
 * SmartTube's own suggestions. SmartTube publishes them to Android TV's shared home-screen
 * database (the TV provider) as "preview channels"; with the READ_TV_LISTINGS permission a
 * launcher may read the channels other apps marked searchable, which is the default.
 *
 * The provider rejects SQL selections from ordinary apps, so everything is filtered here.
 */
object SmartTubeChannels {
    const val PERMISSION = "android.permission.READ_TV_LISTINGS"

    private val CHANNELS = Uri.parse("content://android.media.tv/channel")
    private val PROGRAMS = Uri.parse("content://android.media.tv/preview_program")

    /** SmartTube's internal channel ids, in the order the rows are shown. */
    private val CHANNEL_ORDER = listOf("3" /* recommended */, "1" /* subscriptions */, "2" /* history */)
    private const val MAX_PER_ROW = 24

    private class Channel(val id: Long, val packageName: String, val title: String, val key: String)
    private class Program(val channelId: Long, val weight: Long, val video: YouTubeVideo)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Empty when not permitted, not a TV, or SmartTube has not published anything yet. */
    suspend fun load(context: Context): List<SmartTubeRow> = withContext(Dispatchers.IO) {
        if (!hasPermission(context)) return@withContext emptyList()
        try {
            val channels = readChannels(context)
            if (channels.isEmpty()) return@withContext emptyList()
            val programs = readPrograms(context, channels.associateBy { it.id })
                .groupBy { it.channelId }
            // With both stable and beta installed, show only the preferred one.
            val withVideos = channels.filter { programs[it.id] != null }
            val preferred = YouTubeFeed.SMARTTUBE_PACKAGES.firstOrNull { pkg ->
                withVideos.any { it.packageName == pkg }
            }
            withVideos.filter { it.packageName == preferred }
                .sortedBy { CHANNEL_ORDER.indexOf(it.key).let { i -> if (i < 0) CHANNEL_ORDER.size else i } }
                .map { channel ->
                    SmartTubeRow(channel.id, channel.title, programs.getValue(channel.id)
                        .sortedByDescending { it.weight }
                        .map { it.video }.take(MAX_PER_ROW))
                }
        } catch (_: Exception) {
            emptyList() // no TV provider on this device
        }
    }

    private fun readChannels(context: Context): List<Channel> {
        val columns = arrayOf("_id", "package_name", "display_name", "internal_provider_id")
        val result = mutableListOf<Channel>()
        context.contentResolver.query(CHANNELS, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val pkg = c.getString(1) ?: continue
                if (pkg !in YouTubeFeed.SMARTTUBE_PACKAGES) continue
                result += Channel(c.getLong(0), pkg, c.getString(2) ?: "", c.getString(3) ?: "")
            }
        }
        return result
    }

    private fun readPrograms(context: Context, channels: Map<Long, Channel>): List<Program> {
        val columns = arrayOf("_id", "channel_id", "weight", "title", "poster_art_uri",
            "short_description", "intent_uri")
        val result = mutableListOf<Program>()
        context.contentResolver.query(PROGRAMS, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val channel = channels[c.getLong(1)] ?: continue
                val title = c.getString(3) ?: continue
                val intentUri = c.getString(6) ?: continue
                result += Program(channel.id, c.getLong(2), YouTubeVideo(
                    id = c.getLong(0).toString(),
                    title = title,
                    channel = "",
                    thumbnail = c.getString(4) ?: "",
                    description = c.getString(5) ?: "",
                    intentUri = intentUri,
                    packageName = channel.packageName
                ))
            }
        }
        return result
    }

    /** Plays a video from a SmartTube row using the link SmartTube published with it. */
    fun open(context: Context, video: YouTubeVideo) {
        try {
            val intent = Intent.parseUri(video.intentUri, Intent.URI_INTENT_SCHEME)
            // The link comes from another app: only ever start the app that published it.
            if (intent.component?.packageName != video.packageName) intent.component = null
            intent.selector = null
            intent.setPackage(video.packageName)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, R.string.app_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
