package com.magickamy.liquid.feature.podcasts.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class AudiobookSearchResult(
    val id: Long,
    val title: String,
    val author: String?,
    val description: String,
    val rssUrl: String,
    val artworkUrl: String?,
    val durationSeconds: Long?,
    val genres: Set<String>,
    val discoveryTopics: Set<String> = emptySet(),
)

class LibriVoxAudiobookSearch(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpoint: String = "https://librivox.org/api/feed/audiobooks/",
) {
    suspend fun recommendations(topics: List<String>, limit: Int = 30): List<AudiobookSearchResult> =
        withContext(Dispatchers.IO) {
            val queries = topics.take(3)
            val batches = if (queries.isEmpty()) {
                listOf(fetch(limit = limit, sortOrder = "desc"))
            } else {
                queries.map { topic ->
                    fetch(genre = topic, limit = 20).map { it.copy(discoveryTopics = setOf(topic)) }
                }
            }
            val matched = batches.flatten().distinctBy { it.id }
            (if (matched.isEmpty() && queries.isNotEmpty()) fetch(limit = limit, sortOrder = "desc") else matched)
                .take(limit)
        }

    private fun fetch(
        genre: String? = null,
        limit: Int,
        sortOrder: String? = null,
    ): List<AudiobookSearchResult> {
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("coverart", "1")
            .addQueryParameter("extended", "1")
            .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
            .apply {
                genre?.let { addQueryParameter("genre", it) }
                sortOrder?.let { addQueryParameter("sort_order", it) }
            }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Audiobook catalog failed: HTTP ${response.code}")
            val body = response.body?.string()
                ?: throw IOException("Audiobook catalog returned an empty response")
            val root = JSONObject(body)
            val books = root.optJSONArray("books") ?: root.optJSONArray("audiobooks")
                ?: return emptyList()
            return buildList {
                for (index in 0 until books.length()) {
                    val item = books.optJSONObject(index) ?: continue
                    val id = item.optLong("id")
                    val title = item.optString("title").trim()
                    val rss = item.optString("url_rss").trim()
                    if (id <= 0L || title.isBlank() || rss.isBlank()) continue
                    val authors = names(item.opt("authors")).joinToString(", ")
                    val genres = names(item.opt("genres")).toSet()
                    add(
                        AudiobookSearchResult(
                            id = id,
                            title = title,
                            author = authors.takeIf(String::isNotBlank),
                            description = item.optString("description"),
                            rssUrl = rss,
                            artworkUrl = item.optString("coverart_thumbnail").takeIf(String::isNotBlank)
                                ?: item.optString("coverart_jpg").takeIf(String::isNotBlank),
                            durationSeconds = item.optLong("totaltimesecs").takeIf { it > 0L },
                            genres = genres,
                        ),
                    )
                }
            }
        }
    }

    private fun names(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { index ->
            when (val item = value.opt(index)) {
                is JSONObject -> {
                    val fullName = item.optString("name").trim()
                    val first = item.optString("first_name").trim()
                    val last = item.optString("last_name").trim()
                    (fullName.ifBlank { listOf(first, last).filter(String::isNotBlank).joinToString(" ") })
                        .takeIf(String::isNotBlank)
                }
                else -> item?.toString()?.trim()?.takeIf(String::isNotBlank)
            }
        }
        is JSONObject -> listOf(value.optString("name").trim()).filter(String::isNotBlank)
        is String -> value.split(',').map(String::trim).filter(String::isNotBlank)
        else -> emptyList()
    }
}
