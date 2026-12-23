package com.magickamy.liquid.core.sync

import android.content.Context
import com.magickamy.liquid.data.model.FavoriteGroup
import com.magickamy.liquid.data.model.FavoriteItem
import com.magickamy.liquid.data.model.PlaybackRecord
import com.magickamy.liquid.data.model.WatchedEpisode
import com.magickamy.liquid.utils.StorageUtils
import com.magickamy.liquid.utils.HomeSettings
import com.magickamy.liquid.utils.WeatherRepository
import com.magickamy.liquid.utils.ProfileStore
import com.magickamy.liquid.ui.theme.ThemeManager
import org.json.JSONObject

/** Rebuilds the outbox from account-scoped durable local state before every network upload. */
internal object SyncReconciler {
    suspend fun reconcile(context: Context, accountId: String, dao: SyncDao) {
        val app = context.applicationContext
        val favorites = StorageUtils.favoritesForSync(app, accountId).associate { item ->
            "${item.type}:${item.id}" to favoritePayload(item)
        }
        reconcileKind(app, dao, accountId, "video", "favorite", favorites)

        val groups = StorageUtils.favoriteGroupsForSync(app, accountId)
        val groupPayloads = groups.associate { group -> group.id to groupPayload(group) }
        reconcileKind(app, dao, accountId, "video", "fav_group", groupPayloads)
        val members = groups.flatMap { group ->
            group.movieIds.map { id -> "${group.id}:movie:$id" to """{"present":true}""" } +
                group.seriesIds.map { id -> "${group.id}:series:$id" to """{"present":true}""" }
        }.toMap()
        reconcileKind(app, dao, accountId, "video", "fav_group_member", members)

        val watched = StorageUtils.watchedForSync(app, accountId).associate { item ->
            watchedId(item) to watchedPayload(item, true)
        }
        reconcileKind(app, dao, accountId, "video", "watched", watched)

        val progress = StorageUtils.playbackForSync(app, accountId)
            .filter { it.type == "movie" || (it.type == "series" && it.seasonId != null && it.episodeId != null) }
            .associate { item -> playbackId(item) to playbackPayload(item) }
        reconcileKind(app, dao, accountId, "video", "progress", progress)

        val preferences = StorageUtils.preferencesForSync(app, accountId) +
            mapOf(
                "theme" to ThemeManager(app).currentSyncPayload(),
                "home" to HomeSettings.syncPayload(app),
                "weather" to WeatherRepository.syncPayload(app),
            )
        reconcileKind(app, dao, accountId, "prefs", "setting", preferences)
        reconcileKind(app, dao, accountId, "account", "profile", ProfileStore.profileForSync(app))
    }

    private suspend fun reconcileKind(
        context: Context,
        dao: SyncDao,
        accountId: String,
        module: String,
        kind: String,
        local: Map<String, String>,
    ) {
        local.forEach { (entityId, payload) ->
            SyncRecorder.persistNow(context, accountId, module, kind, entityId, payload, targetDao = dao)
        }
        dao.liveEntities(accountId, module, kind).forEach { old ->
            if (old.entityId !in local) {
                SyncRecorder.persistNow(context, accountId, module, kind, old.entityId, null, deleted = true, targetDao = dao)
            }
        }
    }

    private fun favoritePayload(item: FavoriteItem): String = JSONObject()
        .put("id", item.id)
        .put("type", item.type)
        .put("title", item.title)
        .put("image", item.image)
        .put("cover", item.cover)
        .put("year", item.year)
        .toString()

    private fun groupPayload(group: FavoriteGroup): String = JSONObject()
        .put("id", group.id)
        .put("name", group.name)
        .put("is_default", group.isDefault)
        .toString()

    private fun watchedId(item: WatchedEpisode): String =
        "series:${item.seriesId}:${item.seasonId}:${item.episodeId}"

    private fun watchedPayload(item: WatchedEpisode, watched: Boolean): String = JSONObject()
        .put("series_id", item.seriesId)
        .put("season_id", item.seasonId)
        .put("episode_id", item.episodeId)
        .put("watched", watched)
        .put("watched_at", item.watchedAt)
        .toString()

    private fun playbackId(item: PlaybackRecord): String = buildString {
        append(item.type).append(':').append(item.contentId)
        item.seasonId?.let { append(':').append(it) }
        item.episodeId?.let { append(':').append(it) }
    }

    private fun playbackPayload(item: PlaybackRecord): String = JSONObject()
        .put("type", item.type)
        .put("content_id", item.contentId)
        .put("title", item.title)
        .put("image", item.image)
        .put("season_id", item.seasonId ?: JSONObject.NULL)
        .put("season_title", item.seasonTitle ?: JSONObject.NULL)
        .put("episode_id", item.episodeId ?: JSONObject.NULL)
        .put("episode_title", item.episodeTitle ?: JSONObject.NULL)
        .put("position_ms", item.positionMs)
        .put("duration_ms", item.durationMs)
        .put("completed", item.isFinished)
        .put("updated_at", item.updatedAt)
        .toString()
}
