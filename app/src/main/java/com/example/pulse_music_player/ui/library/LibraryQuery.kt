package com.example.pulse_music_player.ui.library

import com.example.pulse_music_player.data.db.Track
import java.text.Collator

/** The tag behind the favourite button. */
const val FAVORITE_TAG = "favorite"

enum class LibrarySort(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ENERGY("Energy"),
    NEWEST("Newest")
}

enum class LibraryView(val label: String) {
    LIST("List"),
    COMPACT("Compact"),
    GRID("Grid")
}

/**
 * Search and sort for the library. Every word of the query must appear in the title,
 * artist or album. Energy sorts high to low, and unknown energy counts as 50.
 */
fun List<Track>.search(query: String, sort: LibrarySort): List<Track> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matches = filter { track ->
        words.all { word ->
            track.title.contains(word, ignoreCase = true) ||
                    track.artist?.contains(word, ignoreCase = true) == true ||
                    track.album?.contains(word, ignoreCase = true) == true
        }
    }

    // Collator orders letters the way a person expects, including Cyrillic.
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    val byTitle = Comparator<Track> { a, b -> collator.compare(a.title, b.title) }

    val order = when (sort) {
        LibrarySort.TITLE -> byTitle
        LibrarySort.ARTIST -> Comparator<Track> { a, b ->
            val x = a.artist
            val y = b.artist
            when {
                x == null && y == null -> 0
                x == null -> 1 // Unknown artists go last.
                y == null -> -1
                else -> collator.compare(x, y)
            }
        }.then(byTitle)
        LibrarySort.ENERGY -> compareByDescending<Track> { it.energy ?: 50 }.then(byTitle)
        // The phone numbers files as it finds them, so higher usually means newer.
        LibrarySort.NEWEST -> compareByDescending<Track> { it.mediaStoreId }
    }
    return matches.sortedWith(order)
}

/** 65000 ms -> "1:05", 3723000 ms -> "1:02:03". */
fun formatDuration(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
    } else {
        "$minutes:$seconds"
    }
}
