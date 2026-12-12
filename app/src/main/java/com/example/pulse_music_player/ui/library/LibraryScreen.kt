package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.playback.PlayerController

/**
 * The library: search, sort, three layouts. Tapping a track queues the visible list.
 * Long-pressing a track opens its editor.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    repository: LibraryRepository,
    tagRepository: TagRepository,
    player: PlayerController,
    modifier: Modifier = Modifier
) {
    // Null until the database answers, so the saved scroll position is not lost.
    val tracks by repository.tracks.collectAsState(initial = null)
    val scanState by repository.scanState.collectAsState()
    val playerState by player.state.collectAsState()
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current

    var query by rememberSaveable { mutableStateOf("") }
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    var viewIndex by rememberSaveable { mutableIntStateOf(0) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val sort = LibrarySort.entries[sortIndex]
    val view = LibraryView.entries[viewIndex]

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    fun scrollToTop() {
        listState.requestScrollToItem(0)
        gridState.requestScrollToItem(0)
    }

    LaunchedEffect(Unit) {
        // Reconnect so the screen shows what is already playing.
        player.connect()
        // Scan once per app start. The button covers later rescans.
        if (repository.scanState.value == ScanState.Idle) repository.rescan()
    }

    val visible = remember(tracks, query, sort) { tracks?.search(query, sort) }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                scrollToTop()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text("Search title, artist, album") },
            singleLine = true,
            trailingIcon = if (query.isEmpty()) {
                null
            } else {
                {
                    TextButton(onClick = {
                        query = ""
                        scrollToTop()
                    }) { Text("✕") }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibrarySort.entries.forEach { option ->
                FilterChip(
                    selected = option == sort,
                    onClick = {
                        sortIndex = option.ordinal
                        scrollToTop()
                    },
                    label = { Text(option.label) }
                )
            }
            TextButton(onClick = { viewIndex = (viewIndex + 1) % LibraryView.entries.size }) {
                Text("View: ${view.label}")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusText(scanState, visible?.size, tracks?.size),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { repository.rescan() },
                enabled = scanState != ScanState.Scanning
            ) { Text("Rescan") }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val shown = visible ?: return@Box
            val playAt: (Int) -> Unit = { index ->
                focus.clearFocus()
                player.play(shown, index)
            }
            val editAt: (Int) -> Unit = { index ->
                focus.clearFocus()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                editingId = shown[index].id
            }

            if (shown.isEmpty()) {
                Text(
                    text = when {
                        query.isNotBlank() -> "No matches."
                        scanState == ScanState.Scanning -> "Scanning..."
                        else -> "No music found on this phone."
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                )
            } else if (view == LibraryView.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(count = shown.size, key = { shown[it].id }) { index ->
                        val track = shown[index]
                        GridCell(
                            track = track,
                            current = track.mediaStoreId == playerState.mediaStoreId,
                            onClick = { playAt(index) },
                            onLongClick = { editAt(index) }
                        )
                    }
                }
            } else {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(count = shown.size, key = { shown[it].id }) { index ->
                        val track = shown[index]
                        TrackRow(
                            track = track,
                            compact = view == LibraryView.COMPACT,
                            current = track.mediaStoreId == playerState.mediaStoreId,
                            onClick = { playAt(index) },
                            onLongClick = { editAt(index) }
                        )
                    }
                }
            }
        }
    }

    // Reads the track from the live list, so it also survives rotation.
    val editing = editingId?.let { id -> tracks?.firstOrNull { it.id == id } }
    if (editing != null) {
        TrackSheet(
            track = editing,
            tagRepository = tagRepository,
            onDismiss = { editingId = null }
        )
    }
}

private fun statusText(state: ScanState, shown: Int?, total: Int?): String {
    val count = when {
        shown == null || total == null -> ""
        shown == total -> "$total tracks"
        else -> "$shown of $total tracks"
    }
    val scan = when (state) {
        ScanState.Idle -> ""
        ScanState.Scanning -> "Scanning..."
        is ScanState.Done ->
            "+${state.added}, ${state.updated} updated, -${state.removed}, ${state.tookMs} ms"
        is ScanState.Failed -> "Scan failed: ${state.message}"
    }
    return listOf(count, scan).filter { it.isNotEmpty() }.joinToString(" · ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: Track,
    compact: Boolean,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val color =
        if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val artist = track.artist ?: "Unknown artist"

    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = "Edit track",
                    onLongClick = onLongClick
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "${track.title} - $artist",
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(formatDuration(track.durationMs), color = color)
        }
    } else {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = onClick,
                onLongClickLabel = "Edit track",
                onLongClick = onLongClick
            ),
            headlineContent = {
                Text(track.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = {
                // Shows the energy once it has been set, so edits are visible in the list.
                val energy = track.energy?.let { " · energy $it" } ?: ""
                Text("$artist$energy", maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = { Text(formatDuration(track.durationMs)) }
        )
    }
}

/** Text only. Cover art is shown in the mini-player and Now Playing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    track: Track,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .padding(6.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = "Edit track",
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = track.title,
                color = if (current) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist ?: "Unknown artist",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(formatDuration(track.durationMs), style = MaterialTheme.typography.bodySmall)
        }
    }
}
