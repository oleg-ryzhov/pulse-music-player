package com.example.pulse_music_player.ui.library

import com.example.pulse_music_player.data.db.Track
import java.text.Collator
import java.util.Locale

/** Three fixed energy bands. A track with no energy set counts as 50. */
enum class EnergyRange(val label: String, val min: Int, val max: Int) {
    LOW("Low (0-33)", 0, 33),
    MID("Mid (34-66)", 34, 66),
    HIGH("High (67-100)", 67, 100)
}

/**
 * What the library is narrowed down to. Different kinds of filter must all match.
 * Within genres, and within tags, any one of the chosen values is enough.
 */
data class TrackFilter(
    val genres: Set<String> = emptySet(),
    val energy: EnergyRange? = null,
    val tags: Set<String> = emptySet(),
    val untagged: Boolean = false
) {
    val active: Boolean
        get() = genres.isNotEmpty() || energy != null || tags.isNotEmpty() || untagged
}

/** "  Hip-Hop " and "hip-hop" are the same genre. */
fun genreKey(genre: String): String = genre.trim().lowercase(Locale.ROOT)

/** Every genre in the library once, in reading order. */
fun genresOf(tracks: List<Track>): List<String> {
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    return tracks.mapNotNull { it.genre?.trim()?.takeIf(String::isNotEmpty) }
        .distinctBy(::genreKey)
        .sortedWith { a, b -> collator.compare(a, b) }
}

/** tagsByTrack maps a track id to its tag names. A track with no tags has no entry. */
fun List<Track>.applyFilter(
    filter: TrackFilter,
    tagsByTrack: Map<Long, Set<String>>
): List<Track> {
    if (!filter.active) return this
    val wantedGenres = filter.genres.mapTo(HashSet(), ::genreKey)
    return filter { track ->
        val tags = tagsByTrack[track.id].orEmpty()
        val genreOk = wantedGenres.isEmpty() ||
                track.genre?.let { genreKey(it) in wantedGenres } == true
        val energyOk = filter.energy?.let { (track.energy ?: 50) in it.min..it.max } ?: true
        val tagsOk = filter.tags.isEmpty() || filter.tags.any { it in tags }
        val untaggedOk = !filter.untagged || tags.isEmpty()
        genreOk && energyOk && tagsOk && untaggedOk
    }
}
