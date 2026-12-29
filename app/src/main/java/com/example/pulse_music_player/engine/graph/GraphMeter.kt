package com.example.pulse_music_player.engine.graph

import com.example.pulse_music_player.engine.mix.MIX_RATE
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt

/** Raise this when [GraphMeter] changes, so every song is measured again. */
const val ANALYSIS_VERSION = 1

/** One value per second. */
const val GRAPH_STEP_MS = 1_000

/** Longer files are concerts or mixes. Only their beginning is measured. */
const val GRAPH_LIMIT_MS = 30L * 60 * 1_000

/** What was heard in a song, one byte (0 to 255) per step. See [GraphMeter] for the scales. */
class SongMeasures(
    val stepMs: Int,
    val loudness: ByteArray,
    val brightness: ByteArray,
    val activity: ByteArray
)

// Loudness 0 to 255 is -60 to 0 dB. Brightness 0 to 255 is -40 to 0 dB.
internal const val LOUDNESS_RANGE_DB = 60.0
internal const val BRIGHTNESS_RANGE_DB = 40.0

private const val HOP_FRAMES = MIX_RATE / 100
private const val HOPS_PER_STEP = 100

/** Quieter than this (-60 dB) is silence. */
private const val SILENCE = 1e-6

/** Added to every band, so noise far below the music does not look like new sound. */
private const val BAND_FLOOR = 1e-5

/** A smaller rise than this is the normal wobble of a steady note. */
private const val SMALLEST_RISE_DB = 3.0

/** Rises are measured between the last 30 ms and the 30 ms before that. */
private const val RISE_HOPS = 3

/**
 * Listens to stereo sound at [MIX_RATE] from start to end and keeps, for every second:
 * - loudness: the average power,
 * - brightness: how much of it is above about 2 kHz,
 * - activity: how much new sound starts, such as drum hits and chords.
 *
 * The scales are fixed, so different songs can be compared.
 */
class GraphMeter {
    private val loudness = Bytes()
    private val brightness = Bytes()
    private val activity = Bytes()

    private val lowPass = LowPass(200.0)
    private val middlePass = LowPass(2_000.0)
    private val bands = List(3) { RiseMeter() }

    // Sums over one hop, then over one step.
    private var hopFrames = 0
    private var hopLow = 0.0
    private var hopMiddle = 0.0
    private var hopHigh = 0.0
    private var hops = 0
    private var stepPower = 0.0
    private var stepHigh = 0.0
    private var stepAll = 0.0
    private var stepRise = 0.0

    /** Takes the first [frames] of [samples]: left, right, left, right... */
    fun add(samples: FloatArray, frames: Int) {
        for (i in 0 until frames) {
            val left = samples[2 * i].toDouble()
            val right = samples[2 * i + 1].toDouble()
            stepPower += (left * left + right * right) / 2

            val both = (left + right) / 2
            val low = lowPass.next(both)
            val lowAndMiddle = middlePass.next(both)
            val middle = lowAndMiddle - low
            val high = both - lowAndMiddle
            hopLow += low * low
            hopMiddle += middle * middle
            hopHigh += high * high
            if (++hopFrames == HOP_FRAMES) endHop()
        }
    }

    /** A last piece shorter than half a second is left out. */
    fun finish(): SongMeasures {
        if (hops >= HOPS_PER_STEP / 2) endStep()
        return SongMeasures(
            GRAPH_STEP_MS, loudness.toArray(), brightness.toArray(), activity.toArray()
        )
    }

    private fun endHop() {
        stepHigh += hopHigh
        stepAll += hopLow + hopMiddle + hopHigh
        stepRise += bands[0].next(hopLow / HOP_FRAMES) +
            bands[1].next(hopMiddle / HOP_FRAMES) +
            bands[2].next(hopHigh / HOP_FRAMES)
        hopLow = 0.0
        hopMiddle = 0.0
        hopHigh = 0.0
        hopFrames = 0
        if (++hops == HOPS_PER_STEP) endStep()
    }

    private fun endStep() {
        val frames = hops * HOP_FRAMES
        val power = stepPower / frames
        val silent = power < SILENCE
        loudness.add(if (silent) 0.0 else decibels(power) / LOUDNESS_RANGE_DB + 1)
        val share = if (silent || stepAll <= 0.0) 0.0 else stepHigh / stepAll
        brightness.add(if (share <= 0.0) 0.0 else decibels(share) / BRIGHTNESS_RANGE_DB + 1)
        // The average rise of the three bands. A short last step counts as a full one.
        activity.add(stepRise / bands.size / 255 * HOPS_PER_STEP / hops)
        stepPower = 0.0
        stepHigh = 0.0
        stepAll = 0.0
        stepRise = 0.0
        hops = 0
    }
}

/** Turns sound power into decibels. */
internal fun decibels(power: Double) = 10 * log10(power)

/** Two simple low-pass filters in a row. */
private class LowPass(frequency: Double) {
    private val share = 1 - exp(-2 * PI * frequency / MIX_RATE)
    private var first = 0.0
    private var second = 0.0

    fun next(sample: Double): Double {
        first += (sample - first) * share
        second += (first - second) * share
        return second
    }
}

/** How much louder one band has just become, in dB above [SMALLEST_RISE_DB]. */
private class RiseMeter {
    private val recent = DoubleArray(2 * RISE_HOPS)
    private var seen = 0

    fun next(power: Double): Double {
        recent.copyInto(recent, 0, 1)
        recent[recent.lastIndex] = power
        // The beginning of the song is not a rise.
        if (++seen < recent.size) return 0.0
        var before = 0.0
        var now = 0.0
        for (i in 0 until RISE_HOPS) {
            before += recent[i]
            now += recent[RISE_HOPS + i]
        }
        val rise = decibels((now / RISE_HOPS + BAND_FLOOR) / (before / RISE_HOPS + BAND_FLOOR))
        return (rise - SMALLEST_RISE_DB).coerceAtLeast(0.0)
    }
}

/** A growing list of values from 0 to 1, kept as bytes from 0 to 255. */
private class Bytes {
    private var data = ByteArray(300)
    private var size = 0

    fun add(value: Double) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = (value.coerceIn(0.0, 1.0) * 255).roundToInt().toByte()
    }

    fun toArray(): ByteArray = data.copyOf(size)
}
