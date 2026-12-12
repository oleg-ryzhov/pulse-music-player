package com.example.pulse_music_player.ui.playlists

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.pulse_music_player.data.db.PlaylistSummary
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.PlaylistEntry
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.library.LibrarySort
import com.example.pulse_music_player.ui.library.formatDuration
import com.example.pulse_music_player.ui.library.search

/** One playlist: play it, drag the handle to reorder, add or remove tracks. */
@Composable
fun PlaylistDetailScreen(
    playlist: PlaylistSummary,
    repository: PlaylistRepository,
    library: LibraryRepository,
    player: PlayerController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val flow = remember(playlist.id) { repository.entries(playlist.id) }
    val entries by flow.collectAsState(initial = null)
    val playerState by player.state.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }

    val listState = rememberLazyListState()
    // The order on screen. It changes during a drag and is saved when the finger lifts.
    val order = remember(playlist.id) { mutableStateListOf<PlaylistEntry>() }
    val drag = remember(playlist.id, listState) {
        DragReorder(listState, order) { repository.reorder(order.map { it.itemId }) }
    }

    LaunchedEffect(entries) {
        val latest = entries ?: return@LaunchedEffect
        if (drag.draggingId == null) {
            order.clear()
            order.addAll(latest)
        }
    }

    // Scrolls the list while a dragged row is held against its top or bottom edge.
    LaunchedEffect(drag.draggingId) {
        while (drag.draggingId != null) {
            withFrameNanos { }
            drag.autoScroll()
        }
    }

    if (adding) {
        TrackPicker(
            library = library,
            alreadyIn = order.mapTo(HashSet()) { it.track.id },
            onCancel = { adding = false },
            onAdd = {
                repository.addTracks(playlist.id, it)
                adding = false
            },
            modifier = modifier
        )
        return
    }

    BackHandler(onBack = onBack)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "Back" }
            ) { Text("←", style = MaterialTheme.typography.titleLarge) }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val total = formatDuration(order.sumOf { it.track.durationMs })
            Text(
                text = "${trackCountText(order.size)} · $total",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { adding = true }, enabled = entries != null) {
                Text("Add tracks")
            }
            Button(
                onClick = { player.play(order.map { it.track }, 0) },
                enabled = order.isNotEmpty()
            ) { Text("Play") }
        }

        if (entries?.isEmpty() == true) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "This playlist is empty.",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp)
                )
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(count = order.size, key = { order[it].itemId }) { index ->
                    val entry = order[index]
                    val dragged = drag.draggingId == entry.itemId
                    EntryRow(
                        track = entry.track,
                        current = entry.track.mediaStoreId == playerState.mediaStoreId,
                        dragged = dragged,
                        canMoveUp = index > 0,
                        canMoveDown = index < order.lastIndex,
                        onClick = { player.play(order.map { it.track }, index) },
                        onMove = { step ->
                            val target = index + step
                            if (target in order.indices) {
                                order.add(target, order.removeAt(index))
                                repository.reorder(order.map { it.itemId })
                            }
                        },
                        onRemove = { repository.remove(entry.itemId) },
                        handle = Modifier.pointerInput(entry.itemId) {
                            detectDragGestures(
                                onDragStart = { drag.start(entry.itemId) },
                                onDrag = { change, amount ->
                                    change.consume()
                                    drag.dragBy(amount.y)
                                },
                                onDragEnd = { drag.end() },
                                onDragCancel = { drag.end() }
                            )
                        },
                        modifier = Modifier
                            .zIndex(if (dragged) 1f else 0f)
                            .graphicsLayer { translationY = if (dragged) drag.offset else 0f }
                    )
                }
            }
        }
    }
}

