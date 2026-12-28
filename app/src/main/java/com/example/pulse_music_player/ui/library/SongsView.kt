package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.nowplaying.CoverArt

/** Every song on the phone in one list, with an order, filters and three layouts. */
@Composable
internal fun SongsView(
    list: SongList,
    tracks: List<Track>,
    tagsByTrack: Map<Long, Set<String>>,
    allTags: List<String>,
    query: String,
    /** Starts choosing songs before any is ticked. */
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sortIndex by rememberSaveable { mutableIntStateOf(0) }
    var viewIndex by rememberSaveable { mutableIntStateOf(0) }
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
    val sort = LibrarySort.entries[sortIndex]
    val view = LibraryView.entries[viewIndex]
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val shown = remember(tracks, tagsByTrack, filter, query, sort) {
        tracks.applyFilter(filter, tagsByTrack).search(query, sort)
    }
    val genres = remember(tracks) { genresOf(tracks) }

    // A new order or filter starts at the top. A new search does too, but coming back to
    // this list must not, so the last search is remembered.
    fun scrollToTop() {
        listState.requestScrollToItem(0)
        gridState.requestScrollToItem(0)
    }
    var lastQuery by rememberSaveable { mutableStateOf(query) }
    if (lastQuery != query) {
        lastQuery = query
        scrollToTop()
    }

    Column(modifier.fillMaxSize()) {
        FilterBar(
            sort = sort,
            onSort = {
                sortIndex = it.ordinal
                scrollToTop()
            },
            filter = filter,
            genres = genres,
            tags = allTags,
            onChange = {
                filterGenres = ArrayList(it.genres)
                filterTags = ArrayList(it.tags)
                energyIndex = it.energy?.ordinal ?: -1
                untagged = it.untagged
                scrollToTop()
            }
        )

        SongListHeader(
            list = list,
            songs = shown,
            note = if (shown.size == tracks.size) songCount(tracks.size)
            else "${shown.size} of ${songCount(tracks.size)}"
        ) {
            TrackMenu(
                listOf(MenuAction("Select songs", shown.isNotEmpty(), onSelect)) +
                    LibraryView.entries.filter { it != view }.map {
                        MenuAction("Show as ${it.label.lowercase()}") { viewIndex = it.ordinal }
                    }
            )
        }

        if (shown.isEmpty()) {
            EmptyState(
                PulseIcons.Search, "No songs match", text = "Try another word or fewer filters."
            )
        } else if (view == LibraryView.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(count = shown.size, key = { shown[it].id }) { SongCell(list, shown, it) }
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(count = shown.size, key = { shown[it].id }) { index ->
                    // The energy explains the order when the list is sorted by it.
                    val energy = shown[index].energy
                        ?.takeIf { sort == LibrarySort.ENERGY }?.let { "energy $it" }
                    ListedSong(
                        list, shown, index, compact = view == LibraryView.COMPACT, detail = energy
                    )
                }
            }
        }
    }
}

/** One song in the grid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongCell(list: SongList, songs: List<Track>, index: Int) {
    val track = songs[index]
    val choosing = list.selected != null
    Card(
        modifier = Modifier
            .padding(6.dp)
            // Keeps the touch effect inside the round corners.
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = {
                    if (choosing) list.onToggle(track) else list.player.play(songs, index)
                },
                onLongClickLabel = "Select",
                onLongClick = { list.onToggle(track) }
            )
    ) {
        CoverArt(
            track.mediaStoreId, Modifier.fillMaxWidth().aspectRatio(1f), maxPx = 320, corner = 0.dp
        )
        Row(
            // As high as the menu button, so ticking songs does not move the grid.
            Modifier.heightIn(min = 64.dp).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (track.mediaStoreId == list.playingId) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist ?: UNKNOWN_ARTIST,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (choosing) {
                Checkbox(
                    checked = track.id in list.selected.orEmpty(),
                    onCheckedChange = null,
                    modifier = Modifier.padding(12.dp)
                )
            } else {
                TrackMenu(list.menuFor(track))
            }
        }
    }
}
