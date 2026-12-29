package com.example.pulse_music_player.engine.mix

import com.example.pulse_music_player.audio.MAX_BOOST_DB
import com.example.pulse_music_player.audio.TARGET_DB
import com.example.pulse_music_player.audio.trimmedLoudnessDb
import kotlin.math.pow

/** 50 ms. */
private const val WINDOW = MIX_RATE / 20

/** Windows averaged for the loudness: 0.4 seconds, as everywhere in Pulse. */
private const val LOUDNESS_WINDOWS = 8

/** Quieter than this is not heard at a party. */
internal const val AUDIBLE_DB = -50.0

/** A song that has dropped this far below its own level is fading away. */
internal const val FADED_DB = 20.0

/** A song longer than this much fading away is ending softly on purpose; keep most of it. */
internal const val MAX_TAIL_MS = 20_000L
private const val MAX_TAIL = MAX_TAIL_MS * MIX_RATE / 1000

/**
 * Where a song really begins and ends, in frames, and how loud it is. From [end] on it only
 * fades away, so the next song can cover that; [heardEnd] is where the last sound stops.
 */
data class SongEdges(
    val start: Long,
    val end: Long,
    val loudnessDb: Double,
    val heardEnd: Long = end
)

/** Listens to a whole song once and finds its [SongEdges]. */
class EdgeFinder {
    private val powers = ArrayList<Double>()
    private var sum = 0.0
    private var count = 0
    private var frames = 0L

    fun add(samples: FloatArray, frames: Int) {
        for (n in 0 until frames) {
            val left = samples[n * 2].toDouble()
            val right = samples[n * 2 + 1].toDouble()
            sum += (left * left + right * right) / 2
            if (++count == WINDOW) endWindow()
        }
        this.frames += frames
    }

    private fun endWindow() {
        powers.add(sum / count)
        sum = 0.0
        count = 0
    }

    /** Null when the song is silent or shorter than half a second. */
    fun result(): SongEdges? {
        val loudness = trimmedLoudnessDb(powers.chunked(LOUDNESS_WINDOWS) { it.average() }
            .take(powers.size / LOUDNESS_WINDOWS)) ?: return null
        val audible = power(AUDIBLE_DB)
        val first = powers.indexOfFirst { it > audible }
        val last = powers.indexOfLast { it > audible }
        if (first < 0) return null
        val strong = powers.indexOfLast { it > power(loudness - FADED_DB) }
        val heardEnd = minOf((last + 1L) * WINDOW, frames)
        val end = maxOf((strong + 1L) * WINDOW, heardEnd - MAX_TAIL).coerceAtMost(heardEnd)
        val start = first.toLong() * WINDOW
        return if (end > start) SongEdges(start, end, loudness, heardEnd) else null
    }

    private fun power(db: Double) = 10.0.pow(db / 10)
}

/** Brings a song to the common level, louder or quieter. */
fun mixGain(loudnessDb: Double): Float =
    10.0.pow((TARGET_DB - loudnessDb).coerceIn(-MAX_CUT_DB, MAX_BOOST_DB) / 20).toFloat()

private const val MAX_CUT_DB = 12.0

/**
 * Plays [songs] one after another, each starting [overlap] frames before the last one ends.
 * Short songs overlap less, so no more than two ever play at once.
 */
fun joinSongs(songs: List<SongEdges>, overlap: Long): List<MixClip> {
    val joins = songs.zipWithNext { a, b ->
        minOf(overlap, (a.end - a.start) / 3, (b.end - b.start) / 3)
    }
    var at = 0L
    return songs.mapIndexed { index, song ->
        val fadeOut = joins.getOrElse(index) { 0L }
        // Nothing covers the end of the last song, so it is heard to the end.
        val end = if (index == songs.lastIndex) song.heardEnd else song.end
        val clip = MixClip(
            mixStart = at,
            songStart = song.start,
            frames = end - song.start,
            gain = mixGain(song.loudnessDb),
            fadeIn = joins.getOrElse(index - 1) { 0L },
            fadeOut = fadeOut
        )
        at = clip.mixEnd - fadeOut
        clip
    }
}
