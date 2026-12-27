package com.example.pulse_music_player.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MixTextTest {
    @Test
    fun sizeIsInMegabytesWithOneDecimal() {
        assertEquals("23.6 MB", sizeText(23_600_000))
        assertEquals("0.0 MB", sizeText(0))
    }

    @Test
    fun resultLineHasLengthSizeAndWorkTime() {
        assertEquals(
            "12:34 long, 23.6 MB, made in 0:41 (checking 0:15, mixing 0:26)",
            resultLine(754_000, 23_600_000, 15_000, 41_000)
        )
        assertEquals(
            "1:02:03 long, 119.1 MB, made in 3:05 (checking 1:05, mixing 2:00)",
            resultLine(3_723_000, 119_100_000, 65_000, 185_000)
        )
    }

    @Test
    fun estimateScalesToThreeHours() {
        // A tenth of an hour, so everything is thirty times as much.
        assertEquals(
            "A 3-hour mix would take about 10 min and 345 MB",
            eventEstimate(360_000, 11_500_000, 19_500)
        )
    }

    @Test
    fun estimateNeverSaysZeroMinutes() {
        assertEquals(
            "A 3-hour mix would take about 1 min and 300 MB",
            eventEstimate(360_000, 10_000_000, 0)
        )
    }

    @Test
    fun noEstimateWithoutALength() {
        assertNull(eventEstimate(0, 1_000, 1_000))
    }

    @Test
    fun failureSaysWhatWentWrong() {
        assertEquals("Pulse can't read \"X\". Choose another song.", mixFailureText("X", false))
        assertEquals("Not enough free space on the phone.", mixFailureText(null, true))
        assertEquals(
            "The mix could not be made. You can share the error log in Settings.",
            mixFailureText(null, false)
        )
    }

    @Test
    fun listeningStartsTenSecondsBeforeTheJoin() {
        assertEquals(50_000L, listenFrom(60_000))
        assertEquals(0L, listenFrom(4_000))
    }
}
