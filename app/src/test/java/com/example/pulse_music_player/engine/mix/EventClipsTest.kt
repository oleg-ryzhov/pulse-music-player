package com.example.pulse_music_player.engine.mix

import com.example.pulse_music_player.engine.PlannedTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventClipsTest {
    private fun item(
        id: Long, start: Long, length: Long, from: Long = 0, overlap: Long = 0
    ) = PlannedTrack(id, start, length, 50, from, overlap)

    private val whole = MixSound(0, 200_000, -14.0)

    private fun clips(vararg plan: PlannedTrack, pivot: Long? = null) =
        eventClips(plan.toList(), plan.associate { it.trackId to whole }, pivot)

    private fun ms(frames: Long) = framesToMs(frames)

    @Test
    fun plannedTimesAreKeptAndSongsOverlap() {
        val (a, b) = clips(item(1, 0, 194_000), item(2, 194_000, 200_000, overlap = 6_000))
        assertEquals(0L, a.mixStart)
        assertEquals(200_000L, ms(a.frames))
        assertEquals(6_000L, ms(a.fadeOut))
        assertEquals(194_000L, ms(b.mixStart))
        assertEquals(6_000L, ms(b.fadeIn))
        assertEquals(0L, a.fadeIn)
    }

    @Test
    fun theMomentIsHeardAtThePivotInTheFile() {
        // The moment is 100 s into song 2, which starts 20 s inside.
        val (_, b) = clips(
            item(1, 0, 150_000), item(2, 150_000, 180_000, from = 20_000, overlap = 6_000),
            pivot = 230_000
        )
        assertEquals(230_000L, ms(b.mixStart + msToFrames(100_000) - b.songStart))
        assertEquals(6_000L, ms(b.fadeIn))
    }

    @Test
    fun aPivotAtTheVeryBeginningOfASongIsNotFadedOver() {
        val (a, b) = clips(
            item(1, 0, 150_000), item(2, 150_000, 200_000, overlap = 6_000), pivot = 150_000
        )
        assertEquals(500L, ms(b.fadeIn))
        assertEquals(150_500L, ms(a.mixEnd))
    }

    @Test
    fun cutsWithoutAnotherSongStillFade() {
        val (a, b) = clips(item(1, 0, 100_000, from = 30_000), item(2, 100_000, 100_000))
        assertEquals(1_500L, ms(a.fadeIn))
        assertEquals(3_000L, ms(a.fadeOut))
        assertEquals(6_000L, ms(b.fadeOut))
    }

    @Test
    fun neverMoreThanTwoSongsAtOnceAndFadesFit() {
        val plan = (0 until 50).map {
            item(it + 1L, it * 9_000L, 9_000, from = it * 100L, overlap = if (it == 0) 0 else 4_500)
        }
        val all = eventClips(plan, plan.associate { it.trackId to whole }, 100_000)
        for (clip in all) {
            assertTrue(clip.fadeIn + clip.fadeOut <= clip.frames)
            assertTrue(all.count { it.mixStart <= clip.mixStart && clip.mixStart < it.mixEnd } <= 2)
        }
    }
}
