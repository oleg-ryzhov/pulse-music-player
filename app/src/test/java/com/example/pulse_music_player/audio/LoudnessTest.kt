package com.example.pulse_music_player.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoudnessTest {
    @Test
    fun silenceHasNoLoudness() {
        assertNull(trimmedLoudnessDb(emptyList()))
        assertNull(trimmedLoudnessDb(listOf(0.0, 0.0)))
    }

    @Test
    fun measuresASteadySignal() {
        val meter = LoudnessMeter(windowSamples = 100)
        repeat(1000) { meter.add(if (it % 2 == 0) 0.1f else -0.1f) }
        assertEquals(-20.0, meter.loudnessDb()!!, 0.001)
    }

    @Test
    fun quietPartsAndPeaksDoNotCount() {
        // 20% quiet, 70% normal, 10% very loud, plus silence.
        val powers = List(20) { 0.0001 } + List(70) { 0.01 } + List(10) { 1.0 } + List(30) { 0.0 }
        assertEquals(-20.0, trimmedLoudnessDb(powers)!!, 0.001)
    }

    @Test
    fun oneWindowIsEnough() {
        assertEquals(-20.0, trimmedLoudnessDb(listOf(0.01))!!, 0.001)
    }

    @Test
    fun boostsOnlyQuietSongs() {
        assertEquals(600, boostMillibels(-20.0))
        assertEquals(1000, boostMillibels(-40.0))
        assertEquals(0, boostMillibels(-14.2))
        assertEquals(0, boostMillibels(-8.0))
    }
}
