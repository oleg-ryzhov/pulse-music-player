package com.example.pulse_music_player.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleTest {
    private val starts = listOf(0L, 100_000L)
    private val lengths = listOf(100_000L, 100_000L)

    @Test
    fun findsTheSpotAndTheEnd() {
        assertEquals(Spot(1, 5_000), spotAt(starts, lengths, 105_000))
        assertNull(spotAt(starts, lengths, 200_000))
    }

    @Test
    fun correctsDriftSkipsAndPauses() {
        val expected = Spot(0, 50_000)
        assertEquals(Correction.None, correct(expected, 0, 51_000, 100_000, null))
        assertEquals(Correction.Seek(expected), correct(expected, 0, 51_000, 100_000, 30_000))
        assertEquals(Correction.Skipped, correct(expected, 1, 0, 100_000, null))
        assertEquals(Correction.Seek(Spot(1, 50_000)), correct(Spot(1, 50_000), 0, 0, 100_000, null))
        assertEquals(Correction.None, correct(Spot(0, 99_000), 1, 0, 100_000, null))
        assertEquals(Correction.Seek(Spot(1, 0)), correct(Spot(1, 0), 0, 99_000, 100_000, 0))
    }
}
