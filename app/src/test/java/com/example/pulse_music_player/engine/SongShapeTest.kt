package com.example.pulse_music_player.engine

import com.example.pulse_music_player.engine.graph.SongMeasures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongShapeTest {
    /** One loudness value in dB for every second. */
    private fun measures(vararg parts: Pair<Int, Int>): SongMeasures {
        val levels = parts.flatMap { (seconds, db) -> List(seconds) { ((db + 60) * 255 / 60).toByte() } }
        val flat = ByteArray(levels.size) { 100 }
        return SongMeasures(1000, levels.toByteArray(), flat, flat)
    }

    @Test
    fun silenceAtBothEndsIsLeftOut() {
        val shape = songShape(measures(3 to -60, 100 to -12, 5 to -60), null, 108_000)!!
        assertEquals(3_000L, shape.startMs)
        assertEquals(103_000L, shape.endMs)
        assertEquals(-12.0, shape.loudnessDb, 0.5)
        assertEquals(108, shape.energy.size)
    }

    @Test
    fun aLongFadeCountsAsTheEndButOnlyForTwentySeconds() {
        assertEquals(100_000L, songShape(measures(100 to -12, 15 to -40), null, 115_000)!!.endMs)
        assertEquals(130_000L, songShape(measures(100 to -12, 50 to -40), null, 150_000)!!.endMs)
    }

    @Test
    fun aVeryLongSongGoesOnAfterThePartThatWasMeasured() {
        assertEquals(3_600_000L, songShape(measures(1800 to -12), null, 3_600_000)!!.endMs)
        // Here the length in the file is simply wrong.
        assertEquals(1_000_000L, songShape(measures(1000 to -12), null, 3_600_000)!!.endMs)
    }

    @Test
    fun theEnergyOfAPartIsItsAverage() {
        val shape = SongShape(1000, intArrayOf(10, 20, 60, 80), 0, 9_000, -14.0)
        assertEquals(15, shape.energyBetween(0, 2_000))
        assertEquals(70, shape.energyBetween(2_000, 9_000))
        assertNull(shape.energyBetween(5_000, 9_000))
    }

    @Test
    fun aSilentSongHasNoShape() {
        assertNull(songShape(measures(100 to -60), null, 100_000))
        assertNull(songShape(measures(), null, 0))
    }

    @Test
    fun theUsersEnergyMovesTheGraph() {
        val song = measures(50 to -30, 50 to -10)
        assertEquals(80.0, songShape(song, 80, 100_000)!!.energy.average(), 5.0)
    }
}
