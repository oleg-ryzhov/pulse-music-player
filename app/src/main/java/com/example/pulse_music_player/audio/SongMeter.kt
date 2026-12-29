package com.example.pulse_music_player.audio

import android.content.Context
import android.net.Uri
import com.example.pulse_music_player.engine.graph.GRAPH_LIMIT_MS
import com.example.pulse_music_player.engine.graph.GraphMeter
import com.example.pulse_music_player.engine.graph.SongMeasures
import com.example.pulse_music_player.engine.mix.MIX_RATE
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val PIECE_FRAMES = 4096
private const val LOUDNESS_LIMIT_FRAMES = 10L * 60 * MIX_RATE

private const val GRAPH_LIMIT_FRAMES = GRAPH_LIMIT_MS / 1_000 * MIX_RATE

/** What one pass through a song finds. [loudnessDb] is null when it is silent. */
class MeasuredSong(val measures: SongMeasures, val loudnessDb: Double?)

/** Decodes music files and measures them. */
class SongMeter(context: Context) {
    private val appContext = context.applicationContext

    /** How loud a song is, for auto volume. Null when it cannot be read or is silent. */
    suspend fun loudnessDb(uri: Uri): Double? = try {
        val meter = newLoudnessMeter()
        listen(uri, LOUDNESS_LIMIT_FRAMES) { samples, frames -> meter.addAll(samples, frames) }
        meter.loudnessDb()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Unreadable or unsupported file. It simply plays without a boost.
        null
    }

    /** Everything at once, so a song is decoded only one time. Throws if it cannot be read. */
    suspend fun measure(uri: Uri): MeasuredSong {
        val loudness = newLoudnessMeter()
        val graph = GraphMeter()
        listen(uri, GRAPH_LIMIT_FRAMES) { samples, frames ->
            loudness.addAll(samples, frames)
            graph.add(samples, frames)
        }
        return MeasuredSong(graph.finish(), loudness.loudnessDb())
    }

    private suspend fun listen(uri: Uri, limit: Long, use: (FloatArray, Int) -> Unit) =
        withContext(Dispatchers.Default) {
            openSong(appContext, uri).use { song ->
                val samples = FloatArray(PIECE_FRAMES * 2)
                var heard = 0L
                while (heard < limit) {
                    ensureActive()
                    val frames = song.read(samples, PIECE_FRAMES)
                    use(samples, frames)
                    heard += frames
                    if (frames < PIECE_FRAMES) break
                }
            }
        }

    /** Windows of 0.4 seconds of both channels together. */
    private fun newLoudnessMeter() = LoudnessMeter(MIX_RATE * 2 * 2 / 5)

    private fun LoudnessMeter.addAll(samples: FloatArray, frames: Int) {
        for (i in 0 until frames * 2) add(samples[i])
    }
}
