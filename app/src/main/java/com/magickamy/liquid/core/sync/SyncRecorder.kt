package com.magickamy.liquid.core.sync

import android.content.Context
import android.util.Log
import com.magickamy.liquid.core.account.DeviceIdentity
import com.magickamy.liquid.core.account.PlatformAccount
import com.magickamy.liquid.data.model.FavoriteGroup
import com.magickamy.liquid.data.model.FavoriteItem
import com.magickamy.liquid.data.model.PlaybackRecord
import com.magickamy.liquid.data.model.WatchedEpisode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException

/** Bridges existing synchronous JSON persistence writes to the durable Room outbox. */
object SyncRecorder {
    private const val TAG = "SyncRecorder"
    private const val CLOCK_PREFS = "platform_sync_clock"
    private const val CLOCK_WALL = "wall_ms"
    private const val CLOCK_COUNTER = "counter"
    private const val CLOCK_SERVER_WALL = "server_wall_ms"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var clock: HlcClock? = null

    fun favorite(context: Context, item: FavoriteItem, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        val payload = JSONObject()
            .put("id", item.id)
            .put("type", item.type)
            .put("title", item.title)
            .put("image", item.image)
            .put("cover", item.cover)
            .put("year", item.year)
            .toString()
        record(context, accountId, "video", "favorite", "${item.type}:${item.id}", payload)
    }

    fun removeFavorite(context: Context, id: Int, type: String, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        record(context, accountId, "video", "favorite", "$type:$id", null, deleted = true)
    }

    fun favoriteGroups(context: Context, old: FavoriteGroup?, current: FavoriteGroup?, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        val group = current ?: old ?: return
        val groupId = group.id
        if (current == null) {
            record(context, accountId, "video", "fav_group", groupId, null, deleted = true)
        } else {
            record(context, accountId, "video", "fav_group", groupId,
                JSONObject().put("id", group.id).put("name", group.name).put("is_default", group.isDefault).toString())
        }

        val oldMembers = old?.let(::members).orEmpty()
        val newMembers = current?.let(::members).orEmpty()
        (oldMembers - newMembers).forEach { (type, id) ->
            record(context, accountId, "video", "fav_group_member", "$groupId:$type:$id", null, deleted = true)
        }
        (newMembers - oldMembers).forEach { (type, id) ->
            record(context, accountId, "video", "fav_group_member", "$groupId:$type:$id", """{"present":true}""")
        }
    }

    fun playback(context: Context, entry: PlaybackRecord, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        val payload = JSONObject()
            .put("type", entry.type)
            .put("content_id", entry.contentId)
            .put("title", entry.title)
            .put("image", entry.image)
            .put("season_id", entry.seasonId ?: JSONObject.NULL)
            .put("season_title", entry.seasonTitle ?: JSONObject.NULL)
            .put("episode_id", entry.episodeId ?: JSONObject.NULL)
            .put("episode_title", entry.episodeTitle ?: JSONObject.NULL)
            .put("position_ms", entry.positionMs)
            .put("duration_ms", entry.durationMs)
            .put("completed", entry.isFinished)
            .put("updated_at", entry.updatedAt)
            .toString()
        val id = buildString {
            append(entry.type).append(':').append(entry.contentId)
            entry.seasonId?.let { append(':').append(it) }
            entry.episodeId?.let { append(':').append(it) }
        }
        record(context, accountId, "video", "progress", id, payload)
    }

    fun removePlayback(context: Context, entry: PlaybackRecord, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        val id = buildString {
            append(entry.type).append(':').append(entry.contentId)
            entry.seasonId?.let { append(':').append(it) }
            entry.episodeId?.let { append(':').append(it) }
        }
        record(context, accountId, "video", "progress", id, null, deleted = true)
    }

    fun watchedEpisode(context: Context, item: WatchedEpisode, watched: Boolean, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        val id = "series:${item.seriesId}:${item.seasonId}:${item.episodeId}"
        val payload = JSONObject()
            .put("series_id", item.seriesId)
            .put("season_id", item.seasonId)
            .put("episode_id", item.episodeId)
            .put("watched", watched)
            .put("watched_at", item.watchedAt)
            .toString()
        record(context, accountId, "video", "watched", id, payload, deleted = !watched)
    }

    fun preference(context: Context, entityId: String, payload: String, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        require(entityId in setOf("subtitle", "video_player", "font", "theme", "home", "weather"))
        record(context, accountId, "prefs", "setting", entityId, payload)
    }

    fun profile(context: Context, localName: String, accountId: String? = PlatformAccount.storedAccountId(context)) {
        if (accountId == null) return
        record(context, accountId, "account", "profile", "local_name",
            JSONObject().put("local_name", localName.trim().take(24)).toString())
    }

    private fun members(group: FavoriteGroup): Set<Pair<String, Int>> =
        group.movieIds.map { "movie" to it }.toSet() + group.seriesIds.map { "series" to it }.toSet()

    private fun record(
        context: Context,
        accountId: String,
        module: String,
        kind: String,
        entityId: String,
        payload: String?,
        deleted: Boolean = false,
    ) {
        val app = context.applicationContext
        scope.launch {
            try {
                persistNow(app, accountId, module, kind, entityId, payload, deleted)
                SyncScheduler.enqueue(app)
            } catch (e: Exception) {
                Log.e(TAG, "Unable to enqueue a local sync change ($module/$kind).", e)
            }
        }
    }

    internal suspend fun persistNow(
        context: Context,
        accountId: String,
        module: String,
        kind: String,
        entityId: String,
        payload: String?,
        deleted: Boolean = false,
        targetDao: SyncDao? = null,
    ): Boolean {
        val app = context.applicationContext
        val localClock = clockFor(app)
        val dao = targetDao ?: SyncDatabase.get(app).dao()
        return SyncStore(dao, accountId, localClock)
            .write(module, kind, entityId, payload, deleted)
    }

    fun observeRemote(context: Context, encodedHlc: String) {
        val remote = Hlc.parse(encodedHlc) ?: throw IOException("The sync service returned an invalid clock.")
        clockFor(context.applicationContext).receive(remote)
    }

    fun observeServerTime(context: Context, serverTime: Long) {
        clockFor(context.applicationContext).observeServerTime(serverTime)
    }

    fun rebaseClock(context: Context, serverTime: Long) {
        clockFor(context.applicationContext).rebase(serverTime)
    }

    private fun clockFor(context: Context): HlcClock = clock ?: synchronized(this) {
        clock ?: run {
            val prefs = context.getSharedPreferences(CLOCK_PREFS, Context.MODE_PRIVATE)
            HlcClock(
                deviceId = DeviceIdentity.get(context),
                initialWall = prefs.getLong(CLOCK_WALL, 0L),
                initialCounter = prefs.getInt(CLOCK_COUNTER, 0),
                persist = { value ->
                    if (!prefs.edit()
                            .putLong(CLOCK_WALL, value.wallMs)
                            .putInt(CLOCK_COUNTER, value.counter)
                            .commit()) {
                        throw IOException("Unable to persist the local sync clock.")
                    }
                },
                initialServerWall = prefs.getLong(CLOCK_SERVER_WALL, 0L),
                persistServerWall = { value ->
                    if (!prefs.edit().putLong(CLOCK_SERVER_WALL, value).commit()) {
                        throw IOException("Unable to persist the server clock reference.")
                    }
                },
            ).also { clock = it }
        }
    }
}
