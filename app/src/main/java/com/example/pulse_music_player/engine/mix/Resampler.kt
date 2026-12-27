package com.example.pulse_music_player.engine.mix

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private const val CHUNK = 4096

/** The same sound at [MIX_RATE]. Closing it closes [input]. */
fun resampled(input: PcmSource, rate: Int): PcmSource =
    if (rate == MIX_RATE) input else Resampler(input, rate)

/**
 * Changes the sample rate with a windowed sinc filter, which also removes what is too high
 * for the new rate and would otherwise come back as a wrong tone.
 */
private class Resampler(private val input: PcmSource, rate: Int) : PcmSource {
    private val divisor = gcd(rate, MIX_RATE)
    /** For every [phases] frames out, [step] frames go in. */
    private val step = rate / divisor
    private val phases = MIX_RATE / divisor
    private val cutoff = minOf(1.0, MIX_RATE.toDouble() / rate) * 0.95
    private val half = ceil(16 / cutoff).toInt()
    private val taps = half * 2
    private val filters = Array(phases) { filter(it.toDouble() / phases) }

    /** Starts with silence, so the first real frame can be in the middle of the filter. */
    private val held = FloatArray((taps + 2 * CHUNK) * 2)
    private var heldFrames = half - 1
    private val chunk = FloatArray(CHUNK * 2)
    private var ended = false

    /** First frame in [held] under the filter, and how far on to the next one in [phases]. */
    private var at = 0
    private var phase = 0

    /** Real input frames still at or after the filter's middle. Known once [ended]. */
    private var inputFrames = 0L
    private var middle = 0L

    override fun read(out: FloatArray, frames: Int): Int {
        for (n in 0 until frames) {
            if (at + taps > heldFrames && !ended) fill()
            if (ended && middle >= inputFrames) return n
            val filter = filters[phase]
            var left = 0f
            var right = 0f
            var i = at * 2
            for (tap in 0 until taps) {
                left += held[i] * filter[tap]
                right += held[i + 1] * filter[tap]
                i += 2
            }
            out[n * 2] = left
            out[n * 2 + 1] = right

            phase += step
            val whole = phase / phases
            phase -= whole * phases
            at += whole
            middle += whole
        }
        return frames
    }

    private fun fill() {
        // `at` can be past the end by a few frames at high rates; those are still to come.
        val drop = minOf(at, heldFrames)
        held.copyInto(held, 0, drop * 2, heldFrames * 2)
        heldFrames -= drop
        at -= drop
        while (at + taps > heldFrames && !ended) {
            val got = input.read(chunk, CHUNK)
            chunk.copyInto(held, heldFrames * 2, 0, got * 2)
            heldFrames += got
            inputFrames += got
            if (got < CHUNK) {
                ended = true
                // Silence after the end, for the last frames' filters.
                held.fill(0f, heldFrames * 2, held.size)
            }
        }
    }

    /** The filter for a frame [offset] of the way from one input frame to the next. */
    private fun filter(offset: Double): FloatArray {
        val values = DoubleArray(taps) { tap ->
            val x = tap - (half - 1) - offset
            val sinc = if (x == 0.0) cutoff else sin(PI * x * cutoff) / (PI * x)
            // Blackman window: zero at both ends.
            val w = PI * x / half
            sinc * (0.42 + 0.5 * cos(w) + 0.08 * cos(2 * w))
        }
        val sum = values.sum()
        return FloatArray(taps) { (values[it] / sum).toFloat() }
    }

    override fun close() = input.close()
}

private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
