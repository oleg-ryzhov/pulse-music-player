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
        val shape = songShape(measures(3 to -60, 100 to -12, 5 to -60), null)!!
        assertEquals(3_000L, shape.startMs)
        assertEquals(103_000L, shape.endMs)
        assertEquals(-12.0, shape.loudnessDb, 0.5)
        assertEquals(108, shape.energy.size)
    }

    @Test
    fun aLongFadeCountsAsTheEndButOnlyForTwentySeconds() {
        assertEquals(100_000L, songShape(measures(100 to -12, 15 to -40), null)!!.endMs)
        assertEquals(130_000L, songShape(measures(100 to -12, 50 to -40), null)!!.endMs)
    }

    @Test
    fun aSilentSongHasNoShape() {
        assertNull(songShape(measures(100 to -60), null))
        assertNull(songShape(measures(), null))
    }

    @Test
    fun theUsersEnergyMovesTheGraph() {
        val song = measures(50 to -30, 50 to -10)
        assertEquals(80.0, songShape(song, 80)!!.energy.average(), 5.0)
    }
}
