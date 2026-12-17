package com.dark.darknama.core.sync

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

    fun encode(): String = "%013d-%04d-%s".format(wallMs, counter, deviceId)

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

class HlcClock(private val deviceId: String, private val now: () -> Long = System::currentTimeMillis) {
    private var wall = 0L
    private var counter = 0

    @Synchronized
    fun tick(): Hlc {
        val t = now()
        if (t > wall) { wall = t; counter = 0 } else counter++
        return Hlc(wall, counter, deviceId)
    }

    /** Merge a stamp received from the server or another device so later local stamps sort after it. */
    @Synchronized
    fun receive(remote: Hlc): Hlc {
        val t = now()
        val newWall = maxOf(t, wall, remote.wallMs)
        counter = when {
            newWall == wall && newWall == remote.wallMs -> maxOf(counter, remote.counter) + 1
            newWall == wall -> counter + 1
            newWall == remote.wallMs -> remote.counter + 1
            else -> 0
        }
        wall = newWall
        return Hlc(wall, counter, deviceId)
    }
}
