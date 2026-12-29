package com.example.pulse_music_player.engine

import com.example.pulse_music_player.audio.trimmedLoudnessDb
import com.example.pulse_music_player.engine.graph.GRAPH_LIMIT_MS
import com.example.pulse_music_player.engine.graph.LOUDNESS_RANGE_DB
import com.example.pulse_music_player.engine.graph.SongMeasures
import com.example.pulse_music_player.engine.graph.energyGraph
import com.example.pulse_music_player.engine.graph.movedTo
import com.example.pulse_music_player.engine.mix.AUDIBLE_DB
import com.example.pulse_music_player.engine.mix.FADED_DB
import com.example.pulse_music_player.engine.mix.MAX_TAIL_MS
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How a song sounds over time, as far as planning and mixing need it. Between [startMs] and
 * [endMs] it can be heard; from [endMs] on it only fades away, so the next song can cover that.
 */
class SongShape(
    val stepMs: Int,
    /** 0 to 100 for every step, from the very beginning of the file. */
    val energy: IntArray,
    val startMs: Long,
    val endMs: Long,
    val loudnessDb: Double
) {
    /** The usual energy of the part between two times in the song, or null when it is not known. */
    fun energyBetween(fromMs: Long, toMs: Long): Int? {
        val steps = (fromMs / stepMs).toInt() until ((toMs + stepMs - 1) / stepMs).toInt()
        return steps.mapNotNull(energy::getOrNull).takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    }
}

/**
 * Reads the shape from a stored song graph, so no song has to be listened to again. The rules
 * are those of [com.example.pulse_music_player.engine.mix.EdgeFinder], but in whole seconds.
 *
 * [energy] is the value the user set by hand, which moves the whole graph. Null when the song
 * is silent or was not measured. [durationMs] is the length of the file: a very long one was
 * only measured in part, and its music goes on after that.
 */
fun songShape(measures: SongMeasures, energy: Int?, durationMs: Long): SongShape? {
    val step = measures.stepMs
    val powers = measures.loudness.map { byte ->
        power((byte.toInt() and 0xFF) / 255.0 * LOUDNESS_RANGE_DB - LOUDNESS_RANGE_DB)
    }
    val loudness = trimmedLoudnessDb(powers) ?: return null
    val first = powers.indexOfFirst { it > power(AUDIBLE_DB) }
    if (first < 0) return null
    val heardEnd = powers.indexOfLast { it > power(AUDIBLE_DB) } + 1L
    val strongEnd = powers.indexOfLast { it > power(loudness - FADED_DB) } + 1L
    val measuredMs = powers.size.toLong() * step
    val end = if (measuredMs >= GRAPH_LIMIT_MS && durationMs > measuredMs) {
        durationMs
    } else {
        (strongEnd * step).coerceIn((heardEnd * step - MAX_TAIL_MS).coerceAtLeast(0), heardEnd * step)
    }
    val start = first.toLong() * step
    if (end <= start) return null
    val graph = energyGraph(measures)
    return SongShape(step, if (energy == null) graph else movedTo(graph, energy), start, end, loudness)
}

private fun power(db: Double) = 10.0.pow(db / 10)
