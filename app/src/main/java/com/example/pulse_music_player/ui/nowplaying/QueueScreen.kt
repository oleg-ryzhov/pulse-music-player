package com.example.pulse_music_player.ui.nowplaying

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.swipeActions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What plays and in which order. Drag the handle to move a song, swipe right to play it
 * next, swipe left to remove it.
 */
@Composable
fun QueueScreen(
    player: PlayerController,
    state: PlayerState,
    locked: Boolean,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current.applicationContext
    val container = (context as PulseApp).container
    val scope = rememberCoroutineScope()
    // A local copy, so a dragged row moves at once. The number keeps each row's identity.
    val rows = remember(state.queue) {
        state.queue.mapIndexed { index, item -> index to item }.toMutableStateList()
    }
    var naming by remember { mutableStateOf(false) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.queueIndex.coerceAtLeast(0)
    )

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("← Back") }
                Text("Queue · ${state.queue.size}", modifier = Modifier.weight(1f))
                TextButton(onClick = { naming = true }, enabled = rows.isNotEmpty()) { Text("Save") }
                TextButton(onClick = { player.clearUpcoming() }, enabled = !locked) { Text("Clear") }
            }
            if (locked) {
                Text("An event is running, so the queue is locked.", Modifier.padding(16.dp))
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(count = rows.size, key = { rows[it].first }) { index ->
                    val (id, item) = rows[index]
                    val current = id == state.queueIndex
                    val color = if (current) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    val now by rememberUpdatedState(state.queueIndex)
                    var height by remember { mutableStateOf(1) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { height = it.height }
                            .swipeActions(
                                key = id to locked,
                                onRight = if (locked || current) null else {
                                    { player.moveInQueue(id, if (id < now) now else now + 1) }
                                },
                                onLeft = if (locked || current) null else {
                                    { player.removeFromQueue(id) }
                                }
                            )
                            .clickable(enabled = !locked) { player.skipTo(id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 24.dp, vertical = 10.dp)
                        ) {
                            Text(item.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = item.artist ?: "Unknown artist",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!locked) {
                            Text(
                                "≡",
                                style = MaterialTheme.typography.headlineSmall,
                                modifier = Modifier
                                    .pointerInput(id, rows) {
                                        var moved = 0f
                                        fun position() = rows.indexOfFirst { it.first == id }
                                        detectVerticalDragGestures(
                                            onDragStart = { moved = 0f },
                                            onDragEnd = {
                                                val to = position()
                                                if (to != id) player.moveInQueue(id, to)
                                            }
                                        ) { change, amount ->
                                            change.consume()
                                            moved += amount
                                            val from = position()
                                            val step = if (moved > height) 1
                                            else if (moved < -height) -1 else 0
                                            val to = from + step
                                            if (step != 0 && to in rows.indices) {
                                                rows.add(to, rows.removeAt(from))
                                                moved -= step * height
                                            }
                                        }
                                    }
                                    .padding(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save queue as playlist") },
            text = {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val wanted = state.queue.mapNotNull { it.mediaStoreId }
                        val chosen = name
                        naming = false
                        scope.launch {
                            val ids = container.libraryRepository.tracks.first()
                                .associate { it.mediaStoreId to it.id }
                            container.playlistRepository.createWithTracks(
                                chosen, wanted.mapNotNull { ids[it] }
                            )
                            Toast.makeText(context, "Playlist saved", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } }
        )
    }
}
