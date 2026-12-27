package com.example.pulse_music_player.engine.mix

import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

private const val BLOCK = 4096

/** 3 seconds of sound, about 1 MB. */
private const val BLOCKS = 32

/** A piece of sound that is passed from one thread to another. */
private class Block(var samples: FloatArray = FloatArray(BLOCK * 2), var frames: Int = 0)

/**
 * Opens and reads a song on a thread of its own, a few seconds ahead, so decoding and mixing
 * happen at the same time. An error in [open] or while reading is thrown by [read].
 */
class ReadAhead(private val open: () -> PcmSource) : PcmSource {
    private val free = LinkedBlockingQueue(List(BLOCKS) { Block() })
    private val ready = LinkedBlockingQueue<Block>()

    @Volatile private var failure: Throwable? = null
    @Volatile private var closed = false

    private var current: Block? = null
    private var next = 0

    private val worker = thread(name = "song-reader") { work() }

    private fun work() {
        var source: PcmSource? = null
        try {
            source = open()
            while (true) {
                val block = free.take()
                if (closed) break
                val got = source.read(block.samples, BLOCK)
                block.frames = got
                ready.put(block)
                if (got < BLOCK) break
            }
        } catch (e: Throwable) {
            failure = e
            // Less than a full block marks the end.
            ready.put(Block(FloatArray(0)))
        } finally {
            runCatching { source?.close() }
        }
    }

    override fun read(out: FloatArray, frames: Int): Int {
        var done = 0
        while (done < frames) {
            var block = current
            if (block == null || next == block.frames) {
                if (block != null) {
                    if (block.frames < BLOCK) {
                        failure?.let { throw it }
                        break
                    }
                    free.put(block)
                }
                block = ready.take()
                current = block
                next = 0
                continue
            }
            val now = minOf(frames - done, block.frames - next)
            block.samples.copyInto(out, done * 2, next * 2, (next + now) * 2)
            next += now
            done += now
        }
        return done
    }

    /** Waits until the song is really closed. */
    override fun close() {
        closed = true
        free.put(Block(FloatArray(0)))
        worker.join()
    }
}

/**
 * Hands sound to [write] on a thread of its own, so mixing and encoding happen at the same
 * time. An error in [write] is thrown by the next [add] or by [finish].
 */
class WriteBehind(private val write: (FloatArray, Int) -> Unit) : AutoCloseable {
    private val free = LinkedBlockingQueue(List(BLOCKS) { Block() })
    private val ready = LinkedBlockingQueue<Block>()
    private val end = Block(FloatArray(0))

    @Volatile private var failure: Throwable? = null
    @Volatile private var closed = false

    private val worker = thread(name = "mix-writer") { work() }

    private fun work() {
        while (true) {
            val block = ready.take()
            if (block === end || closed) return
            try {
                if (failure == null) write(block.samples, block.frames)
            } catch (e: Throwable) {
                failure = e
            }
            // Also after an error, or add() would wait for a block forever.
            free.put(block)
        }
    }

    /** Copies the sound, so [samples] can be used again at once. */
    fun add(samples: FloatArray, frames: Int) {
        val block = free.take()
        failure?.let { throw it }
        if (block.samples.size < frames * 2) block.samples = FloatArray(frames * 2)
        samples.copyInto(block.samples, 0, 0, frames * 2)
        block.frames = frames
        ready.put(block)
    }

    /** Waits until everything is written. */
    fun finish() {
        ready.put(end)
        worker.join()
        failure?.let { throw it }
    }

    /** Stops without writing the rest. After [finish] there is no rest. */
    override fun close() {
        closed = true
        ready.put(end)
        worker.join()
    }
}
