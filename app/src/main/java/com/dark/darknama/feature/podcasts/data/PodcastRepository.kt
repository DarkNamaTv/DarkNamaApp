package com.dark.darknama.feature.podcasts.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParserFactory
import java.security.MessageDigest

data class PodcastSearchResult(
    val collectionId: Long,
    val title: String,
    val author: String?,
    val feedUrl: String?,
    val artworkUrl: String?,
    val episodeCount: Int?,
)

class ITunesPodcastSearch(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpointUrl: String = "https://itunes.apple.com/search",
) {
    suspend fun search(term: String, limit: Int = 25): List<PodcastSearchResult> = withContext(Dispatchers.IO) {
        val query = term.trim()
        require(query.isNotEmpty()) { "Search term must not be empty" }
        val url = endpointUrl.toHttpUrl().newBuilder()
            .addQueryParameter("term", query)
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("iTunes search failed: HTTP ${response.code}")
            val body = response.body?.string() ?: throw java.io.IOException("iTunes returned an empty response")
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val title = item.optString("collectionName").trim()
                    if (title.isEmpty()) continue
                    add(
                        PodcastSearchResult(
                            collectionId = item.optLong("collectionId"),
                            title = title,
                            author = item.optString("artistName").takeIf(String::isNotBlank),
                            feedUrl = item.optString("feedUrl").takeIf(String::isNotBlank),
                            artworkUrl = item.optString("artworkUrl600")
                                .takeIf(String::isNotBlank)
                                ?: item.optString("artworkUrl100").takeIf(String::isNotBlank),
                            episodeCount = item.optInt("trackCount").takeIf { it > 0 },
                        ),
                    )
                }
            }
        }
    }
}

/** Local-first podcast repository; all podcast data is isolated in podcasts.db. */
class PodcastRepository(
    private val dao: PodcastDao,
    private val client: OkHttpClient = OkHttpClient(),
    private val searchProvider: ITunesPodcastSearch = ITunesPodcastSearch(client),
) {
    suspend fun search(term: String, limit: Int = 25): List<PodcastSearchResult> =
        searchProvider.search(term, limit)

    suspend fun refreshFeed(feedUrl: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(feedUrl)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
            .header("User-Agent", "DarkNamaR-Podcast/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("Podcast feed failed: HTTP ${response.code}")
            val stream = response.body?.byteStream() ?: throw java.io.IOException("Podcast feed is empty")
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            val feed = stream.use { RssParser.parse(parser, it) }
            if (feed.title.isBlank()) throw java.io.IOException("Podcast feed has no title")
            val feedKey = FeedKey.of(feedUrl, feed.podcastGuid)
            val episodes = feed.episodes.map { episode ->
                PodcastEpisodeEntity(
                    episodeKey = digest("$feedKey|${episode.guid}"),
                    feedKey = feedKey,
                    guid = episode.guid,
                    title = episode.title,
                    description = episode.description,
                    enclosureUrl = episode.enclosureUrl,
                    mimeType = episode.mimeType,
                    lengthBytes = episode.lengthBytes,
                    durationSec = episode.durationSec,
                    publishedMs = episode.publishedMs,
                    imageUrl = episode.imageUrl,
                )
            }
            dao.saveFeed(
                PodcastEntity(
                    feedKey = feedKey,
                    feedUrl = feedUrl,
                    title = feed.title,
                    author = feed.author,
                    description = feed.description,
                    imageUrl = feed.imageUrl,
                    websiteUrl = feed.link,
                    language = feed.language,
                    podcastGuid = feed.podcastGuid,
                    preferredFeedUrl = feed.newFeedUrl,
                    episodeCount = episodes.size,
                    refreshedAtMs = System.currentTimeMillis(),
                ),
                episodes,
            )
            feedKey
        }
    }

    suspend fun subscribe(feedUrl: String): String {
        val key = refreshFeed(feedUrl)
        dao.putSubscription(PodcastSubscriptionEntity(key, System.currentTimeMillis()))
        return key
    }

    suspend fun unsubscribe(feedKey: String) = dao.removeSubscription(feedKey)

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
