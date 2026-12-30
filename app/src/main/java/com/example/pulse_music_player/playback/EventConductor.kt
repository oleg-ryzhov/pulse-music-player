package com.example.pulse_music_player.playback

import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.mix.EventMix
import com.example.pulse_music_player.engine.Correction
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.Spot
import com.example.pulse_music_player.engine.canMovePivot
import com.example.pulse_music_player.engine.correct
import com.example.pulse_music_player.engine.keptForMove
import com.example.pulse_music_player.engine.pivotIndex
import com.example.pulse_music_player.engine.pivotSongStart
import com.example.pulse_music_player.engine.spotAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val FADE_MS = 3_000L
private const val FADE_IN_MS = 1_500L

/** A song that starts this far in begins in the middle of the music, not after a silence. */
private const val STARTS_INSIDE_MS = 5_000L

/** A running event. Plan times count from [anchorMs], a wall-clock time. */
data class LiveEvent(
    val eventId: Long,
    val anchorMs: Long,
    val durationMs: Long,
    val pivotAtMs: Long?,
    val tracks: Map<Long, Track>,
    val plan: List<PlannedTrack>,
    val paused: Boolean = false,
    /** The file with the whole event. Null when the songs play one by one. */
    val mix: EventMix? = null
) {
    /** The name of a planned song. A mix still knows the songs that have left the library. */
    fun title(trackId: Long): String? = tracks[trackId]?.title ?: mix?.titles?.get(trackId)

    /** The song whose big moment is planned for the Pivot. */
    val pivotTrackId: Long?
        get() = pivotAtMs?.let { at ->
            plan.getOrNull(pivotIndex(plan.map { it.startOffsetMs }, plan.map { it.durationMs }, at))
        }?.trackId

    /** The parts of songs the player has to play. */
    fun clips() = plan.map { PlannedClip(tracks.getValue(it.trackId), it.songStartMs, it.durationMs) }
}

/** What the planner needs to plan the rest of a running event. */
data class Replan(
    val fromMs: Long,
    val heard: Set<Long>,
    val lastTrackId: Long?,
    val pivotAtMs: Long?,
    /** The song at the Pivot so far. It stays, unless the person has just skipped it. */
    val pivotTrackId: Long?
)

/**
 * Keeps playback on an event's plan by the clock: joins late at the right spot, returns to
 * the schedule after a pause, and plans again after a skip. It lives as long as the app
 * process, which the playback service keeps alive while music plays. Main thread only.
 */
