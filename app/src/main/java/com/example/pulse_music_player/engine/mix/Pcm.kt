package com.example.pulse_music_player.engine.mix

/** Every mix has this format, whatever the songs have. */
const val MIX_RATE = 44_100

/** Stereo sound, read from start to end. Samples are -1 to 1: left, right, left, right... */
interface PcmSource : AutoCloseable {
    /** Fills [out] from its start. Returns fewer than [frames] only when the sound has ended. */
    fun read(out: FloatArray, frames: Int): Int
}

fun msToFrames(ms: Long): Long = ms * MIX_RATE / 1000

fun framesToMs(frames: Long): Long = frames * 1000 / MIX_RATE

/** Throws away the first [frames]. [check] is called now and then, and may throw to stop. */
fun PcmSource.skip(frames: Long, check: () -> Unit = {}) {
    val buffer = FloatArray(4096 * 2)
    var left = frames
    while (left > 0) {
        check()
        val got = read(buffer, minOf(left, 4096L).toInt())
        if (got == 0) return
        left -= got
    }
}

/**
 * Writes frame [frame] of [input], which has [channels] channels, as left and right at
 * [at] in [out]. Surround sound is folded down, quietly enough that it cannot clip.
 */
fun foldToStereo(input: FloatArray, frame: Int, channels: Int, out: FloatArray, at: Int) {
    val i = frame * channels
    when {
        channels == 1 -> {
            out[at] = input[i]
            out[at + 1] = input[i]
        }
        channels == 2 -> {
            out[at] = input[i]
            out[at + 1] = input[i + 1]
        }
        else -> {
            // Android's order: front left, front right, centre, bass, back left, back right,
            // side left, side right. Fewer than 6 channels have no bass, and 4 have no centre.
            var left = input[i]
            var right = input[i + 1]
            var parts = 1f
            fun add(l: Int, r: Int) {
                left += input[i + l] * SIDE
                right += input[i + r] * SIDE
                parts += SIDE
            }
            if (channels != 4) add(2, 2)
            when (channels) {
                3 -> Unit
                4 -> add(2, 3)
                5 -> add(3, 4)
                else -> add(4, 5)
            }
            if (channels == 7) add(6, 6)
            if (channels >= 8) add(6, 7)
            out[at] = left / parts
            out[at + 1] = right / parts
        }
    }
}

private const val SIDE = 0.7071f
