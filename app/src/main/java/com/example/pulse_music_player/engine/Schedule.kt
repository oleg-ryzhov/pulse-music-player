package com.example.pulse_music_player.engine

/** Where the plan says playback should be. */
data class Spot(val index: Int, val positionMs: Long)

sealed interface Correction {
    data object None : Correction
    data class Seek(val spot: Spot) : Correction
    /** The person moved ahead, so the rest has to be planned again from now. */
    data object Skipped : Correction
}

/** The planned spot [timeMs] after the start, or null when the plan is over. */
fun spotAt(starts: List<Long>, lengths: List<Long>, timeMs: Long): Spot? {
    val index = starts.indexOfLast { it <= timeMs }
    if (index < 0 || timeMs >= starts[index] + lengths[index]) return null
    return Spot(index, timeMs - starts[index])
}

/**
 * Compares the player with the plan. Small differences are left alone, because every
 * correction can be heard. In the minute before the Pivot they are held much tighter.
 */
fun correct(
    expected: Spot,
    playingIndex: Int,
    playingPositionMs: Long,
    expectedLengthMs: Long,
    msToPivot: Long?
): Correction {
    val nearPivot = msToPivot != null && msToPivot in 10_000..60_000
    val allowed = if (nearPivot) 400L else 1_500L
    if (playingIndex == expected.index) {
        return if (kotlin.math.abs(playingPositionMs - expected.positionMs) > allowed) {
            Correction.Seek(expected)
        } else {
            Correction.None
        }
    }
    val farFromBoundary =
        expected.positionMs > 5_000 && expectedLengthMs - expected.positionMs > 5_000
    return when {
        playingIndex > expected.index && farFromBoundary -> Correction.Skipped
        // A track boundary a moment early or late sorts itself out.
        !farFromBoundary && msToPivot != 0L &&
            kotlin.math.abs(playingIndex - expected.index) == 1 -> Correction.None
        else -> Correction.Seek(expected)
    }
}

/** A Pivot cannot be moved to, or away from, a moment closer than this. */
const val PIVOT_LEAD_MS = 10_000L

/** When the song that plays at the Pivot starts. It starts early, so its moment is on time. */
fun pivotSongStart(plan: List<PlannedTrack>, atMs: Long): Long {
    val index = pivotIndex(plan.map { it.startOffsetMs }, plan.map { it.durationMs }, atMs)
    return if (index < 0) atMs else plan[index].startOffsetMs
}

/**
 * The Pivot song has not begun, and at its new time it begins far enough ahead to plan for.
 * It comes with its whole beginning, so that moves with the Pivot.
 */
fun canMovePivot(
    plan: List<PlannedTrack>, timeMs: Long, oldAtMs: Long, newAtMs: Long, durationMs: Long
): Boolean {
    val lead = oldAtMs - pivotSongStart(plan, oldAtMs)
    return minOf(oldAtMs, newAtMs) - lead - timeMs > PIVOT_LEAD_MS && newAtMs < durationMs
}

/**
 * What stays when the Pivot moves: everything heard and the song playing now, which is cut
 * short only if it would run past [newStartMs], where the Pivot song now begins.
 */
fun keptForMove(plan: List<PlannedTrack>, timeMs: Long, newStartMs: Long): List<PlannedTrack> {
    val kept = plan.take(plan.indexOfLast { it.startOffsetMs <= timeMs } + 1)
    val current = kept.lastOrNull() ?: return kept
    val length = minOf(current.durationMs, newStartMs - current.startOffsetMs)
    return kept.dropLast(1) + current.copy(durationMs = length)
}
