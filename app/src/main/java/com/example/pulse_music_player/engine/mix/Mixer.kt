package com.example.pulse_music_player.engine.mix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val BLOCK = 4096

/**
 * One song in the mix, all in frames at [MIX_RATE]: [frames] of the song from
 * [songStart] on, played from [mixStart] in the mix.
 */
data class MixClip(
    val mixStart: Long,
    val songStart: Long,
    val frames: Long,
    val gain: Float = 1f,
    val fadeIn: Long = 0,
    val fadeOut: Long = 0
) {
    val mixEnd: Long get() = mixStart + frames
}

/**
 * How loud a clip is at [frame], counted from its start. Two overlapping songs keep the same
 * power together all through the fade, so the music does not dip in the middle.
 */
fun fadeGain(clip: MixClip, frame: Long): Float {
    var gain = clip.gain
    if (frame < clip.fadeIn) {
        gain *= sin(PI / 2 * (frame + 0.5) / clip.fadeIn).toFloat()
    }
    val left = clip.frames - frame
    if (left <= clip.fadeOut) {
        gain *= cos(PI / 2 * (clip.fadeOut - left + 0.5) / clip.fadeOut).toFloat()
    }
    return gain
}

/**
 * Mixes [clips] and gives the result to [sink] in small blocks, so a mix of hours needs little
 * memory. [open] gets a clip's index and returns its sound from songStart on; only songs that
 * are playing are open. [progress] gets the frames done, and may throw to stop.
 */
fun renderMix(
    clips: List<MixClip>,
    open: (Int) -> PcmSource,
    sink: (FloatArray, Int) -> Unit,
    progress: (Long) -> Unit = {}
) {
    val total = clips.maxOfOrNull { it.mixEnd } ?: return
    val mix = FloatArray(BLOCK * 2)
    val song = FloatArray(BLOCK * 2)
    val limited = FloatArray(BLOCK * 2)
    val limiter = Limiter()
    val playing = LinkedHashMap<Int, PcmSource>()
    try {
        var at = 0L
        while (at < total) {
            progress(at)
            val frames = minOf(BLOCK.toLong(), total - at).toInt()
            mix.fill(0f)
            clips.forEachIndexed { index, clip ->
                val from = maxOf(at, clip.mixStart)
                val until = minOf(at + frames, clip.mixEnd)
                if (from >= until) return@forEachIndexed
                val source = playing.getOrPut(index) { open(index) }
                val got = source.read(song, (until - from).toInt())
                val offset = (from - at).toInt()
                for (n in 0 until got) {
                    val gain = fadeGain(clip, from - clip.mixStart + n)
                    mix[(offset + n) * 2] += song[n * 2] * gain
                    mix[(offset + n) * 2 + 1] += song[n * 2 + 1] * gain
                }
                if (until == clip.mixEnd) playing.remove(index)?.close()
            }
            val ready = limiter.process(mix, frames, limited)
            if (ready > 0) sink(limited, ready)
            at += frames
        }
        val rest = limiter.finish(limited)
        if (rest > 0) sink(limited, rest)
        progress(total)
    } finally {
        playing.values.forEach { it.close() }
    }
}
