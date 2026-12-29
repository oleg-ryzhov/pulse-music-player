package com.example.pulse_music_player.engine.graph

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongEnergyTest {
    /** Every pair is a number of seconds and how strong they are, from 0 to 255. */
    private fun song(vararg parts: Pair<Int, Int>): SongMeasures {
        val levels = parts.flatMap { (seconds, level) -> List(seconds) { level } }
        // Loudness between -40 dB and -10 dB.
        val loudness = ByteArray(levels.size) { (85 + levels[it] / 2).toByte() }
        val rest = ByteArray(levels.size) { (levels[it] / 2).toByte() }
        return SongMeasures(GRAPH_STEP_MS, loudness, rest, rest)
    }

    @Test
    fun theLastBigRiseWinsOverAnEarlierSmallerOne() {
        // A quiet start, a chorus, quiet again, then the big part.
        val measures = song(60 to 40, 30 to 130, 60 to 60, 70 to 230, 10 to 20)
        assertEquals(150_000L, suggestMomentMs(measures))
        val graph = energyGraph(measures)
        assertTrue(graph[30] < graph[75] && graph[75] < graph[180])
    }

    @Test
    fun aShortHitIsNotTheMoment() {
        assertEquals(103_000L, suggestMomentMs(song(60 to 40, 3 to 255, 40 to 40, 60 to 220)))
    }

    /** Like Dream On: strong from 2:45, with one hard hit at 3:10 that is no rise. */
    @Test
    fun aHitInsideTheStrongPartIsSuggestedToo() {
        val moments = suggestMomentsMs(
            song(70 to 90, 20 to 170, 75 to 100, 25 to 200, 1 to 255, 60 to 200, 15 to 20)
        )
        assertEquals(165_000L, moments[0])
        assertEquals(190_000L, moments[1])
        assertTrue(moments.size <= MOST_MOMENTS)
    }

    @Test
    fun suggestionsAreFewAndFarApart() {
        val random = Random(5)
        repeat(300) {
            val parts = Array(random.nextInt(1, 12)) {
                random.nextInt(1, 60) to random.nextInt(0, 256)
            }
            val moments = suggestMomentsMs(song(*parts))
            assertTrue(moments.size <= MOST_MOMENTS)
            for (i in moments.indices) for (j in 0 until i) {
                assertTrue("$moments", abs(moments[i] - moments[j]) >= 15_000)
            }
        }
    }

    @Test
    fun songsWithoutAClearMomentHaveNone() {
        assertNull(suggestMomentMs(song(200 to 150)))
        // The beginning of the song, and a song that only gets quieter.
        assertNull(suggestMomentMs(song(4 to 0, 100 to 200)))
        assertNull(suggestMomentMs(song(60 to 230, 60 to 120, 60 to 20)))
        assertNull(suggestMomentMs(song(15 to 100)))
        assertNull(suggestMomentMs(song()))
    }

    @Test
    fun energyStaysInRange() {
        assertTrue(energyGraph(song(30 to 0, 30 to 255)).all { it in 0..100 })
        val silent = SongMeasures(GRAPH_STEP_MS, ByteArray(9), ByteArray(9), ByteArray(9))
        assertArrayEquals(IntArray(9), energyGraph(silent))
        assertEquals(0, energyGraph(song()).size)
        assertNull(averageEnergy(IntArray(0)))
    }

    @Test
    fun aManualEnergyMovesTheWholeGraph() {
        val graph = intArrayOf(20, 40, 60)
        assertArrayEquals(intArrayOf(30, 50, 70), movedTo(graph, 50))
        assertArrayEquals(intArrayOf(70, 90, 100), movedTo(graph, 90))
        assertEquals(0, movedTo(IntArray(0), 50).size)
    }
}
