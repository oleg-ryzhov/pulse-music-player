package com.example.pulse_music_player.engine.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRulesTest {
    private fun inside(path: String) = Place(PRIMARY_VOLUME, path)
    private fun card(path: String) = Place("1a2b-3c4d", path)
    private fun song(id: Long, place: Place, name: String? = "Song.mp3") = SongFile(id, place, name)

    @Test
    fun refusesBadFolderNames() {
        assertNull(folderNameProblem("  Rock & Roll (1970s) ", emptyList()))
        assertNull(folderNameProblem("Рок", listOf("Jazz")))
        val bad = listOf("", "   ", ".", "..", ".hidden", "end.", "a/b", "a\\b", "a:b", "a*b", "a?b",
            "a\"b", "a<b", "a>b", "a|b", "a\nb", "a\u0001b", "x".repeat(101), "語".repeat(90))
        for (name in bad) assertNotNull(name, folderNameProblem(name, emptyList()))
        assertNull(folderNameProblem("x".repeat(100), emptyList()))
        assertNotNull(folderNameProblem(" rock ", listOf("Rock")))
    }

    @Test
    fun onlyMusicCanHoldSongs() {
        assertTrue(canHoldMusic("Music/"))
        assertTrue(canHoldMusic("music/Podcasts/"))
        // Android stops counting audio in these as music, or does not allow audio at all.
        for (path in listOf("", "Download/", "Podcasts/", "Audiobooks/", "Ringtones/", "Alarms/",
            "Notifications/", "Recordings/", "Musical/", "Download/Music/")) {
            assertFalse(path, canHoldMusic(path))
        }
    }

    @Test
    fun knowsWhereAFolderIs() {
        assertEquals("Music/Rock/", normalFolder("/Music/Rock"))
        assertEquals("", normalFolder("/"))
        assertEquals("Rock", inside("Music/Rock/").name)
        assertEquals(inside("Music/"), inside("Music/Rock/").parent)
        assertEquals(inside(""), inside("Music/").parent)
        assertTrue(inside("Music/rock/Live/").isWithin(inside("Music/Rock/")))
        assertFalse(inside("Music/Rocky/").isWithin(inside("Music/Rock/")))
        assertFalse(card("Music/Rock/").isWithin(inside("Music/Rock/")))
    }

    @Test
    fun givesAMovedFileAFreeName() {
        val rock = inside("Music/Rock/")
        val songs = listOf(song(1, inside("Download/")), song(2, inside("Music/")))
        val existing = songs + song(3, rock, "SONG.mp3")
        val plan = planSongMoves(songs, rock, existing)
        assertEquals(
            listOf(
                SongMove(1, "Music/Rock/", "Song (2).mp3"),
                SongMove(2, "Music/Rock/", "Song (3).mp3")
            ),
            plan.moves
        )
    }

    @Test
    fun keepsTheNameWhenItIsFreeThere() {
        val songs = listOf(song(1, inside("Download/")), song(2, inside("Download/"), null))
        val plan = planSongMoves(songs, inside("Music/"), songs + song(3, card("Music/")))
        assertEquals(listOf(null, null), plan.moves.map { it.newName })
    }

    @Test
    fun skipsSongsThatAreThereOrOnAnotherStorage() {
        val songs = listOf(
            song(1, inside("Music/Rock/")), song(2, inside("Music/rock/"), "Other.mp3"),
            song(3, card("Music/")), song(4, inside("Download/"), "New.mp3")
        )
        val plan = planSongMoves(songs, inside("Music/Rock/"), songs)
        assertEquals(listOf(4L), plan.moves.map { it.trackId })
        assertEquals(2, plan.inPlace)
        assertEquals(1, plan.otherStorage)
    }

    @Test
    fun movesAFolderWithTheStructureInside() {
        val songs = listOf(
            song(1, inside("Download/Rock/")), song(2, inside("Download/rock/Live/2001/")),
            song(3, inside("Download/Rocky/")), song(4, card("Download/Rock/"))
        )
        val plan = planFolderMoves(songs, inside("Download/Rock/"), "Music/Rock/", songs)
        assertEquals(
            listOf(SongMove(1, "Music/Rock/", null), SongMove(2, "Music/Rock/Live/2001/", null)),
            plan.moves
        )
    }

    @Test
    fun refusesImpossibleFolderMoves() {
        val rock = inside("Music/Rock/")
        val all = listOf(rock, inside("Music/Rock/Live/"), inside("Music/Old/Jazz/"), inside("Download/"))
        fun problem(to: Place, from: Place = rock) = folderMoveProblem(from, to, all)
        assertNull(problem(inside("Music/Metal/")))
        assertNull(problem(inside("Music/Old/Rock/")))
        assertNotNull(problem(rock))
        assertNotNull(problem(inside("Music/rock/")))
        assertNotNull(problem(inside("Music/Rock/Live/Rock/")))
        assertNotNull(problem(inside("Download/Rock/")))
        assertNotNull(problem(card("Music/Metal/")))
        // It exists because of the folder further down.
        assertNotNull(problem(inside("Music/old/")))
        assertNotNull(problem(inside("Music/Stuff/"), from = inside("")))
    }

    @Test
    fun saysWhatHappened() {
        fun songs(moved: Int, failed: Int = 0, skipped: Int = 0) =
            moveMessage(MoveResult(moved, failed, skipped), "Rock", false, false)
        assertEquals("12 songs moved to Rock", songs(12))
        assertEquals("1 song moved to Rock, 2 failed, 3 skipped", songs(1, 2, 3))
        assertEquals("Nothing to move: 1 song skipped", songs(0, 0, 1))
        assertEquals("0 songs moved to Rock, 1 failed", songs(0, 1))
        assertEquals("Folder renamed to Rock", moveMessage(MoveResult(0, 0, 0), "Rock", true, true))
        assertEquals("Folder moved to Music", moveMessage(MoveResult(0, 0, 0), "Music", true, false))
    }
}
