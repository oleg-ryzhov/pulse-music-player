package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.random.Random

/** The first song of a window is not allowed to be shorter than this, if that can be helped. */
private const val SHORTEST_OPENING_MS = 30_000L

/**
 * The curve the music really follows: the drawn curve, but rising through the build-up to
 * [peak] and reaching 100 at the Pivot.
 */
fun curveWithPivot(
    curve: List<EnergyPoint>,
    atMs: Long,
    buildUpMs: Long,
    peak: Int
): List<EnergyPoint> {
    val from = atMs - buildUpMs
    val rise = listOf(
        EnergyPoint(from, energyAt(curve, from)),
        EnergyPoint(atMs - 1_000, if (buildUpMs > 1_000) peak else energyAt(curve, atMs)),
        EnergyPoint(atMs, 100)
    )
    return (curve.filter { it.offsetMs < from } + rise + curve.filter { it.offsetMs > atMs })
        .filter { it.offsetMs >= 0 }
        .associateBy { it.offsetMs }.values.sortedBy { it.offsetMs }
}

/**
 * A plan whose drop track starts exactly at [atMs]. The music before it is chosen backwards
 * from the Pivot, so every song leading into the drop plays to its end and only the first
 * song of the window is shortened. Songs repeat only when there are not enough of them.
 *
 * [fromMs] and [alreadyUsed] plan the rest of a running event, for example after a skip.
 * [dropPending] says the drop is still to come even when planning starts right at [atMs].
 */
fun planPivotEvent(
    pool: List<Candidate>,
    curve: List<EnergyPoint>,
    durationMs: Long,
    atMs: Long,
    buildUpMs: Long,
    peak: Int,
    dropTrackId: Long?,
    seed: Int,
    tolerance: Int = 0,
    fromMs: Long = 0,
    alreadyUsed: Set<Long> = emptySet(),
    artistBefore: String? = null,
    dropPending: Boolean = false
): Plan {
    val playable = pool.filter { it.durationMs > 0 }
    if (playable.isEmpty()) return Plan(emptyList(), listOf(PlanWarning.NoTracks))
    val shaped = curveWithPivot(curve, atMs, buildUpMs, peak)
    if (fromMs > atMs || (fromMs == atMs && !dropPending)) {
        return planEvent(
            playable, shaped, durationMs, seed, tolerance, fromMs, alreadyUsed, artistBefore
        )
    }

    val random = Random(seed)
    val drop = playable.firstOrNull { it.trackId == dropTrackId } ?: run {
        val free = playable.filter { it.trackId !in alreadyUsed }.ifEmpty { playable }
        val top = free.maxOf { it.effectiveEnergy }
        free.filter { it.effectiveEnergy == top }.sortedBy { it.trackId }.random(random)
    }
    val others = playable.filter { it.trackId != drop.trackId }
    val average = playable.map { it.durationMs }.average().toLong()

    val before = mutableListOf<PlannedTrack>()
    val used = (alreadyUsed + drop.trackId).toMutableSet()
    var end = atMs
    var artistAfter = drop.artist
    while (end > fromMs) {
        val target = energyAt(shaped, maxOf(fromMs, end - average / 2))
        val next = (
            selectClosest(others, target, random, used, artistAfter, tolerance)
                ?: selectClosest(
                    others.filter { it.trackId != before.firstOrNull()?.trackId },
                    target, random, emptySet(), artistAfter, tolerance
                )
                ?: selectClosest(others, target, random)
            )?.candidate ?: break
        val length = minOf(next.durationMs, end - fromMs)
        before.add(0, PlannedTrack(next.trackId, end - length, length, next.effectiveEnergy))
        end -= length
        used += next.trackId
        artistAfter = next.artist
    }

    // A few seconds of a song is a poor opening: let one longer song cover both slots.
    if (before.size >= 2 && before[0].durationMs < SHORTEST_OPENING_MS) {
        val both = before[0].durationMs + before[1].durationMs
        val kept = before.drop(2).mapTo(HashSet()) { it.trackId }
        val longer = others
            .filter { it.durationMs >= both && it.trackId !in kept && it.trackId !in alreadyUsed }
            .minByOrNull { kotlin.math.abs(it.effectiveEnergy - energyAt(shaped, fromMs)) }
        if (longer != null) {
            used -= setOf(before[0].trackId, before[1].trackId)
            used += longer.trackId
            before.removeAt(0)
            before[0] = PlannedTrack(longer.trackId, fromMs, both, longer.effectiveEnergy)
        }
    }

    val dropLength = minOf(drop.durationMs, durationMs - atMs)
    val after = planEvent(
        playable, shaped, durationMs, seed + 1, tolerance, atMs + dropLength, used, drop.artist
    )
    val dropItem = PlannedTrack(drop.trackId, atMs, dropLength, drop.effectiveEnergy)
    return Plan(before + dropItem + after.tracks, after.warnings)
}
