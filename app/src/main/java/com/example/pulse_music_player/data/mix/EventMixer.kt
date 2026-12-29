package com.example.pulse_music_player.data.mix

import android.content.Context
import android.net.Uri
import com.example.pulse_music_player.data.repo.EventMusic
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.mix.MixSound
import com.example.pulse_music_player.engine.mix.eventClips
import com.example.pulse_music_player.engine.mix.framesToMs
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How far the mix of an event is. */
sealed interface EventMixState {
    data object Idle : EventMixState

    /**
     * Pulse is at work for [eventId]. [checking] is true while it listens to songs that were
     * never measured, and false while it mixes. [share] is 0 to 1.
     */
    data class Working(val eventId: Long, val checking: Boolean, val share: Float) : EventMixState

    /** [song] is the title of the song that could not be read, if it was one. */
    data class Failed(val eventId: Long, val song: String?, val noSpace: Boolean) : EventMixState
}

/**
 * Makes the final mix of an event: one file with the whole evening. It lives as long as the
 * app process, which [MixService] keeps alive and awake while the screen is off.
 */
class EventMixer(private val context: Context, private val report: (Throwable) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val songMixer = SongMixer(context)

    // Not in the backup: a mix is hundreds of megabytes and can be made again.
    private val store = EventMixStore(File(context.noBackupFilesDir, "mixes"))
    private val cleaning = scope.launch(Dispatchers.IO) { store.deleteUnfinished() }
    private val _state = MutableStateFlow<EventMixState>(EventMixState.Idle)
    val state: StateFlow<EventMixState> = _state.asStateFlow()

    /** The finished mix of an event, or null. It can be out of date. */
    suspend fun find(eventId: Long): EventMix? = withContext(Dispatchers.IO) { store.read(eventId) }

    /** Mixes [plan] with the songs of [music]. The old mix stays until the new one is finished. */
    fun start(music: EventMusic, plan: List<PlannedTrack>) {
        val eventId = music.details.event.id
        if (job?.isActive == true || plan.isEmpty()) return
        _state.value = EventMixState.Working(eventId, checking = true, 0f)
        job = scope.launch {
            _state.value = try {
                cleaning.join()
                withContext(Dispatchers.Default) { make(music, plan) { ensureActive() } }
                EventMixState.Idle
            } catch (e: CancellationException) {
                _state.value = EventMixState.Idle
                throw e
            } catch (e: Exception) {
                report(e)
                EventMixState.Failed(eventId, (e as? UnreadableSong)?.title, e is NoSpace)
            }
        }
        MixService.start(context, report)
    }

    fun cancel() {
        job?.cancel()
    }

    /** Goes on when the screen that asked is closed. */
    fun delete(eventId: Long): Job = scope.launch {
        if ((state.value as? EventMixState.Working)?.eventId == eventId) job?.cancelAndJoin()
        withContext(Dispatchers.IO) { store.delete(eventId) }
    }

    /** False if the copy could not be saved. */
    suspend fun saveCopy(eventId: Long, target: Uri): Boolean =
        songMixer.saveCopy(store.audio(eventId), target, report)

    private suspend fun make(
        music: EventMusic, plan: List<PlannedTrack>, check: () -> Unit
    ) {
        val event = music.details.event
        val pivotAt = music.details.pivot?.atOffsetMs

        // Nearly always all songs have a graph, and none has to be listened to again.
        val sounds = music.shapes.mapValues { (_, it) -> MixSound(it.startMs, it.endMs, it.loudnessDb) }
            .toMutableMap()
        val unknown = plan.map { it.trackId }.distinct().filter { it !in sounds }
            .map { music.tracks.getValue(it) }
        val edges = songMixer.findAllEdges(unknown) { _, share ->
            // Several songs report at once, so the number may not go back.
            _state.update { old ->
                val shown = (old as? EventMixState.Working)?.share ?: 0f
                EventMixState.Working(event.id, checking = true, maxOf(shown, share))
            }
        }
        unknown.zip(edges) { track, edge ->
            sounds[track.id] =
                MixSound(framesToMs(edge.start), framesToMs(edge.end), edge.loudnessDb)
        }

        val clips = eventClips(plan, sounds, pivotAt)
        songMixer.write(
            plan.map { music.tracks.getValue(it.trackId) }, clips, store.unfinished(event.id), check
        ) { _state.value = EventMixState.Working(event.id, checking = false, it) }
        store.finish(
            EventMix(
                event.id, event.name, store.audio(event.id), framesToMs(clips.maxOf { it.mixEnd }),
                pivotAt, plan, plan.associate { it.trackId to music.tracks.getValue(it.trackId).title }
            )
        )
    }
}
