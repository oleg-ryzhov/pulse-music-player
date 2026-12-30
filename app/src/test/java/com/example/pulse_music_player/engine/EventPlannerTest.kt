package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EventPlannerTest {
    private val minute = 60_000L
    private val flat = listOf(EnergyPoint(0, 50))

    private fun track(id: Long, energy: Int?, artist: String? = null, durationMs: Long = 3 * minute) =
        Candidate(id, artist, energy, durationMs)

    private fun plan(pool: List<Candidate>, curve: List<EnergyPoint>, durationMs: Long, seed: Int) =
        planEvent(PlanRequest(pool, curve, durationMs, seed))

    @Test
    fun emptyPoolWarns() {
        val plan = plan(emptyList(), flat, 10 * minute, 1)
        assertTrue(plan.tracks.isEmpty())
        assertEquals(listOf(PlanWarning.NoTracks), plan.warnings)
    }

    @Test
    fun fillsTheEventAndCutsTheLastTrack() {
        val pool = (1L..10L).map { track(it, 50) }
        val plan = plan(pool, flat, 10 * minute, 1)

        assertEquals(listOf(0L, 3 * minute, 6 * minute, 9 * minute), plan.tracks.map { it.startOffsetMs })
        assertEquals(minute, plan.tracks.last().durationMs)
        assertTrue(plan.warnings.isEmpty())
    }

    @Test
    fun doesNotAddATrackForTheLastFewSeconds() {
        val pool = (1L..5L).map { track(it, 50) }
        val plan = plan(pool, flat, 6 * minute + PLAN_TOLERANCE_MS, 1)

        assertEquals(2, plan.tracks.size)
        assertTrue(plan.warnings.isEmpty())
    }

    @Test
    fun followsARisingCurve() {
        val pool = listOf(track(1, 90), track(2, 30), track(3, 60))
        val curve = listOf(EnergyPoint(0, 30), EnergyPoint(6 * minute, 90))
        val plan = plan(pool, curve, 9 * minute, 1)

        assertEquals(listOf(2L, 3L, 1L), plan.tracks.map { it.trackId })
    }

    @Test
    fun smallPoolWarnsAndNeverRepeatsATrack() {
        val pool = listOf(track(1, 50), track(2, 50), track(2, 50))
        val plan = plan(pool, flat, 30 * minute, 1)

        assertEquals(setOf(1L, 2L), plan.tracks.map { it.trackId }.toSet())
        assertEquals(2, plan.tracks.size)
        assertEquals(listOf(PlanWarning.PoolTooSmall(6 * minute, 30 * minute)), plan.warnings)
    }

    @Test
    fun startsLaterWhenALittleMusicIsMissing() {
        val pool = listOf(track(1, 50), track(2, 50))
        val plan = plan(pool, flat, 6 * minute + 30_000, 1)

        assertEquals(listOf(30_000L, 3 * minute + 30_000), plan.tracks.map { it.startOffsetMs })
        assertEquals(listOf(PlanWarning.StartsLate(30_000)), plan.warnings)
        // With more missing, it starts on time and ends early.
        assertEquals(5 * minute, plan(pool, flat, 11 * minute, 1).tracks.first().startOffsetMs)
        assertEquals(0L, plan(pool, flat, 11 * minute + 1_000, 1).tracks.first().startOffsetMs)
    }

    @Test
    fun theRestOfARunningEventNeverWaits() {
        val plan = planEvent(
            PlanRequest(listOf(track(1, 50)), flat, 5 * minute, 1, fromMs = 2 * minute - 20_000)
        )
        assertEquals(2 * minute - 20_000, plan.tracks.first().startOffsetMs)
    }

    @Test
    fun keepsArtistsApart() {
        val pool = listOf(track(1, 50, "A"), track(2, 50, "A"), track(3, 90, "B"), track(4, 10, "C"))
        val plan = plan(pool, flat, 9 * minute, 1)
        val artists = plan.tracks.map { planned -> pool.first { it.trackId == planned.trackId }.artist }

        assertTrue(artists.zipWithNext().none { (a, b) -> a == b })
        assertTrue(plan.warnings.isEmpty())
    }

    @Test
    fun countsArtistRepeatsWhenThereIsNoChoice() {
        val pool = (1L..3L).map { track(it, 50, "A") }
        val plan = plan(pool, flat, 9 * minute, 1)

        assertEquals(listOf(PlanWarning.ArtistRepeats(2)), plan.warnings)
    }

    @Test
    fun sameSeedGivesTheSamePlanAndOtherSeedsDiffer() {
        val pool = (1L..20L).map { track(it, 50) }
        val first = plan(pool, flat, 30 * minute, 7)

        assertEquals(first, plan(pool.reversed(), flat, 30 * minute, 7))
        assertTrue((8..12).any { plan(pool, flat, 30 * minute, it) != first })
    }

    @Test
    fun randomPoolsAlwaysGiveASoundPlan() {
        repeat(200) { round ->
            val random = Random(round)
            val pool = (1L..random.nextLong(1, 60)).map {
                track(
                    id = it,
                    energy = if (random.nextBoolean()) random.nextInt(101) else null,
                    artist = "artist ${random.nextInt(8)}",
                    durationMs = random.nextLong(30_000, 7 * minute)
                )
            }
            val duration = random.nextLong(minute, 120 * minute)
            val plan = plan(pool, flat, duration, round)

            // The event may start late, but only when every song is needed.
            var time = plan.tracks.first().startOffsetMs
            assertTrue(time in 0..LATEST_START_MS)
            if (time > 0) assertEquals(pool.size, plan.tracks.size)
            for (planned in plan.tracks) {
                assertEquals(time, planned.startOffsetMs)
                time += planned.durationMs
            }
            assertTrue(time <= duration)
            assertEquals(plan.tracks.size, plan.tracks.map { it.trackId }.toSet().size)
            if (duration - time > PLAN_TOLERANCE_MS) {
                assertEquals(pool.size, plan.tracks.size)
                assertTrue(plan.warnings.any { it is PlanWarning.PoolTooSmall })
            }
        }
    }
}
