package com.example.pulse_music_player.data.mix

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.pulse_music_player.audio.M4aWriter
import com.example.pulse_music_player.audio.openSong
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.engine.mix.EdgeFinder
import com.example.pulse_music_player.engine.mix.MixClip
import com.example.pulse_music_player.engine.mix.ReadAhead
import com.example.pulse_music_player.engine.mix.SongEdges
import com.example.pulse_music_player.engine.mix.WriteBehind
import com.example.pulse_music_player.engine.mix.framesToMs
import com.example.pulse_music_player.engine.mix.msToFrames
import com.example.pulse_music_player.engine.mix.renderMix
import com.example.pulse_music_player.engine.mix.skip
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** 256 kbps, with room to spare. */
private const val BYTES_PER_SECOND = 40_000L
private const val SPARE_BYTES = 50_000_000L

/** A song in the mix that cannot be read. */
class UnreadableSong(val title: String, cause: Throwable?) : IOException(title, cause)

/** The phone is too full for the mix. */
class NoSpace : IOException()

/** The work that the mix test and the mix of a whole event share. */
class SongMixer(private val context: Context) {

    /**
     * Listens to [songs] to find where each begins and ends. [onProgress] gets the number of
     * the song (from 1) and how much of all of them was heard, 0 to 1; one of the two can be
     * lower than before. Several songs at once: each decoder keeps only about one core busy.
     */
    suspend fun findAllEdges(
        songs: List<Track>, onProgress: (Int, Float) -> Unit
    ): List<SongEdges> = coroutineScope {
        val turns = Semaphore((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))
        val finished = AtomicInteger()
        val heard = AtomicLong()
        val all = songs.sumOf { msToFrames(it.durationMs) }.coerceAtLeast(1)
        songs.map { song ->
            async {
                turns.withPermit {
                    val edges = reading(song) {
                        findEdges(song) { frames ->
                            ensureActive()
                            // In whole percents, so the screen is not redrawn for every block.
                            // The phone's idea of a length can be too short, so never over 100.
                            val percent = (heard.addAndGet(frames) * 100 / all).coerceAtMost(100)
                            onProgress(1, percent / 100f)
                        }
                    } ?: throw UnreadableSong(song.title, null)
                    onProgress(minOf(finished.incrementAndGet() + 1, songs.size), 0f)
                    edges
                }
            }
        }.awaitAll()
    }

    /**
     * Mixes [clips] of [songs], which have the same order, into [target]. Leaves no file behind
     * when it fails. [check] may throw to stop; [onShare] gets 0 to 1 in whole percents.
     */
    fun write(
        songs: List<Track>, clips: List<MixClip>, target: File, check: () -> Unit,
        onShare: (Float) -> Unit
    ) {
        val total = clips.maxOf { it.mixEnd }
        val folder = target.absoluteFile.parentFile!!
        folder.mkdirs()
        if (folder.usableSpace < framesToMs(total) / 1000 * BYTES_PER_SECOND + SPARE_BYTES) {
            throw NoSpace()
        }
        var done = false
        try {
            M4aWriter(target).use { writer ->
                // Decoding, mixing and encoding each have a thread, or a night takes too long.
                WriteBehind(writer::write).use { behind ->
                    renderMix(
                        clips,
                        open = { index ->
                            ReadAhead { openAt(songs[index], clips[index].songStart, check) }
                        },
                        sink = behind::add,
                        progress = { frames ->
                            check()
                            onShare((frames * 100 / total) / 100f)
                        }
                    )
                    behind.finish()
                }
                writer.finish()
            }
            done = true
        } finally {
            if (!done) target.delete()
        }
    }

    /** Copies [file] to a place the user chose. False if that failed. */
    suspend fun saveCopy(file: File, target: Uri, report: (Throwable) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var opened = false
            try {
                file.inputStream().use { from ->
                    val out = resolver.openOutputStream(target, "wt")
                        ?: throw IOException("Cannot write")
                    opened = true
                    out.use { from.copyTo(it) }
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report(e)
                // Half a mix looks like a whole one. An untouched file is not ours to delete.
                if (opened) runCatching { DocumentsContract.deleteDocument(resolver, target) }
                false
            }
        }

    private fun openAt(song: Track, start: Long, check: () -> Unit) = reading(song) {
        val source = openSong(context, Uri.parse(song.uri))
        try {
            // Decoded from the beginning, because jumping into an MP3 can land a second or
            // more away from the right place.
            source.skip(start, check)
        } catch (e: Exception) {
            source.close()
            throw e
        }
        source
    }

    /** [onHeard] gets the number of frames after every block. It may throw to stop. */
    private fun findEdges(song: Track, onHeard: (Long) -> Unit): SongEdges? =
        openSong(context, Uri.parse(song.uri)).use { source ->
            val finder = EdgeFinder()
            val buffer = FloatArray(4096 * 2)
            do {
                val got = source.read(buffer, 4096)
                finder.add(buffer, got)
                onHeard(got.toLong())
            } while (got == 4096)
            finder.result()
        }

    /** Names the song in the error when it is the song that cannot be read. */
    private fun <T> reading(song: Track, block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw UnreadableSong(song.title, e)
    }
}
