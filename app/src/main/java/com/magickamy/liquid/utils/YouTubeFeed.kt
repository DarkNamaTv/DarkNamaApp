package com.magickamy.liquid.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.magickamy.liquid.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class YouTubeVideo(
    val id: String,
    val title: String,
    val channel: String,
    val thumbnail: String,
    val publishedAt: String = "",
    val description: String = "",
    /** Set for videos from a SmartTube channel: the link and app that play it. */
    val intentUri: String = "",
    val packageName: String = "",
    val savedAt: Long = 0L
)

/**
 * YouTube video metadata through Google's official YouTube Data API using a separate read-only
 * OAuth grant. Play builds open videos in the official YouTube app; Full builds retain SmartTube
 * integration where available.
 */
object YouTubeFeed {
    private const val API = "https://www.googleapis.com/youtube/v3"
    private const val PREFS = "launcher_youtube"
    private const val CACHE_MS = 20 * 60 * 1000L
    private const val MAX_PERSISTED_AGE_MS = 29L * 24 * 60 * 60 * 1000

    /** Most preferred first. The manifest lists the same names. */
    internal val SMARTTUBE_PACKAGES = listOf(
        "org.smarttube.stable",            // current stable
        "org.smarttube.beta",              // current beta
        "app.smarttube.fdroid",            // F-Droid build
        "com.teamsmart.videomanager.tv",   // older stable
        "com.liskovsoft.smarttubetv.beta"  // older beta
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()

    @Volatile private var trendingCache: Pair<Long, List<YouTubeVideo>>? = null
    @Volatile private var musicCache: Pair<Long, List<YouTubeVideo>>? = null
    @Volatile private var subsCache: Pair<Long, List<YouTubeVideo>>? = null

    /** What's popular right now in your region (YouTube's "most popular" chart). */
    suspend fun trending(context: Context): List<YouTubeVideo> =
        persisted(context, "yt_trending") { fetchTrending(context) }

    /** Popular music videos from YouTube's Music category (category ID 10). */
    suspend fun music(context: Context): List<YouTubeVideo> =
        persisted(context, "yt_music") { fetchMusic(context) }

    /** The newest uploads from channels you subscribe to. */
    suspend fun subscriptions(context: Context): List<YouTubeVideo> =
        persisted(context, "yt_subscriptions") { fetchSubscriptions(context) }

    /** Fresh rows are saved; with no network (or no answer) the last saved row is shown. */
    private suspend fun persisted(
        context: Context, name: String, fetch: suspend () -> List<YouTubeVideo>
    ): List<YouTubeVideo> {
        OfflineCache.init(context)
        val key = OfflineCache.key(name)
        val timestampKey = OfflineCache.key("${name}_cached_at")
        val fresh = try { fetch() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
        if (fresh.isNotEmpty()) {
            OfflineCache.write(key, JSONArray().also { array -> fresh.forEach { v -> array.put(JSONObject()
                .put("id", v.id).put("title", v.title).put("channel", v.channel).put("thumb", v.thumbnail)
                .put("published", v.publishedAt).put("description", v.description)) } }.toString())
            OfflineCache.write(timestampKey, System.currentTimeMillis().toString())
            return fresh
        }
        // A failed refresh can mean the user revoked YouTube access in Google Account settings.
        // Do not continue showing Authorized Data after the grant has disappeared.
        if (!GoogleAuth.hasYouTube(context)) {
            clearLocalData(context)
            return emptyList()
        }
        val cachedAt = OfflineCache.read(timestampKey)?.toLongOrNull()
        if (cachedAt == null || System.currentTimeMillis() - cachedAt > MAX_PERSISTED_AGE_MS) {
            OfflineCache.delete(key)
            OfflineCache.delete(timestampKey)
            return emptyList()
        }
        return try {
            val array = JSONArray(OfflineCache.read(key) ?: return emptyList())
            (0 until array.length()).map { i -> array.getJSONObject(i).let {
                YouTubeVideo(it.optString("id"), it.optString("title"), it.optString("channel"),
                    it.optString("thumb"), it.optString("published"), it.optString("description")) } }
        } catch (_: Exception) { emptyList() }
    }

    private suspend fun fetchTrending(context: Context): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        trendingCache?.let { if (System.currentTimeMillis() - it.first < CACHE_MS) return@withContext it.second }
        val token = GoogleAuth.youtubeAccessToken(context) ?: return@withContext emptyList()
        val region = Locale.getDefault().country.ifBlank { "US" }
        val body = get("$API/videos?part=snippet&chart=mostPopular&maxResults=24&regionCode=$region", token)
            ?: get("$API/videos?part=snippet&chart=mostPopular&maxResults=24&regionCode=US", token)
        val list = body?.let { parseVideos(it, idFromItem = { item -> item.optString("id") }) } ?: emptyList()
        if (list.isNotEmpty()) trendingCache = System.currentTimeMillis() to list
        list
    }

    private suspend fun fetchMusic(context: Context): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        musicCache?.let { if (System.currentTimeMillis() - it.first < CACHE_MS) return@withContext it.second }
        val token = GoogleAuth.youtubeAccessToken(context) ?: return@withContext emptyList()
        val region = Locale.getDefault().country.ifBlank { "US" }
        val body = get("$API/videos?part=snippet&chart=mostPopular&videoCategoryId=10&maxResults=24&regionCode=$region", token)
            ?: get("$API/videos?part=snippet&chart=mostPopular&videoCategoryId=10&maxResults=24&regionCode=US", token)
        val list = body?.let { parseVideos(it, idFromItem = { item -> item.optString("id") }) } ?: emptyList()
        if (list.isNotEmpty()) musicCache = System.currentTimeMillis() to list
        list
    }

