package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.random.Random

/** A plan may stop this much before the event ends and still count as covering it. */
const val PLAN_TOLERANCE_MS = 5_000L

/** One track of a plan. Times count from the start of the event. */
data class PlannedTrack(
    val trackId: Long,
    val startOffsetMs: Long,
    /** How long it plays. Shorter than the track when the event ends first. */
    val durationMs: Long,
    val energy: Int
)

sealed interface PlanWarning {
    /** The pool has no track that can be played. */
    data object NoTracks : PlanWarning

    /** Every track is used once and the event is not over yet. */
    data class PoolTooSmall(val coveredMs: Long, val eventMs: Long) : PlanWarning

    /** How many times the same artist plays twice in a row. */
    data class ArtistRepeats(val count: Int) : PlanWarning
}

data class Plan(
    val tracks: List<PlannedTrack>,
    val warnings: List<PlanWarning>
)

/**
 * Fills an event from start to end. For each slot it takes the unused track whose
 * energy is closest to the curve at the moment the slot starts, and keeps the same
 * artist from playing back to back while it can. No track is used twice. The last
 * track is cut at the end of the event.
 *
 * The same pool, curve, duration and [seed] always give the same plan.
 */
fun planEvent(
    pool: List<Candidate>,
    curve: List<EnergyPoint>,
    durationMs: Long,
    seed: Int,
    tolerance: Int = 0,
    startMs: Long = 0,
    alreadyUsed: Set<Long> = emptySet(),
    artistBefore: String? = null
): Plan {
    if (pool.none { it.durationMs > 0 }) return Plan(emptyList(), listOf(PlanWarning.NoTracks))

    val random = Random(seed)
    val tracks = mutableListOf<PlannedTrack>()
    val usedIds = alreadyUsed.toMutableSet()
    var previousArtist: String? = artistBefore
    var repeats = 0
    var time = startMs

    while (durationMs - time > PLAN_TOLERANCE_MS) {
        val selection = selectClosest(
            pool = pool,
            targetEnergy = energyAt(curve, time),
            random = random,
            usedIds = usedIds,
            previousArtist = previousArtist,
            tolerance = tolerance
        ) ?: break
        val next = selection.candidate
        val length = minOf(next.durationMs, durationMs - time)

        tracks += PlannedTrack(next.trackId, time, length, next.effectiveEnergy)
        usedIds += next.trackId
        previousArtist = next.artist
        if (selection.repeatsArtist) repeats++
        time += length
    }

    val warnings = buildList {
        if (durationMs - time > PLAN_TOLERANCE_MS) {
            add(PlanWarning.PoolTooSmall(coveredMs = time, eventMs = durationMs))
        }
        if (repeats > 0) add(PlanWarning.ArtistRepeats(repeats))
    }
    return Plan(tracks, warnings)
}
