package com.example.pulse_music_player.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.playback.PlayerController

/**
 * The library: search, sort, filters, three layouts. Tapping a track queues the visible list.
 * Long-pressing a track opens its editor. In select mode, tapping ticks tracks so they
 * can be added to a playlist together.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    repository: LibraryRepository,
    tagRepository: TagRepository,
    playlistRepository: PlaylistRepository,
    player: PlayerController,
    modifier: Modifier = Modifier
) {
    // Null until the database answers, so the saved scroll position is not lost.
    val tracks by repository.tracks.collectAsState(initial = null)
    val scanState by repository.scanState.collectAsState()
    val tagsByTrack by tagRepository.tagsByTrack.collectAsState(initial = null)
    val allTags by tagRepository.allTags.collectAsState(initial = emptyList())
    val playerState by player.state.collectAsState()
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current.applicationContext
    val playlists by playlistRepository.playlists.collectAsState(initial = emptyList())

    var query by rememberSaveable { mutableStateOf("") }
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    var viewIndex by rememberSaveable { mutableIntStateOf(0) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    // The filter is kept in saveable pieces, so it survives rotation and tab switches.
    var filterGenres by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var filterTags by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var energyIndex by rememberSaveable { mutableIntStateOf(-1) }
    var untagged by rememberSaveable { mutableStateOf(false) }
    val filter = TrackFilter(
        genres = filterGenres.toSet(),
        energy = EnergyRange.entries.getOrNull(energyIndex),
        tags = filterTags.toSet(),
        untagged = untagged
    )
    // Ticked track ids, in the order they were ticked.
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(LongArray(0)) }
    var choosingPlaylist by rememberSaveable { mutableStateOf(false) }
    val selectedSet = remember(selected) { selected.toHashSet() }
    val sort = LibrarySort.entries[sortIndex]
    val view = LibraryView.entries[viewIndex]

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    fun scrollToTop() {
        listState.requestScrollToItem(0)
        gridState.requestScrollToItem(0)
    }

    fun toggle(id: Long) {
        selected = if (id in selected) {
            selected.filter { it != id }.toLongArray()
        } else {
            selected + id
        }
    }

    fun stopSelecting() {
        selecting = false
        selected = LongArray(0)
        choosingPlaylist = false
    }

    fun addSelected(playlistId: Long, name: String) {
        val ids = selected.toList()
        playlistRepository.addTracks(playlistId, ids) { added ->
            Toast.makeText(
                context, "Added $added of ${ids.size} to $name", Toast.LENGTH_SHORT
            ).show()
        }
        stopSelecting()
    }

    BackHandler(enabled = selecting) { stopSelecting() }

    LaunchedEffect(Unit) {
        // Reconnect so the screen shows what is already playing.
        player.connect()
        // Scan once per app start. The button covers later rescans.
        if (repository.scanState.value == ScanState.Idle) repository.rescan()
    }

    // Null until both the tracks and their tags are loaded.
    val visible = remember(tracks, tagsByTrack, filter, query, sort) {
        val tags = tagsByTrack
        if (tags == null) null else tracks?.applyFilter(filter, tags)?.search(query, sort)
    }
    val genres = remember(tracks) { genresOf(tracks.orEmpty()) }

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

        FilterBar(
            filter = filter,
            genres = genres,
            tags = allTags.map { it.name },
            onChange = {
                filterGenres = ArrayList(it.genres)
                filterTags = ArrayList(it.tags)
                energyIndex = it.energy?.ordinal ?: -1
                untagged = it.untagged
                scrollToTop()
            }
        )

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
                onClick = {
                    focus.clearFocus()
                    selecting = true
                },
                enabled = !selecting && !visible.isNullOrEmpty()
            ) { Text("Select") }
            TextButton(
                onClick = { repository.rescan() },
                enabled = scanState != ScanState.Scanning
            ) { Text("Rescan") }
        }

        if (selecting) {
            SelectionBar(
                count = selected.size,
                // Adds every track now shown, keeping those ticked under other filters.
                onSelectAll = {
                    val more = visible.orEmpty().map { it.id }.filter { it !in selectedSet }
                    selected += more.toLongArray()
                },
                onAdd = {
                    focus.clearFocus()
                    choosingPlaylist = true
                },
                onCancel = { stopSelecting() }
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val shown = visible ?: return@Box
            val tapAt: (Int) -> Unit = { index ->
                focus.clearFocus()
                if (selecting) {
                    toggle(shown[index].id)
                } else {
                    player.play(shown, index)
                }
            }
            val holdAt: (Int) -> Unit = { index ->
                focus.clearFocus()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (selecting) {
                    toggle(shown[index].id)
                } else {
                    editingId = shown[index].id
                }
            }
            // Null outside select mode, so no checkbox is drawn.
            val tick: (Track) -> Boolean? = { if (selecting) it.id in selectedSet else null }

            if (shown.isEmpty()) {
                Text(
                    text = when {
                        query.isNotBlank() || filter.active -> "No matches."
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
                            selected = tick(track),
                            onClick = { tapAt(index) },
                            onLongClick = { holdAt(index) }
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
                            selected = tick(track),
                            onClick = { tapAt(index) },
                            onLongClick = { holdAt(index) }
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

    if (choosingPlaylist) {
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { addSelected(it.id, it.name) },
            onCreate = { name ->
                val ids = selected.toList()
                playlistRepository.createWithTracks(name, ids)
                Toast.makeText(context, "Playlist created", Toast.LENGTH_SHORT).show()
                stopSelecting()
            },
            onDismiss = { choosingPlaylist = false }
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
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val holdLabel = if (selected == null) "Edit track" else "Select"
    val color =
        if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val artist = track.artist ?: "Unknown artist"

    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = holdLabel,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selected != null) Checkbox(checked = selected, onCheckedChange = null)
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
                onLongClickLabel = holdLabel,
                onLongClick = onLongClick
            ),
            leadingContent = if (selected == null) null else {
                { Checkbox(checked = selected, onCheckedChange = null) }
            },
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
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .padding(6.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = if (selected == null) "Edit track" else "Select",
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (selected != null) Checkbox(checked = selected, onCheckedChange = null)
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
