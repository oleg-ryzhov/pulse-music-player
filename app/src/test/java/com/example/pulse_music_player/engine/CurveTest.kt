package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class CurveTest {
    private val ramp = listOf(EnergyPoint(0, 40), EnergyPoint(1000, 80))

    @Test
    fun emptyCurveGivesMiddleEnergy() {
        assertEquals(50, energyAt(emptyList(), 500))
    }

    @Test
    fun singlePointIsFlat() {
        val one = listOf(EnergyPoint(500, 70))
        assertEquals(70, energyAt(one, 0))
        assertEquals(70, energyAt(one, 500))
        assertEquals(70, energyAt(one, 900))
    }

    @Test
    fun interpolatesBetweenPoints() {
        assertEquals(40, energyAt(ramp, 0))
        assertEquals(50, energyAt(ramp, 250))
        assertEquals(60, energyAt(ramp, 500))
        assertEquals(80, energyAt(ramp, 1000))
    }

    @Test
    fun flatOutsideThePoints() {
        assertEquals(40, energyAt(ramp, -100))
        assertEquals(80, energyAt(ramp, 5000))
    }

    @Test
    fun pointOrderDoesNotMatter() {
        assertEquals(60, energyAt(ramp.reversed(), 500))
    }

    @Test
    fun fallingPartsAndPeaks() {
        val peak = listOf(EnergyPoint(0, 20), EnergyPoint(100, 100), EnergyPoint(200, 0))
        assertEquals(100, energyAt(peak, 100))
        assertEquals(50, energyAt(peak, 150))
    }

    @Test
    fun pointPastTheEndStillShapesTheCurve() {
        // A shortened event keeps its old points.
        val long = listOf(EnergyPoint(0, 0), EnergyPoint(2000, 100))
        assertEquals(50, energyAt(long, 1000))
    }
}
