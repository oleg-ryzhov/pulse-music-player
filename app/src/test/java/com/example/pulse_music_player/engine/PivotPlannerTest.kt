package com.example.pulse_music_player.engine

import com.example.pulse_music_player.data.repo.EnergyPoint
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINUTE = 60_000L
private const val OVERLAP = 6_000L

class PivotPlannerTest {
    private val flat = listOf(EnergyPoint(0, 50))

    /** A song with one energy value per second. */
    private fun song(
        id: Long, energy: IntArray, moment: Long? = null, artist: String? = null,
        start: Long = 0, end: Long = energy.size * 1000L
    ) = Candidate(
        id, artist, energy.average().toInt(), energy.size * 1000L, moment,
        SongShape(1000, energy, start, end, -14.0)
    )

    private fun flatSong(id: Long, energy: Int, seconds: Int = 200) =
        song(id, IntArray(seconds) { energy })

    /** When a place in the song is heard. */
    private fun PlannedTrack.heardAt(songMs: Long) = startOffsetMs + songMs - songStartMs

    private fun randomPool(random: Random, moments: Boolean = true) = List(random.nextInt(2, 60)) {
        val seconds = random.nextInt(60, 420)
        val start = random.nextInt(0, 4) * 1000L
        val end = (seconds - random.nextInt(0, 15)) * 1000L
        val level = random.nextInt(20, 80)
        song(
            it + 1L, IntArray(seconds) { (level + random.nextInt(-20, 21)) },
            if (moments && random.nextInt(4) > 0) random.nextLong(start, end) / 1000 * 1000 else null,
            "a${random.nextInt(8)}", start, end
        )
    }

    /** Every plan has to pass this, whatever it was made from. */
    private fun assertSound(plan: Plan, pool: List<Candidate>, from: Long, until: Long, info: String) {
        // Only the start of a whole event may be late.
        var time = if (from == 0L) plan.tracks.firstOrNull()?.startOffsetMs ?: 0 else from
        assertTrue(info, time - from in 0..LATEST_START_MS)
        var under = 0L
        for ((index, item) in plan.tracks.withIndex()) {
            val song = pool.first { it.trackId == item.trackId }
            assertEquals(info, time, item.startOffsetMs)
            assertTrue(info, item.durationMs > 0 && item.songStartMs >= 0)
            assertTrue(info, item.overlapMs in 0..minOf(OVERLAP, item.durationMs / 2))
            under = plan.tracks.getOrNull(index + 1)?.overlapMs ?: 0
            assertTrue(info, item.songStartMs + item.durationMs + under <= song.durationMs)
            time += item.durationMs
        }
        assertTrue(info, time <= until)
    }

    @Test
    fun aLateStartDoesNotMoveThePivot() {
        // 20 seconds are missing before the Pivot song, and there is no other song.
        val pool = listOf(
            flatSong(1, 50), song(2, IntArray(200) { 50 }, moment = 100_000)
        )
        val plan = planEvent(PlanRequest(pool, flat, 420_000, 1, PivotAim(320_000, 2)))

        assertEquals(listOf(1L, 2L), plan.tracks.map { it.trackId })
        assertEquals(20_000L, plan.tracks.first().startOffsetMs)
        assertEquals(320_000L, plan.tracks.last().heardAt(100_000))
        assertEquals(listOf(PlanWarning.StartsLate(20_000)), plan.warnings)
    }

    @Test
    fun waitsNoLongerThanMusicIsMissing() {
        // One minute is missing. Five songs leave 150 s before the Pivot song, and more are left.
        val pool = listOf(song(2, IntArray(200) { 50 }, moment = 100_000)) +
            (3L..11L).map { flatSong(it, 50) }
        val plan = planEvent(PlanRequest(pool, flat, 2_060_000, 1, PivotAim(1_250_000, 2)))

        assertTrue(plan.tracks.first().startOffsetMs <= 60_000)
    }

