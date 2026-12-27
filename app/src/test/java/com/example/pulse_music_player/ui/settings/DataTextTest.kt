package com.example.pulse_music_player.ui.settings

import com.example.pulse_music_player.data.backup.BackupProblem
import com.example.pulse_music_player.data.backup.RestoreSummary
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTextTest {
    private val nothing = RestoreSummary(
        exportedAt = 0, songsFound = 3, songsMissing = emptyList(), songsUnclear = emptyList(),
        songsChanged = 0, playlistsAdded = emptyList(), playlistsKept = 2,
        playlistsSkipped = emptyList(), eventsAdded = emptyList(), eventsKept = 1
    )

    private fun lines(summary: RestoreSummary, done: Boolean = false) =
        summaryLines(summary, done, ZoneOffset.UTC, Locale.US)

    @Test
    fun zeroPartsAreLeftOut() {
        val summary = nothing.copy(songsFound = 1, songsChanged = 1, playlistsKept = 0, eventsKept = 0)
        assertEquals(
            listOf("Exported on Jan 1, 1970.", "1 song found.", "1 song gets details back."),
            lines(summary)
        )
    }

    @Test
    fun everyPartInBothTenses() {
        val summary = nothing.copy(
            songsChanged = 2, playlistsAdded = listOf("A", "B"), playlistsKept = 1,
            eventsAdded = listOf("E"), eventsKept = 2, playlistsSkipped = listOf("C"),
            songsMissing = listOf("m"), songsUnclear = listOf("u", "v")
        )
        assertEquals(
            listOf(
                "Exported on Jan 1, 1970.",
                "3 songs found.",
                "2 songs get details back.",
                "Playlists to add: A, B",
                "1 playlist already here.",
                "1 event to add.",
                "2 events already here.",
                "Skipped, because none of their songs are on this phone: C",
                "1 song not found: m",
                "2 songs unclear, because more than one song fits: u, v"
            ),
            lines(summary)
        )
        val done = lines(summary, done = true)
        assertEquals("2 songs got details back.", done[2])
        assertEquals("Playlists added: A, B", done[3])
        assertEquals("1 event added.", done[5])
    }

    @Test
    fun partialRestoresAreExplained() {
        val summary = nothing.copy(
            playlistsKept = 0, eventsKept = 0, playlistsExtended = listOf("P"),
            eventsCompleted = listOf("E"), playlistsIncomplete = listOf("Q"),
            eventsWithoutPlaylist = listOf("F")
        )
        assertEquals(
            listOf(
                "Songs to add to: P", "Will get the playlist, songs or volume back: E",
                "Some songs are missing from: Q", "Without a playlist for now: F"
            ),
            lines(summary).drop(2)
        )
    }

    @Test
    fun longListsAreShortened() {
        val summary = nothing.copy(songsMissing = (1..12).map { "s$it" })
        assertEquals(
            listOf("12 songs not found: s1, s2, s3, s4, s5, s6, s7, s8, s9, s10 and 2 more"),
            lines(summary)
        )
    }

    @Test
    fun nothingToRestoreListsOnlyWhatIsNotHere() {
        assertEquals(emptyList<String>(), lines(nothing))
        assertEquals(listOf("1 song not found: m"), lines(nothing.copy(songsMissing = listOf("m"))))
    }

    @Test
    fun countsAndFileName() {
        assertTrue(exportedText(1, 2, 0).startsWith("1 song, 2 playlists and 0 events."))
        assertEquals("pulse-library-2026-12-07-0905.json", exportFileName(LocalDateTime.of(2026, 12, 7, 9, 5)))
    }

    @Test
    fun everyProblemHasItsOwnMessage() {
        val messages = BackupProblem.entries.map(::problemMessage)
        assertEquals(messages.size, messages.toSet().size)
    }
}
