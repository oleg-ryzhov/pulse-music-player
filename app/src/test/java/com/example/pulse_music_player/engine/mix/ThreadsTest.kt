package com.example.pulse_music_player.engine.mix

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadsTest {
    /** Counts up, so a lost, repeated or swapped frame shows. Fails at [failAt], if given. */
    private class Counter(val frames: Int, val failAt: Int = Int.MAX_VALUE) : PcmSource {
        private var at = 0
        @Volatile var closed = false
        override fun read(out: FloatArray, frames: Int): Int {
            if (at >= failAt) throw IOException("broken")
            val n = minOf(frames, this.frames - at)
            for (i in 0 until n) {
                out[i * 2] = (at + i).toFloat()
                out[i * 2 + 1] = -(at + i).toFloat()
            }
            at += n
            return n
        }
        override fun close() { closed = true }
    }

    private fun readAll(source: PcmSource, block: Int): Int {
        val buffer = FloatArray(block * 2)
        var total = 0
        do {
            val n = source.read(buffer, block)
            for (i in 0 until n) {
                assertEquals((total + i).toFloat(), buffer[i * 2], 0f)
                assertEquals(-(total + i).toFloat(), buffer[i * 2 + 1], 0f)
            }
            total += n
        } while (n == block)
        return total
    }

    @Test(timeout = 20_000)
    fun readingAheadChangesNothing() {
        // Also exactly whole blocks, an empty song, and more than fits in the queue.
        for (frames in listOf(0, 1, 4095, 4096, 8192, 500_001)) {
            for (block in listOf(777, 4096, 10_000)) {
                val song = Counter(frames)
                val ahead = ReadAhead { song }
                assertEquals(frames, readAll(ahead, block))
                assertEquals("still at the end", 0, ahead.read(FloatArray(20), 10))
                ahead.close()
                assertTrue(song.closed)
            }
        }
    }

    @Test(timeout = 20_000)
    fun closingEarlyClosesTheSong() {
        val song = Counter(10_000_000)
        ReadAhead { song }.use { it.read(FloatArray(200), 100) }
        assertTrue(song.closed)
        // Before anything was read.
        val other = Counter(10_000_000)
        ReadAhead { other }.close()
        assertTrue(other.closed)
    }

    @Test(timeout = 20_000)
    fun readingErrorsArrive() {
        val opening = runCatching {
            ReadAhead { throw IOException("cannot open") }.use { it.read(FloatArray(20), 10) }
        }
        assertEquals("cannot open", opening.exceptionOrNull()?.message)

        val song = Counter(100_000, failAt = 40_960)
        val reading = runCatching { ReadAhead { song }.use { readAll(it, 1000) } }
        assertEquals("broken", reading.exceptionOrNull()?.message)
        assertTrue(song.closed)
    }

    @Test(timeout = 20_000)
    fun writingBehindKeepsTheOrder() {
        val written = ArrayList<Float>()
        val buffer = FloatArray(200)
        WriteBehind { samples, n -> for (i in 0 until n) written += samples[i * 2] }.use {
            for (part in 0 until 500) {
                for (i in 0 until 100) buffer[i * 2] = (part * 100 + i).toFloat()
                it.add(buffer, 100)
            }
            it.finish()
        }
        assertEquals(List(50_000) { it.toFloat() }, written)
    }

    @Test(timeout = 20_000)
    fun writingErrorsArrive() {
        fun failing() = WriteBehind { _, _ -> throw IOException("disk full") }
        val finishing = runCatching { failing().use { it.add(FloatArray(20), 10); it.finish() } }
        assertEquals("disk full", finishing.exceptionOrNull()?.message)
        // More than fits in the queue: it must stop, not wait forever.
        val adding = runCatching { failing().use { w -> repeat(1000) { w.add(FloatArray(20), 10) } } }
        assertEquals("disk full", adding.exceptionOrNull()?.message)
    }

    @Test(timeout = 20_000)
    fun closingEarlyStopsWriting() {
        WriteBehind { _, _ -> Thread.sleep(5) }.use { w -> repeat(20) { w.add(FloatArray(20), 10) } }
    }
}
