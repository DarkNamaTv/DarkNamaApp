package com.magickamy.liquid.feature.podcasts.data

import android.content.Context
import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "podcast_shows", indices = [Index("title")])
data class PodcastEntity(
    @PrimaryKey val feedKey: String,
    val feedUrl: String,
    val title: String,
    val author: String?,
    val description: String,
    val imageUrl: String?,
    val websiteUrl: String?,
    val language: String?,
    val podcastGuid: String?,
    val preferredFeedUrl: String?,
    val episodeCount: Int,
    val refreshedAtMs: Long,
    /** PODCAST and AUDIOBOOK records share the playback engine but remain query-isolated. */
    @ColumnInfo(defaultValue = "'PODCAST'") val contentType: String = "PODCAST",
)

@Entity(tableName = "podcast_episodes", indices = [Index("feedKey")])
data class PodcastEpisodeEntity(
    @PrimaryKey val episodeKey: String,
    val feedKey: String,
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

@Entity(tableName = "podcast_subscriptions", indices = [Index("subscribedAtMs")])
data class PodcastSubscriptionEntity(
    @PrimaryKey val feedKey: String,
    val subscribedAtMs: Long,
    val notificationsEnabled: Boolean = true,
)

@Entity(tableName = "podcast_episode_state")
data class PodcastEpisodeStateEntity(
    @PrimaryKey val episodeKey: String,
    val positionMs: Long = 0,
    val completed: Boolean = false,
    val updatedAtMs: Long,
)

@Entity(tableName = "podcast_recommendation_events", indices = [Index("createdAtMs"), Index("feedKey")])
data class PodcastRecommendationEventEntity(
    @PrimaryKey(autoGenerate = true) val eventId: Long = 0,
    val feedKey: String,
    val action: String,
    val topics: String,
    val createdAtMs: Long,
)

@Entity(tableName = "podcast_queue", indices = [Index(value = ["position"], unique = true)])
data class PodcastQueueEntity(
    @PrimaryKey(autoGenerate = true) val queueId: Long = 0,
    val episodeKey: String,
    val position: Int,
    val addedAtMs: Long,
)

@Entity(tableName = "podcast_playlists", indices = [Index("title")])
data class PodcastPlaylistEntity(
    @PrimaryKey val playlistId: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "podcast_playlist_episodes", primaryKeys = ["playlistId", "episodeKey"])
data class PodcastPlaylistEpisodeEntity(
    val playlistId: String,
    val episodeKey: String,
    val position: Int,
    val addedAtMs: Long,
)

@Entity(tableName = "audio_library", indices = [Index("sourceType"), Index("artist")])
data class AudioTrackEntity(
    @PrimaryKey val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val artworkUri: String?,
    val durationMs: Long?,
    /** MUSIC for local files, PODCAST for RSS episodes. */
    val sourceType: String,
    val feedKey: String?,
    val episodeKey: String?,
    val addedAtMs: Long,
)

@Entity(tableName = "audio_queue", indices = [Index(value = ["position"], unique = true)])
data class AudioQueueEntity(
    @PrimaryKey(autoGenerate = true) val queueId: Long = 0,
    val mediaId: String,
    val position: Int,
    val addedAtMs: Long,
)

@Entity(tableName = "audio_playlists", indices = [Index("title")])
data class AudioPlaylistEntity(
    @PrimaryKey val playlistId: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "audio_playlist_tracks", primaryKeys = ["playlistId", "mediaId"])
data class AudioPlaylistTrackEntity(
    val playlistId: String,
    val mediaId: String,
    val position: Int,
    val addedAtMs: Long,
)

data class PodcastHistoryItem(
    val episode: PodcastEpisodeEntity,
    val show: PodcastEntity,
    val state: PodcastEpisodeStateEntity,
)

@Dao
interface PodcastDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAudioTrack(track: AudioTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAudioTracks(tracks: List<AudioTrackEntity>)

    @Query("SELECT * FROM audio_library ORDER BY artist COLLATE NOCASE, title COLLATE NOCASE")
    fun observeAudioLibrary(): Flow<List<AudioTrackEntity>>

    @Query("SELECT * FROM audio_library WHERE mediaId = :mediaId LIMIT 1")
    suspend fun audioTrack(mediaId: String): AudioTrackEntity?

    @Query("SELECT * FROM audio_queue ORDER BY position")
    fun observeAudioQueue(): Flow<List<AudioQueueEntity>>

    @Query("SELECT * FROM audio_queue ORDER BY position")
    suspend fun audioQueue(): List<AudioQueueEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM audio_queue WHERE mediaId = :mediaId)")
    suspend fun isAudioQueued(mediaId: String): Boolean

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM audio_queue")
    suspend fun nextAudioQueuePosition(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAudioQueueItem(item: AudioQueueEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAudioQueueItems(items: List<AudioQueueEntity>)

    @Query("DELETE FROM audio_queue")
    suspend fun clearAudioQueue()

    @Query("DELETE FROM audio_queue WHERE queueId = :queueId")
    suspend fun removeAudioQueueItem(queueId: Long)

    @Transaction
    suspend fun enqueueAudioTrack(mediaId: String) {
        if (!isAudioQueued(mediaId)) {
            insertAudioQueueItem(
                AudioQueueEntity(
                    mediaId = mediaId,
                    position = nextAudioQueuePosition(),
                    addedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    @Transaction
    suspend fun replaceAudioQueue(mediaIds: List<String>) {
        clearAudioQueue()
        if (mediaIds.isNotEmpty()) {
            insertAudioQueueItems(mediaIds.distinct().mapIndexed { index, mediaId ->
                AudioQueueEntity(mediaId = mediaId, position = index, addedAtMs = System.currentTimeMillis())
            })
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAudioPlaylist(playlist: AudioPlaylistEntity)

    @Query("SELECT * FROM audio_playlists ORDER BY updatedAtMs DESC")
    fun observeAudioPlaylists(): Flow<List<AudioPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAudioPlaylistTrack(track: AudioPlaylistTrackEntity)

    @Query("SELECT * FROM audio_playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    fun observeAudioPlaylistTracks(playlistId: String): Flow<List<AudioPlaylistTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putPodcast(podcast: PodcastEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEpisodes(episodes: List<PodcastEpisodeEntity>)

    @Query("SELECT * FROM podcast_shows WHERE feedKey = :feedKey LIMIT 1")
    suspend fun podcast(feedKey: String): PodcastEntity?

    @Query("SELECT * FROM podcast_shows WHERE feedKey = :feedKey LIMIT 1")
    fun observePodcast(feedKey: String): Flow<PodcastEntity?>

    @Query("SELECT * FROM podcast_episodes WHERE feedKey = :feedKey ORDER BY publishedMs DESC")
    fun observeEpisodes(feedKey: String): Flow<List<PodcastEpisodeEntity>>

    @Query("SELECT * FROM podcast_episodes WHERE episodeKey = :episodeKey LIMIT 1")
    suspend fun episode(episodeKey: String): PodcastEpisodeEntity?

    @Query("SELECT * FROM podcast_shows WHERE contentType = 'PODCAST' AND feedKey IN (SELECT feedKey FROM podcast_subscriptions) ORDER BY title COLLATE NOCASE")
    fun observeSubscriptions(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcast_shows WHERE contentType = 'PODCAST' ORDER BY refreshedAtMs DESC")
    fun observeLibrary(): Flow<List<PodcastEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putRecommendationEvent(event: PodcastRecommendationEventEntity)

    @Query("SELECT * FROM podcast_recommendation_events ORDER BY createdAtMs DESC LIMIT 500")
    suspend fun recommendationEvents(): List<PodcastRecommendationEventEntity>

    @Query("DELETE FROM podcast_recommendation_events WHERE createdAtMs < :cutoffMs")
    suspend fun pruneRecommendationEvents(cutoffMs: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSubscription(subscription: PodcastSubscriptionEntity)

    @Query("DELETE FROM podcast_subscriptions WHERE feedKey = :feedKey")
    suspend fun removeSubscription(feedKey: String)

    @Query("DELETE FROM podcast_shows WHERE feedKey = :feedKey")
    suspend fun removePodcast(feedKey: String)

    @Transaction
    suspend fun moveSubscription(oldKey: String, newSubscription: PodcastSubscriptionEntity) {
        if (oldKey != newSubscription.feedKey) {
            removeSubscription(oldKey)
            removePodcast(oldKey)
        }
        putSubscription(newSubscription)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM podcast_subscriptions WHERE feedKey = :feedKey)")
    suspend fun isSubscribed(feedKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEpisodeState(state: PodcastEpisodeStateEntity)

    @Query("SELECT * FROM podcast_episode_state WHERE episodeKey = :episodeKey LIMIT 1")
    suspend fun episodeState(episodeKey: String): PodcastEpisodeStateEntity?

    @Query("SELECT * FROM podcast_episode_state")
    fun observeEpisodeStates(): Flow<List<PodcastEpisodeStateEntity>>

    @Query("SELECT * FROM podcast_episode_state WHERE positionMs > 0 ORDER BY updatedAtMs DESC LIMIT 10")
    suspend fun recentEpisodeStates(): List<PodcastEpisodeStateEntity>

    @Query("SELECT * FROM podcast_queue ORDER BY position")
    fun observeQueue(): Flow<List<PodcastQueueEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM podcast_queue WHERE episodeKey = :episodeKey)")
    suspend fun isQueued(episodeKey: String): Boolean

    @Query("DELETE FROM podcast_queue WHERE episodeKey = :episodeKey")
    suspend fun removeQueuedEpisode(episodeKey: String)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM podcast_queue")
    suspend fun nextQueuePosition(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertQueueItem(item: PodcastQueueEntity)

    @Transaction
    suspend fun enqueueEpisode(episodeKey: String) {
        if (!isQueued(episodeKey)) {
            insertQueueItem(
                PodcastQueueEntity(
                    episodeKey = episodeKey,
                    position = nextQueuePosition(),
                    addedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    @Query("DELETE FROM podcast_queue WHERE queueId = :queueId")
    suspend fun removeQueueItem(queueId: Long)

    @Query("DELETE FROM podcast_queue")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putPlaylist(playlist: PodcastPlaylistEntity)

    @Query("SELECT * FROM podcast_playlists ORDER BY updatedAtMs DESC")
    fun observePlaylists(): Flow<List<PodcastPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putPlaylistEpisode(item: PodcastPlaylistEpisodeEntity)

    @Query("SELECT * FROM podcast_playlist_episodes WHERE playlistId = :playlistId ORDER BY position")
    fun observePlaylistEpisodes(playlistId: String): Flow<List<PodcastPlaylistEpisodeEntity>>

    @Transaction
    suspend fun saveFeed(podcast: PodcastEntity, episodes: List<PodcastEpisodeEntity>) {
        putPodcast(podcast)
        putEpisodes(episodes)
    }
}

@Database(
    entities = [
        PodcastEntity::class,
        PodcastEpisodeEntity::class,
        PodcastSubscriptionEntity::class,
        PodcastEpisodeStateEntity::class,
        PodcastQueueEntity::class,
        PodcastPlaylistEntity::class,
        PodcastPlaylistEpisodeEntity::class,
        AudioTrackEntity::class,
        AudioQueueEntity::class,
        AudioPlaylistEntity::class,
        AudioPlaylistTrackEntity::class,
        PodcastRecommendationEventEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class PodcastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS audio_library (
                    mediaId TEXT NOT NULL PRIMARY KEY,
                    uri TEXT NOT NULL,
                    title TEXT NOT NULL,
                    artist TEXT,
                    album TEXT,
                    artworkUri TEXT,
                    durationMs INTEGER,
                    sourceType TEXT NOT NULL,
                    feedKey TEXT,
                    episodeKey TEXT,
                    addedAtMs INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_audio_library_sourceType ON audio_library(sourceType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_audio_library_artist ON audio_library(artist)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS audio_queue (
                    queueId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    mediaId TEXT NOT NULL,
                    position INTEGER NOT NULL,
                    addedAtMs INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_audio_queue_position ON audio_queue(position)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS audio_playlists (
                    playlistId TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    createdAtMs INTEGER NOT NULL,
                    updatedAtMs INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_audio_playlists_title ON audio_playlists(title)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS audio_playlist_tracks (
                    playlistId TEXT NOT NULL,
                    mediaId TEXT NOT NULL,
                    position INTEGER NOT NULL,
                    addedAtMs INTEGER NOT NULL,
                    PRIMARY KEY(playlistId, mediaId)
                )""".trimIndent())
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_podcast_episodes_feedKey_guid")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE podcast_shows ADD COLUMN contentType TEXT NOT NULL DEFAULT 'PODCAST'")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS podcast_recommendation_events (
                    eventId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    feedKey TEXT NOT NULL,
                    action TEXT NOT NULL,
                    topics TEXT NOT NULL,
                    createdAtMs INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_podcast_recommendation_events_createdAtMs ON podcast_recommendation_events(createdAtMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_podcast_recommendation_events_feedKey ON podcast_recommendation_events(feedKey)")
            }
        }

        @Volatile private var instance: PodcastDatabase? = null

        fun get(context: Context): PodcastDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                PodcastDatabase::class.java,
                "podcasts.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
    }
}
