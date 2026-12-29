package com.example.pulse_music_player.ui.events

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.engine.Placement
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import java.time.ZoneId

/**
 * Gives a song a fixed time in the event: the time first, then a tap on the song. The time is
 * a clock time when the event has one ([startAt]), otherwise hours and minutes from the start.
 */
@Composable
fun PlaceSongDialog(
    tracks: List<Track>,
    atMs: Long,
    startAt: Long?,
    durationMs: Long,
    onPlace: (Placement) -> Unit,
    onDismiss: () -> Unit
) {
    val zone = ZoneId.systemDefault()
    val first = remember {
        startAt?.let { clockOfOffset(it, atMs, zone) }
            ?: ((atMs / 3_600_000L).toInt() to (atMs / 60_000L % 60).toInt())
    }
    var hour by rememberSaveable { mutableStateOf(first.first.toString()) }
    var minute by rememberSaveable { mutableStateOf(first.second.toString().padStart(2, '0')) }
    val untouched = hour == first.first.toString() && minute == first.second.toString().padStart(2, '0')
    val at = when {
        // The song that is there now rarely starts on a whole minute.
        untouched -> atMs
        startAt != null -> parseClock(hour, minute)?.let { (h, m) ->
            pivotOffsetFromClock(startAt, h, m, zone)
        }
        else -> parsePivotOffset(hour, minute)
    }?.takeIf { it < durationMs }
    val sorted = remember(tracks) { tracks.sortedBy { it.title.lowercase() } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Put a song here") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
                    OutlinedTextField(
                        value = hour,
                        onValueChange = { text -> hour = text.filter { it.isDigit() }.take(2) },
                        label = { Text(if (startAt != null) "Hour" else "Hours in") },
                        singleLine = true,
                        keyboardOptions = number,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minute,
                        onValueChange = { text -> minute = text.filter { it.isDigit() }.take(2) },
                        label = { Text("Minute") },
                        singleLine = true,
                        keyboardOptions = number,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    if (at == null) "This time is not inside the event."
                    else "Tap the song that starts then. The songs around it are planned again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (at == null) MaterialTheme.colorScheme.error else Color.Unspecified
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(count = sorted.size, key = { sorted[it].id }) { index ->
                        val track = sorted[index]
                        ListItem(
                            modifier = Modifier.clickable(enabled = at != null) {
                                at?.let { onPlace(Placement(track.id, it)) }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = {
                                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    "${track.artist ?: UNKNOWN_ARTIST} · ${formatOffset(track.durationMs)}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
