package com.magickamy.liquid.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GaussianBlurTest {
    @Test
    fun kernelIsSymmetricBellThatSumsToOne() {
        val k = GaussianBlur.kernel(4f)
        assertEquals(1 shl 16, k.sum())
        for (i in k.indices) assertEquals(k[i], k[k.size - 1 - i])
        for (i in 1..k.size / 2) assertTrue(k[i] >= k[i - 1])
    }

    @Test
    fun flatColorStaysUnchanged() {
        val color = 0xFF336699.toInt()
        val out = GaussianBlur.apply(IntArray(32 * 18) { color }, 32, 18, 6f)
        assertTrue(out.all { it == color })
    }

    @Test
    fun brightDotSpreadsEquallyInAllDirections() {
        val size = 41
        val mid = size / 2
        val pixels = IntArray(size * size) { 0xFF000000.toInt() }
        pixels[mid * size + mid] = 0xFFFFFFFF.toInt()
        val out = GaussianBlur.apply(pixels, size, size, 2f)
        fun blue(x: Int, y: Int) = out[y * size + x] and 0xFF
        assertTrue(blue(mid, mid) > blue(mid + 2, mid))
        assertEquals(blue(mid + 3, mid), blue(mid - 3, mid))
        assertEquals(blue(mid + 3, mid), blue(mid, mid + 3))
    }
}
