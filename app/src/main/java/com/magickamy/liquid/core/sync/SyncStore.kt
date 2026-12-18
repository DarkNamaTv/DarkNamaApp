package com.magickamy.liquid.core.sync

/**
 * Local write path for synced data. Applies the conflict policy for a kind, updates the merged
 * local view, and queues one outbox op per entity. Network sending is a later step.
 */
class SyncStore(private val dao: SyncDao, private val accountId: String, private val clock: HlcClock) {
    suspend fun write(module: String, kind: String, entityId: String, payload: String?, deleted: Boolean = false,
                      payloadVersion: Int = 1): Boolean {
        val hlc = clock.tick()
        return dao.writeLocal(accountId, module, kind, entityId, hlc.encode(), deleted, payloadVersion, payload)
    }

    /** Account deletion: drop only this account's synced rows and queued operations. */
    suspend fun wipe() {
        dao.wipeOutbox(accountId)
        dao.wipeEntities(accountId)
        dao.wipeState(accountId)
    }
}
