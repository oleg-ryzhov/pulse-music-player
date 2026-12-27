package com.example.pulse_music_player.engine.mix

import kotlin.math.abs
import kotlin.math.exp

/** About -1 dB, because AAC encoding can raise peaks a little. */
const val PEAK_CEILING = 0.89f

/**
 * Keeps every peak under [ceiling]. It sees [LOOKAHEAD] frames ahead and turns the sound down
 * smoothly before a peak arrives, so there is no click and no distortion.
 */
class Limiter(private val ceiling: Float = PEAK_CEILING) {
    private val delayed = FloatArray(LOOKAHEAD * 2)
    private val gains = DoubleArray(LOOKAHEAD) { 1.0 }
    private var gainSum = LOOKAHEAD.toDouble()

    // The lowest needed gain of the last LOOKAHEAD frames: a queue that only rises.
    private val lowGain = DoubleArray(LOOKAHEAD + 1)
    private val lowFrame = LongArray(LOOKAHEAD + 1)
    private var head = 0
    private var size = 0

    private var smooth = 1.0
    private var frame = 0L

    /**
     * Takes [frames] of [input] and writes what is ready to [out], which must be as large.
     * Returns the number of frames written: the first call gives fewer, [finish] the rest.
     */
    fun process(input: FloatArray, frames: Int, out: FloatArray): Int {
        var written = 0
        for (n in 0 until frames) {
            if (step(input[n * 2], input[n * 2 + 1], out, written)) written++
        }
        return written
    }

    /** Writes the last frames to [out], which needs room for [LOOKAHEAD] frames. */
    fun finish(out: FloatArray): Int {
        val real = frame
        var written = 0
        repeat(LOOKAHEAD - 1) {
            if (step(0f, 0f, out, written) && frame - LOOKAHEAD < real) written++
        }
        return written
    }

    private fun step(left: Float, right: Float, out: FloatArray, at: Int): Boolean {
        val peak = maxOf(abs(left), abs(right)).toDouble()
        val needed = if (peak > ceiling) ceiling / peak else 1.0

        if (size > 0 && lowFrame[head] <= frame - LOOKAHEAD) {
            head = (head + 1) % lowGain.size
            size--
        }
        while (size > 0 && lowGain[(head + size - 1) % lowGain.size] >= needed) size--
        val end = (head + size) % lowGain.size
        lowGain[end] = needed
        lowFrame[end] = frame
        size++

        // Down at once, back up slowly. The average below turns the step into a slope.
        smooth = minOf(lowGain[head], smooth + (1 - smooth) * RELEASE)
        val slot = (frame % LOOKAHEAD).toInt()
        gainSum += smooth - gains[slot]
        gains[slot] = smooth

        delayed[slot * 2] = left
        delayed[slot * 2 + 1] = right
        frame++
        if (frame < LOOKAHEAD) return false

        val oldest = (frame % LOOKAHEAD).toInt()
        val gain = (gainSum / LOOKAHEAD).toFloat()
        out[at * 2] = (delayed[oldest * 2] * gain).coerceIn(-ceiling, ceiling)
        out[at * 2 + 1] = (delayed[oldest * 2 + 1] * gain).coerceIn(-ceiling, ceiling)
        return true
    }

    companion object {
        /** 5 ms. */
        const val LOOKAHEAD = MIX_RATE / 200

        /** Most of the way back up in 0.15 seconds. */
        private val RELEASE = 1 - exp(-1.0 / (0.15 * MIX_RATE))
    }
}
