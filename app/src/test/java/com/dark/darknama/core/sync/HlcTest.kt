package com.dark.darknama.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun tickNeverGoesBackwardsWhenClockStalls() {
        var t = 1000L
        val clock = HlcClock("d1") { t }
        val x = clock.tick(); val y = clock.tick(); t = 900; val z = clock.tick()
        assertTrue(x < y && y < z)
    }

    @Test
    fun receiveMovesClockPastRemoteStamp() {
        val clock = HlcClock("d1") { 1000L }
        val remote = Hlc(5000, 3, "d2")
        val after = clock.receive(remote)
        assertTrue(after > remote)
        assertTrue(clock.tick() > after)
    }
}
