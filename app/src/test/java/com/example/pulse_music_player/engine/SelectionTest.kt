package com.example.pulse_music_player.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SelectionTest {
    private fun track(id: Long, energy: Int?, artist: String? = null, durationMs: Long = 200_000) =
        Candidate(id, artist, energy, durationMs)

    private fun pick(
        pool: List<Candidate>,
        target: Int,
        used: Set<Long> = emptySet(),
        previous: String? = null,
        seed: Int = 1
    ) = selectClosest(pool, target, Random(seed), used, previous)

    @Test
    fun emptyPoolGivesNothing() {
        assertNull(pick(emptyList(), 50))
    }

    @Test
    fun picksTheClosestEnergy() {
        val pool = listOf(track(1, 10), track(2, 65), track(3, 90))
        assertEquals(2L, pick(pool, 70)?.candidate?.trackId)
    }

    @Test
    fun unknownEnergyCountsAsFifty() {
        val pool = listOf(track(1, 20), track(2, null), track(3, 90))
        assertEquals(2L, pick(pool, 55)?.candidate?.trackId)
    }

    @Test
    fun skipsUsedTracks() {
        val pool = listOf(track(1, 70), track(2, 40))
        assertEquals(2L, pick(pool, 70, used = setOf(1L))?.candidate?.trackId)
        assertNull(pick(pool, 70, used = setOf(1L, 2L)))
    }

    @Test
    fun skipsTracksWithNoLength() {
        val pool = listOf(track(1, 70, durationMs = 0), track(2, 40))
        assertEquals(2L, pick(pool, 70)?.candidate?.trackId)
    }

    @Test
    fun avoidsThePreviousArtist() {
        val pool = listOf(track(1, 70, "Kino"), track(2, 30, "Other"))
        val result = pick(pool, 70, previous = " kino ")!!
        assertEquals(2L, result.candidate.trackId)
        assertFalse(result.repeatsArtist)
    }

    @Test
    fun repeatsTheArtistWhenNothingElseIsLeft() {
        val pool = listOf(track(1, 70, "Kino"), track(2, 30, "Kino"))
        val result = pick(pool, 70, previous = "Kino")!!
        assertEquals(1L, result.candidate.trackId)
        assertTrue(result.repeatsArtist)
    }

    @Test
    fun missingArtistsAreNotTheSameArtist() {
        assertFalse(sameArtist(null, null))
        assertFalse(sameArtist("", " "))
        assertTrue(sameArtist("Кино", "кино"))
    }

    @Test
    fun sameSeedGivesTheSameChoiceInAnyPoolOrder() {
        val pool = (1L..10L).map { track(it, 50) }
        for (seed in 0..20) {
            assertEquals(
                pick(pool, 50, seed = seed)?.candidate,
                pick(pool.reversed(), 50, seed = seed)?.candidate
            )
        }
    }

    @Test
    fun tiesAreSharedBetweenSeeds() {
        // 40 and 60 are equally far from 50.
        val pool = listOf(track(1, 40), track(2, 60), track(3, 90))
        val chosen = (0..50).map { pick(pool, 50, seed = it)!!.candidate.trackId }.toSet()
        assertEquals(setOf(1L, 2L), chosen)
    }
}
