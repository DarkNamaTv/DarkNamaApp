package com.magickamy.liquid.utils

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.magickamy.liquid.data.model.FavoriteChannel
import com.magickamy.liquid.data.model.FavoriteGroup
import com.magickamy.liquid.data.model.FavoriteItem
import com.magickamy.liquid.data.model.Movie
import com.magickamy.liquid.data.model.PlaybackKey
import com.magickamy.liquid.data.model.PlaybackRecord
import com.magickamy.liquid.data.model.Series
import com.magickamy.liquid.data.model.SeriesLinkSelection
import com.magickamy.liquid.data.model.toSeries
import com.magickamy.liquid.data.model.SubtitleSettings
import com.magickamy.liquid.data.model.VideoPlayerSettings
import com.magickamy.liquid.data.model.FontSettings
import com.magickamy.liquid.data.model.FontType
import com.magickamy.liquid.data.model.WatchedEpisode
import com.magickamy.liquid.core.sync.SyncRecorder
import org.json.JSONObject
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.Date

object StorageUtils {
    private const val TAG = "StorageUtils"
    // Older saved media and player preferences may contain fields retired by newer builds.
    internal val savedJson = Json { ignoreUnknownKeys = true }

    private fun syncFile(context: Context, name: String, accountId: String? = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)): File {
        return AccountScopedFiles.file(context.filesDir, name, accountId)
    }

    private fun readSyncFile(context: Context, name: String, accountId: String?): String? =
        try {
            AtomicFile(syncFile(context, name, accountId)).openRead().bufferedReader().use { it.readText() }
        } catch (_: FileNotFoundException) {
            null
        }

    private fun writeSyncFile(context: Context, name: String, accountId: String?, value: String) {
        val atomic = AtomicFile(syncFile(context, name, accountId))
        var stream: FileOutputStream? = null
        try {
            stream = atomic.startWrite()
            stream.write(value.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
            stream = null
        } catch (e: Exception) {
            stream?.let(atomic::failWrite)
            throw IOException("Unable to persist synchronized local data.", e)
        }
    }

    private fun deleteSyncFile(context: Context, name: String, accountId: String?) {
        val file = syncFile(context, name, accountId)
        AtomicFile(file).delete()
        if (file.exists()) throw IOException("Unable to remove synchronized local data.")
    }

    internal fun favoritesForSync(context: Context, accountId: String?): List<FavoriteItem> {
        return readSyncFile(context, "favorites.json", accountId)
            ?.let { savedJson.decodeFromString<List<FavoriteItem>>(it) } ?: emptyList()
    }

    internal fun favoriteGroupsForSync(context: Context, accountId: String?): List<FavoriteGroup> {
        return readSyncFile(context, "favorite_groups.json", accountId)
            ?.let { Json.decodeFromString<List<FavoriteGroup>>(it) }
            ?: listOf(FavoriteGroup(id = "default", name = "Favorites", isDefault = true))
    }

    internal fun playbackForSync(context: Context, accountId: String?): List<PlaybackRecord> {
        return readSyncFile(context, PLAYBACK_HISTORY_FILE, accountId)
            ?.let { Json.decodeFromString<List<PlaybackRecord>>(it) } ?: emptyList()
    }

    internal fun watchedForSync(context: Context, accountId: String?): List<WatchedEpisode> {
        return readSyncFile(context, "watched_episodes.json", accountId)
            ?.let { Json.decodeFromString<List<WatchedEpisode>>(it) } ?: emptyList()
    }

    internal fun preferencesForSync(context: Context, accountId: String): Map<String, String> = buildMap {
        readSyncFile(context, "subtitle_settings.json", accountId)?.let {
            savedJson.decodeFromString<SubtitleSettings>(it)
            put("subtitle", it)
        }
        readSyncFile(context, "video_player_settings.json", accountId)?.let {
            savedJson.decodeFromString<VideoPlayerSettings>(it)
            put("video_player", it)
        }
        readSyncFile(context, "font_settings.json", accountId)?.let {
            savedJson.decodeFromString<FontSettings>(it)
            put("font", it)
        }
    }

    @Synchronized
    internal fun applySyncedPreference(
        context: Context,
        accountId: String,
        entityId: String,
        payload: String?,
        deleted: Boolean,
    ) {
        val name = when (entityId) {
            "subtitle" -> "subtitle_settings.json"
            "video_player" -> "video_player_settings.json"
            "font" -> "font_settings.json"
            else -> error("Unsupported synchronized preference")
        }
        if (deleted) {
            deleteSyncFile(context, name, accountId)
            return
        }
        val value = payload ?: error("Synchronized preference has no payload")
        when (entityId) {
            "subtitle" -> savedJson.decodeFromString<SubtitleSettings>(value)
            "video_player" -> savedJson.decodeFromString<VideoPlayerSettings>(value)
            "font" -> savedJson.decodeFromString<FontSettings>(value)
        }
        writeSyncFile(context, name, accountId, value)
    }
    
    // Favorites functions - using a single JSON file for all favorites
    @Synchronized
    fun saveFavorite(context: Context, favorite: FavoriteItem) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val favorites = favoritesForSync(context, accountId).toMutableList()
            
            // Remove existing favorite with same id and type if it exists
            favorites.removeAll { it.id == favorite.id && it.type == favorite.type }
            
            // Add the new favorite at the beginning of the list (newest first)
            favorites.add(0, favorite)
            
            // Save all favorites to a single file
            val jsonString = Json.encodeToString(favorites)
            writeSyncFile(context, "favorites.json", accountId, jsonString)
            SyncRecorder.favorite(context, favorite, accountId)
            Log.d(TAG, "Favorite saved: ${favorite.title}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving favorite", e)
        }
    }
    
    @Synchronized
    fun removeFavorite(context: Context, id: Int, type: String) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val favorites = favoritesForSync(context, accountId).toMutableList()
            
            // Remove the favorite with matching id and type
            favorites.removeAll { it.id == id && it.type == type }
            
            // Save updated favorites list
            val jsonString = Json.encodeToString(favorites)
            writeSyncFile(context, "favorites.json", accountId, jsonString)
            SyncRecorder.removeFavorite(context, id, type, accountId)
            Log.d(TAG, "Favorite removed: $id ($type)")
        } catch (e: Exception) {
            Log.e(TAG, "Error removing favorite", e)
        }
    }
    
    @Synchronized
    fun clearAllFavorites(context: Context) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val favorites = favoritesForSync(context, accountId)
            deleteSyncFile(context, "favorites.json", accountId)
            favorites.forEach { SyncRecorder.removeFavorite(context, it.id, it.type, accountId) }
            Log.d(TAG, "All favorites cleared")
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing all favorites", e)
        }
    }
    
    fun isFavorite(context: Context, id: Int, type: String): Boolean {
        return try {
            val favorites = loadAllFavorites(context)
            favorites.any { it.id == id && it.type == type }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if favorite exists", e)
            false
        }
    }
    
    fun loadAllFavorites(
        context: Context,
        accountId: String? = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
    ): List<FavoriteItem> {
        return try {
            val jsonString = readSyncFile(context, "favorites.json", accountId)
            if (jsonString != null) {
                savedJson.decodeFromString<List<FavoriteItem>>(jsonString)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading all favorites", e)
            emptyList()
        }
    }

    @Synchronized
    internal fun applySyncedFavorite(context: Context, accountId: String, entityId: String, payload: String?, deleted: Boolean) {
        val parts = entityId.split(':', limit = 2)
        require(parts.size == 2)
        val type = parts[0]
        require(type == "movie" || type == "series")
        val id = parts[1].toIntOrNull() ?: error("Invalid synced favorite id")
        val items = favoritesForSync(context, accountId).toMutableList()
        items.removeAll { it.type == type && it.id == id }
        if (!deleted) {
            val data = JSONObject(payload ?: error("Synced favorite has no payload"))
            require(data.optInt("id", -1) == id && data.optString("type") == type)
            items.add(0, FavoriteItem(
                id = id,
                type = type,
                title = data.optString("title"),
                description = "",
                year = data.optInt("year"),
                imdb = 0.0,
                rating = 0.0,
                duration = null,
                image = data.optString("image"),
                cover = data.optString("cover"),
                genres = emptyList(),
                country = emptyList(),
                sources = emptyList(),
            ))
        }
        writeSyncFile(context, "favorites.json", accountId, Json.encodeToString(items))
    }

    @Synchronized
    internal fun applySyncedFavoriteGroup(context: Context, accountId: String, groupId: String, payload: String?, deleted: Boolean) {
        val groups = favoriteGroupsForSync(context, accountId).toMutableList()
        val existing = groups.firstOrNull { it.id == groupId }
        groups.removeAll { it.id == groupId }
        if (deleted) {
            if (existing?.isDefault == true) groups.add(existing)
        } else {
            val data = JSONObject(payload ?: error("Synced favorite group has no payload"))
            require(data.optString("id") == groupId)
            groups.add(FavoriteGroup(
                id = groupId,
                name = data.optString("name"),
                isDefault = data.optBoolean("is_default"),
                movieIds = existing?.movieIds?.toMutableList() ?: mutableListOf(),
                seriesIds = existing?.seriesIds?.toMutableList() ?: mutableListOf(),
            ))
        }
        writeSyncFile(context, "favorite_groups.json", accountId, Json.encodeToString(groups))
    }

    @Synchronized
    internal fun applySyncedFavoriteGroupMember(
        context: Context,
        accountId: String,
        groupId: String,
        type: String,
        favoriteId: Int,
        present: Boolean,
    ) {
        val groups = favoriteGroupsForSync(context, accountId).toMutableList()
        val group = groups.firstOrNull { it.id == groupId } ?: return
        when (type) {
            "movie" -> if (present) group.addMovie(favoriteId) else group.removeMovie(favoriteId)
            "series" -> if (present) group.addSeries(favoriteId) else group.removeSeries(favoriteId)
            else -> error("Unsupported synced favorite type")
        }
        writeSyncFile(context, "favorite_groups.json", accountId, Json.encodeToString(groups))
    }

    @Synchronized
    internal fun applySyncedWatchedEpisode(context: Context, accountId: String, entityId: String, payload: String?, deleted: Boolean) {
        val data = payload?.let(::JSONObject)
        val parts = entityId.split(':')
        val item = WatchedEpisode(
            seriesId = data?.optInt("series_id") ?: parts.getOrNull(1)?.toIntOrNull() ?: error("Invalid watched series id"),
            seasonId = data?.optInt("season_id") ?: parts.getOrNull(2)?.toIntOrNull() ?: error("Invalid watched season id"),
            episodeId = data?.optInt("episode_id") ?: parts.getOrNull(3)?.toIntOrNull() ?: error("Invalid watched episode id"),
            watchedAt = data?.optLong("watched_at") ?: 0L,
        )
        val episodes = watchedForSync(context, accountId).toMutableList()
        episodes.removeAll {
            it.seriesId == item.seriesId && it.seasonId == item.seasonId && it.episodeId == item.episodeId
        }
        if (!deleted && data?.optBoolean("watched") == true) episodes.add(item)
        writeSyncFile(context, "watched_episodes.json", accountId, Json.encodeToString(episodes))
    }

    @Synchronized
    internal fun applySyncedPlaybackProgress(
        context: Context,
        accountId: String,
        entityId: String,
        payload: String?,
        deleted: Boolean,
    ) {
        val parts = entityId.split(':')
        require(parts.size in 2..4)
        val type = parts[0]
        require(type == "movie" || type == "series")
        val contentId = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: error("Invalid synced playback id")
        val seasonId = parts.getOrNull(2)?.toIntOrNull()
        val episodeId = parts.getOrNull(3)?.toIntOrNull()
        require((type == "movie" && parts.size == 2) ||
            (type == "series" && parts.size == 4 && seasonId != null && episodeId != null))
        val existing = playbackForSync(context, accountId)
        val previous = existing.firstOrNull {
            it.type == type && it.contentId == contentId && it.seasonId == seasonId && it.episodeId == episodeId
        }
        val records = existing.filterNot {
            it.type == type && it.contentId == contentId && it.seasonId == seasonId && it.episodeId == episodeId
        }.toMutableList()
        if (!deleted) {
            val data = JSONObject(payload ?: error("Synced playback progress has no payload"))
            require(data.optString("type") == type && data.optInt("content_id", -1) == contentId)
            fun matchesNullableInt(key: String, expected: Int?): Boolean {
                val value = data.opt(key)
                return if (expected == null) value == null || value === JSONObject.NULL
                else value.toString().toIntOrNull() == expected
            }
            require(matchesNullableInt("season_id", seasonId) && matchesNullableInt("episode_id", episodeId))
            val position = data.optLong("position_ms", -1L)
            val duration = data.optLong("duration_ms", -1L)
            val updatedAt = data.optLong("updated_at", -1L)
            require(position >= 0L && duration >= 0L && updatedAt >= 0L)
            records.add(PlaybackRecord(
                type = type,
                contentId = contentId,
                title = data.optString("title"),
                image = data.optString("image"),
                url = previous?.url.orEmpty(),
                quality = previous?.quality.orEmpty(),
                sourceType = previous?.sourceType,
                seasonId = seasonId,
                seasonTitle = data.optString("season_title").takeUnless { it == "null" } ?: previous?.seasonTitle,
                episodeId = episodeId,
                episodeTitle = data.optString("episode_title").takeUnless { it == "null" } ?: previous?.episodeTitle,
                positionMs = position,
                durationMs = duration,
                updatedAt = updatedAt,
                ended = data.optBoolean("completed"),
            ))
        }
        writePlaybackHistory(context, records.sortedByDescending { it.updatedAt }, accountId)
    }
    
    // Function to save favorite to movie or series database when navigating to it
    fun saveFavoriteToDatabase(context: Context, favorite: FavoriteItem) {
        try {
            when (favorite.type) {
                "movie" -> {
                    // Convert FavoriteItem to Movie
                    val movie = Movie(
                        id = favorite.id,
                        type = favorite.type,
                        title = favorite.title,
                        description = favorite.description,
                        year = favorite.year,
                        imdb = favorite.imdb,
                        rating = favorite.rating,
                        duration = favorite.duration,
                        image = favorite.image,
                        cover = favorite.cover,
                        genres = favorite.genres,
                        sources = favorite.sources, // Include sources from favorites
                        country = favorite.country
                    )
                    saveMovieToFile(context, movie)
                }
                "series" -> saveSeriesToFile(context, favorite.toSeries())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving favorite to database", e)
        }
    }
    
    fun saveMovieToFile(context: Context, movie: Movie) {
        try {
            // Clear all existing movie files first
            clearAllMovies(context)
            
            val jsonString = Json.encodeToString(movie)
            val fileName = "movie_${movie.id}.json"
            val file = File(context.filesDir, fileName)
            file.writeText(jsonString)
            Log.d(TAG, "Movie saved to file: $fileName")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving movie to file", e)
        }
    }
    
    fun loadMovieFromFile(context: Context, movieId: Int): Movie? {
        return try {
            val fileName = "movie_$movieId.json"
            val file = File(context.filesDir, fileName)
            if (file.exists()) {
                val jsonString = file.readText()
                savedJson.decodeFromString<Movie>(jsonString)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading movie from file", e)
            null
        }
    }
    
    /**
     * Delete all movie files from storage
     */
    fun clearAllMovies(context: Context) {
        try {
            val filesDir = context.filesDir
            val movieFiles = filesDir.listFiles { file ->
                file.name.startsWith("movie_") && file.name.endsWith(".json")
            }
            
            movieFiles?.forEach { file ->
                file.delete()
                Log.d(TAG, "Deleted movie file: ${file.name}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing all movies", e)
        }
    }
    
    // Series functions
    fun saveSeriesToFile(context: Context, series: Series) {
        try {
            // Clear all existing series files first
            clearAllSeries(context)
            
            val jsonString = Json.encodeToString(series)
            val fileName = "series_${series.id}.json"
            val file = File(context.filesDir, fileName)
            file.writeText(jsonString)
            Log.d(TAG, "Series saved to file: $fileName")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving series to file", e)
        }
    }
    
    fun loadSeriesFromFile(context: Context, seriesId: Int): Series? {
        return try {
            val fileName = "series_$seriesId.json"
            val file = File(context.filesDir, fileName)
            if (file.exists()) {
                val jsonString = file.readText()
                Json.decodeFromString<Series>(jsonString)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading series from file", e)
            null
        }
    }
    
    /**
     * Delete all series files from storage
     */
    fun clearAllSeries(context: Context) {
        try {
            val filesDir = context.filesDir
            val seriesFiles = filesDir.listFiles { file ->
                file.name.startsWith("series_") && file.name.endsWith(".json")
            }
            
            seriesFiles?.forEach { file ->
                file.delete()
                Log.d(TAG, "Deleted series file: ${file.name}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing all series", e)
        }
    }
    
    // Group functions
    @Synchronized
    fun saveFavoriteGroup(context: Context, group: FavoriteGroup) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val groups = favoriteGroupsForSync(context, accountId).toMutableList()
            val old = groups.firstOrNull { it.id == group.id }?.copy()
            
            // Remove existing group with same id if it exists
            groups.removeAll { it.id == group.id }
            
            // Add the new group
            groups.add(group)
            
            // Save all groups to a single file
            val jsonString = Json.encodeToString(groups)
            writeSyncFile(context, "favorite_groups.json", accountId, jsonString)
            SyncRecorder.favoriteGroups(context, old, group.copy(), accountId)
            Log.d(TAG, "Favorite group saved: ${group.name}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving favorite group", e)
        }
    }
    
    @Synchronized
    fun removeFavoriteGroup(context: Context, groupId: String) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val groups = favoriteGroupsForSync(context, accountId).toMutableList()
            val old = groups.firstOrNull { it.id == groupId && !it.isDefault }?.copy()
            
            // Remove the group with matching id (but don't allow removing default group)
            groups.removeAll { it.id == groupId && !it.isDefault }
            
            // Save updated groups list
            val jsonString = Json.encodeToString(groups)
            writeSyncFile(context, "favorite_groups.json", accountId, jsonString)
            if (old != null) SyncRecorder.favoriteGroups(context, old, null, accountId)
            Log.d(TAG, "Favorite group removed: $groupId")
        } catch (e: Exception) {
            Log.e(TAG, "Error removing favorite group", e)
        }
    }
    
    fun loadAllFavoriteGroups(
        context: Context,
        accountId: String? = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
    ): List<FavoriteGroup> {
        return try {
            val jsonString = readSyncFile(context, "favorite_groups.json", accountId)
            if (jsonString != null) {
                Json.decodeFromString<List<FavoriteGroup>>(jsonString)
            } else {
                // Return a default group if no groups exist
                listOf(FavoriteGroup(id = "default", name = "Favorites", isDefault = true))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading all favorite groups", e)
            // Return a default group if there's an error
            listOf(FavoriteGroup(id = "default", name = "Favorites", isDefault = true))
        }
    }
    
    fun getDefaultGroup(context: Context): FavoriteGroup {
        val groups = loadAllFavoriteGroups(context)
        return groups.find { it.isDefault } ?: FavoriteGroup(id = "default", name = "Favorites", isDefault = true)
    }
    
    @Synchronized
    fun addFavoriteToGroup(context: Context, groupId: String, favoriteId: Int, type: String) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val groups = favoriteGroupsForSync(context, accountId).toMutableList()
            val group = groups.find { it.id == groupId }
            
            if (group != null) {
                val old = group.copy()
                // Add to the specified group (allowing multiple groups)
                if (type == "movie") {
                    group.addMovie(favoriteId)
                } else if (type == "series") {
                    group.addSeries(favoriteId)
                }
                
                // Save updated groups
                val jsonString = Json.encodeToString(groups)
                writeSyncFile(context, "favorite_groups.json", accountId, jsonString)
                SyncRecorder.favoriteGroups(context, old, group.copy(), accountId)
                Log.d(TAG, "Favorite added to group: $groupId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error adding favorite to group", e)
        }
    }
    
    @Synchronized
    fun removeFavoriteFromGroup(context: Context, groupId: String, favoriteId: Int, type: String) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val groups = favoriteGroupsForSync(context, accountId).toMutableList()
            val group = groups.find { it.id == groupId }
            
            if (group != null) {
                val old = group.copy()
                if (type == "movie") {
                    group.removeMovie(favoriteId)
                } else if (type == "series") {
                    group.removeSeries(favoriteId)
                }
                
                // Save updated groups
                val jsonString = Json.encodeToString(groups)
                writeSyncFile(context, "favorite_groups.json", accountId, jsonString)
                SyncRecorder.favoriteGroups(context, old, group.copy(), accountId)
                Log.d(TAG, "Favorite removed from group: $groupId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error removing favorite from group", e)
        }
    }
    
    // New function to get all groups for a specific favorite
    fun getGroupsForFavorite(context: Context, favoriteId: Int, type: String): List<FavoriteGroup> {
        return try {
            val groups = loadAllFavoriteGroups(context)
            groups.filter { group ->
                if (type == "movie") {
                    group.containsMovie(favoriteId)
                } else if (type == "series") {
                    group.containsSeries(favoriteId)
                } else {
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting groups for favorite", e)
            emptyList()
        }
    }
    
    // New function to check if a favorite is in a specific group
    fun isFavoriteInGroup(context: Context, groupId: String, favoriteId: Int, type: String): Boolean {
        return try {
            val groups = loadAllFavoriteGroups(context)
            val group = groups.find { it.id == groupId }
            if (group != null) {
                if (type == "movie") {
                    group.containsMovie(favoriteId)
                } else if (type == "series") {
                    group.containsSeries(favoriteId)
                } else {
                    false
                }
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if favorite is in group", e)
            false
        }
    }
    
    fun getFavoritesInGroup(context: Context, groupId: String): List<FavoriteItem> {
        return try {
            val allFavorites = loadAllFavorites(context)
            val groups = loadAllFavoriteGroups(context)
            val group = groups.find { it.id == groupId }
            
            if (group != null) {
                val movieFavorites = allFavorites.filter { favorite ->
                    favorite.type == "movie" && group.movieIds.contains(favorite.id)
                }
                
                val seriesFavorites = allFavorites.filter { favorite ->
                    favorite.type == "series" && group.seriesIds.contains(favorite.id)
                }
                
                // Combine and sort by insertion order (newest first)
                (movieFavorites + seriesFavorites).sortedByDescending { favorite ->
                    // We don't have timestamps, so we'll just return them as is
                    favorite.id
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting favorites in group", e)
            emptyList()
        }
    }
    
    // Subtitle settings functions
    @Synchronized
    fun saveSubtitleSettings(context: Context, settings: SubtitleSettings) {
        try {
            val jsonString = Json.encodeToString(settings)
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            writeSyncFile(context, "subtitle_settings.json", accountId, jsonString)
            SyncRecorder.preference(context, "subtitle", jsonString, accountId)
            Log.d(TAG, "Subtitle settings saved to file")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving subtitle settings to file", e)
        }
    }
    
    fun loadSubtitleSettings(context: Context): SubtitleSettings {
        return try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val jsonString = readSyncFile(context, "subtitle_settings.json", accountId)
            if (jsonString != null) {
                Json.decodeFromString<SubtitleSettings>(jsonString)
            } else {
                SubtitleSettings.getDefaultSettings(context)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading subtitle settings from file", e)
            SubtitleSettings.getDefaultSettings(context)
        }
    }
    
    // Video player settings functions
    @Synchronized
    fun saveVideoPlayerSettings(context: Context, settings: VideoPlayerSettings) {
        try {
            val jsonString = Json.encodeToString(settings)
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            writeSyncFile(context, "video_player_settings.json", accountId, jsonString)
            SyncRecorder.preference(context, "video_player", jsonString, accountId)
            Log.d(TAG, "Video player settings saved to file")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving video player settings to file", e)
        }
    }
    
    fun loadVideoPlayerSettings(context: Context): VideoPlayerSettings {
        return try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val jsonString = readSyncFile(context, "video_player_settings.json", accountId)
            if (jsonString != null) {
                savedJson.decodeFromString<VideoPlayerSettings>(jsonString)
            } else {
                VideoPlayerSettings.DEFAULT
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading video player settings from file", e)
            VideoPlayerSettings.DEFAULT
        }
    }
    
    // Font settings functions
    @Synchronized
    fun saveFontSettings(context: Context, settings: FontSettings) {
        try {
            val jsonString = Json.encodeToString(settings)
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            writeSyncFile(context, "font_settings.json", accountId, jsonString)
            SyncRecorder.preference(context, "font", jsonString, accountId)
            Log.d(TAG, "Font settings saved to file")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving font settings to file", e)
        }
    }
    
    fun loadFontSettings(context: Context): FontSettings {
        return try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            if (accountId == null) {
                val file = File(context.filesDir, "font_settings.json")
                if (file.exists()) readFontSettingsFile(file) else FontSettings.DEFAULT
            } else {
                val jsonString = readSyncFile(context, "font_settings.json", accountId)
                    ?: return FontSettings.DEFAULT
                decodeFontSettings(jsonString) { normalized ->
                    writeSyncFile(context, "font_settings.json", accountId, normalized)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading font settings from file", e)
            FontSettings.DEFAULT
        }
    }

    /** Normalize retired Persian selections on disk, retaining the English choice and future keys. */
    internal fun readFontSettingsFile(file: File): FontSettings {
        val jsonString = file.readText()
        return decodeFontSettings(jsonString) { normalized -> file.writeText(normalized) }
    }

    private fun decodeFontSettings(jsonString: String, persist: (String) -> Unit): FontSettings {
        val settings = savedJson.decodeFromString<FontSettings>(jsonString)
        if (settings.fontType == FontType.DEFAULT) {
            val saved = savedJson.parseToJsonElement(jsonString).jsonObject
            val name = saved["fontType"]?.jsonPrimitive?.contentOrNull
            if (name != null && !name.equals(FontType.DEFAULT.name, ignoreCase = true)) {
                persist(savedJson.encodeToString(
                    JsonObject(saved + ("fontType" to JsonPrimitive(FontType.DEFAULT.name)))
                ))
            }
        }
        return settings
    }
    
    // ---------------------------------------------------------------
    // Live TV favorite channels
    // ---------------------------------------------------------------
    private const val FAVORITE_CHANNELS_FILE = "favorite_channels.json"
    fun loadFavoriteChannels(context: Context): List<FavoriteChannel> {
        return try {
            val file = File(context.filesDir, FAVORITE_CHANNELS_FILE)
            if (file.exists()) {
                val jsonString = file.readText()
                Json { ignoreUnknownKeys = true }.decodeFromString<List<FavoriteChannel>>(jsonString)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading favorite channels", e)
            emptyList()
        }
    }

    private fun writeFavoriteChannels(context: Context, channels: List<FavoriteChannel>) {
        try {
            val jsonString = Json.encodeToString(channels)
            File(context.filesDir, FAVORITE_CHANNELS_FILE).writeText(jsonString)
        } catch (e: Exception) {
            Log.e(TAG, "Error saving favorite channels", e)
        }
    }

    fun isFavoriteChannel(context: Context, key: String): Boolean {
        return loadFavoriteChannels(context).any { it.key == key }
    }

    fun addFavoriteChannel(context: Context, channel: FavoriteChannel) {
        val channels = loadFavoriteChannels(context).toMutableList()
        channels.removeAll { it.key == channel.key }
        // Newest first
        channels.add(0, channel)
        writeFavoriteChannels(context, channels)
        Log.d(TAG, "Favorite channel added: ${channel.name}")
    }

    fun removeFavoriteChannel(context: Context, key: String) {
        val channels = loadFavoriteChannels(context).toMutableList()
        channels.removeAll { it.key == key }
        writeFavoriteChannels(context, channels)
        Log.d(TAG, "Favorite channel removed: $key")
    }

    /**
     * Toggles the favorite state of a channel.
     * @return true if the channel is now a favorite, false if it was removed.
     */
    fun toggleFavoriteChannel(context: Context, channel: FavoriteChannel): Boolean {
        return if (isFavoriteChannel(context, channel.key)) {
            removeFavoriteChannel(context, channel.key)
            false
        } else {
            addFavoriteChannel(context, channel)
            true
        }
    }

    fun clearFavoriteChannels(context: Context) {
        try {
            val file = File(context.filesDir, FAVORITE_CHANNELS_FILE)
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing favorite channels", e)
        }
    }

    // Welcome screen state functions
    fun saveWelcomeCompleted(context: Context) {
        try {
            val file = File(context.filesDir, "welcome_completed.flag")
            file.writeText("completed")
            Log.d(TAG, "Welcome screen marked as completed")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving welcome completed state", e)
        }
    }
    
    fun isWelcomeCompleted(context: Context): Boolean {
        return try {
            val file = File(context.filesDir, "welcome_completed.flag")
            file.exists()
        } catch (e: Exception) {
            Log.e(TAG, "Error checking welcome completed state", e)
            false
        }
    }
    
    // Persist the series link selector independently from the one-item detail cache.
    private const val SERIES_LINK_PREFS = "series_link_selections"

    fun loadSeriesLinkSelection(context: Context, seriesId: Int): SeriesLinkSelection = try {
        val json = context.getSharedPreferences(SERIES_LINK_PREFS, Context.MODE_PRIVATE)
            .getString(seriesId.toString(), null)
        if (json == null) SeriesLinkSelection() else Json.decodeFromString<SeriesLinkSelection>(json)
    } catch (e: Exception) {
        Log.e(TAG, "Error loading series link selection", e)
        SeriesLinkSelection()
    }

    fun saveSeriesLinkSelection(context: Context, seriesId: Int, selection: SeriesLinkSelection) {
        try {
            context.getSharedPreferences(SERIES_LINK_PREFS, Context.MODE_PRIVATE).edit()
                .putString(seriesId.toString(), Json.encodeToString(selection)).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Error saving series link selection", e)
        }
    }

    // Playback history is independent of favorites and the legacy "episode started" marks.
    private const val PLAYBACK_HISTORY_FILE = "playback_history.json"

    @Synchronized
    fun loadPlaybackHistory(
        context: Context,
        accountId: String? = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
    ): List<PlaybackRecord> = try {
        readSyncFile(context, PLAYBACK_HISTORY_FILE, accountId)
            ?.let { Json.decodeFromString<List<PlaybackRecord>>(it).sortedByDescending { record -> record.updatedAt } }
            ?: emptyList()
    } catch (e: Exception) {
        Log.e(TAG, "Error loading playback history", e)
        emptyList()
    }

    fun playbackFor(context: Context, key: PlaybackKey): PlaybackRecord? =
        loadPlaybackHistory(context).firstOrNull { it.key == key }

    /** Called periodically while playing, when paused/closed and at end of media. */
    @Synchronized
    fun savePlaybackProgress(
        context: Context,
        entry: PlaybackRecord,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean = false
    ) {
        if (entry.contentId <= 0 || entry.url.isBlank() ||
            (entry.type != "movie" && entry.type != "series") ||
            (entry.type == "series" && (entry.seasonId == null || entry.episodeId == null))
        ) return
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val position = positionMs.coerceAtLeast(0L)
            val duration = durationMs.coerceAtLeast(0L)
            val updated = entry.copy(
                positionMs = if (duration > 0L) position.coerceAtMost(duration) else position,
                durationMs = duration,
                updatedAt = System.currentTimeMillis(),
                ended = ended
            )
            val records = playbackForSync(context, accountId).filterNot { it.key == entry.key }
            writePlaybackHistory(context, (listOf(updated) + records).sortedByDescending { it.updatedAt }, accountId)
            SyncRecorder.playback(context, updated, accountId)
        } catch (e: Exception) {
            Log.e(TAG, "Error saving playback progress", e)
        }
    }

    @Synchronized
    fun removePlayback(context: Context, key: PlaybackKey) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val records = playbackForSync(context, accountId)
            records.firstOrNull { it.key == key }?.let { SyncRecorder.removePlayback(context, it, accountId) }
            writePlaybackHistory(context, records.filterNot { it.key == key }, accountId)
        } catch (e: Exception) {
            Log.e(TAG, "Error removing playback history entry", e)
        }
    }

    @Synchronized
    fun clearPlaybackHistory(context: Context) {
        val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
        playbackForSync(context, accountId).forEach { SyncRecorder.removePlayback(context, it, accountId) }
        deleteSyncFile(context, PLAYBACK_HISTORY_FILE, accountId)
    }

    private fun writePlaybackHistory(context: Context, records: List<PlaybackRecord>, accountId: String?) {
        writeSyncFile(context, PLAYBACK_HISTORY_FILE, accountId, Json.encodeToString(records))
    }

    // Watched episodes functions
    @Synchronized
    fun saveWatchedEpisode(context: Context, watchedEpisode: WatchedEpisode) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val watchedEpisodes = watchedForSync(context, accountId).toMutableList()
            
            // Remove existing entry for the same episode if it exists
            watchedEpisodes.removeAll { 
                it.seriesId == watchedEpisode.seriesId && 
                it.seasonId == watchedEpisode.seasonId && 
                it.episodeId == watchedEpisode.episodeId 
            }
            
            // Add the new watched episode
            watchedEpisodes.add(watchedEpisode)
            
            // Save all watched episodes to a single file
            val jsonString = Json.encodeToString(watchedEpisodes)
            writeSyncFile(context, "watched_episodes.json", accountId, jsonString)
            SyncRecorder.watchedEpisode(context, watchedEpisode, true, accountId)
            Log.d(TAG, "Watched episode saved: Series ${watchedEpisode.seriesId}, Season ${watchedEpisode.seasonId}, Episode ${watchedEpisode.episodeId}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving watched episode", e)
        }
    }
    
    @Synchronized
    fun removeWatchedEpisode(context: Context, seriesId: Int, seasonId: Int, episodeId: Int) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val watchedEpisodes = watchedForSync(context, accountId).toMutableList()
            val existing = watchedEpisodes.firstOrNull {
                it.seriesId == seriesId && it.seasonId == seasonId && it.episodeId == episodeId
            }
            
            // Remove the watched episode with matching ids
            watchedEpisodes.removeAll { 
                it.seriesId == seriesId && 
                it.seasonId == seasonId && 
                it.episodeId == episodeId 
            }
            
            // Save updated watched episodes list
            val jsonString = Json.encodeToString(watchedEpisodes)
            writeSyncFile(context, "watched_episodes.json", accountId, jsonString)
            SyncRecorder.watchedEpisode(context, existing ?: WatchedEpisode(seriesId, seasonId, episodeId, 0L), false, accountId)
            Log.d(TAG, "Watched episode removed: Series $seriesId, Season $seasonId, Episode $episodeId")
        } catch (e: Exception) {
            Log.e(TAG, "Error removing watched episode", e)
        }
    }
    
    fun isEpisodeWatched(context: Context, seriesId: Int, seasonId: Int, episodeId: Int): Boolean {
        return try {
            val watchedEpisodes = loadAllWatchedEpisodes(context)
            watchedEpisodes.any { 
                it.seriesId == seriesId && 
                it.seasonId == seasonId && 
                it.episodeId == episodeId 
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if episode is watched", e)
            false
        }
    }
    
    fun loadAllWatchedEpisodes(
        context: Context,
        accountId: String? = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
    ): List<WatchedEpisode> {
        return try {
            val jsonString = readSyncFile(context, "watched_episodes.json", accountId)
            if (jsonString != null) {
                Json.decodeFromString<List<WatchedEpisode>>(jsonString)
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading all watched episodes", e)
            emptyList()
        }
    }
    
    @Synchronized
    fun clearAllWatchedEpisodes(context: Context) {
        try {
            val accountId = com.magickamy.liquid.core.account.PlatformAccount.storedAccountId(context)
            val watched = watchedForSync(context, accountId)
            deleteSyncFile(context, "watched_episodes.json", accountId)
            watched.forEach { SyncRecorder.watchedEpisode(context, it, false, accountId) }
            Log.d(TAG, "All watched episodes cleared")
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing all watched episodes", e)
        }
    }
}