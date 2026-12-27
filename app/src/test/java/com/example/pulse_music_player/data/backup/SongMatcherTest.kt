package com.example.pulse_music_player.data.backup

import com.example.pulse_music_player.data.db.EnergySource
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMatcherTest {
    private fun exported(
        id: Long = 1, file: String? = "a.mp3", folder: String? = "Music/", size: Long? = 100,
        length: Long = 200_000, title: String = "Title", artist: String? = "Artist"
    ) = BackupTrack(
        file, folder, size, length, id, title, artist, null, null, null, null,
        EnergySource.FILE, null, null, emptyList()
    )

    private fun song(
        trackId: Long, id: Long = 1, file: String? = "a.mp3", folder: String? = "Music/",
        size: Long? = 100, length: Long = 200_000, title: String = "Title",
        artist: String? = "Artist"
    ) = LibrarySong(trackId, id, file, folder, size, length, title, artist)

    @Test
    fun exactFileMatches() {
        val result = matchSongs(listOf(exported()), listOf(song(10)))
        assertEquals(SongMatches(mapOf(0 to 10L), emptyList(), emptyList()), result)
    }

    @Test
    fun changedMediaStoreIdStillMatches() {
        assertEquals(mapOf(0 to 10L), matchSongs(listOf(exported(id = 1)), listOf(song(10, id = 99))).found)
    }

    @Test
    fun movedFolderMatchesByNameAndLength() {
        val library = listOf(song(10, folder = "Download/", title = "Other", artist = null))
        assertEquals(mapOf(0 to 10L), matchSongs(listOf(exported()), library).found)
    }

    @Test
    fun renamedFileMatchesByTitleArtistAndLength() {
        val library = listOf(song(10, file = "b.mp3"))
        assertEquals(mapOf(0 to 10L), matchSongs(listOf(exported()), library).found)
    }

    @Test
    fun twoIdenticalCandidatesAreUnclear() {
        val library = listOf(song(10, id = 5), song(11, id = 6))
        val result = matchSongs(listOf(exported(id = 1)), library)
        assertEquals(emptyMap<Int, Long>(), result.found)
        assertEquals(listOf(0), result.unclear)
        assertEquals(emptyList<Int>(), result.missing)
    }

    @Test
    fun sameIdDecidesBetweenEquals() {
        val library = listOf(song(10, id = 5), song(11, id = 6))
        assertEquals(mapOf(0 to 11L), matchSongs(listOf(exported(id = 6)), library).found)
    }

    @Test
    fun sameIdAloneNeverMatches() {
        val library = listOf(song(10, file = "z.mp3", size = 1, title = "Else", artist = "Else"))
        val result = matchSongs(listOf(exported()), library)
        assertEquals(emptyMap<Int, Long>(), result.found)
        assertEquals(listOf(0), result.missing)
    }

    @Test
    fun cyrillicIgnoresCase() {
        val result = matchSongs(
            listOf(exported(file = "ПЕСНЯ.mp3", folder = "МУЗЫКА/", title = "ГРУППА", artist = "КИНО")),
            listOf(song(10, file = "песня.mp3", folder = "музыка/", title = "x", artist = "y"))
        )
        assertEquals(mapOf(0 to 10L), result.found)
        val byTitle = matchSongs(
            listOf(exported(file = null, title = "Звезда", artist = "КИНО")),
            listOf(song(10, file = null, title = "звезда", artist = "Кино"))
        )
        assertEquals(mapOf(0 to 10L), byTitle.found)
    }

    @Test
    fun nullArtistMatches() {
        val result = matchSongs(
            listOf(exported(file = null, artist = null)),
            listOf(song(10, file = "other.mp3", artist = null))
        )
        assertEquals(mapOf(0 to 10L), result.found)
    }

    @Test
    fun lengthMayDifferByOneSecond() {
        val track = listOf(exported(folder = null))
        assertEquals(mapOf(0 to 10L), matchSongs(track, listOf(song(10, length = 201_000))).found)
        assertEquals(mapOf(0 to 10L), matchSongs(track, listOf(song(10, length = 199_000))).found)
        assertEquals(listOf(0), matchSongs(track, listOf(song(10, length = 201_001))).missing)
        assertEquals(listOf(0), matchSongs(track, listOf(song(10, length = 198_999))).missing)
    }

    @Test
    fun twoSongsWantingOneGetNeither() {
        val result = matchSongs(
            listOf(exported(id = 1, folder = "A/"), exported(id = 2, folder = "B/")),
            listOf(song(10, id = 50, folder = "C/"))
        )
        assertEquals(emptyMap<Int, Long>(), result.found)
        assertEquals(listOf(0, 1), result.unclear)
    }

    @Test
    fun repeatedIdInTheFileUsesTheSongOnce() {
        val result = matchSongs(listOf(exported(), exported()), listOf(song(10)))
        assertEquals(mapOf(0 to 10L), result.found)
        assertEquals(listOf(1), result.unclear)
    }

    @Test
    fun noLibrarySongIsUsedTwice() {
        val random = Random(2027)
        fun <T> pick(vararg options: T) = options[random.nextInt(options.size)]
        fun file() = pick("a.mp3", "b.mp3", "c.mp3", "A.mp3", null)
        fun folder() = pick("Music/", "Download/", null)
        fun size() = pick(100L, 200L, null)
        fun length() = 200_000L + pick(0, 500, 1_000, 1_500, 3_000)
        fun title() = pick("One", "Two", "three", "Four")
        fun artist() = pick("X", "Y", null)

        repeat(20) {
            val tracks = (0 until 300).shuffled(random).map { id ->
                exported(id.toLong(), file(), folder(), size(), length(), title(), artist())
            }
            val library = (0 until 300).shuffled(random).map { id ->
                song(1_000L + id, id.toLong(), file(), folder(), size(), length(), title(), artist())
            }
            val result = matchSongs(tracks, library)

            assertEquals(result.found.size, result.found.values.toSet().size)
            val all = result.found.keys.toList() + result.unclear + result.missing
            assertEquals(tracks.indices.toList(), all.sorted())
            assertTrue(result.found.values.all { it in 1_000L until 1_300L })
        }
    }
}
