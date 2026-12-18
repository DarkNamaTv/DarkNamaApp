package com.magickamy.liquid.core.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.BackoffPolicy
import androidx.work.workDataOf
import com.magickamy.liquid.core.account.DeviceIdentity
import com.magickamy.liquid.core.account.PlatformAccount
import com.magickamy.liquid.utils.StorageUtils
import com.magickamy.liquid.utils.HomeSettings
import com.magickamy.liquid.utils.WeatherRepository
import com.magickamy.liquid.utils.ProfileStore
import com.magickamy.liquid.ui.theme.ThemeManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SyncStatus(
    val pendingChanges: Int,
    val lastSuccessfulSync: Long?,
    val error: String?,
)

class SyncRejectedException(val reason: String) : IOException("The sync server rejected a local change: $reason")

/**
 * Incremental, account-scoped protocol client. Acknowledgements and downloaded entities are
 * committed locally before the cursor advances, so process death safely replays the request.
 */
object SyncEngine {
    private const val PROTOCOL_VERSION = 1
    private const val MAX_OPS_PER_REQUEST = 100
    private const val MAX_PULL_PAGES = 100
    private const val MAX_PUSH_BATCHES = 20
    private const val KEY_CURSOR = "cursor"
    private const val KEY_LAST_SUCCESS = "last_success"
    private const val KEY_ERROR = "last_error"
    private val lock = Mutex()

    suspend fun synchronize(context: Context) = lock.withLock {
        val app = context.applicationContext
        val accountId = PlatformAccount.accountId(app) ?: return@withLock
        val dao = SyncDatabase.get(app).dao()
        prepareAccountSettingsScope(app, accountId)

        val initialCursor = dao.state(accountId, KEY_CURSOR)?.toLongOrNull() ?: 0L
        val download = PlatformAccount.syncRequest(app, accountId, JSONObject()
            .put("device_id", DeviceIdentity.get(app))
            .put("protocol_version", PROTOCOL_VERSION)
            .put("cursor", initialCursor.toString())
            .put("ops", JSONArray()))
        applyResponsePages(app, accountId, dao, download, initialCursor)
        SyncReconciler.reconcile(app, accountId, dao)

        var pushBatches = 0

        while (pushBatches < MAX_PUSH_BATCHES) {
            val pending = dao.claimPendingOps(accountId, MAX_OPS_PER_REQUEST)
            val cursor = dao.state(accountId, KEY_CURSOR)?.toLongOrNull() ?: 0L
            val requestOps = JSONArray().apply {
                pending.forEach { op ->
                    put(JSONObject()
                        .put("op_seq", op.opSeq)
                        .put("module", op.module)
                        .put("kind", op.kind)
                        .put("entity_id", op.entityId)
                        .put("hlc", op.hlc)
                        .put("deleted", op.deleted)
                        .put("payload_version", op.payloadVersion)
                        .put("payload", op.payload ?: JSONObject.NULL))
                }
            }
            var response = PlatformAccount.syncRequest(app, accountId, JSONObject()
                .put("device_id", DeviceIdentity.get(app))
                .put("protocol_version", PROTOCOL_VERSION)
                .put("cursor", cursor.toString())
                .put("ops", requestOps))

            val applied = response.optJSONArray("applied").longValues()
            if (applied.isNotEmpty()) dao.clearAppliedOps(accountId, applied)

            val rejected = response.optJSONArray("rejected")
            if (rejected != null && rejected.length() > 0) {
                val first = rejected.optJSONObject(0) ?: JSONObject()
                val reason = first.optString("reason", "unknown_rejection")
                if (reason == "clock_skew") {
                    val serverTime = response.optLong("server_time", 0L)
                    if (serverTime <= 0L) throw SyncRejectedException(reason)
                    SyncRecorder.rebaseClock(app, serverTime)
                    dao.rebasePendingClock(accountId, serverTime, DeviceIdentity.get(app))
                    val rebased = dao.pendingOps(accountId, MAX_OPS_PER_REQUEST)
                    val retryOps = JSONArray().apply {
                        rebased.forEach { op ->
                            put(JSONObject()
                                .put("op_seq", op.opSeq).put("module", op.module).put("kind", op.kind)
                                .put("entity_id", op.entityId).put("hlc", op.hlc).put("deleted", op.deleted)
                                .put("payload_version", op.payloadVersion).put("payload", op.payload ?: JSONObject.NULL))
                        }
                    }
                    response = PlatformAccount.syncRequest(app, accountId, JSONObject()
                        .put("device_id", DeviceIdentity.get(app))
                        .put("protocol_version", PROTOCOL_VERSION)
                        .put("cursor", cursor.toString())
                        .put("ops", retryOps))
                    val retryApplied = response.optJSONArray("applied").longValues()
                    if (retryApplied.isNotEmpty()) dao.clearAppliedOps(accountId, retryApplied)
                    val retryRejected = response.optJSONArray("rejected")
                    if (retryRejected != null && retryRejected.length() > 0) {
                        throw SyncRejectedException(retryRejected.optJSONObject(0)?.optString("reason") ?: reason)
                    }
                } else {
                    throw SyncRejectedException(reason)
                }
            }

            applyResponsePages(app, accountId, dao, response, cursor)
            pushBatches++
            if (pending.size < MAX_OPS_PER_REQUEST) break
        }

        dao.putState(SyncStateRow(accountId, KEY_LAST_SUCCESS, System.currentTimeMillis().toString()))
        dao.putState(SyncStateRow(accountId, KEY_ERROR, ""))
        if (dao.pendingCount(accountId) > 0) SyncScheduler.enqueue(app)
    }