    private suspend fun fetchSubscriptions(context: Context): List<YouTubeVideo> = withContext(Dispatchers.IO) {
        subsCache?.let { if (System.currentTimeMillis() - it.first < CACHE_MS) return@withContext it.second }
        val token = GoogleAuth.youtubeAccessToken(context) ?: return@withContext emptyList()
        val subs = get("$API/subscriptions?part=snippet&mine=true&maxResults=16&order=relevance", token)
            ?: return@withContext emptyList()
        val channelIds = try {
            val items = JSONObject(subs).optJSONArray("items") ?: JSONArray()
            (0 until items.length()).mapNotNull {
                items.getJSONObject(it).getJSONObject("snippet").getJSONObject("resourceId")
                    .optString("channelId").takeIf { id -> id.startsWith("UC") }
            }
        } catch (_: Exception) { emptyList() }
        val videos = coroutineScope {
            channelIds.map { channelId ->
                async {
                    // A channel's uploads playlist id is its channel id with "UC" swapped for "UU".
                    get("$API/playlistItems?part=snippet&maxResults=2&playlistId=UU${channelId.drop(2)}", token)
                        ?.let { parseVideos(it, idFromItem = { item ->
                            item.optJSONObject("snippet")?.optJSONObject("resourceId")?.optString("videoId") ?: ""
                        }) } ?: emptyList()
                }
            }.awaitAll().flatten()
        }.distinctBy { it.id }.sortedByDescending { it.publishedAt }.take(24)
        if (videos.isNotEmpty()) subsCache = System.currentTimeMillis() to videos
        videos
    }

    private fun parseVideos(body: String, idFromItem: (JSONObject) -> String): List<YouTubeVideo> = try {
        val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
        (0 until items.length()).mapNotNull { i ->
            val item = items.getJSONObject(i)
            val id = idFromItem(item)
            val snippet = item.optJSONObject("snippet") ?: return@mapNotNull null
            if (id.isBlank() || snippet.optString("title") == "Private video" ||
                snippet.optString("title") == "Deleted video") return@mapNotNull null
            val thumbs = snippet.optJSONObject("thumbnails")
            val thumb = listOf("maxres", "standard", "high", "medium", "default")
                .firstNotNullOfOrNull { thumbs?.optJSONObject(it)?.optString("url")?.takeIf { u -> u.isNotBlank() } }
                ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            YouTubeVideo(id, snippet.optString("title"),
                snippet.optString("channelTitle").ifBlank { snippet.optString("videoOwnerChannelTitle") },
                thumb, snippet.optString("publishedAt"), snippet.optString("description"))
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun get(url: String, token: String): String? = try {
        client.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
            .execute().use { if (it.isSuccessful) it.body?.string() else null }
    } catch (_: Exception) {
        null
    }

    // ---------- "Recently watched" = what you opened from this launcher ----------

    fun recent(context: Context): List<YouTubeVideo> = try {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("recent", "[]") ?: "[]"
        val array = JSONArray(json)
        val now = System.currentTimeMillis()
        (0 until array.length()).mapNotNull {
            val o = array.getJSONObject(it)
            val savedAt = o.optLong("saved_at", 0L)
            if (savedAt <= 0L || now - savedAt > MAX_PERSISTED_AGE_MS) return@mapNotNull null
            YouTubeVideo(o.getString("id"), o.optString("title"), o.optString("channel"),
                o.optString("thumb"), savedAt = savedAt)
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun clearLocalData(context: Context) {
        OfflineCache.init(context)
        listOf("yt_trending", "yt_music", "yt_subscriptions").forEach { name ->
            OfflineCache.delete(OfflineCache.key(name))
            OfflineCache.delete(OfflineCache.key("${name}_cached_at"))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("recent").apply()
        trendingCache = null
        musicCache = null
        subsCache = null
    }

    private fun remember(context: Context, video: YouTubeVideo) {
        val updated = (listOf(video.copy(savedAt = System.currentTimeMillis())) +
            recent(context).filter { it.id != video.id }).take(20)
        val array = JSONArray()
        updated.forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title)
                .put("channel", it.channel).put("thumb", it.thumbnail).put("saved_at", it.savedAt))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("recent", array.toString()).apply()
    }

    // ---------- SmartTube ----------

    fun smartTubePackage(context: Context): String? = SMARTTUBE_PACKAGES.firstOrNull {
        try { context.packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false }
    }

    /** Opens videos in official YouTube on Play; Full keeps its existing SmartTube preference. */
    fun open(context: Context, video: YouTubeVideo) {
        remember(context, video)
        val uri = Uri.parse("https://www.youtube.com/watch?v=${video.id}")
        val pkg = if (com.magickamy.liquid.BuildConfig.IS_PLAY) "com.google.android.youtube"
            else smartTubePackage(context)
        val withPackage = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
            if (pkg != null) setPackage(pkg)
        }
        try {
            context.startActivity(withPackage)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(context, R.string.app_launch_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openSmartTube(context: Context) {
        val pkg = smartTubePackage(context)
        val intent = pkg?.let {
            context.packageManager.getLeanbackLaunchIntentForPackage(it)
                ?: context.packageManager.getLaunchIntentForPackage(it)
        }
        if (intent == null) {
            Toast.makeText(context, R.string.smarttube_missing, Toast.LENGTH_SHORT).show()
            return
        }
        try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
            Toast.makeText(context, R.string.app_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
