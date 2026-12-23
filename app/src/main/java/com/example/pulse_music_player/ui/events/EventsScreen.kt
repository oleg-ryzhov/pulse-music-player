package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.PulseApp
import androidx.compose.foundation.layout.Row
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.PlaylistRepository
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Stands for "a new event" where an event id is expected. */
private const val NEW_EVENT = -1L

/** Events tab: the list of events, or the editor when one is open. */
@Composable
fun EventsScreen(
    repository: EventRepository,
    playlistRepository: PlaylistRepository,
    modifier: Modifier = Modifier
) {
    // Null until the database answers.
    val events by repository.events.collectAsState(initial = null)
    val playlists by playlistRepository.playlists.collectAsState(initial = null)
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var previewId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val container = (LocalContext.current.applicationContext as PulseApp).container
    val live by container.eventConductor.state.collectAsState()
    val zone = ZoneId.systemDefault()
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)

    val loaded = events ?: return
    val pools = playlists ?: return

    val previewing = loaded.firstOrNull { it.id == previewId }
    if (previewing != null) {
        PlanPreview(
            event = previewing,
            repository = repository,
            playlistRepository = playlistRepository,
            onClose = { previewId = null },
            modifier = modifier
        )
        return
    }

    val editing = loaded.firstOrNull { it.id == editingId }
    if (editingId == NEW_EVENT || editing != null) {
        key(editingId) {
            EventEditor(
                event = editing,
                playlists = pools,
                repository = repository,
                playlistRepository = playlistRepository,
                onClose = { editingId = null },
                onPreview = {
                    editingId = null
                    previewId = it
                },
                modifier = modifier
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        Button(
            onClick = { editingId = NEW_EVENT },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) { Text("New event") }

        if (loaded.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No events yet.", modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(count = loaded.size, key = { loaded[it].id }) { index ->
                    val event = loaded[index]
                    val time = event.startAt?.let { formatEventStart(it, zone, is24Hour) } ?: "No time set"
                    val pool = pools.firstOrNull { it.id == event.poolPlaylistId }?.name
                        ?: "No playlist"
                    ListItem(
                        modifier = Modifier.clickable { editingId = event.id },
                        headlineContent = {
                            Text(event.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text("$time\n${formatEventLength(event.durationMs)} · $pool")
                        },
                        trailingContent = {
                            Row {
                                if (live?.eventId == event.id) {
                                    Button(onClick = { previewId = event.id }) { Text("Live") }
                                } else if (event.poolPlaylistId != null) {
                                    TextButton(onClick = { previewId = event.id }) { Text("Play") }
                                }
                                TextButton(onClick = { deletingId = event.id }) { Text("Delete") }
                            }
                        }
                    )
                }
            }
        }
    }

    loaded.firstOrNull { it.id == deletingId }?.let { event ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete event?") },
            text = { Text("\"${event.name}\" will be removed. The playlist and music stay.") },
            confirmButton = {
                TextButton(onClick = {
                    if (live?.eventId == event.id) {
                        container.eventConductor.stop()
                        container.playerController.pause()
                    }
                    scope.launch { repository.delete(event.id) }
                    deletingId = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) { Text("Cancel") }
            }
        )
    }
}
