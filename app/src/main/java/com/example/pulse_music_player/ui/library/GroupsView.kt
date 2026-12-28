package com.example.pulse_music_player.ui.library

import android.content.Context
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.ItemRow
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.nowplaying.CoverArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The list of albums or artists, and the songs of the one that is open. */
@Composable
internal fun GroupsView(
    list: SongList,
    tracks: List<Track>,
    albums: Boolean,
    query: String,
    modifier: Modifier = Modifier
) {
    var open by rememberSaveable(albums) { mutableStateOf<String?>(null) }
    // Searching leaves the open album, because it looks through all of them.
    var lastQuery by rememberSaveable { mutableStateOf(query) }
    if (lastQuery != query) {
        lastQuery = query
        if (query.isNotBlank()) open = null
    }
    // Kept here, so the list is where it was after an album was open.
    val groupsScroll = rememberLazyListState()
    val groups = remember(tracks, albums) {
        groupByName(tracks, if (albums) "Unknown album" else UNKNOWN_ARTIST) {
            if (albums) it.album else it.artist
        }
    }
    val group = groups.firstOrNull { it.name == open }

    if (group == null) {
        val shown = groups.filter { it.name.contains(query.trim(), ignoreCase = true) }
        if (shown.isEmpty()) {
            EmptyState(
                PulseIcons.Search, if (albums) "No albums match" else "No artists match", modifier,
                text = "Songs are found under Folders and Songs."
            )
            return
        }
        LazyColumn(modifier.fillMaxSize(), state = groupsScroll) {
            items(count = shown.size, key = { shown[it].name }) { index ->
                val entry = shown[index]
                ItemRow(
                    title = entry.name,
                    detail = songCount(entry.items.size),
                    onClick = { open = entry.name },
                    leading = {
                        CoverArt(entry.items.first().mediaStoreId, Modifier.size(48.dp), maxPx = 160)
                    }
                )
            }
        }
        return
    }

    BackHandler(enabled = !list.backTaken) { open = null }
    val context = LocalContext.current.applicationContext
    // An album plays in its own track order, which only the phone's media index knows.
    val songs by produceState(group.items, group) {
        value = if (albums) {
            val numbers = withContext(Dispatchers.IO) { trackNumbers(context, group.items) }
            group.items.sortedBy { numbers[it.mediaStoreId] ?: Int.MAX_VALUE }
        } else {
            group.items.sortedBy { it.title.lowercase() }
        }
    }
    Column(modifier.fillMaxSize()) {
        ScreenTitle(group.name, onBack = { open = null })
        SongListHeader(list, songs)
        LazyColumn(Modifier.fillMaxSize()) {
            items(count = songs.size, key = { songs[it].id }) { ListedSong(list, songs, it) }
        }
    }
}

/** The number of each song on its album, for the songs that have one. */
private fun trackNumbers(context: Context, tracks: List<Track>): Map<Long, Int> {
    val ids = tracks.map { it.mediaStoreId }.toHashSet()
    val result = HashMap<Long, Int>()
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TRACK),
        null, null, null
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            val id = cursor.getLong(0)
            val number = cursor.getInt(1)
            if (id in ids && number > 0) result[id] = number
        }
    }
    return result
}
