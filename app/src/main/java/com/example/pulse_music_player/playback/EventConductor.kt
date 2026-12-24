package com.example.pulse_music_player.playback

import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.engine.Correction
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.canMovePivot
import com.example.pulse_music_player.engine.correct
import com.example.pulse_music_player.engine.keptForMove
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

/** A running event. Plan times count from [anchorMs], a wall-clock time. */
data class LiveEvent(
    val eventId: Long,
    val anchorMs: Long,
    val durationMs: Long,
    val pivotAtMs: Long?,
    val tracks: Map<Long, Track>,
    val plan: List<PlannedTrack>,
    val paused: Boolean = false
)

/** What the planner needs to plan the rest of a running event. */
data class Replan(
    val fromMs: Long,
    val heard: Set<Long>,
    val lastTrackId: Long?,
    val pivotAtMs: Long?,
    val dropPending: Boolean = false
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
    private var replan: (Replan) -> List<PlannedTrack> = { emptyList() }
    private var settleUntil = 0L

    fun start(event: LiveEvent, planRest: (Replan) -> List<PlannedTrack>) {
        stop()
        replan = planRest
        if (!load(event)) return
        job = scope.launch { run() }
    }

    fun skip() = player.next()

    /**
     * Moves the Pivot by [deltaMs] and plans the music after the current song again. The new
     * time holds for this run only; the saved event is not changed.
     */
    fun movePivot(deltaMs: Long) {
        val event = _state.value ?: return
        val old = event.pivotAtMs ?: return
        val time = System.currentTimeMillis() - event.anchorMs
        val at = old + deltaMs
        if (event.paused || !canMovePivot(time, old, at, event.durationMs)) return
        val kept = keptForMove(event.plan, time, at)
        val last = kept.lastOrNull() ?: return
        val rest = replan(
            Replan(
                last.startOffsetMs + last.durationMs, kept.mapTo(HashSet()) { it.trackId },
                last.trackId, at, dropPending = true
            )
        )
        if (rest.isEmpty()) return
        val moved = event.copy(plan = kept + rest, pivotAtMs = at)
        if (moved.plan.any { it.trackId !in moved.tracks }) return
        val index = kept.lastIndex
        if (last == event.plan[index] && player.snapshot()?.index == index) {
            player.replaceAfter(
                index, moved.plan.map { moved.tracks.getValue(it.trackId) to it.durationMs }
            )
            _state.value = moved
        } else if (!load(moved)) {
            return
        }
        settleUntil = System.currentTimeMillis() + 2_000
    }

    fun stop() {
        job?.cancel()
        job = null
        if (_state.value != null) player.setVolume(1f)
        _state.value = null
        player.eventRunning = false
    }

    /** Queues the plan from the spot the clock says. False when nothing is left to play. */
    private fun load(event: LiveEvent): Boolean {
        val time = System.currentTimeMillis() - event.anchorMs
        val spot = spotAt(
            event.plan.map { it.startOffsetMs }, event.plan.map { it.durationMs },
            time.coerceAtLeast(0)
        ) ?: return false
        if (event.plan.any { it.trackId !in event.tracks }) return false
        player.playClipped(
            event.plan.map { event.tracks.getValue(it.trackId) to it.durationMs },
            spot.index,
            spot.positionMs
        )
        player.eventRunning = true
        _state.value = event
        return true
    }

    private suspend fun run() {
        settleUntil = System.currentTimeMillis() + 2_000
        var volume = 1f
        while (scope.isActive) {
            delay(200)
            val event = _state.value ?: return
            val now = System.currentTimeMillis()
            val time = now - event.anchorMs
            val spot = spotAt(
                event.plan.map { it.startOffsetMs }, event.plan.map { it.durationMs }, time
            )
            if (spot == null) {
                player.pause()
                stop()
                return
            }
            val snapshot = player.snapshot() ?: continue
            if (now < settleUntil) continue
            val queued = event.plan.map { event.tracks.getValue(it.trackId).mediaStoreId.toString() }
            // Something else was queued, so the person has left the event.
            if (snapshot.ids != queued) {
                stop()
                return
            }
            if (event.paused != snapshot.paused) _state.value = event.copy(paused = snapshot.paused)
            if (!snapshot.playing) continue

            val item = event.plan[spot.index]
            val track = event.tracks.getValue(item.trackId)
            val left = item.durationMs - spot.positionMs
            // A shortened track fades out instead of stopping dead.
            val fading = item.durationMs < track.durationMs && left < FADE_MS
            val wanted = if (fading) left / FADE_MS.toFloat() else 1f
            if (wanted != volume) {
                player.setVolume(wanted)
                volume = wanted
            }

            val toPivot = event.pivotAtMs?.let { at ->
                if (time in at..at + 1_000) 0L else at - time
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
                    val rest = replan(
                        Replan(
                            time, heard.mapTo(HashSet()) { it.trackId }, item.trackId,
                            event.pivotAtMs
                        )
                    )
                    if (rest.isEmpty() || !load(event.copy(plan = heard + rest))) {
                        player.pause()
                        stop()
                        return
                    }
                    settleUntil = now + 2_000
                }
            }
        }
    }
}
