package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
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
