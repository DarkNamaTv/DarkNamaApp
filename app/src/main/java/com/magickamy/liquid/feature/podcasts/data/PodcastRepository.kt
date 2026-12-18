package com.magickamy.liquid.feature.podcasts.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PodcastSearchResult(
    val collectionId: Long,
    val title: String,
    val author: String?,
    val feedUrl: String?,
    val artworkUrl: String?,
    val episodeCount: Int?,
    val discoveryTopics: Set<String> = emptySet(),
)

class ITunesPodcastSearch(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpointUrl: String = "https://itunes.apple.com/search",
) {
    suspend fun search(term: String, limit: Int = 25): List<PodcastSearchResult> = withContext(Dispatchers.IO) {
        val query = term.trim()
        require(query.isNotEmpty()) { "Search term must not be empty" }
        val url = endpointUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid iTunes endpoint")
        require(url.scheme == "https" || url.scheme == "http") { "iTunes search endpoint must use HTTP or HTTPS" }
        val requestUrl = url.newBuilder()
            .addQueryParameter("term", query)
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            .build()
        val request = Request.Builder().url(requestUrl)
            .header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("iTunes search failed: HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("iTunes returned an empty response")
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
                            artworkUrl = item.optString("artworkUrl600").takeIf(String::isNotBlank)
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

    suspend fun refreshFeed(feedUrl: String, contentType: String = "PODCAST"): String = withContext(Dispatchers.IO) {
        require(contentType == "PODCAST" || contentType == "AUDIOBOOK") {
            "Unsupported audio content type"
        }
        val initialUrl = validateFeedUrl(feedUrl)
        val feedBytes = downloadFeed(initialUrl)
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        val feed = ByteArrayInputStream(feedBytes).use { RssParser.parse(parser, it) }
        if (feed.title.isBlank()) throw IOException("Podcast feed has no title")

        val baseFeedKey = FeedKey.of(initialUrl.toString(), feed.podcastGuid)
        val feedKey = if (contentType == "AUDIOBOOK") "audiobook:$baseFeedKey" else baseFeedKey
        // Enclosure URL is part of the key as a defensive fallback for publishers
        // that accidentally reuse GUIDs for different audio files.
        val episodes = feed.episodes
            .distinctBy { digest("$feedKey|${it.guid}|${it.enclosureUrl}") }
            .map { episode ->
                PodcastEpisodeEntity(
                    episodeKey = digest("$feedKey|${episode.guid}|${episode.enclosureUrl}"),
                    feedKey = feedKey,
                    guid = episode.guid.ifBlank { episode.enclosureUrl },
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
                feedUrl = initialUrl.toString(),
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
                contentType = contentType,
            ),
            episodes,
        )
        feedKey
    }

    /**
     * Persist the subscription even when the network is unavailable. A provisional
     * URL-based library entry is upgraded to the publisher GUID key after refresh.
     */
    suspend fun subscribe(feedUrl: String): String {
        val url = validateFeedUrl(feedUrl)
        val provisionalKey = FeedKey.of(url.toString())
        return try {
            val resolvedKey = refreshFeed(url.toString())
            dao.moveSubscription(provisionalKey, PodcastSubscriptionEntity(resolvedKey, System.currentTimeMillis()))
            resolvedKey
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            if (dao.podcast(provisionalKey) == null) {
                dao.putPodcast(
                    PodcastEntity(
                        feedKey = provisionalKey,
                        feedUrl = url.toString(),
                        title = url.host,
                        author = null,
                        description = "",
                        imageUrl = null,
                        websiteUrl = null,
                        language = null,
                        podcastGuid = null,
                        preferredFeedUrl = null,
                        episodeCount = 0,
                        refreshedAtMs = 0L,
                    ),
                )
            }
            dao.putSubscription(PodcastSubscriptionEntity(provisionalKey, System.currentTimeMillis()))
            provisionalKey
        }
    }

    suspend fun unsubscribe(feedKey: String) = dao.removeSubscription(feedKey)

    private fun validateFeedUrl(value: String): HttpUrl {
        val url = value.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Podcast feed URL must be a valid HTTP(S) URL")
        require(url.scheme == "https" || url.scheme == "http") { "Podcast feed must use HTTP or HTTPS" }
        require(url.username.isEmpty() && url.password.isEmpty()) {
            "Credentials are not allowed in podcast feed URLs"
        }
        require(url.host.isNotBlank()) { "Podcast feed URL has no host" }
        return url
    }

    /** Follow redirects manually so every destination is revalidated. */
    private fun downloadFeed(start: HttpUrl): ByteArray {
        val safeClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
        var url = start
        repeat(MAX_REDIRECTS + 1) { redirect ->
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9")
                .header("User-Agent", "DarkNamaR-Podcast/1.0")
                .build()
            safeClient.newCall(request).execute().use { response ->
                if (response.code in REDIRECT_CODES) {
                    if (redirect == MAX_REDIRECTS) throw IOException("Podcast feed redirected too many times")
                    val location = response.header("Location")
                        ?: throw IOException("Podcast feed redirect has no Location")
                    val next = url.resolve(location)
                        ?: throw IOException("Podcast feed redirect URL is invalid")
                    if (url.isHttps && next.scheme != "https") {
                        throw IOException("HTTPS podcast feeds cannot redirect to HTTP")
                    }
                    url = validateFeedUrl(next.toString())
                    return@use
                }
                if (!response.isSuccessful) throw IOException("Podcast feed failed: HTTP ${response.code}")
                val body = response.body ?: throw IOException("Podcast feed is empty")
                if (body.contentLength() > MAX_FEED_BYTES) {
                    throw IOException("Podcast feed exceeds the 10 MB limit")
                }
                val output = ByteArrayOutputStream()
                body.byteStream().use { input ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_FEED_BYTES) throw IOException("Podcast feed exceeds the 10 MB limit")
                        output.write(buffer, 0, count)
                    }
                }
                return output.toByteArray()
            }
        }
        throw IOException("Podcast feed redirect limit exceeded")
    }

    private fun digest(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_FEED_BYTES = 10 * 1024 * 1024
        const val MAX_REDIRECTS = 5
        val REDIRECT_CODES = setOf(300, 301, 302, 303, 307, 308)
    }
}
