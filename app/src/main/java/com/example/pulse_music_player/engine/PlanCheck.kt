package com.example.pulse_music_player.engine

import kotlin.math.abs

/** A big moment this close to the Pivot counts as being on it. */
const val PIVOT_TOLERANCE_MS = 1_000L

/** One row of a plan, stored or new, as far as checking it needs. */
data class PlanRow(
    val artist: String?,
    val startOffsetMs: Long,
    val durationMs: Long,
    val trackId: Long = 0,
    val songStartMs: Long = 0,
    /** How long the song goes on sounding under the next one. */
    val overlapAfterMs: Long = 0,
    /** Where the song's big moment is now. It may have changed since the plan was made. */
    val momentMs: Long? = null,
    /** Where the music of the song really ends, or null when that is not known. */
    val songEndMs: Long? = null
)

/** The warnings for a plan, so a stored plan shows the same ones as a new plan. */
fun checkPlan(
    rows: List<PlanRow>,
    eventMs: Long,
    pivotAtMs: Long? = null,
    placed: List<Placement> = emptyList()
): List<PlanWarning> {
    if (rows.isEmpty()) return listOf(PlanWarning.NoTracks)
    val covered = rows.last().let { it.startOffsetMs + it.durationMs }
    val repeats = rows.zipWithNext().count { (a, b) -> sameArtist(a.artist, b.artist) }
    val late = rows.first().startOffsetMs
    return buildList {
        if (late > 0) add(PlanWarning.StartsLate(late))
        if (pivotAtMs != null) pivotWarning(rows, pivotAtMs)?.let { add(it) }
        for (place in placed) {
            val index = rows.indexOfFirst {
                it.trackId == place.trackId && it.startOffsetMs == place.atMs
            }
            if (index < 0) {
                add(PlanWarning.PlacedLeftOut(place.trackId))
                continue
            }
            val row = rows[index]
            val heardTo = row.songStartMs + row.durationMs + row.overlapAfterMs
            // Only another song with a fixed time can cut a placed song short.
            if (index < rows.lastIndex && row.songEndMs != null && heardTo < row.songEndMs - 1_000) {
                add(PlanWarning.PlacedCut(place.trackId, row.songEndMs - heardTo))
            }
        }
        if (eventMs - covered > PLAN_TOLERANCE_MS) add(PlanWarning.PoolTooSmall(covered - late, eventMs))
        if (repeats > 0) add(PlanWarning.ArtistRepeats(repeats))
    }
}

/** Null when the big moment of the song playing at the Pivot falls on the Pivot. */
private fun pivotWarning(rows: List<PlanRow>, atMs: Long): PlanWarning? {
    val row = rows.getOrNull(pivotIndex(rows.map { it.startOffsetMs }, rows.map { it.durationMs }, atMs))
        ?: return null // The plan ends before the Pivot, and the check above says so.
    val moment = row.momentMs ?: return PlanWarning.PivotWithoutMoment(row.trackId)
    val late = row.startOffsetMs + moment - row.songStartMs - atMs
    return if (abs(late) > PIVOT_TOLERANCE_MS) PlanWarning.PivotMissed(row.trackId, late) else null
}

/** The place in the plan of the song that plays at the Pivot, or -1. */
fun pivotIndex(starts: List<Long>, lengths: List<Long>, atMs: Long): Int =
    spotAt(starts, lengths, atMs)?.index ?: -1

/**
 * False when a track has left the pool or left a hole in the plan. A late start is no hole, but
 * it looks like one left by the first song. Only then does the next song still overlap
 * something before it: [firstOverlapMs].
 */
fun planStillFits(
    trackIds: List<Long>,
    rows: List<PlanRow>,
    poolIds: Set<Long>,
    firstOverlapMs: Long = 0
): Boolean {
    if (rows.isEmpty() || !poolIds.containsAll(trackIds)) return false
    var time = rows.first().startOffsetMs
    if (time !in 0..LATEST_START_MS || time > 0 && firstOverlapMs > 0) return false
    for (row in rows) {
        if (row.startOffsetMs != time) return false
        time += row.durationMs
    }
    return true
}
