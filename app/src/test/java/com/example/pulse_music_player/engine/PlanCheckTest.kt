package com.example.pulse_music_player.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanCheckTest {
    private val rows = listOf(PlanRow("Kino", 0, 100_000), PlanRow("kino", 100_000, 100_000))

    @Test
    fun reportsShortPlanAndRepeats() {
        assertEquals(
            listOf(PlanWarning.PoolTooSmall(200_000, 300_000), PlanWarning.ArtistRepeats(1)),
            checkPlan(rows, 300_000)
        )
        assertEquals(listOf(PlanWarning.NoTracks), checkPlan(emptyList(), 300_000))
    }

    @Test
    fun planStopsFittingWhenATrackLeavesOrAHoleAppears() {
        assertTrue(planStillFits(listOf(1, 2), rows, setOf(1, 2, 3)))
        assertFalse(planStillFits(listOf(1, 2), rows, setOf(1)))
        assertFalse(planStillFits(listOf(2), rows.drop(1), setOf(1, 2), firstOverlapMs = 6_000))
        val late = rows.map { it.copy(startOffsetMs = it.startOffsetMs + LATEST_START_MS) }
        assertTrue(planStillFits(listOf(1, 2), late, setOf(1, 2)))
    }

    @Test
    fun toleranceLetsNearEnergiesShareASlot() {
        val pool = listOf(Candidate(1, null, 50, 60_000), Candidate(2, null, 54, 60_000))
        val curve = emptyList<com.example.pulse_music_player.data.repo.EnergyPoint>()
        val firsts = (0..50).map {
            planEvent(PlanRequest(pool, curve, 60_000, it, tolerance = 5)).tracks.first().trackId
        }
        assertEquals(setOf(1L, 2L), firsts.toSet())
    }

    @Test
    fun saysWhenTheBigMomentIsUnknownOrNoLongerOnThePivot() {
        fun check(moment: Long?) = checkPlan(
            listOf(PlanRow("a", 0, 100_000), PlanRow("b", 100_000, 100_000, 2, 5_000, 0, moment)),
            200_000, pivotAtMs = 130_000
        )
        assertEquals(emptyList<PlanWarning>(), check(35_000))
        assertEquals(emptyList<PlanWarning>(), check(36_000))
        assertEquals(listOf(PlanWarning.PivotMissed(2, 7_000)), check(42_000))
        assertEquals(listOf(PlanWarning.PivotWithoutMoment(2)), check(null))
    }

    @Test
    fun saysWhenAPlacedSongIsMissingOrCutShort() {
        fun check(end: Long, at: Long) = checkPlan(
            listOf(PlanRow("a", 0, 100_000, 1, 0, 6_000, null, end), PlanRow("b", 100_000, 100_000, 2)),
            200_000, placed = listOf(Placement(1, at))
        )
        assertEquals(emptyList<PlanWarning>(), check(106_000, 0))
        assertEquals(listOf(PlanWarning.PlacedCut(1, 44_000)), check(150_000, 0))
        assertEquals(listOf(PlanWarning.PlacedLeftOut(1)), check(106_000, 20_000))
    }
}
