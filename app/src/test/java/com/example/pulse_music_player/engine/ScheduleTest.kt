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

    @Test
    fun movingThePivotKeepsTheCurrentSongUnlessItWouldOverrun() {
        val plan = listOf(
            PlannedTrack(1, 0, 200_000, 50),
            PlannedTrack(2, 200_000, 200_000, 60),
            PlannedTrack(3, 400_000, 200_000, 100)
        )
        assertEquals(plan.take(2), keptForMove(plan, 250_000, 500_000))
        assertEquals(100_000L, keptForMove(plan, 250_000, 300_000).last().durationMs)
    }

    @Test
    fun thePivotMovesOnlyWhileItsSongHasNotBegun() {
        // The third song has its moment 50 seconds in, at 450 seconds.
        val plan = listOf(
            PlannedTrack(1, 0, 200_000, 50),
            PlannedTrack(2, 200_000, 200_000, 60),
            PlannedTrack(3, 400_000, 200_000, 100)
        )
        fun can(time: Long, to: Long) = canMovePivot(plan, time, 450_000, to, 900_000)
        assertEquals(true, can(250_000, 390_000))
        assertEquals(false, can(250_000, 305_000))
        assertEquals(false, can(395_000, 510_000))
        assertEquals(false, can(420_000, 510_000))
        assertEquals(false, can(250_000, 900_000))
    }
}
