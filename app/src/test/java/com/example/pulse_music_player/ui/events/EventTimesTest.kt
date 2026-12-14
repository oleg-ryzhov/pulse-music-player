package com.example.pulse_music_player.ui.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class EventTimesTest {
    private val cyprus = ZoneId.of("Asia/Nicosia")

    private fun local(year: Int, month: Int, day: Int, hour: Int, minute: Int, zone: ZoneId) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun utcDay(year: Int, month: Int, day: Int) =
        local(year, month, day, 0, 0, ZoneOffset.UTC)

    @Test
    fun pickedDateKeepsTheTimeOfDay() {
        val before = local(2026, 12, 20, 23, 30, cyprus)
        assertEquals(
            local(2026, 12, 31, 23, 30, cyprus),
            startOnDate(utcDay(2026, 12, 31), before, cyprus)
        )
    }

    @Test
    fun firstPickedDateGetsTheDefaultTime() {
        assertEquals(
            local(2026, 12, 31, 20, 0, cyprus),
            startOnDate(utcDay(2026, 12, 31), null, cyprus)
        )
    }

    @Test
    fun dateStaysTheSameWestOfGreenwich() {
        val zone = ZoneId.of("America/New_York")
        assertEquals(local(2026, 12, 31, 20, 0, zone), startOnDate(utcDay(2026, 12, 31), null, zone))
    }

    @Test
    fun timeChangeKeepsTheDay() {
        val start = local(2026, 12, 31, 20, 0, cyprus)
        assertEquals(local(2026, 12, 31, 0, 15, cyprus), startAtTime(start, 0, 15, cyprus))
    }

    @Test
    fun pickerShowsTheLocalDay() {
        // 00:30 on 1 January in Cyprus is still 31 December in UTC.
        val start = local(2027, 1, 1, 0, 30, cyprus)
        assertEquals(utcDay(2027, 1, 1), pickerDate(start, cyprus))
    }

    @Test
    fun parsesTheLength() {
        assertEquals(9_000_000L, parseEventLength("2", "30"))
        assertEquals(60_000L, parseEventLength("", "1"))
        assertEquals(86_400_000L, parseEventLength("24", ""))
        assertNull(parseEventLength("", ""))
        assertNull(parseEventLength("24", "1"))
        assertNull(parseEventLength("1", "60"))
        assertNull(parseEventLength("x", "0"))
    }

    @Test
    fun formatsTheStartInBothClockStyles() {
        val start = local(2026, 12, 31, 23, 0, cyprus)
        assertEquals("Dec 31, 2026, 23:00", formatEventStart(start, cyprus, true, Locale.US))
        assertEquals("Dec 31, 2026, 11:00 PM", formatEventStart(start, cyprus, false, Locale.US))
    }

    @Test
    fun formatsTheLength() {
        assertEquals("45 min", formatEventLength(45 * 60_000L))
        assertEquals("2 h", formatEventLength(120 * 60_000L))
        assertEquals("2 h 5 min", formatEventLength(125 * 60_000L))
    }
}
