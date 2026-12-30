package com.example.pulse_music_player.ui.events

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.mix.EventMix
import com.example.pulse_music_player.data.mix.EventMixState
import com.example.pulse_music_player.data.repo.EventMusic
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.toPlanItem
import com.example.pulse_music_player.engine.Placement
import com.example.pulse_music_player.engine.PlanWarning
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.pivotIndex
import com.example.pulse_music_player.playback.LiveEvent
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import com.example.pulse_music_player.ui.library.MenuAction
import com.example.pulse_music_player.ui.library.TrackMenu
import com.example.pulse_music_player.ui.settings.listenFrom
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.launch

private class Preview(val music: EventMusic, val plan: List<PlannedTrack>)

/** The planned tracklist of an event. It is stored, so it stays the same until regenerated. */
@Composable
fun PlanPreview(
    event: Event,
    repository: EventRepository,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = (LocalContext.current.applicationContext as PulseApp).container
    val conductor = container.eventConductor
    val player = container.playerController
    var preview by remember(event.id) { mutableStateOf<Preview?>(null) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    /** The time for which a song is being chosen, or null when the dialog is closed. */
    var placingAt by remember { mutableStateOf<Long?>(null) }
    val mixer = container.eventMixer
    val mixState by mixer.state.collectAsState()
    val mixing = mixState is EventMixState.Working
    var mix by remember(event.id) { mutableStateOf<EventMix?>(null) }
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val live by conductor.state.collectAsState()
    val running = live?.takeIf { it.eventId == event.id }

    suspend fun load(regenerate: Boolean) {
        busy = true
        message = null
        val music = container.eventMusic.load(event.id)
        if (music == null) {
            message = "This event has no playlist."
            busy = false
            return
        }
        val stored = music.storedPlan
        var plan = stored
        if (regenerate || stored.isEmpty()) {
            plan = music.plan(Random.nextInt())
            if (!repository.savePlan(event.id, plan.map { it.toPlanItem(event.id) })) {
                message = "Could not save the plan."
            } else if (regenerate && plan == stored) {
                message = "Same plan: no other song fits the curve closely enough."
            }
        }
        preview = Preview(music, plan)
        busy = false
    }

    /** Plays [file] if there is one, and otherwise the plan song by song. */
    fun startAt(anchorMs: Long, file: EventMix?) {
        val current = preview ?: return
        conductor.start(
            LiveEvent(
                event.id, anchorMs, file?.lengthMs ?: event.durationMs,
                if (file != null) file.pivotAtMs else current.music.details.pivot?.atOffsetMs,
                current.music.tracks, file?.plan ?: current.plan, mix = file
            )
        ) { rest ->
            current.music.plan(
                Random.nextInt(), rest.fromMs, rest.heard, rest.lastTrackId, rest.pivotAtMs,
                rest.pivotTrackId
            )
        }
    }

    /** Stores the songs with a fixed time. Only [replan] changes the order of the others. */
    fun savePlaced(songs: List<Placement>, replan: Boolean) {
        busy = true
        scope.launch {
            repository.savePlacedSongs(event.id, songs)
            load(regenerate = replan)
        }
    }

    LaunchedEffect(event.id) { load(regenerate = false) }
    // Also when a mix has just been finished.
    LaunchedEffect(event.id, mixing) { mix = mixer.find(event.id) }
    BackHandler(onBack = onClose)

    val shown = preview
    val placed = shown?.music?.details?.placed.orEmpty()
    val plan = running?.plan ?: shown?.plan.orEmpty()
    val pivotAt = if (running != null) running.pivotAtMs else shown?.music?.details?.pivot?.atOffsetMs
    val goodMix = mix?.takeIf {
        shown != null && it.isMadeFrom(shown.plan, shown.music.details.pivot?.atOffsetMs)
    }
    val pivotPlace = pivotAt?.let { at ->
        pivotIndex(plan.map { it.startOffsetMs }, plan.map { it.durationMs }, at)
    }

    fun clock(offsetMs: Long) = (running?.anchorMs ?: event.startAt)
        ?.let { formatEventStart(it + offsetMs, zone, is24Hour) } ?: formatOffset(offsetMs)

    LazyColumn(modifier.fillMaxSize()) {
        item { ScreenTitle(event.name, onBack = onClose) }
        item {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                if (shown != null) {
                    val pivot = shown.music.details.pivot?.copy(atOffsetMs = pivotAt ?: 0)
                    CurveView(shown.music.details.curve, event.durationMs, pivot = pivot)
                    shown.music.warnings(shown.plan).forEach { warning ->
                        Text(
                            warningText(warning) { shown.music.tracks[it]?.title ?: "A song" },
                            color = MaterialTheme.colorScheme.error
                        )
                        // The song is not in the list below, so its menu can't be used for this.
                        if (warning is PlanWarning.PlacedLeftOut && running == null) {
                            OutlinedButton(
                                onClick = {
                                    savePlaced(
                                        placed.filterNot { it.trackId == warning.trackId },
                                        replan = false
                                    )
                                },
                                enabled = !busy
                            ) { Text("Let Pulse choose the time") }
                        }
                    }
                    if (shown.music.unmeasured > 0) {
                        Text(
                            "${shown.music.unmeasured} song(s) in this playlist have no graph " +
                                "yet. The plan gets better when Pulse has measured them."
                        )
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
                    // Mixing keeps the phone busy, and a finished mix would replace the playing one.
                    Button(
                        // The time of the tap: this screen may have been open for a while.
                        onClick = {
                            startAt(if (joining) start!! else System.currentTimeMillis(), goodMix)
                        },
                        enabled = !mixing
                    ) {
                        Text(if (joining) "Join live" else "Start now")
                    }
                    if (start != null && now < start) {
                        Text("For clock timing, press Join live at or after the start time.")
                    }
                    shown.music.details.pivot?.let { pivot ->
                        OutlinedButton(
                            onClick = {
                                val early = (pivot.atOffsetMs - 90_000).coerceAtLeast(0)
                                startAt(System.currentTimeMillis() - early, goodMix)
                            },
                            enabled = !mixing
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
                    "Changed the playlist, a song's energy or its big moment? Tap Regenerate.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (running == null && shown != null && shown.plan.isNotEmpty()) {
                    EventMixSection(
                        eventId = event.id,
                        planMs = shown.plan.last().let { it.startOffsetMs + it.durationMs },
                        mixer = mixer,
                        mix = mix,
                        upToDate = goodMix != null,
                        enabled = !busy,
                        onCreate = {
                            player.removeMix(event.id)
                            mixer.start(shown.music, shown.plan)
                        },
                        onPlayOld = {
                            val now = System.currentTimeMillis()
                            val start = event.startAt
                            val old = mix
                            if (old != null) {
                                val joining = start != null && now in start..(start + old.lengthMs)
                                startAt(if (joining) start!! else now, old)
                            }
                        },
                        onDelete = {
                            player.removeMix(event.id)
                            scope.launch {
                                mixer.delete(event.id).join()
                                mix = mixer.find(event.id)
                            }
                        }
                    )
                }
            }
        }
        items(plan.size) { index ->
            val item = plan[index]
            val track = shown?.music?.tracks?.get(item.trackId)
            val here = Placement(item.trackId, item.startOffsetMs)
            val fixed = here in placed
            val notes = listOfNotNull(
                clock(item.startOffsetMs),
                pivotAt?.takeIf { index == pivotPlace }?.let { "big moment at ${clock(it)}" },
                "stays at this time".takeIf { fixed }
            )
            // The user's own number counts first, then the graph of the part that is heard.
            val energy = track?.energy ?: shown?.music?.shapes?.get(item.trackId)
                ?.energyBetween(item.songStartMs, item.songStartMs + item.durationMs)
            // Tapping a song plays the place where it comes in, to judge the transition.
            val listen = goodMix?.takeIf { running == null && !mixing }
            ListItem(
                modifier = if (listen == null) Modifier else Modifier.clickable(
                    onClickLabel = "Listen to how it comes in"
                ) { player.listenToMix(listen, listenFrom(item.startOffsetMs)) },
                overlineContent = { Text(notes.joinToString(" · ")) },
                headlineContent = {
                    Text(track?.title ?: running?.title(item.trackId) ?: "Missing song", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = {
                    Text(
                        "${formatOffset(item.durationMs)} · ${track?.artist ?: UNKNOWN_ARTIST} · " +
                            (energy?.let { "energy $it" } ?: "no energy set"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingContent = if (running != null || busy) null else ({
                    val others = placed.filterNot { it.trackId == item.trackId }
                    TrackMenu(
                        listOfNotNull(
                            when {
                                fixed -> MenuAction("Let Pulse choose the time") {
                                    savePlaced(others, replan = false)
                                }
                                // The Pivot already decides when this song starts.
                                index == pivotPlace -> null
                                else -> MenuAction("Keep at this time") {
                                    savePlaced(others + here, replan = false)
                                }
                            },
                            MenuAction("Put another song here…") { placingAt = item.startOffsetMs }
                        )
                    )
                })
            )
        }
    }

    val time = placingAt
    if (time != null && shown != null) {
        PlaceSongDialog(
            tracks = shown.music.tracks.values.toList(),
            atMs = time,
            startAt = event.startAt,
            durationMs = event.durationMs,
            onPlace = { song ->
                placingAt = null
                // Two songs cannot start at the same time, and one song has one time.
                val others = placed.filterNot { it.trackId == song.trackId || it.atMs == song.atMs }
                savePlaced(others + song, replan = true)
            },
            onDismiss = { placingAt = null }
        )
    }
}

/** What a warning means for the evening, and what can be done. [title] names a song. */
private fun warningText(warning: PlanWarning, title: (Long) -> String): String = when (warning) {
    PlanWarning.NoTracks -> "The playlist has no playable songs."
    is PlanWarning.PoolTooSmall ->
        "Not enough music: ${formatOffset(warning.coveredMs)} of ${formatOffset(warning.eventMs)}."
    is PlanWarning.StartsLate ->
        "Not enough music: the first song starts ${(warning.lateMs + 999) / 1000} s after the event. " +
            "Add a song to the playlist and tap Regenerate to start on time."
    is PlanWarning.ArtistRepeats -> "The same artist plays twice in a row ${warning.count} time(s)."
    is PlanWarning.PivotWithoutMoment ->
        "${title(warning.trackId)} plays at the Pivot but has no big moment. " +
            "Set one in the song's details, then tap Regenerate."
    is PlanWarning.PivotMissed ->
        "The big moment of ${title(warning.trackId)} is ${abs(warning.lateMs) / 1000} s too " +
            (if (warning.lateMs > 0) "late" else "early") + ". Tap Regenerate."
    is PlanWarning.PlacedCut ->
        "${title(warning.trackId)} is cut ${warning.missingMs / 1000} s short, because the next " +
            "song has a fixed time."
    is PlanWarning.PlacedLeftOut ->
        "${title(warning.trackId)} cannot play at the time you gave it: too close to the Pivot " +
            "or to another song with a fixed time."
}
