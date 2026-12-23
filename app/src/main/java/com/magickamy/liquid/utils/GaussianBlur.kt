package com.magickamy.liquid.utils

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * A true Gaussian blur: a sampled bell-curve kernel applied horizontally and then vertically
 * (a 2D Gaussian is separable, so two 1D passes give the exact same result). Pure Kotlin on
 * ARGB pixel arrays, so it behaves identically on every Android version and can be unit tested.
 */
object GaussianBlur {
    private const val ONE = 1 shl 16

    /** Fixed-point weights for offsets -3σ..3σ; they always add up to exactly [ONE]. */
    fun kernel(sigma: Float): IntArray {
        val radius = ceil(sigma * 3f).toInt().coerceAtLeast(1)
        val raw = DoubleArray(2 * radius + 1) {
            val x = (it - radius).toDouble()
            exp(-x * x / (2.0 * sigma * sigma))
        }
        val total = raw.sum()
        val weights = IntArray(raw.size) { (raw[it] / total * ONE).roundToInt() }
        weights[radius] += ONE - weights.sum() // rounding leftovers go to the center
        return weights
    }

    /** Returns a blurred, opaque copy of [pixels]. Edges repeat, so borders do not darken. */
    fun apply(pixels: IntArray, width: Int, height: Int, sigma: Float): IntArray {
        require(pixels.size == width * height)
        if (sigma <= 0f) return pixels.copyOf()
        val weights = kernel(sigma)
        val horizontal = IntArray(pixels.size)
        pass(pixels, horizontal, weights, lines = height, length = width, lineStep = width, step = 1)
        val result = IntArray(pixels.size)
        pass(horizontal, result, weights, lines = width, length = height, lineStep = 1, step = width)
        return result
    }

    private fun pass(
        src: IntArray, dst: IntArray, weights: IntArray,
        lines: Int, length: Int, lineStep: Int, step: Int
    ) {
        val radius = weights.size / 2
        for (line in 0 until lines) {
            val start = line * lineStep
            for (i in 0 until length) {
                var r = ONE / 2
                var g = ONE / 2
                var b = ONE / 2
                for (k in weights.indices) {
                    var j = i + k - radius
                    if (j < 0) j = 0 else if (j >= length) j = length - 1
                    val p = src[start + j * step]
                    val w = weights[k]
                    r += ((p shr 16) and 0xFF) * w
                    g += ((p shr 8) and 0xFF) * w
                    b += (p and 0xFF) * w
                }
                dst[start + i * step] =
                    (0xFF shl 24) or ((r shr 16) shl 16) or ((g shr 16) shl 8) or (b shr 16)
            }
        }
    }
}