    private fun prepareAccountSettingsScope(context: Context, accountId: String) {
        val prefs = context.getSharedPreferences("platform_sync_settings_scope", Context.MODE_PRIVATE)
        val previous = prefs.getString("account_id", null)
        if (previous != null && previous != accountId) {
            ThemeManager(context).resetSyncedSettings()
            HomeSettings.resetSyncedSettings(context)
            WeatherRepository.resetSyncedSettings(context)
            ProfileStore.resetSyncedSettings(context)
        }
        if (previous != accountId) prefs.edit().putString("account_id", accountId).commit()
    }

    suspend fun status(context: Context): SyncStatus {
        val accountId = PlatformAccount.accountId(context) ?: return SyncStatus(0, null, null)
        val dao = SyncDatabase.get(context).dao()
        return SyncStatus(
            pendingChanges = dao.pendingCount(accountId),
            lastSuccessfulSync = dao.state(accountId, KEY_LAST_SUCCESS)?.toLongOrNull(),
            error = dao.state(accountId, KEY_ERROR)?.takeIf { it.isNotBlank() },
        )
    }

    suspend fun recordError(context: Context, message: String) {
        val accountId = PlatformAccount.storedAccountId(context) ?: return
        SyncDatabase.get(context).dao().putState(SyncStateRow(accountId, KEY_ERROR, message.take(200)))
    }

    private suspend fun applyResponsePages(
        context: Context,
        accountId: String,
        dao: SyncDao,
        firstResponse: JSONObject,
        initialCursor: Long,
    ) {
        var response = firstResponse
        var requestedCursor = initialCursor
        var pages = 0
        while (true) {
            val serverTime = response.optLong("server_time", 0L)
            if (serverTime <= 0L) throw IOException("The sync service returned an invalid server time.")
            SyncRecorder.observeServerTime(context, serverTime)
            val changes = response.optJSONArray("changes")
                ?: throw IOException("The sync service returned no changes array.")
            for (index in 0 until changes.length()) {
                val change = changes.optJSONObject(index)
                    ?: throw IOException("The sync service returned a malformed change.")
                val payload = change.opt("payload").let { value ->
                    if (value == null || value === JSONObject.NULL) null
                    else value as? String ?: throw IOException("The sync service returned a non-text payload.")
                }
                val hlc = change.optString("hlc").takeIf { it.isNotBlank() }
                    ?: throw IOException("The sync service returned a change without a clock.")
                SyncRecorder.observeRemote(context, hlc)
                val row = SyncEntityRow(
                    accountId = accountId,
                    module = change.optString("module"),
                    kind = change.optString("kind"),
                    entityId = change.optString("entity_id"),
                    hlc = hlc,
                    deleted = change.optBoolean("deleted"),
                    payloadVersion = change.optInt("payload_version", 1),
                    payload = payload,
                )
                if (dao.applyRemote(row)) {
                    applyLegacyChange(context, accountId, row)
                } else {
                    if (KindRegistry.policyFor(row.module, row.kind) == null) {
                        throw IOException("The sync service returned an unsupported entity kind.")
                    }
                }
            }

            val nextCursor = response.optString("next_cursor").toLongOrNull()
                ?: throw IOException("The sync service returned an invalid cursor.")
            if (nextCursor < requestedCursor) throw IOException("The sync cursor moved backwards.")
            dao.putState(SyncStateRow(accountId, KEY_CURSOR, nextCursor.toString()))

            if (!response.optBoolean("has_more")) return
            if (nextCursor == requestedCursor || ++pages >= MAX_PULL_PAGES) {
                throw IOException("The sync service did not make progress through its change pages.")
            }
            requestedCursor = nextCursor
            response = PlatformAccount.syncRequest(context, accountId, JSONObject()
                .put("device_id", DeviceIdentity.get(context))
                .put("protocol_version", PROTOCOL_VERSION)
                .put("cursor", requestedCursor.toString())
                .put("ops", JSONArray()))
        }
    }

