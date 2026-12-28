package com.example.pulse_music_player.ui.playlists

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.example.pulse_music_player.ui.library.FAVORITE_TAG
import com.example.pulse_music_player.ui.swipeActions
import com.example.pulse_music_player.ui.library.MenuAction
import com.example.pulse_music_player.ui.library.TrackMenu
import com.example.pulse_music_player.ui.library.TrackDialogs
import com.example.pulse_music_player.ui.library.SelectionBar
import com.example.pulse_music_player.data.repo.TagRepository
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.pulse_music_player.data.db.PlaylistSummary
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.PlaylistEntry
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.library.LibrarySort
import com.example.pulse_music_player.ui.library.formatDuration
import com.example.pulse_music_player.ui.library.search
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.PlayBar
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.SongRow
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons

/** One playlist: play it, drag the handle to reorder, add or remove tracks. */
@Composable
fun PlaylistDetailScreen(
    playlist: PlaylistSummary,
    repository: PlaylistRepository,
    library: LibraryRepository,
    tagRepository: TagRepository,
    player: PlayerController,
    songGraphs: SongGraphs,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val flow = remember(playlist.id) { repository.entries(playlist.id) }
    val entries by flow.collectAsState(initial = null)
    val playerState by player.state.collectAsState()
    var adding by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(LongArray(0)) }
    var addIds by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var tagging by rememberSaveable { mutableStateOf(false) }
    var detailsId by rememberSaveable { mutableStateOf<Long?>(null) }

    val tagsByTrack by tagRepository.tagsByTrack.collectAsState(initial = emptyMap())
    val scope = rememberCoroutineScope()

    fun toggle(id: Long) {
        selected = if (id in selected) selected.filter { it != id }.toLongArray() else selected + id
    }

    fun stopSelecting() {
        selecting = false
        selected = LongArray(0)
    }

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
    BackHandler(enabled = selecting) { stopSelecting() }

    fun selectedTracks() = order.map { it.track }.filter { it.id in selected }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTitle(playlist.name, onBack = onBack) {
            IconButton(onClick = { adding = true }, enabled = entries != null) {
                Icon(PulseIcons.Add, contentDescription = "Add songs")
            }
        }

        if (!selecting && order.isNotEmpty()) {
            val total = formatDuration(order.sumOf { it.track.durationMs })
            PlayBar(
                note = "${songCount(order.size)} · $total",
                enabled = true,
                onPlay = { player.play(order.map { it.track }, 0) },
                onShuffle = { player.playShuffled(order.map { it.track }) }
            )
        }

        if (selecting) {
            SelectionBar(
                count = selected.size,
                onSelectAll = { selected = order.map { it.track.id }.toLongArray() },
                onPlayNext = {
                    player.playNext(selectedTracks())
                    stopSelecting()
                },
                onQueue = {
                    player.addToQueue(selectedTracks())
                    stopSelecting()
                },
                onAdd = { addIds = selected },
                onTag = { tagging = true },
                onCancel = { stopSelecting() },
                onRemove = {
                    order.filter { it.track.id in selected }.forEach { repository.remove(it.itemId) }
                    stopSelecting()
                }
            )
        }

        if (entries?.isEmpty() == true) {
            EmptyState(
                PulseIcons.Playlists,
                "This playlist is empty",
                modifier = Modifier.weight(1f)
            ) {
                Button(onClick = { adding = true }) { Text("Add songs") }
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
                        selected = if (selecting) entry.track.id in selected else null,
                        onClick = {
                            if (selecting) toggle(entry.track.id)
                            else player.play(order.map { it.track }, index)
                        },
                        onLongClick = {
                            selecting = true
                            toggle(entry.track.id)
                        },
                        onPlayNext = { player.playNext(listOf(entry.track)) },
                        onQueue = { player.addToQueue(listOf(entry.track)) },
                        onAddTo = { addIds = longArrayOf(entry.track.id) },
                        onDetails = { detailsId = entry.track.id },
                        onMove = { step ->
                            val target = index + step
                            if (target in order.indices) {
                                order.add(target, order.removeAt(index))
                                repository.reorder(order.map { it.itemId })
                            }
                        },
                        onRemove = { repository.remove(entry.itemId) },
                        favorite = FAVORITE_TAG in tagsByTrack[entry.track.id].orEmpty(),
                        onFavorite = { on ->
                            scope.launch { tagRepository.setTag(entry.track.id, FAVORITE_TAG, on) }
                        },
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

    TrackDialogs(
        addIds = addIds,
        tagIds = if (tagging) selected else null,
        details = detailsId?.let { id -> order.firstOrNull { it.track.id == id }?.track },
        playlistRepository = repository,
        tagRepository = tagRepository,
        songGraphs = songGraphs,
        playerController = player,
        onAddClosed = { done ->
            addIds = null
            if (done) stopSelecting()
        },
        onTagClosed = { done ->
            tagging = false
            if (done) stopSelecting()
        },
        // The list reloads from the database, so edits show at once.
        onDetailsClosed = { detailsId = null }
    )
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

/**
 * One song in the playlist. The [handle] carries the drag gesture. The surface lifts the row
 * while it is [dragged], and a swipe to the right plays the song next.
 */
@Composable
private fun EntryRow(
    track: Track,
    current: Boolean,
    dragged: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayNext: () -> Unit,
    onQueue: () -> Unit,
    onAddTo: () -> Unit,
    onDetails: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    favorite: Boolean,
    onFavorite: (Boolean) -> Unit,
    handle: Modifier,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .swipeActions(track.id, onRight = if (selected == null) onPlayNext else null),
        tonalElevation = if (dragged) 6.dp else 0.dp
    ) {
        SongRow(
            track = track,
            onClick = onClick,
            current = current,
            selected = selected,
            onLongClick = onLongClick
        ) {
            // No handle or menu while songs are being chosen.
            if (selected == null) {
                Icon(
                    PulseIcons.Drag,
                    contentDescription = null,
                    modifier = handle
                        .semantics { contentDescription = "Drag to reorder" }
                        .size(48.dp)
                        .padding(12.dp)
                )
                TrackMenu(
                    listOf(
                        MenuAction("Play next", run = onPlayNext),
                        MenuAction("Add to queue", run = onQueue),
                        MenuAction("Add to playlist…", run = onAddTo),
                        MenuAction(
                            if (favorite) "Remove from favorites" else "Add to favorites"
                        ) { onFavorite(!favorite) },
                        MenuAction("Song details", run = onDetails),
                        MenuAction("Move up", canMoveUp) { onMove(-1) },
                        MenuAction("Move down", canMoveDown) { onMove(1) },
                        MenuAction("Remove from playlist", run = onRemove)
                    )
                )
            }
        }
    }
}

/** Search the library and tick songs. They are added in the order they were ticked. */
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
        // The back arrow cancels.
        ScreenTitle("Add songs", onBack = onCancel) {
            Button(
                onClick = { onAdd(picked.toList()) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.padding(end = 12.dp)
            ) { Text("Add ${picked.size}") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Search title, artist, album") },
            singleLine = true
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(count = visible.size, key = { visible[it].id }) { index ->
                val track = visible[index]
                val added = track.id in alreadyIn
                val checked = added || track.id in pickedSet
                SongRow(
                    track = track,
                    onClick = {
                        picked = if (checked) {
                            picked.filter { it != track.id }.toLongArray()
                        } else {
                            picked + track.id
                        }
                    },
                    selected = checked,
                    enabled = !added,
                    detail = if (added) "already added" else null
                )
            }
        }
    }
}
