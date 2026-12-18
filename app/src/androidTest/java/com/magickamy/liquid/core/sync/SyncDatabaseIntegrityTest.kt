package com.magickamy.liquid.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import com.magickamy.liquid.utils.AccountScopedFiles
import com.magickamy.liquid.utils.StorageUtils

@RunWith(AndroidJUnit4::class)
class SyncDatabaseIntegrityTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun pendingEditsCoalesceWithoutSequenceGapsAndRemainAccountScopedAfterReopen() = kotlinx.coroutines.runBlocking {
        val name = "sync-integrity-${UUID.randomUUID()}.db"
        val first = Room.databaseBuilder(context, SyncDatabase::class.java, name).build()
        try {
            val dao = first.dao()
            val clock = HlcClock("device-a", now = { 1_750_000_000_000L })
            val storeA = SyncStore(dao, "account-a", clock)
            assertEquals(true, storeA.write("video", "favorite", "movie:42", """{"id":42}"""))
            assertEquals(true, storeA.write("video", "favorite", "movie:42", """{"id":42,"title":"new"}"""))
            assertEquals(true, storeA.write("video", "favorite", "series:7", """{"id":7}"""))
            assertEquals(listOf(1L, 2L), dao.pendingOps("account-a", 10).map { it.opSeq })
            assertEquals(0, dao.pendingCount("account-b"))
        } finally {
            first.close()
        }

