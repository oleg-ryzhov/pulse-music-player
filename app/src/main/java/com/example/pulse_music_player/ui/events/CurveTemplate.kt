package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.math.roundToLong

/** Without a Pivot, the peak of a template is here. A new Pivot starts at the same place. */
private const val USUAL_PEAK = 0.75

/**
 * A ready-made curve that fits an event of any length. [before] goes from the start of the
 * event (0) to the Pivot (1) and [after] from the Pivot (0) to the end (1), so the peak of 100
 * is always exactly at the Pivot. The second number is the energy.
 */
enum class CurveTemplate(
    val title: String,
    private val before: List<Pair<Double, Int>>,
    private val after: List<Pair<Double, Int>>
) {
    /** Stays low until the Pivot song rises by itself. */
    SLOW_BURN("Slow burn", listOf(0.0 to 70, 1 / 3.0 to 75, 1.0 to 35), listOf(0.0 to 90, 1.0 to 25)),
    STEADY_CLIMB("Steady climb", listOf(0.0 to 35, 1.0 to 85), listOf(0.0 to 85, 1.0 to 50)),
    PARTY("Party all night", listOf(0.0 to 75, 1.0 to 85), listOf(0.0 to 90, 1.0 to 78));

    /** The curve for an event of [durationMs] with its Pivot at [pivotMs]. */
    fun curve(durationMs: Long, pivotMs: Long?): List<EnergyPoint> {
        val peak = (pivotMs ?: (durationMs * USUAL_PEAK).roundToLong()).coerceIn(0, durationMs)
        // Points have to be this far apart, so the curve gets to its peak in one step.
        val step = curveStepMs(durationMs)
        val points = mutableListOf(EnergyPoint(peak, 100))
        val rise = peak - step
        if (rise >= step) before.mapTo(points) { (share, energy) ->
            EnergyPoint((rise * share).roundToLong(), energy)
        } else if (peak > 0) points += EnergyPoint(0, before.last().second)
        val fall = durationMs - peak - step
        if (fall >= step) after.mapTo(points) { (share, energy) ->
            EnergyPoint(peak + step + (fall * share).roundToLong(), energy)
        } else if (peak < durationMs) points += EnergyPoint(durationMs, after.first().second)
        return points.sortedBy { it.offsetMs }
    }
}
