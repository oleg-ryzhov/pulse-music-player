package com.example.pulse_music_player.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    @Test
    fun missingArtistsAreNotTheSameArtist() {
        assertFalse(sameArtist(null, null))
        assertFalse(sameArtist("", " "))
        assertTrue(sameArtist("Кино", "кино"))
    }
}
