package com.magickamy.liquid.core.sync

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** A local change waiting to be sent. [opSeq] is the per-device idempotency counter. */
@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["accountId", "opSeq"], unique = true),
        Index(value = ["accountId", "module", "kind", "entityId", "inFlight"]),
    ],
)
data class OutboxOp(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: String,
    val opSeq: Long,
    val module: String,
    val kind: String,
    val entityId: String,
    val hlc: String,
    val deleted: Boolean,
    val payloadVersion: Int,
    val payload: String?,
    val inFlight: Boolean = false,
)

/** The merged local view of a synced entity. */
@Entity(tableName = "sync_entities", primaryKeys = ["accountId", "module", "kind", "entityId"])
data class SyncEntityRow(
    val accountId: String,
    val module: String,
    val kind: String,
    val entityId: String,
    val hlc: String,
    val deleted: Boolean,
    val payloadVersion: Int,
    val payload: String?,
)

@Entity(tableName = "sync_state", primaryKeys = ["accountId", "key"])
data class SyncStateRow(val accountId: String, val key: String, val value: String)

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_outbox WHERE accountId = :accountId ORDER BY opSeq LIMIT :limit")
    suspend fun pendingOps(accountId: String, limit: Int): List<OutboxOp>

    @androidx.room.Transaction
    suspend fun claimPendingOps(accountId: String, limit: Int): List<OutboxOp> {
        val selected = pendingOps(accountId, limit)
        selected.filterNot { it.inFlight }.forEach { markInFlight(accountId, it.id) }
        return selected.map { it.copy(inFlight = true) }
    }

    @Query("UPDATE sync_outbox SET inFlight = 1 WHERE accountId = :accountId AND id = :id AND inFlight = 0")
    suspend fun markInFlight(accountId: String, id: Long)

    /** Coalesce only changes that have not been claimed for a request. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOp(op: OutboxOp)

    @Query("SELECT * FROM sync_outbox WHERE accountId = :accountId AND module = :module AND kind = :kind AND entityId = :entityId AND inFlight = 0 ORDER BY opSeq DESC LIMIT 1")
    suspend fun pendingOp(accountId: String, module: String, kind: String, entityId: String): OutboxOp?

    @Query("DELETE FROM sync_outbox WHERE accountId = :accountId AND inFlight = 1 AND opSeq IN (:opSeqs)")
    suspend fun clearAppliedOps(accountId: String, opSeqs: List<Long>)

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE accountId = :accountId")
    suspend fun pendingCount(accountId: String): Int

    @Query("SELECT * FROM sync_entities WHERE accountId = :accountId AND module = :module AND kind = :kind AND entityId = :entityId")
    suspend fun entity(accountId: String, module: String, kind: String, entityId: String): SyncEntityRow?

    @Query("SELECT * FROM sync_entities WHERE accountId = :accountId AND module = :module AND kind = :kind AND deleted = 0")
    suspend fun liveEntities(accountId: String, module: String, kind: String): List<SyncEntityRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putEntity(row: SyncEntityRow)

    @Query("SELECT value FROM sync_state WHERE accountId = :accountId AND `key` = :key")
    suspend fun state(accountId: String, key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putState(row: SyncStateRow)

    @Query("DELETE FROM sync_outbox WHERE accountId = :accountId")
    suspend fun wipeOutbox(accountId: String)

    @Query("DELETE FROM sync_entities WHERE accountId = :accountId")
    suspend fun wipeEntities(accountId: String)

    @Query("DELETE FROM sync_state WHERE accountId = :accountId")
    suspend fun wipeState(accountId: String)

    @Query("UPDATE sync_outbox SET hlc = :hlc WHERE accountId = :accountId AND opSeq = :opSeq")
    suspend fun updateOutboxClock(accountId: String, opSeq: Long, hlc: String)

    @androidx.room.Transaction
    suspend fun rebasePendingClock(accountId: String, serverTime: Long, deviceId: String) {
        pendingOps(accountId, 100).forEachIndexed { index, op ->
            val hlc = Hlc(serverTime, index, deviceId).encode()
            val row = entity(accountId, op.module, op.kind, op.entityId)
            if (row != null && row.deleted == op.deleted && row.payload == op.payload) {
                putEntity(row.copy(hlc = hlc))
            }
            updateOutboxClock(accountId, op.opSeq, hlc)
        }
    }

    @androidx.room.Transaction
    suspend fun writeLocal(
        accountId: String,
        module: String,
        kind: String,
        entityId: String,
        hlc: String,
        deleted: Boolean,
        payloadVersion: Int,
        payload: String?
    ): Boolean {
        val policy = KindRegistry.policyFor(module, kind) ?: return false
        val incoming = SyncRecord(Hlc.parse(hlc) ?: return false, deleted, if (deleted) null else payload)
        val oldRow = entity(accountId, module, kind, entityId)
        if (oldRow != null && oldRow.deleted == deleted && oldRow.payload == if (deleted) null else payload) return false
        val existing = oldRow?.let { row ->
            Hlc.parse(row.hlc)?.let { SyncRecord(it, row.deleted, row.payload) }
        }
        val merged = Merge.merge(policy, existing, incoming)
        if (merged != incoming) return false

        putEntity(SyncEntityRow(accountId, module, kind, entityId, hlc, deleted, payloadVersion, incoming.payload))
        val existingOp = pendingOp(accountId, module, kind, entityId)
        val opSeq = existingOp?.opSeq ?: ((state(accountId, "op_seq")?.toLongOrNull() ?: 0L) + 1L)
        if (existingOp == null) putState(SyncStateRow(accountId, "op_seq", opSeq.toString()))
        putOp(OutboxOp(
            id = existingOp?.id ?: 0L,
            accountId = accountId,
            opSeq = opSeq,
            module = module,
            kind = kind,
            entityId = entityId,
            hlc = hlc,
            deleted = deleted,
            payloadVersion = payloadVersion,
            payload = incoming.payload
        ))
        return true
    }

    @androidx.room.Transaction
    suspend fun applyRemote(row: SyncEntityRow): Boolean {
        val policy = KindRegistry.policyFor(row.module, row.kind) ?: return false
        val incoming = SyncRecord(Hlc.parse(row.hlc) ?: return false, row.deleted, row.payload)
        val oldRow = entity(row.accountId, row.module, row.kind, row.entityId)
        val existing = oldRow?.let { old ->
            Hlc.parse(old.hlc)?.let { SyncRecord(it, old.deleted, old.payload) }
        }
        val merged = Merge.merge(policy, existing, incoming)
        if (merged != incoming) return existing == incoming
        putEntity(row)
        return true
    }
}

@Database(entities = [OutboxOp::class, SyncEntityRow::class, SyncStateRow::class], version = 3, exportSchema = false)
abstract class SyncDatabase : RoomDatabase() {
    abstract fun dao(): SyncDao

    companion object {
        @Volatile private var instance: SyncDatabase? = null
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Version 1 was an unwired foundation and may contain accountless test data.
                // It cannot safely be attributed to an account, so discard only these sync tables.
                db.execSQL("DROP TABLE IF EXISTS sync_outbox")
                db.execSQL("DROP TABLE IF EXISTS sync_entities")
                db.execSQL("DROP TABLE IF EXISTS sync_state")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_outbox (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, accountId TEXT NOT NULL, opSeq INTEGER NOT NULL, module TEXT NOT NULL, kind TEXT NOT NULL, entityId TEXT NOT NULL, hlc TEXT NOT NULL, deleted INTEGER NOT NULL, payloadVersion INTEGER NOT NULL, payload TEXT)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sync_outbox_accountId_module_kind_entityId ON sync_outbox (accountId, module, kind, entityId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_entities (accountId TEXT NOT NULL, module TEXT NOT NULL, kind TEXT NOT NULL, entityId TEXT NOT NULL, hlc TEXT NOT NULL, deleted INTEGER NOT NULL, payloadVersion INTEGER NOT NULL, payload TEXT, PRIMARY KEY(accountId, module, kind, entityId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_state (accountId TEXT NOT NULL, `key` TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(accountId, `key`))")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sync_outbox ADD COLUMN inFlight INTEGER NOT NULL DEFAULT 0")
                db.execSQL("DROP INDEX IF EXISTS index_sync_outbox_accountId_module_kind_entityId")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sync_outbox_accountId_opSeq ON sync_outbox (accountId, opSeq)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_outbox_accountId_module_kind_entityId_inFlight ON sync_outbox (accountId, module, kind, entityId, inFlight)")
            }
        }

        fun get(context: Context): SyncDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, SyncDatabase::class.java, "sync.db")
                .addMigrations(MIGRATION_1_2)
                .addMigrations(MIGRATION_2_3)
                .build().also { instance = it }
        }
    }
}
