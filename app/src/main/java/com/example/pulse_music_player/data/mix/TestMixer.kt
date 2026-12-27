package com.example.pulse_music_player.data.mix

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import com.example.pulse_music_player.audio.M4aWriter
import com.example.pulse_music_player.audio.openSong
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.engine.mix.EdgeFinder
import com.example.pulse_music_player.engine.mix.SongEdges
import com.example.pulse_music_player.engine.mix.framesToMs
import com.example.pulse_music_player.engine.mix.joinSongs
import com.example.pulse_music_player.engine.mix.msToFrames
import com.example.pulse_music_player.engine.mix.renderMix
import com.example.pulse_music_player.engine.mix.skip
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Seconds two songs play together. */
private const val OVERLAP_MS = 6_000L

/** 256 kbps, with room to spare. */
private const val BYTES_PER_SECOND = 40_000L

sealed interface MixState {
    data object Idle : MixState

    /** Listening to song [song] (from 1) of [songs] to find where it begins and ends. */
    data class Checking(val song: Int, val songs: Int) : MixState

    /** [share] is 0 to 1. */
    data class Mixing(val share: Float) : MixState

    data class Done(val mix: TestMix) : MixState

    /** [song] is the title of the song that could not be read, if it was one. */
    data class Failed(val song: String?, val noSpace: Boolean = false) : MixState
}

/** A finished mix. [joinsMs] are the times where the next song starts to come in. */
data class TestMix(
    val file: File,
    val titles: List<String>,
    val lengthMs: Long,
    val sizeBytes: Long,
    val workMs: Long,
    val joinsMs: List<Long>
)

/** Joins a few songs into one file, to hear whether the transitions are good enough. */
class TestMixer(
    private val context: Context,
    private val report: (Throwable) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    // Not in the backup: a mix would use up its 25 MB and push out the user's playlists.
    private val folder = File(context.noBackupFilesDir, "mixes")
    private val file = File(folder, "test.m4a")
    private val _state = MutableStateFlow<MixState>(MixState.Idle)
    val state: StateFlow<MixState> = _state.asStateFlow()

    private class UnreadableSong(val title: String, cause: Throwable?) : IOException(title, cause)
    private class NoSpace : IOException()

    fun start(songs: List<Track>) {
        if (job?.isActive == true || songs.size < 2) return
        _state.value = MixState.Checking(1, songs.size)
        job = scope.launch {
            _state.value = try {
                MixState.Done(withContext(Dispatchers.Default) { make(songs) { ensureActive() } })
            } catch (e: CancellationException) {
                _state.value = MixState.Idle
                throw e
            } catch (e: Exception) {
                report(e)
                MixState.Failed((e as? UnreadableSong)?.title, e is NoSpace)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Back to the start, once a mix is done or has failed. The file stays until the next one. */
    fun dismiss() {
        if (job?.isActive != true) _state.value = MixState.Idle
    }

    /**
     * Copies the last mix to a place the user chose. False if that failed. Works from the file,
     * because Android may restart Pulse while the user is choosing the place.
     */
    suspend fun saveCopy(target: Uri): Boolean = withContext(Dispatchers.IO) {
        val resolver: ContentResolver = context.contentResolver
        var opened = false
        try {
            file.inputStream().use { from ->
                val out = resolver.openOutputStream(target, "wt") ?: throw IOException("Cannot write")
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

    private fun make(songs: List<Track>, check: () -> Unit): TestMix {
        val started = SystemClock.elapsedRealtime()
        val edges = songs.mapIndexed { index, song ->
            _state.value = MixState.Checking(index + 1, songs.size)
            reading(song) { findEdges(song, check) } ?: throw UnreadableSong(song.title, null)
        }
        val clips = joinSongs(edges, msToFrames(OVERLAP_MS))
        val total = clips.last().mixEnd

        folder.mkdirs()
        val unfinished = File(folder, "test.part")
        file.delete()
        if (folder.usableSpace < framesToMs(total) / 1000 * BYTES_PER_SECOND + 50_000_000) {
            throw NoSpace()
        }
        try {
            M4aWriter(unfinished).use { writer ->
                renderMix(
                    clips,
                    open = { index ->
                        reading(songs[index]) {
                            val source = openSong(context, Uri.parse(songs[index].uri))
                            try {
                                // Decoded from the beginning, because jumping into an MP3 can
                                // land a second or more away from the right place.
                                source.skip(clips[index].songStart, check)
                            } catch (e: Exception) {
                                source.close()
                                throw e
                            }
                            source
                        }
                    },
                    sink = writer::write,
                    progress = { done ->
                        check()
                        // In whole percents, so the screen is not redrawn for every block.
                        _state.value = MixState.Mixing((done * 100 / total) / 100f)
                    }
                )
                writer.finish()
            }
            if (!unfinished.renameTo(file)) throw IOException("Cannot rename the mix")
        } finally {
            unfinished.delete()
        }
        return TestMix(
            file, songs.map { it.title }, framesToMs(total), file.length(),
            SystemClock.elapsedRealtime() - started, clips.drop(1).map { framesToMs(it.mixStart) }
        )
    }

    private fun findEdges(song: Track, check: () -> Unit): SongEdges? =
        openSong(context, Uri.parse(song.uri)).use { source ->
            val finder = EdgeFinder()
            val buffer = FloatArray(4096 * 2)
            do {
                check()
                val got = source.read(buffer, 4096)
                finder.add(buffer, got)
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
