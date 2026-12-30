package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.EnergyRange
import com.example.pulse_music_player.data.repo.decodeRange
import com.example.pulse_music_player.data.repo.encodeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RelativeCurveTest {
    private val minute = 60_000L
    private val decline = listOf(EnergyPoint(0, 75), EnergyPoint(50, 55), EnergyPoint(100, 35))
    private val everything = EnergyRange(0, 100)

    private fun song(id: Long, energy: Int?) = Candidate(id, null, energy, 3 * minute)

    @Test
    fun theShapeCoversTheEnergiesOfTheSongs() {
        val curve = relativeCurve(decline, everything, EnergyRange(60, 90))
        assertEquals(listOf(90, 75, 60), curve.map { it.energy })
        assertEquals(decline.map { it.offsetMs }, curve.map { it.offsetMs })
    }

    @Test
    fun theUserChoosesWhereItLands() {
        val curve = relativeCurve(decline, EnergyRange(0, 50), EnergyRange(60, 90))
        assertEquals(listOf(75, 68, 60), curve.map { it.energy })
    }

    @Test
    fun aFlatCurveLandsInTheMiddle() {
        val flat = listOf(EnergyPoint(0, 95), EnergyPoint(100, 95))
        val curve = relativeCurve(flat, EnergyRange(20, 60), everything)
        assertEquals(listOf(40, 40), curve.map { it.energy })
    }

    @Test
    fun oneExtremeSongDoesNotStretchTheRange() {
        val songs = (1L..20L).map { song(it, 60 + it.toInt()) } + song(21, 0) + song(22, null)
        assertEquals(EnergyRange(61, 79), usualEnergies(songs))
        assertNull(usualEnergies(listOf(song(1, null))))

        val few = listOf(10, 80, 82, 85, 88, 90, 95).mapIndexed { i, energy -> song(i + 1L, energy) }
        assertEquals(EnergyRange(80, 90), usualEnergies(few))
    }

    /** The reason for the relative graph: with loud songs only, a fall must still be a fall. */
    @Test
    fun aDeclineIsHeardInAPlaylistOfEnergeticSongs() {
        val pool = listOf(song(1, 80), song(2, 95), song(3, 85), song(4, 90))
        val drawn = listOf(EnergyPoint(0, 75), EnergyPoint(12 * minute, 35))
        val curve = relativeCurve(drawn, everything, usualEnergies(pool)!!)
        val plan = planEvent(PlanRequest(pool, curve, 12 * minute, seed = 1))
        assertEquals(listOf(95, 90, 85, 80), plan.tracks.map { it.energy })
    }

    @Test
    fun aRangeSurvivesBeingStored() {
        assertEquals(EnergyRange(30, 60), decodeRange(encodeRange(EnergyRange(30, 60))))
        listOf("", "30", "60-30", "0-101", "a-b").forEach { assertNull(decodeRange(it)) }
    }
}