        val reopened = Room.databaseBuilder(context, SyncDatabase::class.java, name).build()
        try {
            val dao = reopened.dao()
            assertEquals(2, dao.pendingCount("account-a"))
            assertEquals(0, dao.pendingCount("account-b"))
            assertFalse(dao.writeLocal(
                accountId = "account-a",
                module = "video",
                kind = "favorite",
                entityId = "movie:42",
                hlc = "1750000000000-0002-device-a",
                deleted = false,
                payloadVersion = 1,
                payload = """{"id":42,"title":"new"}""",
            ))
            assertEquals(2, dao.pendingCount("account-a"))
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun localEditDuringRequestKeepsClaimedOperationAndQueuesNextSequence() = kotlinx.coroutines.runBlocking {
        val name = "sync-in-flight-${UUID.randomUUID()}.db"
        val clock = HlcClock("device-a", now = { 1_750_000_000_000L })
        val firstDatabase = Room.databaseBuilder(context, SyncDatabase::class.java, name).build()
        var reopened: SyncDatabase? = null
        try {
            val dao = firstDatabase.dao()
            val store = SyncStore(dao, "in-flight-account", clock)
            assertTrue(store.write("video", "favorite", "movie:42", """{"id":42,"title":"first"}"""))
            val sent = dao.claimPendingOps("in-flight-account", 10).single()
            assertTrue(sent.inFlight)
            firstDatabase.close()

            val reopenedDatabase = Room.databaseBuilder(context, SyncDatabase::class.java, name).build()
            reopened = reopenedDatabase
            val reopenedDao = reopenedDatabase.dao()
            val recovered = reopenedDao.pendingOps("in-flight-account", 10).single()
            assertTrue(recovered.inFlight)
            assertEquals(sent.payload, recovered.payload)

            val reopenedStore = SyncStore(reopenedDao, "in-flight-account", clock)
            assertTrue(reopenedStore.write("video", "favorite", "movie:42", """{"id":42,"title":"second"}"""))
            val queued = reopenedDao.pendingOps("in-flight-account", 10)
            assertEquals(listOf(1L, 2L), queued.map { it.opSeq })
            assertTrue(queued[0].inFlight)
            assertEquals("""{"id":42,"title":"first"}""", queued[0].payload)
            assertFalse(queued[1].inFlight)
            assertEquals("""{"id":42,"title":"second"}""", queued[1].payload)

            reopenedDao.rebasePendingClock("in-flight-account", 1_750_000_000_001L, "device-a")
            val rebased = reopenedDao.pendingOps("in-flight-account", 10)
            assertEquals("""{"id":42,"title":"first"}""", rebased[0].payload)
            assertEquals("""{"id":42,"title":"second"}""", rebased[1].payload)
            assertTrue(Hlc.parse(rebased[0].hlc)!! < Hlc.parse(rebased[1].hlc)!!)
            val current = reopenedDao.entity("in-flight-account", "video", "favorite", "movie:42")!!
            assertEquals(rebased[1].payload, current.payload)
            assertEquals(rebased[1].hlc, current.hlc)

            reopenedDao.clearAppliedOps("in-flight-account", listOf(sent.opSeq))
            val afterAck = reopenedDao.pendingOps("in-flight-account", 10).single()
            assertEquals(2L, afterAck.opSeq)
            assertEquals("""{"id":42,"title":"second"}""", afterAck.payload)
        } finally {
            firstDatabase.close()
            reopened?.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun recoveredJsonChangeAndRepeatedRecoveryProduceOneOutboxOperation() = kotlinx.coroutines.runBlocking {
        val accountId = "crash-recovery-account"
        val favorites = AccountScopedFiles.file(context.filesDir, "favorites.json", accountId)
        val groups = AccountScopedFiles.file(context.filesDir, "favorite_groups.json", accountId)
        favorites.writeText(
            """[{"id":42,"type":"movie","title":"Recovered","description":"","year":2024,"imdb":0.0,"rating":0.0,"duration":null,"image":"","cover":"","genres":[],"country":[],"sources":[]}]"""
        )
        groups.writeText("[]")
        val database = Room.inMemoryDatabaseBuilder(context, SyncDatabase::class.java).build()
        try {
            val dao = database.dao()

            SyncReconciler.reconcile(context, accountId, dao)
            val favoriteOps = dao.pendingOps(accountId, 10).filter { it.module == "video" && it.kind == "favorite" }
            assertEquals(1, favoriteOps.size)
            val first = favoriteOps.single()
            assertEquals("movie:42", first.entityId)
            assertEquals(1L, first.opSeq)

            SyncReconciler.reconcile(context, accountId, dao)
            val repeatedFavoriteOps = dao.pendingOps(accountId, 10).filter { it.module == "video" && it.kind == "favorite" }
            assertEquals(1, repeatedFavoriteOps.size)
            assertEquals(first.opSeq, repeatedFavoriteOps.single().opSeq)
            assertEquals(0, dao.pendingCount("another-account"))
        } finally {
            database.close()
            favorites.delete()
            groups.delete()
        }
    }

    @Test
    fun recoveryAfterLocalDeletionCreatesTombstoneWithoutAllocatingSequenceGap() = kotlinx.coroutines.runBlocking {
        val accountId = "delete-recovery-account"
        val favorites = AccountScopedFiles.file(context.filesDir, "favorites.json", accountId)
        favorites.writeText(
            """[{"id":42,"type":"movie","title":"Movie","description":"","year":2024,"imdb":0.0,"rating":0.0,"duration":null,"image":"","cover":"","genres":[],"country":[],"sources":[]}]"""
        )
        AccountScopedFiles.file(context.filesDir, "favorite_groups.json", accountId).writeText("[]")
        val database = Room.inMemoryDatabaseBuilder(context, SyncDatabase::class.java).build()
        try {
            val dao = database.dao()
            SyncReconciler.reconcile(context, accountId, dao)
            val originalSequence = dao.pendingOps(accountId, 10)
                .single { it.module == "video" && it.kind == "favorite" }.opSeq

            favorites.writeText("[]")
            SyncReconciler.reconcile(context, accountId, dao)
            val tombstone = dao.pendingOps(accountId, 10)
                .single { it.module == "video" && it.kind == "favorite" }
            assertEquals(originalSequence, tombstone.opSeq)
            assertTrue(tombstone.deleted)
            assertEquals(1, dao.pendingOps(accountId, 10).count { it.module == "video" && it.kind == "favorite" })
        } finally {
            database.close()
            favorites.delete()
            AccountScopedFiles.file(context.filesDir, "favorite_groups.json", accountId).delete()
        }
    }

    @Test
    fun synchronizedPlaybackPreferencesAreAccountScopedAndRemoteDeletionIsRecoverable() {
        val accountA = "preference-account-a"
        val accountB = "preference-account-b"
        val files = listOf("subtitle_settings.json", "video_player_settings.json", "font_settings.json")
        try {
            StorageUtils.applySyncedPreference(
                context, accountA, "video_player", """{"seekTimeSeconds":20,"progressColor":-100}""", deleted = false
            )
            StorageUtils.applySyncedPreference(
                context, accountA, "subtitle", """{"textColor":-1,"borderColor":0,"textSize":22.0}""", deleted = false
            )
            StorageUtils.applySyncedPreference(
                context, accountA, "font", """{"fontType":"DEFAULT","englishFontType":"INTER"}""", deleted = false
            )

            val preferences = StorageUtils.preferencesForSync(context, accountA)
            assertEquals(setOf("video_player", "subtitle", "font"), preferences.keys)
            assertTrue(StorageUtils.preferencesForSync(context, accountB).isEmpty())

            StorageUtils.applySyncedPreference(context, accountA, "font", null, deleted = true)
            assertFalse("font" in StorageUtils.preferencesForSync(context, accountA))
            assertFalse(AccountScopedFiles.file(context.filesDir, "font_settings.json", accountA).exists())
            assertEquals(2, files.count { AccountScopedFiles.file(context.filesDir, it, accountA).exists() })
        } finally {
            files.forEach { AccountScopedFiles.file(context.filesDir, it, accountA).delete() }
            files.forEach { AccountScopedFiles.file(context.filesDir, it, accountB).delete() }
        }
    }
}
