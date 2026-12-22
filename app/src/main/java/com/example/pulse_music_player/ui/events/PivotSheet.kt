package com.example.pulse_music_player.ui.events

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.db.Track
import java.time.ZoneId

/**
 * Bottom sheet to set when the Pivot happens, how long the build-up is, its style and the
 * drop track. [durationMs] is the event length as typed in the editor right now. Nothing is
 * stored here: [onSave] hands the new Pivot back.
 *
 * [poolTracks] is null while the playlist is loading, or when there is no playlist.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PivotSheet(
    initial: Pivot?,
    eventId: Long,
    startAt: Long?,
    durationMs: Long,
    hasPlaylist: Boolean,
    poolTracks: List<Track>?,
    onSave: (Pivot) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zone = ZoneId.systemDefault()
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)

    // Only the starting values come from here. After a rotation the saved fields win.
    val seed = remember { initial ?: defaultPivot(eventId, durationMs) }
    val seedClock = startAt?.let { clockOfOffset(it, seed.atOffsetMs, zone) }

    var useClock by rememberSaveable { mutableStateOf(false) }
    var hours by rememberSaveable { mutableStateOf((seed.atOffsetMs / 3_600_000L).toString()) }
    var minutes by rememberSaveable { mutableStateOf((seed.atOffsetMs / 60_000L % 60).toString()) }
    var clockHour by rememberSaveable { mutableStateOf(seedClock?.first?.toString() ?: "") }
    var clockMinute by rememberSaveable { mutableStateOf(seedClock?.second?.toString() ?: "") }
    var buildUpText by rememberSaveable { mutableStateOf((seed.buildUpMs / 60_000L).toString()) }
    var styleName by rememberSaveable { mutableStateOf(seed.style.name) }
    var dropTrackId by rememberSaveable { mutableStateOf(seed.dropTrackId) }
    var picking by rememberSaveable { mutableStateOf(false) }

    val style = PivotStyle.entries.firstOrNull { it.name == styleName } ?: PivotStyle.HARD_DROP
    val clockMode = useClock && startAt != null

    val at: Long? = if (clockMode && startAt != null) {
        parseClock(clockHour, clockMinute)?.let { (h, m) -> pivotOffsetFromClock(startAt, h, m, zone) }
    } else {
        parsePivotOffset(hours, minutes)
    }
    val buildUp = parseBuildUp(buildUpText)
    val problem = pivotProblem(at, buildUp, durationMs)

    val poolInfo = remember(poolTracks) {
        poolTracks?.distinctBy { it.id }?.map { PoolTrackInfo(it.id, it.energy, it.durationMs) }
    }
    val warnings = pivotWarnings(hasPlaylist, poolInfo, buildUp ?: 0L, dropTrackId).toMutableList()
    if (startAt != null && at != null && startAt + at < System.currentTimeMillis()) {
        warnings += "This time has already passed."
    }

    // Keeps the same moment when the person switches between the two ways to enter it.
    fun switchTo(clock: Boolean) {
        if (clock == useClock) return
        val current = at
        if (current != null) {
            if (clock && startAt != null) {
                val (h, m) = clockOfOffset(startAt, current, zone)
                clockHour = h.toString()
                clockMinute = m.toString()
            } else {
                hours = (current / 3_600_000L).toString()
                minutes = (current / 60_000L % 60).toString()
            }
        }
        useClock = clock
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Pivot", style = MaterialTheme.typography.titleLarge)

            Text("When", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !clockMode,
                    onClick = { switchTo(false) },
                    label = { Text("After the start") }
                )
                FilterChip(
                    selected = clockMode,
                    onClick = { switchTo(true) },
                    enabled = startAt != null,
                    label = { Text("Clock time") }
                )
            }
            if (startAt == null) {
                Text(
                    "Set a start time on the event to use clock time.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (clockMode) {
                    OutlinedTextField(
                        value = clockHour,
                        onValueChange = { text -> clockHour = text.filter { it.isDigit() }.take(2) },
                        label = { Text("Hour (0-23)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = clockMinute,
                        onValueChange = { text -> clockMinute = text.filter { it.isDigit() }.take(2) },
                        label = { Text("Minute") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                } else {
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
            }
            if (at != null) {
                Text(
                    if (startAt != null) {
                        "At ${formatEventStart(startAt + at, zone, is24Hour)}, " +
                            "${formatOffset(at)} after the start"
                    } else {
                        "${formatOffset(at)} after the start"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            OutlinedTextField(
                value = buildUpText,
                onValueChange = { text -> buildUpText = text.filter { it.isDigit() }.take(4) },
                label = { Text("Build-up (minutes)") },
                supportingText = { Text("Music with rising energy before the Pivot. 0 means none.") },
                singleLine = true,
                isError = buildUp == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Style", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PivotStyle.entries.forEach { option ->
                    FilterChip(
                        selected = option == style,
                        onClick = { styleName = option.name },
                        label = { Text(pivotStyleLabel(option)) }
                    )
                }
            }

            Text("Drop track", style = MaterialTheme.typography.titleSmall)
            val dropTrack = poolTracks?.firstOrNull { it.id == dropTrackId }
            Text(
                when {
                    dropTrackId == null -> "Automatic: the highest-energy track not used earlier"
                    dropTrack != null -> "${dropTrack.title} (energy ${dropTrack.energy ?: "not set"})"
                    else -> "A chosen track that is not in this playlist"
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { picking = true },
                    enabled = !poolTracks.isNullOrEmpty()
                ) { Text("Choose track") }
                if (dropTrackId != null) {
                    TextButton(onClick = { dropTrackId = null }) { Text("Automatic") }
                }
            }

            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            warnings.forEach {
                Text(
                    "Warning: $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    enabled = problem == null,
                    onClick = {
                        val newAt = at
                        val newBuildUp = buildUp
                        if (newAt != null && newBuildUp != null) {
                            // The offset belongs to one track, so a new drop track starts without it.
                            val keepOffset = dropTrackId == seed.dropTrackId
                            onSave(
                                Pivot(
                                    eventId = eventId,
                                    atOffsetMs = newAt,
                                    buildUpMs = newBuildUp,
                                    style = style,
                                    dropTrackId = dropTrackId,
                                    dropOffsetMs = if (keepOffset) seed.dropOffsetMs else null
                                )
                            )
                        }
                    }
                ) { Text("Save") }
            }
        }
    }

    if (picking && poolTracks != null) {
        val sorted = remember(poolTracks) {
            poolTracks.distinctBy { it.id }.sortedWith(
                compareByDescending<Track> { it.energy ?: UNKNOWN_ENERGY }
                    .thenBy { it.title.lowercase() }
            )
        }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose the drop track") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(count = sorted.size, key = { sorted[it].id }) { index ->
                        val track = sorted[index]
                        ListItem(
                            modifier = Modifier.clickable {
                                dropTrackId = track.id
                                picking = false
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    "${track.artist ?: "Unknown artist"} · " +
                                        "energy ${track.energy ?: "not set"}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }
        )
    }
}
