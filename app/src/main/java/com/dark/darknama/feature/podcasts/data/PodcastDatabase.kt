package com.dark.darknama.feature.podcasts.data

import android.content.Context
import androidx.room.Dao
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

@Dao
interface PodcastDao {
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

    @Query("SELECT * FROM podcast_shows WHERE feedKey IN (SELECT feedKey FROM podcast_subscriptions) ORDER BY title COLLATE NOCASE")
    fun observeSubscriptions(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcast_shows ORDER BY refreshedAtMs DESC")
    fun observeLibrary(): Flow<List<PodcastEntity>>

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
    ],
    version = 2,
    exportSchema = false,
)
abstract class PodcastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_podcast_episodes_feedKey_guid")
            }
        }

        @Volatile private var instance: PodcastDatabase? = null

        fun get(context: Context): PodcastDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                PodcastDatabase::class.java,
                "podcasts.db",
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