class EventConductor(private val player: PlayerController) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<LiveEvent?>(null)
    val state: StateFlow<LiveEvent?> = _state.asStateFlow()

    private var job: Job? = null
    private var replan: suspend (Replan) -> List<PlannedTrack> = { emptyList() }

    /** Planning takes a moment, and two new plans at the same time would mix. */
    private var planning = false
    private var settleUntil = 0L

    /** The first song plays without sound until its time comes. */
    private var silent = false

    fun start(event: LiveEvent, planRest: suspend (Replan) -> List<PlannedTrack>) {
        stop()
        replan = planRest
        if (!load(event)) return
        job = scope.launch { run() }
    }

    /** Not possible in a mix, which is one piece of music, or before the music has started. */
    fun skip() {
        if (_state.value?.mix == null && !silent) player.next()
    }

    /**
     * Moves the Pivot by [deltaMs] and plans the music after the current song again. The new
     * time holds for this run only; the saved event is not changed.
     */
    fun movePivot(deltaMs: Long) {
        if (planning) return
        scope.launch {
            planning = true
            try {
                moveNow(deltaMs)
            } finally {
                planning = false
            }
        }
    }

    private suspend fun moveNow(deltaMs: Long) {
        val event = _state.value?.takeIf { it.mix == null } ?: return
        val old = event.pivotAtMs ?: return
        val time = System.currentTimeMillis() - event.anchorMs
        val at = old + deltaMs
        if (event.paused || !canMovePivot(event.plan, time, old, at, event.durationMs)) return
        // The Pivot song starts early, and that part of it moves too.
        val lead = old - pivotSongStart(event.plan, old)
        val kept = keptForMove(event.plan, time, at - lead)
        val last = kept.lastOrNull() ?: return
        val rest = replan(
            Replan(
                last.startOffsetMs + last.durationMs, kept.mapTo(HashSet()) { it.trackId },
                last.trackId, at, event.pivotTrackId
            )
        )
        // Something happened meanwhile, for example Stop or Pause.
        if (rest.isEmpty() || _state.value !== event) return
        val moved = event.copy(plan = kept + rest, pivotAtMs = at)
        if (moved.plan.any { it.trackId !in moved.tracks }) return
        val index = kept.lastIndex
        if (last == event.plan[index] && player.snapshot()?.index == index) {
            player.replaceAfter(index, moved.clips())
            _state.value = moved
        } else if (!load(moved)) {
            return
        }
        settleUntil = System.currentTimeMillis() + 2_000
    }

    fun stop() {
        job?.cancel()
        job = null
        val event = _state.value
        if (event != null) player.setVolume(1f)
        silent = false
        if (event?.mix != null) player.removeMix(event.eventId)
        _state.value = null
        player.eventRunning = false
    }

    /** Queues the plan from the spot the clock says. False when nothing is left to play. */
    private fun load(event: LiveEvent): Boolean {
        val time = (System.currentTimeMillis() - event.anchorMs).coerceAtLeast(0)
        if (event.mix != null) {
            if (time >= event.mix.lengthMs) return false
            player.playMix(event.mix, time)
            player.eventRunning = true
            _state.value = event
            return true
        }
        val waiting = isWaiting(event, time)
        val spot = if (waiting) Spot(0, 0) else spotAt(
            event.plan.map { it.startOffsetMs }, event.plan.map { it.durationMs }, time
        ) ?: return false
        if (event.plan.any { it.trackId !in event.tracks }) return false
        silent = waiting
        if (waiting) player.setVolume(0f)
        player.playClipped(event.clips(), spot.index, spot.positionMs)
        player.eventRunning = true
        _state.value = event
        return true
    }

    /**
     * True before the first song of a plan that starts late. The song already plays then, but
     * without sound: Android could refuse to start the music later, with the screen off. A mix
     * has the silence in its file.
     */
    private fun isWaiting(event: LiveEvent, time: Long) =
        event.mix == null && time < (event.plan.firstOrNull()?.startOffsetMs ?: 0)

    private suspend fun run() {
        settleUntil = System.currentTimeMillis() + 2_000
        var volume = 1f
        while (scope.isActive) {
            delay(200)
            val event = _state.value ?: return
            val now = System.currentTimeMillis()
            val time = now - event.anchorMs
            val waiting = isWaiting(event, time)
            val spot = if (waiting) {
                Spot(0, 0)
            } else if (event.mix != null) {
                Spot(0, time).takeIf { time < event.mix.lengthMs }
            } else {
                spotAt(event.plan.map { it.startOffsetMs }, event.plan.map { it.durationMs }, time)
            }
            if (spot == null) {
                player.pause()
                stop()
                return
            }
            val snapshot = player.snapshot() ?: continue
            if (now < settleUntil || planning) continue
            if (event.mix != null && player.state.value.error != null) {
                // The file cannot be played. The same songs one by one are better than silence.
                if (!load(event.copy(mix = null))) {
                    stop()
                    return
                }
                settleUntil = now + 2_000
                continue
            }
            val queued = event.mix?.let { listOf(it.mediaId) }
                ?: event.plan.map { event.tracks.getValue(it.trackId).mediaStoreId.toString() }
            // Something else was queued, so the person has left the event.
            if (snapshot.ids != queued) {
                stop()
                return
            }
            if (event.paused != snapshot.paused) _state.value = event.copy(paused = snapshot.paused)
            if (!snapshot.playing) continue
            if (waiting) {
                // The wait can be longer than the first song. Without this the queue could run
                // out, and the event would never start.
                if (snapshot.index != 0 || snapshot.positionMs > event.plan.first().durationMs / 2) {
                    player.seekToSpot(0, 0)
                    settleUntil = now + 1_500
                }
                continue
            }
            if (silent) {
                // Back to the beginning first, and only then with sound.
                silent = false
                player.seekToSpot(spot.index, spot.positionMs)
                player.setVolume(1f)
                volume = 1f
                settleUntil = now + 1_500
                continue
            }
            val toPivot = event.pivotAtMs?.let { at ->
                if (time in at..at + 1_000) 0L else at - time
            }
            if (event.mix != null) {
                // The fades are in the file. Only the clock has to be followed.
                val fix = correct(spot, 0, snapshot.positionMs, event.mix.lengthMs, toPivot)
                if (fix is Correction.Seek) {
                    player.seekToSpot(0, fix.spot.positionMs)
                    settleUntil = now + 1_500
                }
                continue
            }

            val item = event.plan[spot.index]
            val track = event.tracks.getValue(item.trackId)
            val left = item.durationMs - spot.positionMs
            // A shortened track fades out instead of stopping dead, and one that starts in the
            // middle fades in.
            val wanted = when {
                left < FADE_MS && item.songStartMs + item.durationMs < track.durationMs ->
                    left / FADE_MS.toFloat()
                spot.positionMs < FADE_IN_MS && item.songStartMs > STARTS_INSIDE_MS ->
                    spot.positionMs / FADE_IN_MS.toFloat()
                else -> 1f
            }
            if (wanted != volume) {
                player.setVolume(wanted)
                volume = wanted
            }

            when (val fix = correct(
                spot, snapshot.index, snapshot.positionMs, item.durationMs, toPivot
            )) {
                Correction.None -> Unit
                is Correction.Seek -> {
                    player.seekToSpot(fix.spot.index, fix.spot.positionMs)
                    settleUntil = now + 1_500
                }
                Correction.Skipped -> {
                    val heard = event.plan.take(spot.index + 1).map {
                        if (it.startOffsetMs == item.startOffsetMs) {
                            it.copy(durationMs = time - it.startOffsetMs)
                        } else it
                    }
                    planning = true
                    val rest = try {
                        replan(
                            Replan(
                                time, heard.mapTo(HashSet()) { it.trackId }, item.trackId,
                                event.pivotAtMs, event.pivotTrackId
                            )
                        )
                    } finally {
                        planning = false
                    }
                    if (rest.isEmpty() || !load(event.copy(plan = heard + rest))) {
                        player.pause()
                        stop()
                        return
                    }
                    settleUntil = System.currentTimeMillis() + 2_000
                }
            }
        }
    }
}
