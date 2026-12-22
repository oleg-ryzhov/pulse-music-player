package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.repo.EnergyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurveEditTest {
    private val hour = 3_600_000L
    private val minute = 60_000L
    private val twoHours = 2 * hour

    private fun p(offsetMs: Long, energy: Int) = EnergyPoint(offsetMs, energy)

    private val ramp = listOf(p(0, 40), p(twoHours, 80))

    @Test
    fun emptyCurveBecomesTheDefaultRamp() {
        assertEquals(listOf(p(0, 40), p(twoHours, 80)), normalizeCurve(emptyList(), twoHours))
    }

    @Test
    fun missingEndsAreAddedWithTheSameHeightAsBefore() {
        val curve = normalizeCurve(listOf(p(30 * minute, 60), p(90 * minute, 70)), twoHours)
        assertEquals(
            listOf(p(0, 60), p(30 * minute, 60), p(90 * minute, 70), p(twoHours, 70)),
            curve
        )
    }

    @Test
    fun aShortenedEventKeepsAnEndPointAtItsEnd() {
        val curve = normalizeCurve(listOf(p(0, 40), p(10 * minute, 50), p(100 * minute, 90)), hour)
        assertEquals(listOf(p(0, 40), p(10 * minute, 50), p(hour, 90)), curve)
    }

    @Test
    fun aSinglePointGetsBothEnds() {
        assertEquals(listOf(p(0, 55), p(hour, 55)), normalizeCurve(listOf(p(0, 55)), hour))
    }

    @Test
    fun addingSnapsToTheStepAndSelectsTheNewPoint() {
        val change = addPoint(ramp, 61 * minute + 20_000, 90, twoHours)
        assertNotNull(change)
        assertEquals(3, change!!.points.size)
        assertEquals(p(61 * minute, 90), change.points[1])
        assertEquals(1, change.selected)
    }

    @Test
    fun addingNextToAnExistingPointIsRefused() {
        assertNull(addPoint(ramp, 20_000, 90, twoHours))
        assertNull(addPoint(ramp, twoHours - 10_000, 90, twoHours))
    }

    @Test
    fun theCurveHoldsAtMostTwentyFourPoints() {
        var curve = ramp
        for (i in 1..30) {
            curve = addPoint(curve, i * 4 * minute, 50, twoHours)?.points ?: curve
        }
        assertEquals(MAX_CURVE_POINTS, curve.size)
        assertNull(addPoint(curve, 119 * minute, 50, twoHours))
    }

    @Test
    fun shortEventsUseFiveSecondSteps() {
        assertEquals(5_000L, curveStepMs(10 * minute))
        assertEquals(60_000L, curveStepMs(10 * minute + 1))
        assertEquals("5 s", curveStepLabel(5 * minute))
        assertEquals("1 min", curveStepLabel(hour))
        val change = addPoint(listOf(p(0, 40), p(5 * minute, 80)), 62_000, 70, 5 * minute)
        assertEquals(60_000L, change!!.points[1].offsetMs)
    }

    @Test
    fun onlyPointsBetweenTheEndsCanBeRemoved() {
        val curve = listOf(p(0, 40), p(hour, 70), p(twoHours, 80))
        assertTrue(canRemove(curve, 1))
        assertTrue(!canRemove(curve, 0))
        assertTrue(!canRemove(curve, 2))
        assertTrue(!canRemove(ramp, 1))
        assertNull(removePoint(curve, 0))
        val change = removePoint(curve, 1)
        assertEquals(ramp, change!!.points)
        assertEquals(0, change.selected)
    }

    @Test
    fun movingChangesEnergyAndTimeAndKeepsEnergyInRange() {
        val curve = listOf(p(0, 40), p(hour, 70), p(twoHours, 80))
        assertEquals(p(75 * minute, 20), movePoint(curve, 1, 75 * minute, 20, twoHours)[1])
        assertEquals(100, movePoint(curve, 1, hour, 250, twoHours)[1].energy)
        assertEquals(0, movePoint(curve, 1, hour, -5, twoHours)[1].energy)
    }

    @Test
    fun aMovedPointStaysBetweenItsNeighbours() {
        val curve = listOf(p(0, 40), p(30 * minute, 60), p(hour, 70), p(twoHours, 80))
        // Dragged far right: stops one step before the next point.
        assertEquals(59 * minute, movePoint(curve, 1, 100 * minute, 60, twoHours)[1].offsetMs)
        // Dragged far left: stops one step after the previous point.
        assertEquals(31 * minute, movePoint(curve, 2, 5 * minute, 70, twoHours)[2].offsetMs)
        // Negative positions behave the same.
        assertEquals(minute, movePoint(curve, 1, -10 * minute, 60, twoHours)[1].offsetMs)
    }

    @Test
    fun endPointsOnlyChangeHeight() {
        val moved = movePoint(ramp, 0, 30 * minute, 10, twoHours)
        assertEquals(p(0, 10), moved[0])
        val movedEnd = movePoint(ramp, 1, hour, 99, twoHours)
        assertEquals(p(twoHours, 99), movedEnd[1])
    }

    @Test
    fun movingNowhereGivesBackTheSameList() {
        val moved = movePoint(ramp, 0, 0, 40, twoHours)
        assertTrue(moved === ramp)
        assertTrue(movePoint(ramp, 5, 0, 40, twoHours) === ramp)
    }

    @Test
    fun twoPointsOneStepApartCannotMove() {
        val tight = listOf(p(0, 40), p(minute, 50), p(2 * minute, 60), p(twoHours, 80))
        assertEquals(minute, movePoint(tight, 1, 30 * minute, 50, twoHours)[1].offsetMs)
    }

    @Test
    fun pixelMappingRoundTrips() {
        val width = 300f
        val height = 200f
        assertEquals(150f, xForOffset(hour, twoHours, width), 0.001f)
        assertEquals(0f, yForEnergy(100, height), 0.001f)
        assertEquals(200f, yForEnergy(0, height), 0.001f)
        assertEquals(hour, offsetForX(150f, twoHours, width))
        assertEquals(50, energyForY(100f, height))
        assertEquals(0L, offsetForX(-20f, twoHours, width))
        assertEquals(twoHours, offsetForX(500f, twoHours, width))
        assertEquals(100, energyForY(-30f, height))
        assertEquals(0, energyForY(400f, height))
    }

    @Test
    fun emptyPlotDoesNotDivideByZero() {
        assertEquals(0L, offsetForX(10f, twoHours, 0f))
        assertEquals(0, energyForY(10f, 0f))
        assertEquals(0f, xForOffset(10, 0, 100f), 0.001f)
    }

    @Test
    fun touchFindsTheClosestPointWithinTheRadius() {
        val curve = listOf(p(0, 40), p(hour, 70), p(twoHours, 80))
        val width = 300f
        val height = 200f
        // The middle point is at x 150, y 60.
        assertEquals(1, nearestPoint(curve, twoHours, 160f, 70f, width, height, 30f))
        assertNull(nearestPoint(curve, twoHours, 220f, 150f, width, height, 30f))
        // Just outside the plot still finds the first point (x 0, y 120).
        assertEquals(0, nearestPoint(curve, twoHours, -10f, 120f, width, height, 30f))
        assertNull(nearestPoint(emptyList(), twoHours, 0f, 0f, width, height, 30f))
    }

    @Test
    fun offsetsAreShownAsClockText() {
        assertEquals("0:00", formatOffset(0))
        assertEquals("5:30", formatOffset(5 * minute + 30_000))
        assertEquals("1:00:00", formatOffset(hour))
        assertEquals("1:05:09", formatOffset(hour + 5 * minute + 9_000))
        assertEquals("0:00", formatOffset(-5))
    }

    @Test
    fun curveSurvivesBeingKeptAsText() {
        val curve = listOf(p(0, 40), p(90 * minute, 7), p(twoHours, 80))
        assertEquals(curve, decodeCurve(encodeCurve(curve)))
        assertEquals(emptyList<EnergyPoint>(), decodeCurve(""))
        assertEquals(listOf(p(5, 6)), decodeCurve("5:6;x:1;7;8:9:10;"))
    }
}
