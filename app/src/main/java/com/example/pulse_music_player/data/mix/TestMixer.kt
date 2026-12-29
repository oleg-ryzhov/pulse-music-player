package com.example.pulse_music_player.data.mix

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.engine.mix.framesToMs
import com.example.pulse_music_player.engine.mix.joinSongs
import com.example.pulse_music_player.engine.mix.msToFrames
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Seconds two songs play together. */
private const val OVERLAP_MS = 6_000L

/** How far the mix test is. */
sealed interface MixState {
    data object Idle : MixState

    /**
     * Listening to song [song] (from 1) of [songs] to find where it begins and ends. [share]
     * is how much of all the songs together was heard, 0 to 1.
     */
    data class Checking(val song: Int, val songs: Int, val share: Float = 0f) : MixState

    /** [share] is 0 to 1. */
    data class Mixing(val share: Float) : MixState

    data class Done(val mix: TestMix) : MixState

    /** [song] is the title of the song that could not be read, if it was one. */
    data class Failed(val song: String?, val noSpace: Boolean = false) : MixState
}

/**
 * A finished mix. [checkMs] is the part of [workMs] spent on finding where the songs begin and
 * end. [joinsMs] are the times where the next song starts to come in.
 */
data class TestMix(
    val file: File,
    val titles: List<String>,
    val lengthMs: Long,
    val sizeBytes: Long,
    val checkMs: Long,
    val workMs: Long,
    val joinsMs: List<Long>
)

/** Joins a few songs into one file, to hear whether the transitions are good enough. */
class TestMixer(
    context: Context,
    private val report: (Throwable) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val songMixer = SongMixer(context)

    // Not in the backup: a mix would use up its 25 MB and push out the user's playlists.
    private val folder = File(context.noBackupFilesDir, "mixes")
    private val file = File(folder, "test.m4a")
    private val _state = MutableStateFlow<MixState>(MixState.Idle)
    val state: StateFlow<MixState> = _state.asStateFlow()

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
    suspend fun saveCopy(target: Uri): Boolean = songMixer.saveCopy(file, target, report)

    private suspend fun make(songs: List<Track>, check: () -> Unit): TestMix {
        val started = SystemClock.elapsedRealtime()
        val edges = songMixer.findAllEdges(songs) { song, share ->
            // Several songs report at once, so neither number may go back.
            _state.update {
                val old = it as? MixState.Checking
                MixState.Checking(
                    maxOf(song, old?.song ?: 1), songs.size, maxOf(share, old?.share ?: 0f)
                )
            }
        }
        val checked = SystemClock.elapsedRealtime()
        val clips = joinSongs(edges, msToFrames(OVERLAP_MS))
        val total = clips.last().mixEnd

        val unfinished = File(folder, "test.part")
        file.delete()
        songMixer.write(songs, clips, unfinished, check) { _state.value = MixState.Mixing(it) }
        if (!unfinished.renameTo(file)) throw IOException("Cannot rename the mix")
        return TestMix(
            file, songs.map { it.title }, framesToMs(total), file.length(),
            checked - started, SystemClock.elapsedRealtime() - started,
            clips.drop(1).map { framesToMs(it.mixStart) }
        )
    }
}
