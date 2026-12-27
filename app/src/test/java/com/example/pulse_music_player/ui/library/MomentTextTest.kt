package com.example.pulse_music_player.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MomentTextTest {
    @Test
    fun readsSecondsMinutesAndHours() {
        assertEquals(185_000L, parseMoment("3:05"))
        assertEquals(3_723_000L, parseMoment("1:02:03"))
        assertEquals(75_000L, parseMoment("75"))
        assertEquals(4_500_000L, parseMoment("75:00"))
        assertEquals(0L, parseMoment("0"))
        assertEquals(185_000L, parseMoment("  3:05 "))
        // On the way to "3:05".
        assertEquals(180_000L, parseMoment("3:0"))
    }

    @Test
    fun refusesWhatIsNotATime() {
        val bad = listOf(
            "", "  ", "a", "3:a", "-5", "+5", "3:-5", "3:60", "1:60:00", "1:00:60",
            "3:", ":05", "1:2:3:4", "3 :05", "1.5", "99999999999"
        )
        for (text in bad) assertNull(text, parseMoment(text))
    }

    @Test
    fun readsWhatFormatDurationWrites() {
        for (ms in listOf(0L, 9_000L, 65_000L, 599_000L, 3_600_000L, 3_723_000L, 36_000_000L)) {
            assertEquals(ms, parseMoment(formatDuration(ms)))
        }
    }
}
