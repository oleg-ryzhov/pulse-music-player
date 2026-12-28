package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.playback.LiveEvent
import com.example.pulse_music_player.engine.planPivotEvent
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.PulseApp
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Button
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.PlanItem
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.EventDetails
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.engine.Candidate
import com.example.pulse_music_player.engine.PlanRow
import com.example.pulse_music_player.engine.PlanWarning
import com.example.pulse_music_player.engine.checkPlan
import com.example.pulse_music_player.engine.planEvent
import com.example.pulse_music_player.engine.planStillFits
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST

/** Energies this close count as equal, so Regenerate has something to choose between. */
private const val TIE_TOLERANCE = 5

private fun candidates(tracks: Collection<Track>) =
    tracks.map { Candidate(it.id, it.artist, it.energy, it.durationMs) }

private fun buildPlan(
    details: EventDetails,
    pool: Collection<Track>,
    seed: Int,
    fromMs: Long = 0,
    used: Set<Long> = emptySet(),
    lastArtist: String? = null,
    pivotAtMs: Long? = details.pivot?.atOffsetMs,
    dropPending: Boolean = false
): List<PlannedTrack> {
    val pivot = details.pivot
    val length = details.event.durationMs
    return if (pivot == null) {
        planEvent(
            candidates(pool), details.curve, length, seed, TIE_TOLERANCE, fromMs, used, lastArtist
        ).tracks
    } else {
        planPivotEvent(
            candidates(pool), details.curve, length, pivotAtMs ?: pivot.atOffsetMs,
            minOf(pivot.buildUpMs, pivotAtMs ?: pivot.atOffsetMs),
            peakFor(pivot.style), pivot.dropTrackId, seed, TIE_TOLERANCE, fromMs, used, lastArtist,
            dropPending
        ).tracks
    }
}

private class Preview(
    val details: EventDetails,
    val tracks: Map<Long, Track>,
    val plan: List<PlanItem>
)

