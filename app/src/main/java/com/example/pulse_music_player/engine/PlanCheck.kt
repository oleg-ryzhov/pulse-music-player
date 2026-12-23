package com.example.pulse_music_player.engine

/** One row of a plan, stored or new, as far as checking it needs. */
data class PlanRow(val artist: String?, val startOffsetMs: Long, val durationMs: Long)

/** The warnings for a plan, so a stored plan shows the same ones as a new plan. */
fun checkPlan(rows: List<PlanRow>, eventMs: Long): List<PlanWarning> {
    if (rows.isEmpty()) return listOf(PlanWarning.NoTracks)
    val covered = rows.last().let { it.startOffsetMs + it.durationMs }
    val repeats = rows.zipWithNext().count { (a, b) -> sameArtist(a.artist, b.artist) }
    return buildList {
        if (eventMs - covered > PLAN_TOLERANCE_MS) add(PlanWarning.PoolTooSmall(covered, eventMs))
        if (repeats > 0) add(PlanWarning.ArtistRepeats(repeats))
    }
}

/** False when a track has left the pool or left a hole in the plan. */
fun planStillFits(
    trackIds: List<Long>,
    rows: List<PlanRow>,
    poolIds: Set<Long>
): Boolean {
    if (rows.isEmpty() || !poolIds.containsAll(trackIds)) return false
    var time = 0L
    for (row in rows) {
        if (row.startOffsetMs != time) return false
        time += row.durationMs
    }
    return true
}
