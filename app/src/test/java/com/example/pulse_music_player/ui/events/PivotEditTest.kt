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

    private fun track(id: Long, energy: Int?, minutes: Long = 4) =
        PoolTrackInfo(id, energy, minutes * minute)

    // ---- default and parsing

    @Test
    fun defaultPivotIsThreeQuartersInWithTheUsualBuildUp() {
        val pivot = defaultPivot(7, twoHours)
        assertEquals(7L, pivot.eventId)
        assertEquals(90 * minute, pivot.atOffsetMs)
        assertEquals(8 * minute, pivot.buildUpMs)
        assertEquals(PivotStyle.HARD_DROP, pivot.style)
        assertNull(pivot.dropTrackId)
    }

    @Test
    fun defaultPivotIsAlwaysValidAndBuildUpFits() {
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

    @Test
    fun buildUpIsWholeMinutes() {
        assertEquals(8 * minute, parseBuildUp("8"))
        assertEquals(0L, parseBuildUp("0"))
        assertEquals(1440 * minute, parseBuildUp("1440"))
        assertNull(parseBuildUp(""))
        assertNull(parseBuildUp("1441"))
        assertNull(parseBuildUp("-1"))
        assertNull(parseBuildUp("8.5"))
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
        assertEquals("Enter a valid time.", pivotProblem(null, 8 * minute, twoHours))
        assertTrue(pivotProblem(twoHours, 0, twoHours)!!.contains("inside the event"))
        assertTrue(pivotProblem(-1, 0, twoHours)!!.contains("inside the event"))
        assertTrue(pivotProblem(hour, null, twoHours)!!.contains("build-up"))
        val tooLong = pivotProblem(5 * minute, 8 * minute, twoHours)!!
        assertTrue(tooLong.contains("8 min") && tooLong.contains("5 min"))
        assertNull(pivotProblem(8 * minute, 8 * minute, twoHours))
        assertNull(pivotProblem(0, 0, twoHours))
    }

    @Test
    fun problemCheckAgreesWithTheRepositoryRule() {
        val duration = 90 * minute
        for (at in listOf(-minute, 0L, minute, 8 * minute, 89 * minute, 90 * minute, 91 * minute)) {
            for (buildUp in listOf(0L, minute, 8 * minute, 89 * minute, 90 * minute)) {
                assertEquals(
                    "at $at build-up $buildUp",
                    isValidPivot(at, buildUp, duration),
                    pivotProblem(at, buildUp, duration) == null
                )
            }
        }
    }

    // ---- warnings

    @Test
    fun noPlaylistAndEmptyPlaylistAreWarnings() {
        assertEquals(1, pivotWarnings(false, null, 8 * minute, null).size)
        assertEquals(listOf("The playlist is empty."), pivotWarnings(true, emptyList(), 8 * minute, null))
        assertTrue(pivotWarnings(true, null, 8 * minute, null).isEmpty())
    }

    @Test
    fun aPoolWithEnoughHighEnergyTracksHasNoWarning() {
        // 8 minutes of 4-minute tracks: 2 for the build-up and 1 for the drop.
        val pool = listOf(track(1, 90), track(2, 85), track(3, 80), track(4, 30))
        assertTrue(pivotWarnings(true, pool, 8 * minute, null).isEmpty())
    }

    @Test
    fun tooFewHighEnergyTracksAreCountedAndExplained() {
        val pool = listOf(track(1, 90), track(2, 85), track(3, 70), track(4, null))
        val warnings = pivotWarnings(true, pool, 8 * minute, null)
        assertEquals(1, warnings.size)
        assertEquals(
            "Only 2 tracks have energy 80 or more; a 8 min build-up needs about 3.",
            warnings[0]
        )
        assertEquals(
            "Only 1 track has energy 80 or more; a 8 min build-up needs about 3.",
            pivotWarnings(true, listOf(track(1, 90), track(2, 10)), 8 * minute, null)[0]
        )
    }

    @Test
    fun aChosenDropTrackIsNotCountedForTheBuildUp() {
        val pool = listOf(track(1, 95), track(2, 85), track(3, 80))
        // Drop is track 1, so 2 are left for 2 build-up tracks.
        assertTrue(pivotWarnings(true, pool, 8 * minute, 1).isEmpty())
        // A 12 minute build-up needs 3 tracks, but only 2 are left.
        assertEquals(1, pivotWarnings(true, pool, 12 * minute, 1).size)
    }

    @Test
    fun noBuildUpNeedsNoHighEnergyTracks() {
        assertTrue(pivotWarnings(true, listOf(track(1, 10)), 0, null).isEmpty())
    }

    @Test
    fun aBadDropTrackIsWarnedAbout() {
        val pool = listOf(track(1, 95), track(2, 40), track(3, null), track(4, 90))
        assertEquals(
            listOf("The chosen drop track is not in this playlist."),
            pivotWarnings(true, pool, 0, 99)
        )
        assertTrue(pivotWarnings(true, pool, 0, 2)[0].startsWith("The drop track has energy 40."))
        assertTrue(pivotWarnings(true, pool, 0, 3)[0].contains("no energy set (counts as 50)"))
        assertTrue(pivotWarnings(true, pool, 0, 4).isEmpty())
    }

    @Test
    fun zeroLengthTracksDoNotBreakTheWarnings() {
        val pool = listOf(PoolTrackInfo(1, 90, 0))
        assertTrue(pivotWarnings(true, pool, 8 * minute, null).isEmpty())
    }

    // ---- summary and storage

    @Test
    fun summaryNamesEverythingOnOneLine() {
        val pivot = Pivot(1, 90 * minute, 8 * minute, PivotStyle.SMOOTH_RISE, 5, null)
        assertEquals(
            "00:30 (1:30:00 after the start) · build-up 8 min · Smooth rise · drop track: Roar",
            pivotSummary(pivot, "00:30", "Roar")
        )
        assertEquals(
            "1:30:00 after the start · no build-up · Hard drop · drop track chosen automatically",
            pivotSummary(Pivot(1, 90 * minute, 0), null, null)
        )
        assertTrue(pivotSummary(pivot, null, null).endsWith("drop track: chosen track"))
    }

    @Test
    fun everyStyleHasALabel() {
        assertEquals(setOf("Hard drop", "Smooth rise", "Countdown"), PivotStyle.entries.map { pivotStyleLabel(it) }.toSet())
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
