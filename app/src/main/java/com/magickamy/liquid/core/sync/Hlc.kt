package com.magickamy.liquid.core.sync

import java.util.Locale

/**
 * Hybrid logical clock stamp. Total order: wall time, then counter, then device id.
 * The encoded form sorts correctly as a plain string.
 */
data class Hlc(val wallMs: Long, val counter: Int, val deviceId: String) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int {
        if (wallMs != other.wallMs) return wallMs.compareTo(other.wallMs)
        if (counter != other.counter) return counter.compareTo(other.counter)
        return deviceId.compareTo(other.deviceId)
    }

    fun encode(): String = String.format(Locale.ROOT, "%013d-%04d-%s", wallMs, counter, deviceId)

    companion object {
        fun parse(text: String): Hlc? {
            val parts = text.split("-", limit = 3)
            if (parts.size != 3) return null
            val wall = parts[0].toLongOrNull() ?: return null
            val counter = parts[1].toIntOrNull() ?: return null
            if (parts[2].isEmpty()) return null
            return Hlc(wall, counter, parts[2])
        }
    }
}

class HlcClock(
    private val deviceId: String,
    private val now: () -> Long = System::currentTimeMillis,
    initialWall: Long = 0L,
    initialCounter: Int = 0,
    private val persist: (Hlc) -> Unit = {},
    initialServerWall: Long = 0L,
    private val persistServerWall: (Long) -> Unit = {},
) {
    private var wall = initialWall
    private var counter = initialCounter
    private var serverWall = initialServerWall

    @Synchronized
    fun tick(): Hlc {
        val t = boundedNow()
        if (t > wall) { wall = t; counter = 0 } else counter++
        if (counter > MAX_COUNTER) { wall++; counter = 0 }
        return Hlc(wall, counter, deviceId).also(persist)
    }

    /** Merge a stamp received from the server or another device so later local stamps sort after it. */
    @Synchronized
    fun receive(remote: Hlc): Hlc {
        val t = boundedNow()
        val newWall = maxOf(t, wall, remote.wallMs)
        counter = when {
            newWall == wall && newWall == remote.wallMs -> maxOf(counter, remote.counter) + 1
            newWall == wall -> counter + 1
            newWall == remote.wallMs -> remote.counter + 1
            else -> 0
        }
        wall = if (counter > MAX_COUNTER) newWall + 1 else newWall
        if (counter > MAX_COUNTER) counter = 0
        return Hlc(wall, counter, deviceId).also(persist)
    }

    @Synchronized
    fun observeServerTime(serverTime: Long) {
        require(serverTime > 0L)
        if (serverTime > serverWall) {
            serverWall = serverTime
            persistServerWall(serverWall)
        }
    }

    @Synchronized
    fun rebase(serverTime: Long) {
        require(serverTime > 0L)
        serverWall = maxOf(serverWall, serverTime)
        wall = serverWall
        counter = 0
        persistServerWall(serverWall)
        persist(Hlc(wall, counter, deviceId))
    }

    private fun boundedNow(): Long =
        now().let { local -> if (serverWall > 0L) minOf(local, serverWall) else local }

    private companion object {
        const val MAX_COUNTER = 9999
    }
}
