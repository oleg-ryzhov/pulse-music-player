package com.example.pulse_music_player.engine

import kotlin.math.abs
import kotlin.random.Random

/** What the planner needs to know about a track. */
data class Candidate(
    val trackId: Long,
    val artist: String?,
    /** 0 to 100, or null when not set. */
    val energy: Int?,
    val durationMs: Long
)

data class Selection(
    val candidate: Candidate,
    /** True when only the previous artist was left, so the same artist plays twice in a row. */
    val repeatsArtist: Boolean
)

val Candidate.effectiveEnergy: Int
    get() = energy ?: UNKNOWN_ENERGY

/** Same artist if the names match without case and outer spaces. A missing artist matches nobody. */
fun sameArtist(first: String?, second: String?): Boolean {
    val a = first?.trim().orEmpty()
    return a.isNotEmpty() && a.equals(second?.trim(), ignoreCase = true)
}

/**
 * Picks the unused track whose energy is closest to [targetEnergy].
 *
 * Tracks by [previousArtist] are used only when nothing else is left. Tracks that
 * are equally close (within [tolerance] of the best) are chosen between by [random]; the same seed and the same
 * pool give the same choice, whatever order the pool is in. Tracks with no length
 * are skipped. Returns null when no track can be used.
 */
fun selectClosest(
    pool: List<Candidate>,
    targetEnergy: Int,
    random: Random,
    usedIds: Set<Long> = emptySet(),
    previousArtist: String? = null,
    tolerance: Int = 0
): Selection? {
    val unused = pool.filter { it.durationMs > 0 && it.trackId !in usedIds }
    if (unused.isEmpty()) return null

    val spaced = unused.filterNot { sameArtist(it.artist, previousArtist) }
    val choices = spaced.ifEmpty { unused }

    val best = choices.minOf { abs(it.effectiveEnergy - targetEnergy) }
    val ties = choices
        .filter { abs(it.effectiveEnergy - targetEnergy) <= best + tolerance }
        .distinctBy { it.trackId }
        .sortedBy { it.trackId }

    return Selection(ties[random.nextInt(ties.size)], repeatsArtist = spaced.isEmpty())
}
