package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.repo.isValidPivot
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PivotEditTest {
    private val minute = 60_000L
    private val hour = 3_600_000L
    private val twoHours = 2 * hour
    private val cyprus = ZoneId.of("Europe/Nicosia")

    private fun at(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // ---- default and parsing

    @Test
    fun defaultPivotIsThreeQuartersIn() {
        val pivot = defaultPivot(7, twoHours)
        assertEquals(7L, pivot.eventId)
        assertEquals(90 * minute, pivot.atOffsetMs)
        assertEquals(0L, pivot.buildUpMs)
        assertEquals(PivotStyle.HARD_DROP, pivot.style)
        assertNull(pivot.dropTrackId)
    }

    @Test
    fun defaultPivotIsAlwaysValid() {
        for (minutes in listOf(1L, 2L, 5L, 10L, 11L, 45L, 60L, 600L, 1440L)) {
            val duration = minutes * minute
            val pivot = defaultPivot(1, duration)
            assertTrue("duration $minutes min", isValidPivot(pivot.atOffsetMs, pivot.buildUpMs, duration))
        }
    }

    @Test
    fun offsetFieldsAreParsedAndChecked() {
        assertEquals(90 * minute, parsePivotOffset("1", "30"))
        assertEquals(0L, parsePivotOffset("", ""))
        assertEquals(5 * minute, parsePivotOffset("", "5"))
        assertEquals(24 * hour, parsePivotOffset("24", "0"))
        assertNull(parsePivotOffset("1", "60"))
        assertNull(parsePivotOffset("25", "0"))
        assertNull(parsePivotOffset("x", "0"))
        assertNull(parsePivotOffset("-1", "0"))
    }

    @Test
    fun clockFieldsNeedAnHour() {
        assertEquals(23 to 15, parseClock("23", "15"))
        assertEquals(0 to 0, parseClock("0", ""))
        assertNull(parseClock("", "30"))
        assertNull(parseClock("24", "0"))
        assertNull(parseClock("12", "60"))
    }

    // ---- clock time

    @Test
    fun clockTimeAfterMidnightIsTheNextDay() {
        val start = at(cyprus, 2026, 12, 31, 23, 0)
        assertEquals(0L, pivotOffsetFromClock(start, 23, 0, cyprus))
        assertEquals(hour, pivotOffsetFromClock(start, 0, 0, cyprus))
        assertEquals(90 * minute, pivotOffsetFromClock(start, 0, 30, cyprus))
        assertEquals(23 * hour + 59 * minute, pivotOffsetFromClock(start, 22, 59, cyprus))
    }

    @Test
    fun clockTimeIgnoresSecondsInTheStart() {
        val start = at(cyprus, 2026, 12, 31, 23, 0) + 40_000
        assertEquals(0L, pivotOffsetFromClock(start, 23, 0, cyprus))
        assertEquals(hour - 40_000, pivotOffsetFromClock(start, 0, 0, cyprus))
    }

    @Test
    fun clockTimeCountsRealHoursAcrossAClockChange() {
        // Cyprus moves the clock forward at 03:00 on 2026-03-29, so 23:00 to 05:00 is 5 hours.
        val start = at(cyprus, 2026, 3, 28, 23, 0)
        assertEquals(5 * hour, pivotOffsetFromClock(start, 5, 0, cyprus))
        assertEquals(5 to 0, clockOfOffset(start, 5 * hour, cyprus))
    }

    @Test
    fun clockOfOffsetGivesTheWallClock() {
        val start = at(cyprus, 2026, 12, 31, 23, 0)
        assertEquals(23 to 0, clockOfOffset(start, 0, cyprus))
        assertEquals(0 to 30, clockOfOffset(start, 90 * minute, cyprus))
    }

    // ---- validation

    @Test
    fun problemsAreNamedInWords() {
        assertEquals("Enter a valid time.", pivotProblem(null, twoHours))
        assertTrue(pivotProblem(twoHours, twoHours)!!.contains("inside the event"))
        assertTrue(pivotProblem(-1, twoHours)!!.contains("inside the event"))
        assertNull(pivotProblem(8 * minute, twoHours))
        assertNull(pivotProblem(0, twoHours))
    }

    @Test
    fun problemCheckAgreesWithTheRepositoryRule() {
        val duration = 90 * minute
        for (at in listOf(-minute, 0L, minute, 8 * minute, 89 * minute, 90 * minute, 91 * minute)) {
            assertEquals("at $at", isValidPivot(at, 0, duration), pivotProblem(at, duration) == null)
        }
    }

    @Test
    fun aDraggedPivotCanAlwaysBeSaved() {
        val old = Pivot(1, 90 * minute, 8 * minute)
        for (to in listOf(-minute, 0L, 3 * minute, 60 * minute, 200 * minute)) {
            val moved = movePivot(old, to, twoHours)
            assertTrue("to $to", isValidPivot(moved.atOffsetMs, moved.buildUpMs, twoHours))
        }
        assertEquals(60 * minute, movePivot(old, 60 * minute, twoHours).atOffsetMs)
        assertEquals(59 * minute, movePivot(old, 2 * hour, hour).atOffsetMs)
    }

    // ---- warnings

    @Test
    fun noPlaylistAndEmptyPlaylistAreWarnings() {
        assertEquals(1, pivotWarnings(false, null, null).size)
        assertEquals(listOf("The playlist is empty."), pivotWarnings(true, emptyList(), null))
        assertTrue(pivotWarnings(true, null, null).isEmpty())
    }

    @Test
    fun aPivotNeedsASongWithABigMoment() {
        val with = PoolTrackInfo(1, true)
        val without = PoolTrackInfo(2, false)
        assertTrue(pivotWarnings(true, listOf(with, without), null).isEmpty())
        assertTrue(pivotWarnings(true, listOf(with, without), 1).isEmpty())
        assertTrue(pivotWarnings(true, listOf(without), null)[0].startsWith("No song in this playlist"))
        assertTrue(pivotWarnings(true, listOf(with, without), 2)[0].contains("no big moment"))
        assertEquals(
            listOf("The chosen song is not in this playlist."),
            pivotWarnings(true, listOf(with, without), 99)
        )
    }

    // ---- summary and storage

    @Test
    fun summaryNamesEverythingOnOneLine() {
        val pivot = Pivot(1, 90 * minute, 8 * minute, PivotStyle.SMOOTH_RISE, 5, null)
        assertEquals(
            "00:30 (1:30:00 after the start) · Pivot song: Roar", pivotSummary(pivot, "00:30", "Roar")
        )
        assertEquals(
            "1:30:00 after the start · Pivot song chosen automatically",
            pivotSummary(Pivot(1, 90 * minute, 0), null, null)
        )
        assertTrue(pivotSummary(pivot, null, null).endsWith("Pivot song: chosen song"))
    }

    @Test
    fun pivotSurvivesBeingKeptAsText() {
        val full = Pivot(3, 5_400_000, 480_000, PivotStyle.COUNTDOWN, 42, 31_000)
        assertEquals(full, decodePivot(encodePivot(full), 3))
        val plain = Pivot(3, 5_400_000)
        assertEquals(plain, decodePivot(encodePivot(plain), 3))
    }

    @Test
    fun unreadableTextGivesNoPivot() {
        assertNull(decodePivot("", 1))
        assertNull(decodePivot("1;2;HARD_DROP;-", 1))
        assertNull(decodePivot("x;2;HARD_DROP;-;-", 1))
        assertNull(decodePivot("1;2;NOPE;-;-", 1))
        assertNull(decodePivot("1;2;HARD_DROP;abc;-", 1))
        assertFalse(decodePivot("1;2;HARD_DROP;-;-", 1) == null)
    }
}