    @Test
    fun everyMomentIsOnThePivotOrThereIsAWarning() {
        val random = Random(7)
        repeat(400) { run ->
            val pool = randomPool(random)
            val length = random.nextLong(5, 200) * MINUTE
            val at = random.nextLong(0, length)
            val from = if (run % 3 == 0) random.nextLong(0, at + 1) else 0L
            val chosen = if (run % 2 == 0) pool.random(random).trackId else null
            val plan = planEvent(
                PlanRequest(
                    pool, listOf(EnergyPoint(0, 40), EnergyPoint(length, 80)), length, run,
                    PivotAim(at, chosen), tolerance = 5, overlapMs = OVERLAP, fromMs = from
                )
            )
            val info = "run $run"
            assertSound(plan, pool, from, length, info)
            val item = plan.tracks.first { at in it.startOffsetMs until it.startOffsetMs + it.durationMs }
            if (chosen != null) assertEquals(info, chosen, item.trackId)
            val moment = pool.first { it.trackId == item.trackId }.momentMs
            if (moment == null) {
                assertTrue(info, PlanWarning.PivotWithoutMoment(item.trackId) in plan.warnings)
                assertEquals("$info from $from at $at chosen $chosen ${pool.first { it.trackId == item.trackId }} ${plan.tracks}", at, item.startOffsetMs)
            } else {
                assertTrue(info, abs(item.heardAt(moment) - at) <= PIVOT_TOLERANCE_MS)
                assertTrue(info, plan.warnings.none { it is PlanWarning.PivotMissed })
            }
        }
    }

    @Test
    fun placedSongsKeepTheirTimeOrThereIsAWarning() {
        val random = Random(11)
        repeat(300) { run ->
            val pool = randomPool(random)
            val length = random.nextLong(20, 200) * MINUTE
            val at = random.nextLong(0, length)
            val placed = List(random.nextInt(1, 5)) {
                Placement(pool.random(random).trackId, random.nextLong(0, length))
            }
            val plan = planEvent(
                PlanRequest(
                    pool, flat, length, run, PivotAim(at, null), placed,
                    overlapMs = OVERLAP
                )
            )
            assertSound(plan, pool, 0, length, "run $run")
            for (place in placed) {
                assertTrue(
                    "run $run $place",
                    plan.tracks.any { it.trackId == place.trackId && it.startOffsetMs == place.atMs } ||
                        PlanWarning.PlacedLeftOut(place.trackId) in plan.warnings
                )
            }
        }
    }

    @Test
    fun aSongCanBeKeptRightAfterAPivotSongThatEndsSoon() {
        val at = 20 * MINUTE
        for (left in listOf(5, 20, 26, 33, 60)) {
            // The Pivot song goes on for [left] seconds after its big moment.
            val main = song(100, IntArray(200) { 60 }, moment = (200L - left) * 1000)
            val pool = (1L..20L).map { flatSong(it, 50) } + main
            fun plan(placed: List<Placement>) = planEvent(
                PlanRequest(
                    pool, flat, 40 * MINUTE, 3, PivotAim(at, 100), placed, overlapMs = OVERLAP
                )
            )
            val first = plan(emptyList()).tracks
            val next = first[first.indexOfFirst { it.trackId == 100L } + 1]
            val kept = Placement(next.trackId, next.startOffsetMs)
            assertTrue("$left s", plan(listOf(kept)).tracks.any {
                it.trackId == kept.trackId && it.startOffsetMs == kept.atMs
            })
            for (later in 0..60) {
                val tracks = plan(listOf(Placement(1, at + later * 1000))).tracks
                val item = tracks.first { it.trackId == 100L }
                // Nothing may be planned after the end of the song: that would be silence.
                assertTrue("$left s, $later s", item.songStartMs + item.durationMs <= 200_000)
            }
        }
    }

    @Test
    fun aSongCutShortByAnotherPlacedSongIsReported() {
        val pool = (1L..20L).map { flatSong(it, 50) }
        val plan = planEvent(
            PlanRequest(
                pool, flat, 30 * MINUTE, 1, overlapMs = OVERLAP,
                placed = listOf(Placement(1, 600_000), Placement(2, 700_000))
            )
        )
        // It is heard for 100 seconds and 6 more under the next one, of 200.
        assertEquals(listOf(PlanWarning.PlacedCut(1, 94_000)), plan.warnings)
    }

