package com.example.pulse_music_player.data.backup

import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.MAX_BPM
import com.example.pulse_music_player.data.repo.MAX_PLAYLIST_NAME
import com.example.pulse_music_player.data.repo.MIN_BPM
import com.example.pulse_music_player.data.repo.cleanPlaylistName

/** What is in the app now, as far as merging needs to know. */
data class CurrentPlaylist(
    val id: Long,
    val name: String,
    val trackIds: List<Long>,
    val createdAt: Long
)

data class CurrentEvent(
    val id: Long,
    val name: String,
    val startAt: Long?,
    val durationMs: Long,
    val createdAt: Long,
    val hasPlaylist: Boolean,
    val curve: List<EnergyPoint>,
    val pivot: CurrentPivot?
)

data class CurrentPivot(
    val atOffsetMs: Long,
    val buildUpMs: Long,
    val style: PivotStyle,
    val hasDropTrack: Boolean
)

sealed interface PlaylistStep {
    /** The same playlist is there already, perhaps with more songs. */
    data class Keep(val id: Long) : PlaylistStep
    data class Add(val name: String, val createdAt: Long, val trackIds: List<Long>) : PlaylistStep

    /** The same playlist with songs missing, for example from a restore before all music was here. */
    data class Extend(val id: Long, val name: String, val trackIds: List<Long>) : PlaylistStep

    /** It had songs, but none of them is on this phone. */
    data object Skip : PlaylistStep
}

/** One step per playlist in the file, in the same order. */
fun planPlaylists(
    exported: List<BackupPlaylist>,
    current: List<CurrentPlaylist>,
    found: Map<Int, Long>
): List<PlaylistStep> {
    val known = current.toMutableList()
    val steps = arrayOfNulls<PlaylistStep>(exported.size)
    val names = exported.map { cleanPlaylistName(it.name) ?: "Playlist" }
    val trackIds = exported.map { playlist -> playlist.songs.mapNotNull { found[it] } }

    // Identical playlists first, so none of them is taken for a changed version of another.
    for (index in exported.indices) {
        if (trackIds[index].isEmpty() && exported[index].songs.isNotEmpty()) {
            steps[index] = PlaylistStep.Skip
            continue
        }
        // A copy made by an earlier restore counts as the same playlist.
        val same = known.firstOrNull {
            it.trackIds == trackIds[index] &&
                (it.name == names[index] || isRestoredCopy(it.name, names[index]))
        } ?: continue
        known -= same
        steps[index] = PlaylistStep.Keep(same.id)
    }

    val taken = current.mapTo(HashSet()) { it.name }
    return exported.mapIndexed { index, playlist ->
        steps[index]?.let { return@mapIndexed it }
        val wanted = trackIds[index]
        // Made at the same millisecond: the same playlist, changed since the export.
        val changed = known.firstOrNull { it.createdAt == playlist.createdAt }
        if (changed != null && wanted.isWithin(changed.trackIds)) {
            known -= changed
            PlaylistStep.Keep(changed.id)
        } else if (changed != null && changed.trackIds.isWithin(wanted)) {
            known -= changed
            PlaylistStep.Extend(changed.id, changed.name, wanted)
        } else {
            val free = freeName(names[index], taken)
            taken += free
            PlaylistStep.Add(free, playlist.createdAt, wanted)
        }
    }
}

/** True when leaving songs out of [longer] gives this list, order and repeats included. */
private fun List<Long>.isWithin(longer: List<Long>): Boolean {
    var next = 0
    for (id in longer) if (next < size && this[next] == id) next++
    return next == size
}

private fun restoredName(name: String, number: Int): String {
    val suffix = if (number == 1) " (restored)" else " (restored $number)"
    return name.take(MAX_PLAYLIST_NAME - suffix.length).trim() + suffix
}

private fun isRestoredCopy(candidate: String, name: String): Boolean =
    (1..99).any { restoredName(name, it) == candidate }

/** The name itself, or a marked one when a different playlist already has it. */
private fun freeName(name: String, taken: Set<String>): String =
    if (name !in taken) name
    else generateSequence(1) { it + 1 }.map { restoredName(name, it) }.first { it !in taken }

sealed interface EventStep {
    data object Keep : EventStep
    data object Add : EventStep

    /** The same event lost its links when it was restored before all music was here. */
    data class Complete(val id: Long, val playlist: Boolean, val dropTrack: Boolean) : EventStep
}

/**
 * One step per event in the file, in the same order. [playlistFound] says whether a playlist
 * of the file, given by its place, is or will be in the app.
 */
fun planEvents(
    exported: List<BackupEvent>,
    current: List<CurrentEvent>,
    playlistFound: (Int) -> Boolean,
    found: Map<Int, Long>
): List<EventStep> = exported.map { event ->
    val same = current.firstOrNull { it.createdAt == event.createdAt }
        ?: current.firstOrNull { sameEvent(event, it) }
        ?: return@map EventStep.Add
    val pivot = same.pivot
    val playlist = !same.hasPlaylist && event.playlist != null && playlistFound(event.playlist)
    val dropTrack = pivot != null && !pivot.hasDropTrack &&
        event.pivot?.atOffsetMs == pivot.atOffsetMs && event.pivot.dropTrack in found
    if (playlist || dropTrack) EventStep.Complete(same.id, playlist, dropTrack) else EventStep.Keep
}

/** Name and times alone are not enough: a new event with the default curve would hide the saved one. */
private fun sameEvent(saved: BackupEvent, current: CurrentEvent): Boolean =
    current.name == saved.name && current.startAt == saved.startAt &&
        current.durationMs == saved.durationMs && current.curve == saved.curve &&
        current.pivot?.atOffsetMs == saved.pivot?.atOffsetMs &&
        current.pivot?.buildUpMs == saved.pivot?.buildUpMs &&
        current.pivot?.style == saved.pivot?.style

/**
 * Fills in what is missing on [track]. Anything the user has set since the export stays.
 * [fileGenre] is the genre in the music file: a genre that still equals it was not set by hand.
 */
fun mergeTrack(track: Track, saved: BackupTrack, fileGenre: String?): Track {
    val takeEnergy = track.energy == null && saved.energy != null
    return track.copy(
        energy = if (takeEnergy) saved.energy?.coerceIn(0, 100) else track.energy,
        energySource = if (takeEnergy) saved.energySource else track.energySource,
        bpm = track.bpm ?: saved.bpm?.takeIf { it in MIN_BPM..MAX_BPM },
        dropOffsetMs = track.dropOffsetMs ?: saved.momentMs?.takeIf { it in 0..track.durationMs },
        genre = if (track.genre == fileGenre) saved.genre ?: track.genre else track.genre
    )
}
