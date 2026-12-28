package com.example.pulse_music_player.engine.names

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    @Test
    fun putsArtistFirstAndKeepsTheEnding() {
        assertEquals("Bon Jovi - Always.mp3", songFileName("Always", "Bon Jovi", "x (1).mp3"))
        assertEquals("Кино - Группа крови.m4a", songFileName("Группа крови", "Кино", "a.b.m4a"))
        assertEquals("A - B", songFileName("B", "A", "noending"))
    }

    @Test
    fun replacesForbiddenCharacters() {
        assertEquals("AC-DC - T.N.T.mp3", songFileName("T.N.T.", "AC/DC", "a.mp3"))
        assertEquals("X - Why 'Now' - Part 2.mp3", songFileName("Why? \"Now\": Part 2", "X", "a.mp3"))
        assertEquals("Hidden - A.mp3", songFileName("A", "...Hidden", "a.mp3"))
    }

    @Test
    fun shortensByBytes() {
        val name = songFileName("ж".repeat(300), "Кино", "a.mp3")
        assertTrue(name.toByteArray().size <= 240)
        assertTrue(name.endsWith("ж.mp3"))
    }

    @Test
    fun avoidsTakenNames() {
        assertEquals("A - B.mp3", freeFileName("A - B.mp3", setOf("other.mp3")))
        assertEquals("A - B (3).mp3", freeFileName("A - B.mp3", setOf("a - b.mp3", "a - b (2).mp3")))
    }
}