    @Test
    fun songsAreCutWhereTheyAreQuiet() {
        // Every song is loud, with one quiet place that is different in each.
        val pool = (1L..20L).map { id ->
            val quiet = 110 + (id * 7 % 80).toInt()
            song(id, IntArray(200) { if (it in quiet - 6..quiet + 1) 20 else 70 })
        }
        val placed = listOf(Placement(1, 20 * MINUTE), Placement(2, 40 * MINUTE))
        repeat(20) { seed ->
            val plan = planEvent(
                PlanRequest(
                    pool, listOf(EnergyPoint(0, 70)), 60 * MINUTE, seed, placed = placed,
                    overlapMs = OVERLAP
                )
            )
            plan.tracks.zipWithNext { a, b ->
                val cut = a.songStartMs + a.durationMs + b.overlapMs
                if (cut < 199_000) {
                    val quiet = 110 + (a.trackId * 7 % 80) + 1
                    // Just before the quiet place is good too: the music falls while the song fades.
                    assertTrue("seed $seed: ${a.trackId} at $cut", cut / 1000 in quiet - 9..quiet + 4)
                }
            }
        }
    }

    @Test
    fun theDrawnCurveDecidesAlsoJustBeforeThePivot() {
        // The user wants it quiet until the Pivot song rises by itself.
        val rising = song(99, IntArray(300) { if (it < 200) 25 else 95 }, moment = 200_000)
        val pool = (1L..30L).map { flatSong(it, 25) } + (31L..60L).map { flatSong(it, 90) } + rising
        val curve = listOf(
            EnergyPoint(0, 25), EnergyPoint(60 * MINUTE - 1000, 25), EnergyPoint(60 * MINUTE, 90)
        )
        val plan = planEvent(
            PlanRequest(
                pool, curve, 90 * MINUTE, 3, PivotAim(60 * MINUTE, null), tolerance = 5,
                overlapMs = OVERLAP
            )
        )
        val (before, after) = plan.tracks.partition { it.startOffsetMs < 60 * MINUTE }
        assertEquals(99L, before.last().trackId)
        assertEquals(60 * MINUTE - 200_000, before.last().startOffsetMs)
        assertTrue(before.dropLast(1).all { it.trackId <= 30 })
        assertTrue(after.all { it.trackId in 31..60 })
    }

    @Test
    fun aSongIsChosenByItsGraphAndNotByItsAverage() {
        // Both average 50, but only the first one rises as the curve does.
        val rises = song(1, IntArray(200) { it / 2 })
        val falls = song(2, IntArray(200) { (199 - it) / 2 })
        val curve = listOf(EnergyPoint(0, 0), EnergyPoint(200_000, 100))
        repeat(10) {
            val plan = planEvent(PlanRequest(listOf(rises, falls), curve, 200_000, it))
            assertEquals(1L, plan.tracks.first().trackId)
        }
    }

    @Test
    fun aHeardPivotSongIsNotPlayedAgainAfterASkip() {
        val pool = (1L..9L).map { flatSong(it, 50) } +
            song(10, IntArray(200) { 80 }, 100_000) + song(11, IntArray(200) { 80 }, 100_000)
        val plan = planEvent(
            PlanRequest(
                pool, flat, 30 * MINUTE, 1, PivotAim(600_000, 10), fromMs = 560_000,
                alreadyUsed = setOf(1, 10), overlapMs = OVERLAP
            )
        )
        // Only 40 seconds are left, so the song starts 60 seconds in.
        assertEquals(PlannedTrack(11, 560_000, 134_000, 80, 60_000), plan.tracks.first())
    }

    @Test
    fun aPassedPivotIsNotPlannedAgain() {
        val pool = (1L..9L).map { flatSong(it, 50) }
        val plan = planEvent(PlanRequest(pool, flat, 30 * MINUTE, 1, PivotAim(600_000, 9), fromMs = 700_000))
        assertTrue(plan.warnings.none { it is PlanWarning.PivotWithoutMoment })
    }

    @Test
    fun sameRequestSamePlanInAnyPoolOrder() {
        val pool = randomPool(Random(3))
        fun plan(songs: List<Candidate>) = planEvent(
            PlanRequest(songs, flat, 120 * MINUTE, 5, PivotAim(60 * MINUTE, null), tolerance = 5)
        )
        assertEquals(plan(pool), plan(pool.shuffled(Random(1))))
    }

    @Test
    fun aLongNightIsPlannedQuickly() {
        val random = Random(5)
        val pool = List(500) {
            song(it + 1L, IntArray(240) { random.nextInt(101) }, 120_000, "a${it % 90}")
        }
        val started = System.nanoTime()
        planEvent(PlanRequest(pool, flat, 600 * MINUTE, 1, PivotAim(300 * MINUTE, null), overlapMs = OVERLAP))
        val seconds = (System.nanoTime() - started) / 1e9
        println("planned in $seconds s")
        assertTrue("$seconds s", seconds < 10)
    }
}
