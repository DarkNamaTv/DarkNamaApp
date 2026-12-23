package com.magickamy.liquid.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class HlcTest {
    @Test
    fun encodeParseRoundTripWithDashedDeviceId() {
        val h = Hlc(1_700_000_000_000, 7, "3f2a-11ee-9c")
        assertEquals(h, Hlc.parse(h.encode()))
        assertNull(Hlc.parse("garbage"))
    }

    @Test
    fun encodedFormSortsLikeComparison() {
        val a = Hlc(100, 9, "a")
        val b = Hlc(100, 10, "a")
        val c = Hlc(101, 0, "a")
        assertTrue(a < b && b < c)
        assertTrue(a.encode() < b.encode() && b.encode() < c.encode())
    }

    @Test
    fun encodingUsesAsciiDigitsRegardlessOfDeviceLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("fa"))
            assertEquals("1750000000000-0003-device", Hlc(1_750_000_000_000, 3, "device").encode())
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun tickNeverGoesBackwardsWhenClockStalls() {
        var t = 1000L
        val clock = HlcClock("d1", now = { t })
        val x = clock.tick(); val y = clock.tick(); t = 900; val z = clock.tick()
        assertTrue(x < y && y < z)
    }

    @Test
    fun receiveMovesClockPastRemoteStamp() {
        val clock = HlcClock("d1", now = { 1000L })
        val remote = Hlc(5000, 3, "d2")
        val after = clock.receive(remote)
        assertTrue(after > remote)
        assertTrue(clock.tick() > after)
    }

    @Test
    fun serverRebaseBoundsFutureLocalClockAndKeepsCounterWidthValid() {
        val serverTime = 1_750_000_000_000L
        val clock = HlcClock(
            deviceId = "device",
            now = { serverTime + 86_400_000L },
            initialWall = serverTime + 86_400_000L,
            initialCounter = 9_999,
        )
        clock.rebase(serverTime)
        val bounded = clock.tick()
        assertEquals(serverTime, bounded.wallMs)
        assertEquals(1, bounded.counter)
        assertTrue(Hlc.parse(bounded.encode()) != null)

        val overflow = HlcClock(
            deviceId = "device",
            now = { serverTime },
            initialWall = serverTime,
            initialCounter = 9_999,
        ).tick()
        assertEquals(serverTime + 1L, overflow.wallMs)
        assertEquals(0, overflow.counter)
    }
}
