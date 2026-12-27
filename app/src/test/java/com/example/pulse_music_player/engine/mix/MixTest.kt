package com.example.pulse_music_player.engine.mix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MixTest {
    /** [frames] frames of [sound], and a note of whether it was closed. */
    private class Fake(val frames: Int, val sound: (Int) -> Float) : PcmSource {
        var at = 0
        var closed = false
        override fun read(out: FloatArray, frames: Int): Int {
            val n = minOf(frames, this.frames - at)
            for (i in 0 until n) {
                out[i * 2] = sound(at + i)
                out[i * 2 + 1] = -sound(at + i)
            }
            at += n
            return n
        }
        override fun close() { closed = true }
    }

    private fun tone(hz: Double, rate: Int, level: Double = 0.5): (Int) -> Float =
        { (level * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun PcmSource.all(block: Int = 1000): List<Float> {
        val out = ArrayList<Float>()
        val buffer = FloatArray(block * 2)
        do {
            val n = read(buffer, block)
            for (i in 0 until n) out += buffer[i * 2]
        } while (n == block)
        return out
    }

    private fun mix(clips: List<MixClip>, open: (Int) -> PcmSource): List<Float> {
        val out = ArrayList<Float>()
        renderMix(clips, open, { samples, n -> for (i in 0 until n) out += samples[i * 2] })
        return out
    }

    private fun rms(samples: List<Float>) = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)

    @Test
    fun resamplingKeepsLengthPitchAndTiming() {
        for (rate in listOf(8_000, 11_025, 22_050, 32_000, 48_000, 88_200, 96_000, 192_000)) {
            val out = resampled(Fake(rate, tone(1000.0, rate)), rate).all(777)
            assertEquals("$rate", MIX_RATE.toDouble(), out.size.toDouble(), 1.0)
            val wanted = tone(1000.0, MIX_RATE)
            for (i in 500 until out.size - 500) assertEquals("$rate at $i", wanted(i), out[i], 0.003f)
        }
    }

    @Test
    fun resamplingRemovesWhatIsTooHigh() {
        // 30 kHz cannot exist at 44.1 kHz. Unfiltered it would become 14.1 kHz.
        val out = resampled(Fake(96_000, tone(30_000.0, 96_000)), 96_000).all()
        assertTrue(rms(out.subList(500, out.size - 500)) < 0.001)
    }

    @Test
    fun limiterHoldsPeaksAndLeavesQuietSoundAlone() {
        val random = Random(1)
        val loud = FloatArray(40_000) { (random.nextFloat() - 0.5f) * if (it / 5000 % 2 == 0) 6 else 1 }
        fun run(input: FloatArray): List<Float> {
            val limiter = Limiter()
            val out = ArrayList<Float>()
            val buffer = FloatArray(2000)
            for (from in input.indices step 2000) {
                val n = limiter.process(input.copyOfRange(from, from + 2000), 1000, buffer)
                out += buffer.take(n * 2)
            }
            out += buffer.take(limiter.finish(buffer) * 2)
            return out
        }
        val held = run(loud)
        assertEquals(loud.size, held.size)
        assertTrue(held.all { abs(it) <= PEAK_CEILING })
        val quiet = FloatArray(40_000) { (random.nextFloat() - 0.5f) }
        run(quiet).forEachIndexed { i, value -> assertEquals(quiet[i], value, 1e-5f) }
    }

    @Test
    fun aLoudToneIsTurnedDownWithoutChangingShape() {
        val clip = MixClip(0, 0, 44_100, gain = 2f)
        val out = mix(listOf(clip)) { Fake(44_100, tone(1000.0, MIX_RATE, 0.9)) }
        assertEquals(44_100, out.size)
        // Clipping would give about 0.8 here. A clean sine has peak / sqrt(2).
        assertEquals(PEAK_CEILING / sqrt(2.0), rms(out.subList(20_000, 40_000)), 0.02)
    }

    @Test
    fun overlapKeepsTheSamePower() {
        val songs = List(2) { SongEdges(0, 88_200, -14.0) }
        val clips = joinSongs(songs, 22_050)
        assertEquals(66_150, clips[1].mixStart)
        val noise = List(2) { seed -> Random(seed).let { r -> FloatArray(88_200) { (r.nextFloat() - 0.5f) * 0.5f } } }
        val fakes = noise.map { n -> Fake(88_200) { n[it] } }
        val out = mix(clips) { fakes[it] }
        assertEquals(154_350, out.size)
        val alone = rms(out.subList(10_000, 60_000))
        for (from in 66_150 until 88_200 step 4410) {
            assertEquals(alone, rms(out.subList(from, from + 4410)), alone * 0.06)
        }
        assertTrue(fakes.all { it.closed })
    }

    @Test
    fun songsAreClosedWhenStopped() {
        val fake = Fake(100_000) { 0f }
        val result = runCatching {
            renderMix(listOf(MixClip(0, 0, 100_000)), { fake }, { _, _ -> }) { if (it > 50_000) error("stop") }
        }
        assertTrue(result.isFailure && fake.closed)
    }

    @Test
    fun aSongShorterThanItsClipLeavesSilence() {
        val out = mix(listOf(MixClip(0, 0, 10_000))) { Fake(6_000) { 0.5f } }
        assertEquals(10_000, out.size)
        assertEquals(0f, out[9_000], 0f)
    }

    private fun edges(seconds: Int, level: (Double) -> Double): SongEdges? {
        val finder = EdgeFinder()
        val source = Fake(seconds * MIX_RATE) {
            (level(it.toDouble() / MIX_RATE) * sin(2 * PI * 440 * it / MIX_RATE)).toFloat()
        }
        val buffer = FloatArray(2000)
        do {
            val n = source.read(buffer, 1000)
            finder.add(buffer, n)
        } while (n > 0)
        return finder.result()
    }

    @Test
    fun edgesSkipSilenceAndLongFades() {
        // 2 s silence, music until 30 s, silence.
        val plain = edges(40) { if (it in 2.0..30.0) 0.3 else 0.0 }!!
        assertEquals(2.0, plain.start.toDouble() / MIX_RATE, 0.06)
        assertEquals(30.0, plain.end.toDouble() / MIX_RATE, 0.06)
        assertEquals(-13.5, plain.loudnessDb, 0.3)
        // Fades to nothing from 30 s to 40 s: ends before the last, faint seconds.
        val fading = edges(40) { if (it < 30) 0.3 else 0.3 * (40 - it) / 10 }!!
        assertEquals(39.0, fading.end.toDouble() / MIX_RATE, 0.2)
        assertNull(edges(5) { 0.0 })
        // Only the last song keeps the faint seconds, because nothing plays over them.
        assertEquals(39.85, fading.heardEnd.toDouble() / MIX_RATE, 0.1)
        val clips = joinSongs(listOf(fading, fading), 1000)
        assertEquals(fading.end - fading.start, clips[0].frames)
        assertEquals(fading.heardEnd - fading.start, clips[1].frames)
    }

    @Test
    fun atMostTwoSongsPlayAtOnce() {
        val second = MIX_RATE.toLong()
        val clips = joinSongs(listOf(100, 3, 100).map { SongEdges(0, it * second, -14.0) }, 6 * second)
        assertTrue(clips[2].mixStart >= clips[0].mixEnd)
        assertEquals(second, clips[1].fadeIn)
    }

    @Test
    fun surroundIsFoldedWithoutClipping() {
        val out = FloatArray(2)
        foldToStereo(FloatArray(6) { 1f }, 0, 6, out, 0)
        assertTrue(out.all { it in 0.99f..1.0001f })
        for (channels in 3..8) {
            foldToStereo(FloatArray(channels) { 1f }, 0, channels, out, 0)
            assertTrue("$channels", out.all { it in 0.99f..1.0001f })
            // Every channel but the bass is heard.
            for (one in 0 until channels) {
                foldToStereo(FloatArray(channels) { if (it == one) 1f else 0f }, 0, channels, out, 0)
                assertEquals("$one of $channels", channels < 6 || one != 3, out.sum() > 0.1f)
            }
        }
        foldToStereo(floatArrayOf(9f, 0.3f), 1, 1, out, 0)
        assertEquals(listOf(0.3f, 0.3f), out.toList())
    }
}
