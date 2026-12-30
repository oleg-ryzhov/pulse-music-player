package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.EnergyRange
import com.example.pulse_music_player.data.repo.rangeOf
import kotlin.math.roundToInt

/** Planning code is pure Kotlin, so it can be tested without a phone. */

/** Unknown energy counts as this, for tracks and for an event with no curve. */
const val UNKNOWN_ENERGY = 50

/**
 * The energy the curve asks for at [offsetMs], in a straight line between points.
 * Before the first point and after the last one the curve stays flat.
 * Points may be in any order. An empty curve gives [UNKNOWN_ENERGY].
 */
fun energyAt(curve: List<EnergyPoint>, offsetMs: Long): Int {
    if (curve.isEmpty()) return UNKNOWN_ENERGY
    val points = curve.sortedBy { it.offsetMs }

    val after = points.indexOfFirst { it.offsetMs > offsetMs }
    if (after == 0) return points.first().energy
    if (after == -1) return points.last().energy

    val from = points[after - 1]
    val to = points[after]
    val share = (offsetMs - from.offsetMs).toDouble() / (to.offsetMs - from.offsetMs)
    return (from.energy + (to.energy - from.energy) * share).roundToInt()
}

/**
 * How calm and how energetic these songs usually are. A few extreme songs at both ends are left
 * out, so that one of them does not stretch the range. Null when no song's energy is known.
 */
fun usualEnergies(songs: Collection<Candidate>): EnergyRange? {
    val sorted = songs.mapNotNull { song ->
        song.shape?.energy?.takeIf { it.isNotEmpty() }?.average() ?: song.energy?.toDouble()
    }.sorted()
    if (sorted.isEmpty()) return null
    // With fewer than five songs every one of them counts.
    val skipped = if (sorted.size < 5) 0 else (sorted.size / 20).coerceAtLeast(1)
    return EnergyRange(sorted[skipped].roundToInt(), sorted[sorted.lastIndex - skipped].roundToInt())
}

/**
 * Turns a curve that is only a shape into energies that these [songs] really have. The lowest
 * point of the curve lands at the low end of [target] and the highest at the high end. There,
 * 0 means the calmest songs and 100 the most energetic ones. A flat curve lands in the middle.
 */
fun relativeCurve(
    curve: List<EnergyPoint>,
    target: EnergyRange,
    songs: EnergyRange
): List<EnergyPoint> {
    val drawn = rangeOf(curve)
    return curve.map { point ->
        val share = if (drawn.low == drawn.high) 0.5
        else (point.energy - drawn.low).toDouble() / (drawn.high - drawn.low)
        val level = (target.low + share * (target.high - target.low)) / 100
        point.copy(energy = (songs.low + level * (songs.high - songs.low)).roundToInt())
    }
}