/** The planned tracklist of an event. It is stored, so it stays the same until regenerated. */
@Composable
fun PlanPreview(
    event: Event,
    repository: EventRepository,
    playlistRepository: PlaylistRepository,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var preview by remember(event.id) { mutableStateOf<Preview?>(null) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)

    suspend fun load(regenerate: Boolean) {
        busy = true
        message = null
        val details = repository.load(event.id)
        val poolId = details?.event?.poolPlaylistId
        if (details == null || poolId == null) {
            message = "This event has no playlist."
            busy = false
            return
        }
        val pool = playlistRepository.entries(poolId).first().map { it.track }
        val byId = pool.associateBy { it.id }
        val stored = details.plan
        val storedRows = stored.map {
            PlanRow(byId[it.trackId]?.artist, it.startOffsetMs, it.durationMs)
        }
        var plan = stored
        if (regenerate || !planStillFits(stored.map { it.trackId }, storedRows, byId.keys)) {
            val fresh = withContext(Dispatchers.Default) {
                buildPlan(details, pool, Random.nextInt())
            }
            plan = fresh.map {
                PlanItem(
                    eventId = event.id,
                    trackId = it.trackId,
                    startOffsetMs = it.startOffsetMs,
                    durationMs = it.durationMs
                )
            }
            if (!repository.savePlan(event.id, plan)) {
                message = "Could not save the plan."
            } else if (regenerate && plan.map { it.trackId } == stored.map { it.trackId }) {
                message = "Same plan: no other song fits the curve closely enough."
            }
        }
        preview = Preview(details, byId, plan)
        busy = false
    }

    val container = (LocalContext.current.applicationContext as PulseApp).container
    val conductor = container.eventConductor
    val player = container.playerController
    val live by conductor.state.collectAsState()
    val running = live?.takeIf { it.eventId == event.id }

    fun startAt(anchorMs: Long) {
        val current = preview ?: return
        val planned = current.plan.map {
            PlannedTrack(it.trackId, it.startOffsetMs, it.durationMs, 0)
        }
        conductor.start(
            LiveEvent(
                event.id, anchorMs, event.durationMs, current.details.pivot?.atOffsetMs,
                current.tracks, planned
            )
        ) { rest ->
            buildPlan(
                current.details, current.tracks.values, Random.nextInt(), rest.fromMs, rest.heard,
                current.tracks[rest.lastTrackId]?.artist, rest.pivotAtMs, rest.dropPending
            )
        }
    }

    LaunchedEffect(event.id) { load(regenerate = false) }
    BackHandler(onBack = onClose)

    val shown = preview
    LazyColumn(modifier.fillMaxSize()) {
        item { ScreenTitle(event.name, onBack = onClose) }
        item {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                if (shown != null) {
                    val pivot = shown.details.pivot?.let {
                        it.copy(atOffsetMs = running?.pivotAtMs ?: it.atOffsetMs)
                    }
                    CurveView(shown.details.curve, event.durationMs, pivot = pivot)
                    val rows = shown.plan.map {
                        PlanRow(shown.tracks[it.trackId]?.artist, it.startOffsetMs, it.durationMs)
                    }
                    checkPlan(rows, event.durationMs).forEach {
                        Text(warningText(it), color = MaterialTheme.colorScheme.error)
                    }
                }
                val repeats = shown?.plan.orEmpty().let { p -> p.size - p.distinctBy { it.trackId }.size }
                if (repeats > 0) Text("Not enough songs: $repeats play a second time.")
                message?.let { Text(it) }
                if (running != null) {
                    LivePanel(running, conductor, player)
                } else if (shown != null && shown.plan.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val start = event.startAt
                    val joining = start != null && now in start..(start + event.durationMs)
                    Button(onClick = { startAt(if (joining) start!! else now) }) {
                        Text(if (joining) "Join live" else "Start now")
                    }
                    if (start != null && now < start) {
                        Text("For clock timing, press Join live at or after the start time.")
                    }
                    shown.details.pivot?.let { pivot ->
                        OutlinedButton(
                            onClick = { startAt(now - (pivot.atOffsetMs - 90_000).coerceAtLeast(0)) }
                        ) { Text("Rehearse the Pivot (starts 90 s before)") }
                    }
                }
                OutlinedButton(
                    onClick = { scope.launch { load(regenerate = true) } },
                    enabled = !busy && running == null
                ) {
                    Text(if (busy) "Planning…" else "Regenerate")
                }
                Text(
                    "Changed the playlist or a song's energy? Tap Regenerate.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        val plan = running?.plan?.map {
            PlanItem(
                eventId = event.id,
                trackId = it.trackId,
                startOffsetMs = it.startOffsetMs,
                durationMs = it.durationMs
            )
        } ?: shown?.plan.orEmpty()
        items(plan.size) { index ->
            val item = plan[index]
            val track = shown?.tracks?.get(item.trackId)
            val time = (running?.anchorMs ?: event.startAt)
                ?.let { formatEventStart(it + item.startOffsetMs, zone, is24Hour) }
                ?: formatOffset(item.startOffsetMs)
            ListItem(
                overlineContent = { Text(time) },
                headlineContent = {
                    Text(track?.title ?: "Missing song", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        "${track?.artist ?: UNKNOWN_ARTIST} · " +
                            (track?.energy?.let { "energy $it" } ?: "no energy set"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingContent = { Text(formatOffset(item.durationMs)) }
            )
        }
    }
}

private fun warningText(warning: PlanWarning): String = when (warning) {
    PlanWarning.NoTracks -> "The playlist has no playable songs."
    is PlanWarning.PoolTooSmall ->
        "Not enough music: ${formatOffset(warning.coveredMs)} of ${formatOffset(warning.eventMs)}."
    is PlanWarning.ArtistRepeats -> "The same artist plays twice in a row ${warning.count} time(s)."
}
