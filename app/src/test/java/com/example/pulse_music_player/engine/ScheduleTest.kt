package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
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
        assertEquals(true, canMovePivot(250_000, 400_000, 340_000, 900_000))
        assertEquals(false, canMovePivot(250_000, 400_000, 255_000, 900_000))
        assertEquals(false, canMovePivot(395_000, 400_000, 460_000, 900_000))
        assertEquals(false, canMovePivot(250_000, 400_000, 900_000, 900_000))
    }

    @Test
    fun theDropStillComesWhenPlanningStartsOnThePivot() {
        val pool = (1L..10L).map { Candidate(it, null, (it * 10).toInt(), 200_000) }
        val curve = listOf(EnergyPoint(0, 40), EnergyPoint(900_000, 80))
        val plan = planPivotEvent(
            pool, curve, 900_000, 300_000, 60_000, 90, 10L, 1,
            fromMs = 300_000, alreadyUsed = setOf(1L), dropPending = true
        ).tracks
        assertEquals(10L, plan.first().trackId)
        assertEquals(300_000L, plan.first().startOffsetMs)
    }
}
