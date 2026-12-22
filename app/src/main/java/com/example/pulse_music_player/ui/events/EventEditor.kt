package com.example.pulse_music_player.ui.events

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.PlaylistSummary
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.MAX_EVENT_NAME
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.cleanEventName
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DEFAULT_LENGTH_MS = 2 * 60 * 60_000L

/** Creates an event ([event] is null) or edits one. Nothing is stored until Save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditor(
    event: Event?,
    playlists: List<PlaylistSummary>,
    repository: EventRepository,
    playlistRepository: PlaylistRepository,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val length = event?.durationMs ?: DEFAULT_LENGTH_MS
    var name by rememberSaveable { mutableStateOf(event?.name ?: "") }
    var startAt by rememberSaveable { mutableStateOf(event?.startAt) }
    var hours by rememberSaveable { mutableStateOf((length / 3_600_000L).toString()) }
    var minutes by rememberSaveable { mutableStateOf((length / 60_000L % 60).toString()) }
    var poolId by rememberSaveable { mutableStateOf(event?.poolPlaylistId) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var poolMenu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // The curve as text: null until loaded. Edits stay here until Save.
    var curveText by rememberSaveable { mutableStateOf<String?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var editingCurve by rememberSaveable { mutableStateOf(false) }
    // The Pivot as text: null until loaded, empty when the event has none. Edits stay here until Save.
    var pivotText by rememberSaveable { mutableStateOf<String?>(null) }
    var editingPivot by rememberSaveable { mutableStateOf(false) }
    // The tracks of the chosen playlist: null while loading or when there is no playlist.
    var poolTracks by remember { mutableStateOf<List<Track>?>(null) }
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)

    val duration = parseEventLength(hours, minutes)
    val pool = playlists.firstOrNull { it.id == poolId }

    LaunchedEffect(event?.id) {
        if (event != null && (curveText == null || pivotText == null)) {
            val details = repository.load(event.id)
            if (details != null) {
                if (curveText == null) curveText = encodeCurve(details.curve)
                if (pivotText == null) pivotText = details.pivot?.let { encodePivot(it) } ?: ""
            } else {
                loadFailed = true
            }
        }
    }

    LaunchedEffect(poolId) {
        poolTracks = null
        val id = poolId
        if (id != null) {
            poolTracks = playlistRepository.entries(id).first().map { it.track }
        }
    }

    val curveBeingEdited = curveText
    val pivotState = pivotText
    val pivot = if (event != null && !pivotState.isNullOrEmpty()) decodePivot(pivotState, event.id) else null
    val pivotProblemText =
        if (pivot != null && duration != null) pivotProblem(pivot.atOffsetMs, pivot.buildUpMs, duration) else null
    // Until the curve and Pivot are loaded, Save would skip them, so it waits (unless loading failed).
    val loadSettled = event == null || (curveText != null && pivotText != null) || loadFailed
    val showingCurveEditor = editingCurve && curveBeingEdited != null && duration != null

    // While the curve editor is open, Back closes it instead of this screen.
    BackHandler(enabled = !showingCurveEditor, onBack = onClose)

    fun save() {
        val newDuration = duration ?: return
        val editedCurve = curveText
        val editedPivot = pivotText
        saving = true
        scope.launch {
            val saved = if (event == null) {
                repository.create(name, newDuration, startAt, poolId) != null
            } else {
                val updated = repository.update(
                    event.copy(
                        name = name,
                        startAt = startAt,
                        durationMs = newDuration,
                        poolPlaylistId = poolId
                    )
                )
                // The curve is fitted to the new length, so a shortened event loses no end point.
                updated &&
                    (
                        editedCurve == null ||
                            repository.saveCurve(
                                event.id,
                                normalizeCurve(decodeCurve(editedCurve), newDuration)
                            )
                        ) &&
                    when {
                        editedPivot == null -> true
                        editedPivot.isEmpty() -> {
                            repository.removePivot(event.id)
                            true
                        }
                        else -> decodePivot(editedPivot, event.id)
                            ?.let { repository.savePivot(it) } ?: false
                    }
            }
            saving = false
            if (saved) onClose() else failed = true
        }
    }

    if (showingCurveEditor && curveBeingEdited != null && duration != null) {
        CurveEditor(
            initial = decodeCurve(curveBeingEdited),
            durationMs = duration,
            onDone = {
                curveText = encodeCurve(it)
                editingCurve = false
            },
            onCancel = { editingCurve = false },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (event == null) "New event" else "Edit event",
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(MAX_EVENT_NAME) },
            label = { Text("Name (required)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Starts", style = MaterialTheme.typography.titleSmall)
        Text(startAt?.let { formatEventStart(it, zone, is24Hour) } ?: "No time set")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickingDate = true }) { Text("Date") }
            OutlinedButton(onClick = { pickingTime = true }, enabled = startAt != null) {
                Text("Time")
            }
            if (startAt != null) {
                TextButton(onClick = { startAt = null }) { Text("Clear") }
            }
        }
        if (startAt?.let { it < System.currentTimeMillis() } == true) {
            Text("This time has already passed.", color = MaterialTheme.colorScheme.error)
        }

        Text("Length", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = hours,
                onValueChange = { text -> hours = text.filter { it.isDigit() }.take(2) },
                label = { Text("Hours") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = minutes,
                onValueChange = { text -> minutes = text.filter { it.isDigit() }.take(2) },
                label = { Text("Minutes") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        if (duration == null) {
            Text(
                "Use 1 minute to 24 hours, with minutes from 0 to 59.",
                color = MaterialTheme.colorScheme.error
            )
        }

        Text("Music from", style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(onClick = { poolMenu = true }) {
                Text(pool?.let { "${it.name} (${it.trackCount})" } ?: "No playlist")
            }
            DropdownMenu(expanded = poolMenu, onDismissRequest = { poolMenu = false }) {
                DropdownMenuItem(
                    text = { Text("No playlist") },
                    onClick = {
                        poolId = null
                        poolMenu = false
                    }
                )
                playlists.forEach { playlist ->
                    DropdownMenuItem(
                        text = { Text("${playlist.name} (${playlist.trackCount})") },
                        onClick = {
                            poolId = playlist.id
                            poolMenu = false
                        }
                    )
                }
            }
        }

        Text("Energy curve", style = MaterialTheme.typography.titleSmall)
        when {
            event == null ->
                Text("Save the event first, then open it again to shape its energy curve.")
            curveBeingEdited == null ->
                Text(if (loadFailed) "Could not load the curve." else "Loading the curve…")
            duration == null -> Text("Fix the length to see the curve.")
            else -> {
                val shown = remember(curveBeingEdited, duration) {
                    normalizeCurve(decodeCurve(curveBeingEdited), duration)
                }
                CurveView(shown, duration)
                OutlinedButton(onClick = { editingCurve = true }) { Text("Edit curve") }
            }
        }

        Text("Pivot", style = MaterialTheme.typography.titleSmall)
        when {
            event == null ->
                Text("Save the event first, then open it again to set a Pivot.")
            pivotState == null ->
                Text(if (loadFailed) "Could not load the Pivot." else "Loading the Pivot…")
            else -> {
                if (pivot == null) {
                    Text("No Pivot.")
                } else {
                    val clock = startAt?.let { formatEventStart(it + pivot.atOffsetMs, zone, is24Hour) }
                    val dropTitle = poolTracks?.firstOrNull { it.id == pivot.dropTrackId }?.title
                    Text(pivotSummary(pivot, clock, dropTitle))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { editingPivot = true }, enabled = duration != null) {
                        Text(if (pivot == null) "Set Pivot" else "Edit Pivot")
                    }
                    if (pivot != null) {
                        TextButton(onClick = { pivotText = "" }) { Text("Remove") }
                    }
                }
                if (pivotProblemText != null) {
                    Text(
                        "$pivotProblemText Edit or remove the Pivot to save.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (failed) {
            Text("Could not save the event.", color = MaterialTheme.colorScheme.error)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { save() },
                enabled = !saving && cleanEventName(name) != null && duration != null &&
                    pivotProblemText == null && loadSettled
            ) { Text("Save") }
            TextButton(onClick = onClose) { Text("Cancel") }
        }
    }

    if (editingPivot && event != null && duration != null && pivotState != null) {
        PivotSheet(
            initial = pivot,
            eventId = event.id,
            startAt = startAt,
            durationMs = duration,
            hasPlaylist = pool != null,
            poolTracks = poolTracks,
            onSave = {
                pivotText = encodePivot(it)
                editingPivot = false
            },
            onDismiss = { editingPivot = false }
        )
    }

    if (pickingDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis =
                pickerDate(startAt ?: Instant.now().toEpochMilli(), zone)
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { startAt = startOnDate(it, startAt, zone) }
                        pickingDate = false
                    },
                    enabled = state.selectedDateMillis != null
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickingDate = false }) { Text("Cancel") }
            }
        ) {
            // Scrolls so the whole month can be reached in landscape.
            DatePicker(state = state, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }

    val start = startAt
    if (pickingTime && start != null) {
        val current = Instant.ofEpochMilli(start).atZone(zone)
        val state = rememberTimePickerState(
            initialHour = current.hour,
            initialMinute = current.minute,
            is24Hour = is24Hour
        )
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("Start time") },
            text = { TimeInput(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    startAt = startAtTime(start, state.hour, state.minute, zone)
                    pickingTime = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickingTime = false }) { Text("Cancel") }
            }
        )
    }
}
