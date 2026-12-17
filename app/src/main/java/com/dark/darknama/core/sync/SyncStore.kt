package com.dark.darknama.core.sync

/**
 * Local write path for synced data. Applies the conflict policy for a kind, updates the merged
 * local view, and queues one outbox op per entity. Network sending is a later step.
 */
class SyncStore(private val dao: SyncDao, private val clock: HlcClock) {
    suspend fun write(module: String, kind: String, entityId: String, payload: String?, deleted: Boolean = false,
                      payloadVersion: Int = 1): Boolean {
        val policy = KindRegistry.policyFor(module, kind) ?: return false
        val hlc = clock.tick()
        val record = SyncRecord(hlc, deleted, if (deleted) null else payload)
        val existing = dao.entity(module, kind, entityId)?.let {
            Hlc.parse(it.hlc)?.let { h -> SyncRecord(h, it.deleted, it.payload) }
        }
        val merged = Merge.merge(policy, existing, record)
        if (merged != record) return false
        dao.putEntity(SyncEntityRow(module, kind, entityId, hlc.encode(), deleted, payloadVersion, record.payload))
        val seq = (dao.state(SEQ_KEY)?.toLongOrNull() ?: 0L) + 1
        dao.putState(SyncStateRow(SEQ_KEY, seq.toString()))
        dao.putOp(OutboxOp(opSeq = seq, module = module, kind = kind, entityId = entityId, hlc = hlc.encode(),
            deleted = deleted, payloadVersion = payloadVersion, payload = record.payload))
        return true
    }

    /** Sign-out / account deletion: drop every synced row and queued op. */
    suspend fun wipe() {
        dao.wipeOutbox(); dao.wipeEntities(); dao.wipeState()
    }

    private companion object { const val SEQ_KEY = "op_seq" }
}
