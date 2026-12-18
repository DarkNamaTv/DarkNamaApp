package com.magickamy.liquid.feature.podcasts.data

import java.net.URI
import java.security.MessageDigest

data class PodcastEpisode(
    val guid: String,
    val title: String,
    val description: String,
    val enclosureUrl: String,
    val mimeType: String?,
    val lengthBytes: Long?,
    val durationSec: Long?,
    val publishedMs: Long?,
    val imageUrl: String?,
)

data class PodcastFeed(
    val title: String,
    val author: String?,
    val description: String,
    val imageUrl: String?,
    val link: String?,
    val language: String?,
    /** podcast:guid, stable across feed moves when the publisher provides it. */
    val podcastGuid: String?,
    /** itunes:new-feed-url, set when the publisher moved the feed. */
    val newFeedUrl: String?,
    val episodes: List<PodcastEpisode>,
)

/** Stable identity of a subscription across devices. */
object FeedKey {
    fun of(feedUrl: String, podcastGuid: String? = null): String {
        if (!podcastGuid.isNullOrBlank()) return "guid:" + podcastGuid.trim().lowercase()
        val digest = MessageDigest.getInstance("SHA-256").digest(normalizeUrl(feedUrl).toByteArray())
        return "url:" + digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    /** Lower-case scheme and host, drop fragment and trailing slash, treat http and https as equal. */
    fun normalizeUrl(url: String): String {
        val u = url.trim()
        return try {
            val uri = URI(u)
            val host = (uri.host ?: return u.lowercase()).lowercase()
            val port = if (uri.port > 0 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            val path = (uri.rawPath ?: "").trimEnd('/')
            val query = if (uri.rawQuery != null) "?${uri.rawQuery}" else ""
            "$host$port$path$query"
        } catch (e: Exception) {
            u.lowercase()
        }
    }
}
