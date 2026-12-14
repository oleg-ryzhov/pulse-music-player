package com.example.pulse_music_player.audio

import kotlin.math.log10

/** Loudness maths. Pure Kotlin, so it can be tested without a phone. */

/** Quiet songs are raised to about this level (RMS, dB below full scale). */
const val TARGET_DB = -14.0

/** Never boost more than this, so noise and distortion stay low. */
const val MAX_BOOST_DB = 10.0

/** Windows quieter than this count as silence. */
private const val SILENCE_POWER = 1e-6 // -60 dB

/** Cuts a stream of samples (-1 to 1) into windows and keeps the power of each. */
class LoudnessMeter(private val windowSamples: Int) {
    private val powers = ArrayList<Double>()
    private var sum = 0.0
    private var count = 0

    fun add(sample: Float) {
        sum += sample.toDouble() * sample
        if (++count >= windowSamples) {
            powers.add(sum / count)
            sum = 0.0
            count = 0
        }
    }

    /** Null when there is nothing but silence, or less than one window. */
    fun loudnessDb(): Double? = trimmedLoudnessDb(powers)
}

/**
 * The typical level of a song: silence is ignored, then the quietest 20% and the
 * loudest 10% of what is left are dropped, so quiet passages and big peaks do not
 * decide the result.
 */
fun trimmedLoudnessDb(powers: List<Double>): Double? {
    val audible = powers.filter { it > SILENCE_POWER }.sorted()
    if (audible.isEmpty()) return null
    val kept = audible.subList(audible.size / 5, audible.size - audible.size / 10)
    return 10 * log10(kept.average())
}

/** How much to turn a song up, in millibels (100 per dB). Loud songs get 0. */
fun boostMillibels(loudnessDb: Double): Int {
    val boost = (TARGET_DB - loudnessDb).coerceIn(0.0, MAX_BOOST_DB)
    return if (boost < 0.5) 0 else (boost * 100).toInt()
}
