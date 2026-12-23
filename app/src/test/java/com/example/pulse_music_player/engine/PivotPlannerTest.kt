package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PivotPlannerTest {
    private val curve = listOf(EnergyPoint(0, 40), EnergyPoint(3_600_000, 80))

    @Test
    fun dropStartsOnTimeWithNoHolesInRandomPools() {
        val random = Random(7)
        repeat(500) { run ->
            val pool = List(random.nextInt(2, 60)) {
                Candidate(it + 1L, "a${random.nextInt(8)}", random.nextInt(101),
                    random.nextLong(60_000, 400_000))
            }
            val length = random.nextLong(5, 90) * 60_000
            val at = random.nextLong(0, length)
            val from = if (run % 3 == 0) random.nextLong(0, at + 1) else 0L
            val plan = planPivotEvent(pool, curve, length, at, minOf(at, 480_000), 75, null,
                run, 5, fromMs = from).tracks
            assertTrue(plan.any { it.startOffsetMs == at })
            var time = from
            for (item in plan) {
                assertEquals(time, item.startOffsetMs)
                assertTrue(item.durationMs > 0)
                time += item.durationMs
            }
            assertTrue(time <= length)
        }
    }

    @Test
    fun onlyTheFirstSongBeforeTheDropIsShortened() {
        val pool = (1L..20L).map { Candidate(it, null, (it * 5).toInt(), 200_000) }
        val plan = planPivotEvent(pool, curve, 1_800_000, 900_000, 480_000, 75, 3, 1).tracks
        val before = plan.takeWhile { it.startOffsetMs < 900_000 }
        assertTrue(before.drop(1).all { it.durationMs == 200_000L })
        assertEquals(3L, plan[before.size].trackId)
    }

    @Test
    fun shapedCurveReachesTheTopAtThePivot() {
        val shaped = curveWithPivot(curve, 1_800_000, 480_000, 75)
        assertEquals(100, energyAt(shaped, 1_800_000))
        assertEquals(75, energyAt(shaped, 1_799_000))
        assertEquals(energyAt(curve, 1_000_000), energyAt(shaped, 1_000_000))
    }
}
