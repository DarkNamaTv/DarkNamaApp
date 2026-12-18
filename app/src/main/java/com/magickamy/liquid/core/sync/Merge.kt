package com.magickamy.liquid.core.sync

enum class ConflictPolicy { PROGRESS, FIELD_LWW, ADD_WINS, POSITION, APPEND_ONLY }

/** One stored version of an entity. [payload] is null for tombstones. */
data class SyncRecord(val hlc: Hlc, val deleted: Boolean, val payload: String?)

/** Conflict policy per (module, kind), from the platform proposal table 3.3. */
object KindRegistry {
    private val policies = mapOf(
        ("video" to "progress") to ConflictPolicy.PROGRESS,
        ("podcast" to "episode_progress") to ConflictPolicy.PROGRESS,
        ("video" to "watched") to ConflictPolicy.FIELD_LWW,
        ("video" to "fav_group") to ConflictPolicy.FIELD_LWW,
        ("podcast" to "episode_state") to ConflictPolicy.FIELD_LWW,
        ("podcast" to "playlist") to ConflictPolicy.FIELD_LWW,
        ("prefs" to "setting") to ConflictPolicy.FIELD_LWW,
        ("prefs" to "device_setting") to ConflictPolicy.FIELD_LWW,
        ("account" to "profile") to ConflictPolicy.FIELD_LWW,
        ("video" to "favorite") to ConflictPolicy.ADD_WINS,
        ("video" to "fav_group_member") to ConflictPolicy.ADD_WINS,
        ("podcast" to "subscription") to ConflictPolicy.ADD_WINS,
        ("podcast" to "playlist_item") to ConflictPolicy.POSITION,
        ("podcast" to "queue_item") to ConflictPolicy.POSITION,
        ("podcast" to "listen_event") to ConflictPolicy.APPEND_ONLY,
    )

    fun policyFor(module: String, kind: String): ConflictPolicy? = policies[module to kind]
    fun isKnown(module: String, kind: String) = policies.containsKey(module to kind)
}

object Merge {
    /**
     * Pure, commutative and idempotent: merging the same set of records in any order gives the same result.
     * - PROGRESS / FIELD_LWW / POSITION: highest HLC wins.
     * - ADD_WINS: same-wall-time changes from different devices favor adds; same-device order wins.
     * - APPEND_ONLY: the lowest HLC is kept, so replays and duplicates change nothing.
     */
    fun merge(policy: ConflictPolicy, local: SyncRecord?, incoming: SyncRecord): SyncRecord {
        if (local == null) return incoming
        return when (policy) {
            ConflictPolicy.PROGRESS, ConflictPolicy.FIELD_LWW, ConflictPolicy.POSITION ->
                if (incoming.hlc > local.hlc) incoming else local
            ConflictPolicy.ADD_WINS -> when {
                incoming.deleted != local.deleted && incoming.hlc.wallMs == local.hlc.wallMs &&
                    incoming.hlc.deviceId != local.hlc.deviceId ->
                    if (!incoming.deleted) incoming else local
                incoming.hlc > local.hlc -> incoming
                else -> local
            }
            ConflictPolicy.APPEND_ONLY -> if (incoming.hlc < local.hlc) incoming else local
        }
    }
}
