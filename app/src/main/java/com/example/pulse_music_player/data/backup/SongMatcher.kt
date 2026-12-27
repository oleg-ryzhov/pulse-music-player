package com.example.pulse_music_player.data.backup

import kotlin.math.abs

/** A song in the library now, with what is needed to recognise it in an export file. */
data class LibrarySong(
    val trackId: Long,
    val mediaStoreId: Long,
    val fileName: String?,
    val folder: String?,
    val sizeBytes: Long?,
    val durationMs: Long,
    val title: String,
    val artist: String?
)

/** All numbers are places in the export file's track list. */
data class SongMatches(
    /** Place in the file to track id in the library. */
    val found: Map<Int, Long>,
    /** Several songs fit equally well, so none was chosen. */
    val unclear: List<Int>,
    val missing: List<Int>
)

/** Two readings of the same file's length can differ by a little. */
private const val LENGTH_TOLERANCE_MS = 1_000L

/**
 * Finds each exported song in the library. The surest test goes first, and a song it finds
 * is not available to the weaker ones. A match counts only when it is the only one both
 * ways; the phone's own id decides between equals but is never enough alone, because
 * Android can give an old id to another file.
 */
fun matchSongs(exported: List<BackupTrack>, library: List<LibrarySong>): SongMatches {
    val found = mutableMapOf<Int, Long>()
    val hadCandidates = mutableSetOf<Int>()
    val free = library.toMutableList()

    fun pass(
        exportKey: (BackupTrack) -> Any?,
        libraryKey: (LibrarySong) -> Any?,
        checkLength: Boolean
    ) {
        val byKey = free.filter { libraryKey(it) != null }.groupBy(libraryKey)
        val candidates = exported.indices.filter { it !in found }.associateWith { index ->
            val track = exported[index]
            exportKey(track)?.let { byKey[it] }.orEmpty().filter {
                !checkLength || abs(it.durationMs - track.durationMs) <= LENGTH_TOLERANCE_MS
            }
        }.filterValues { it.isNotEmpty() }
        hadCandidates += candidates.keys

        val sameId = candidates.mapNotNull { (index, songs) ->
            songs.singleOrNull { it.mediaStoreId == exported[index].mediaStoreId }
                ?.let { index to it.trackId }
        }.distinctBy { it.second }.toMap() // Only an edited file has the same id twice.
        val taken = sameId.values.toSet()
        val rest = candidates.filterKeys { it !in sameId }
            .mapValues { (_, songs) -> songs.filter { it.trackId !in taken } }
        val wantedBy = rest.values.flatten().groupingBy { it.trackId }.eachCount()
        val single = rest.mapNotNull { (index, songs) ->
            songs.singleOrNull()?.takeIf { wantedBy[it.trackId] == 1 }?.let { index to it.trackId }
        }.toMap()

        found += sameId
        found += single
        val used = taken + single.values
        free.removeAll { it.trackId in used }
    }

    pass(
        { fileKey(it.folder, it.fileName, it.sizeBytes) },
        { fileKey(it.folder, it.fileName, it.sizeBytes) },
        checkLength = false
    )
    pass({ name(it.fileName) }, { name(it.fileName) }, checkLength = true)
    pass(
        { name(it.title) to name(it.artist) },
        { name(it.title) to name(it.artist) },
        checkLength = true
    )

    val left = exported.indices.filter { it !in found }
    return SongMatches(
        found = found,
        unclear = left.filter { it in hadCandidates },
        missing = left.filter { it !in hadCandidates }
    )
}

private fun fileKey(folder: String?, fileName: String?, sizeBytes: Long?): Any? {
    if (folder == null || fileName == null || sizeBytes == null) return null
    return Triple(name(folder.trim('/')), name(fileName), sizeBytes)
}

private fun name(value: String?): String? = value?.trim()?.lowercase()?.ifEmpty { null }
