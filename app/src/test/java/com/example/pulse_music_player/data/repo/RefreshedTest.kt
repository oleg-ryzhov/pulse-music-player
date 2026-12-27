package com.example.pulse_music_player.data.repo

import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshedTest {
    @Test
    fun aRescanKeepsEverythingTheUserSet() {
        val old = Track(
            id = 7, mediaStoreId = 1, uri = "u", fileTitle = "old", fileArtist = "Niche Films",
            genre = "Rock", durationMs = 1_000, energy = 70, bpm = 120, dropOffsetMs = 500,
            energySource = EnergySource.USER, customTitle = "Always", customArtist = "Bon Jovi",
            momentByUser = true
        )
        val file = Track(
            mediaStoreId = 1, uri = "u2", fileTitle = "new", fileArtist = null, album = "A",
            genre = "Pop", year = 1994, durationMs = 2_000
        )
        assertEquals(
            old.copy(
                uri = "u2", fileTitle = "new", fileArtist = null, album = "A", year = 1994,
                durationMs = 2_000
            ),
            refreshed(old, file)
        )
        assertEquals("Always", refreshed(old, file).title)
    }

    @Test
    fun aFileWithANewLengthLosesAMomentThatMayBeWrong() {
        val old = Track(
            mediaStoreId = 1, uri = "u", fileTitle = "t", durationMs = 9_000, dropOffsetMs = 5_000
        )
        assertEquals(5_000L, refreshed(old, old).dropOffsetMs)
        assertEquals(null, refreshed(old, old.copy(durationMs = 8_000)).dropOffsetMs)
        val chosen = old.copy(momentByUser = true)
        assertEquals(5_000L, refreshed(chosen, old.copy(durationMs = 8_000)).dropOffsetMs)
        assertEquals(true, refreshed(chosen, old.copy(durationMs = 8_000)).momentByUser)
        // Lost, not removed: Pulse may suggest a new one.
        val lost = refreshed(chosen, old.copy(durationMs = 4_000))
        assertEquals(null to false, lost.dropOffsetMs to lost.momentByUser)
        val removed = refreshed(chosen.copy(dropOffsetMs = null), old.copy(durationMs = 4_000))
        assertEquals(null to true, removed.dropOffsetMs to removed.momentByUser)
    }

    @Test
    fun theFilesNamesAreShownUntilCorrected() {
        val track = Track(mediaStoreId = 1, uri = "u", fileTitle = "t", fileArtist = "a", durationMs = 1)
        assertEquals("t" to "a", track.title to track.artist)
        assertEquals("a", track.copy(customTitle = "T").artist)
    }
}
