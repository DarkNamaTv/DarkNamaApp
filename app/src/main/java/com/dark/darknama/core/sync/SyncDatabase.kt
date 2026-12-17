package com.dark.darknama.core.sync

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

/** A local change waiting to be sent. [opSeq] is the per-device idempotency counter. */
@Entity(tableName = "sync_outbox", indices = [Index(value = ["module", "kind", "entityId"], unique = true)])
data class OutboxOp(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val opSeq: Long,
    val module: String,
    val kind: String,
    val entityId: String,
    val hlc: String,
    val deleted: Boolean,
    val payloadVersion: Int,
    val payload: String?,
)

/** The merged local view of a synced entity. */
@Entity(tableName = "sync_entities", primaryKeys = ["module", "kind", "entityId"])
data class SyncEntityRow(
    val module: String,
    val kind: String,
    val entityId: String,
    val hlc: String,
    val deleted: Boolean,
    val payloadVersion: Int,
    val payload: String?,
)

@Entity(tableName = "sync_state")
data class SyncStateRow(@PrimaryKey val key: String, val value: String)

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_outbox ORDER BY opSeq LIMIT :limit")
    suspend fun pendingOps(limit: Int): List<OutboxOp>

    /** One pending op per entity: a newer local change replaces the older unsent one (coalescing). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOp(op: OutboxOp)

    @Query("DELETE FROM sync_outbox WHERE opSeq <= :upToSeq")
    suspend fun clearAppliedOps(upToSeq: Long)

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun pendingCount(): Int

    @Query("SELECT * FROM sync_entities WHERE module = :module AND kind = :kind AND entityId = :entityId")
    suspend fun entity(module: String, kind: String, entityId: String): SyncEntityRow?

    @Query("SELECT * FROM sync_entities WHERE module = :module AND kind = :kind AND deleted = 0")
    suspend fun liveEntities(module: String, kind: String): List<SyncEntityRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEntity(row: SyncEntityRow)

    @Query("SELECT value FROM sync_state WHERE `key` = :key")
    suspend fun state(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putState(row: SyncStateRow)

    @Query("DELETE FROM sync_outbox")
    suspend fun wipeOutbox()

    @Query("DELETE FROM sync_entities")
    suspend fun wipeEntities()

    @Query("DELETE FROM sync_state")
    suspend fun wipeState()
}

@Database(entities = [OutboxOp::class, SyncEntityRow::class, SyncStateRow::class], version = 1, exportSchema = false)
abstract class SyncDatabase : RoomDatabase() {
    abstract fun dao(): SyncDao

    companion object {
        @Volatile private var instance: SyncDatabase? = null

        fun get(context: Context): SyncDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, SyncDatabase::class.java, "sync.db")
                .build().also { instance = it }
        }
    }
}