    private fun JSONArray?.longValues(): List<Long> {
        if (this == null) return emptyList()
        return List(length()) { index ->
            optLong(index, Long.MIN_VALUE).takeIf { it >= 0L }
                ?: throw IOException("The sync service returned an invalid operation acknowledgement.")
        }
    }

    private fun applyLegacyChange(context: Context, accountId: String, row: SyncEntityRow) {
        when (row.module to row.kind) {
            "video" to "favorite" ->
                StorageUtils.applySyncedFavorite(context, accountId, row.entityId, row.payload, row.deleted)
            "video" to "fav_group" ->
                StorageUtils.applySyncedFavoriteGroup(context, accountId, row.entityId, row.payload, row.deleted)
            "video" to "fav_group_member" -> {
                val parts = row.entityId.split(':', limit = 3)
                if (parts.size != 3) throw IOException("The sync service returned an invalid group membership id.")
                val favoriteId = parts[2].toIntOrNull()
                    ?: throw IOException("The sync service returned an invalid group favorite id.")
                val present = !row.deleted && JSONObject(row.payload ?: "{}").optBoolean("present")
                StorageUtils.applySyncedFavoriteGroupMember(context, accountId, parts[0], parts[1], favoriteId, present)
            }
            "video" to "watched" ->
                StorageUtils.applySyncedWatchedEpisode(context, accountId, row.entityId, row.payload, row.deleted)
            "video" to "progress" ->
                StorageUtils.applySyncedPlaybackProgress(context, accountId, row.entityId, row.payload, row.deleted)
            "prefs" to "setting" -> when (row.entityId) {
                "theme" -> if (!row.deleted) ThemeManager(context).applySynced(row.payload ?: throw IOException("Missing theme payload."))
                "home" -> if (!row.deleted) HomeSettings.applySynced(context, row.payload ?: throw IOException("Missing Home settings payload."))
                "weather" -> if (!row.deleted) WeatherRepository.applySynced(context, row.payload ?: throw IOException("Missing weather payload."))
                else -> StorageUtils.applySyncedPreference(context, accountId, row.entityId, row.payload, row.deleted)
            }
            "account" to "profile" -> if (row.entityId == "local_name" && !row.deleted) {
                ProfileStore.applySynced(context, row.payload ?: throw IOException("Missing profile payload."))
            }
        }
    }
}

object SyncScheduler {
    private const val UNIQUE_SYNC = "darknama-platform-sync"
    private const val PERIODIC_SYNC = "darknama-platform-sync-periodic"

    private val connected = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<PlatformSyncWorker>()
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_SYNC, ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<PlatformSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_SYNC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

class PlatformSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        SyncEngine.synchronize(applicationContext)
        Result.success()
    } catch (e: SyncRejectedException) {
        SyncEngine.recordError(applicationContext, e.reason)
        Result.failure(workDataOf("error" to e.reason))
    } catch (e: PlatformAccount.ApiException) {
        SyncEngine.recordError(applicationContext, e.code)
        if (e.status == 408 || e.status == 429 || e.status >= 500 ||
            (e.status == 409 && e.code == "sync_race")) Result.retry()
        else Result.failure(workDataOf("error" to e.code))
    } catch (e: IOException) {
        SyncEngine.recordError(applicationContext, e.message ?: "network_error")
        Result.retry()
    } catch (e: Exception) {
        SyncEngine.recordError(applicationContext, e.message ?: "sync_failed")
        Result.failure(workDataOf("error" to (e.message ?: "sync_failed")))
    }
}