/** Drag-to-reorder for a LazyColumn whose items are exactly the entries in [order]. */
private class DragReorder(
    private val list: LazyListState,
    private val order: SnapshotStateList<PlaylistEntry>,
    private val onDrop: () -> Unit
) {
    var draggingId by mutableStateOf<Long?>(null)
        private set

    /** How far the dragged row is drawn from its slot, in pixels. */
    var offset by mutableFloatStateOf(0f)
        private set

    fun start(itemId: Long) {
        offset = 0f
        draggingId = itemId
    }

    fun dragBy(delta: Float) {
        if (draggingId == null) return
        offset += delta
        swapIfNeeded()
    }

    fun end() {
        if (draggingId == null) return
        draggingId = null
        offset = 0f
        onDrop()
    }

    suspend fun autoScroll() {
        val info = list.layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.key == draggingId } ?: return
        val top = row.offset + offset
        val bottom = top + row.size
        val speed = when {
            bottom > info.viewportEndOffset ->
                (bottom - info.viewportEndOffset).coerceAtMost(MAX_SCROLL_PER_FRAME)
            top < info.viewportStartOffset ->
                (top - info.viewportStartOffset).coerceAtLeast(-MAX_SCROLL_PER_FRAME)
            else -> return
        }
        val scrolled = list.scrollBy(speed)
        if (draggingId == null) return
        offset += scrolled
        swapIfNeeded()
    }

    /** Swaps when the middle of the dragged row is over another row. */
    private fun swapIfNeeded() {
        val rows = list.layoutInfo.visibleItemsInfo
        val row = rows.firstOrNull { it.key == draggingId } ?: return
        val from = order.indexOfFirst { it.itemId == draggingId }
        // The layout has not caught up with the last swap yet.
        if (from != row.index) return
        val middle = row.offset + offset + row.size / 2f
        val target = rows.firstOrNull {
            it.index != from && middle >= it.offset && middle < it.offset + it.size
        } ?: return
        if (target.index !in order.indices) return

        val newSlot = if (target.index > from) {
            target.offset + target.size - row.size
        } else {
            target.offset
        }
        // Stops the list from following the first row when that row is the one moving.
        val first = list.firstVisibleItemIndex
        if (from == first || target.index == first) {
            list.requestScrollToItem(first, list.firstVisibleItemScrollOffset)
        }
        order.add(target.index, order.removeAt(from))
        offset += row.offset - newSlot
    }

    private companion object {
        const val MAX_SCROLL_PER_FRAME = 24f
    }
}

@Composable
private fun EntryRow(
    track: Track,
    current: Boolean,
    dragged: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    handle: Modifier,
    modifier: Modifier = Modifier
) {
    var menu by remember { mutableStateOf(false) }
    val color =
        if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = if (dragged) 6.dp else 0.dp) {
        Row(
            modifier = Modifier.clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "≡",
                style = MaterialTheme.typography.headlineSmall,
                modifier = handle
                    .semantics { contentDescription = "Drag to reorder" }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${track.artist ?: "Unknown artist"} · " +
                            formatDuration(track.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                TextButton(onClick = { menu = true }) {
                    Text("⋮", style = MaterialTheme.typography.titleLarge)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Move up") },
                        enabled = canMoveUp,
                        onClick = {
                            menu = false
                            onMove(-1)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move down") },
                        enabled = canMoveDown,
                        onClick = {
                            menu = false
                            onMove(1)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from playlist") },
                        onClick = {
                            menu = false
                            onRemove()
                        }
                    )
                }
            }
        }
    }
}

/** Search the library and tick tracks. They are added in the order they were ticked. */
@Composable
private fun TrackPicker(
    library: LibraryRepository,
    alreadyIn: Set<Long>,
    onCancel: () -> Unit,
    onAdd: (List<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val tracks by library.tracks.collectAsState(initial = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(LongArray(0)) }
    val visible = remember(tracks, query) { tracks.search(query, LibrarySort.TITLE) }
    val pickedSet = picked.toHashSet()

    BackHandler(onBack = onCancel)

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Search title, artist, album") },
            singleLine = true
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Button(
                onClick = { onAdd(picked.toList()) },
                enabled = picked.isNotEmpty()
            ) { Text("Add ${picked.size}") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(count = visible.size, key = { visible[it].id }) { index ->
                val track = visible[index]
                val added = track.id in alreadyIn
                val checked = added || track.id in pickedSet
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !added) {
                            picked = if (checked) {
                                picked.filter { it != track.id }.toLongArray()
                            } else {
                                picked + track.id
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The whole row is the click target.
                    Checkbox(checked = checked, onCheckedChange = null, enabled = !added)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val artist = track.artist ?: "Unknown artist"
                        Text(
                            text = if (added) "$artist · already added" else artist,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
