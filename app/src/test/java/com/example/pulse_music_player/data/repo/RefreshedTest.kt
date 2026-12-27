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
    fun theFilesNamesAreShownUntilCorrected() {
        val track = Track(mediaStoreId = 1, uri = "u", fileTitle = "t", fileArtist = "a", durationMs = 1)
        assertEquals("t" to "a", track.title to track.artist)
        assertEquals("a", track.copy(customTitle = "T").artist)
    }
}
