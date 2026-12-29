package com.example.pulse_music_player.engine

/** What the planner needs to know about a track. */
data class Candidate(
    val trackId: Long,
    val artist: String?,
    /** 0 to 100, or null when not set. */
    val energy: Int?,
    val durationMs: Long,
    /** Where the song's big moment begins, counted from the beginning of the file. */
    val momentMs: Long? = null,
    /** Null while the song is not measured. It then counts as equally energetic all through. */
    val shape: SongShape? = null
)

val Candidate.effectiveEnergy: Int
    get() = energy ?: UNKNOWN_ENERGY

/** Same artist if the names match without case and outer spaces. A missing artist matches nobody. */
fun sameArtist(first: String?, second: String?): Boolean {
    val a = first?.trim().orEmpty()
    return a.isNotEmpty() && a.equals(second?.trim(), ignoreCase = true)
}
