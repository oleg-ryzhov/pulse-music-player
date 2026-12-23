package com.example.pulse_music_player.ui.library

import android.content.Context
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.nowplaying.CoverArt
import com.example.pulse_music_player.ui.swipeActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The list of albums or artists, and the songs of the one that is open. */
@Composable
fun GroupsView(
    tracks: List<Track>,
    albums: Boolean,
    query: String,
    player: PlayerController,
    menuFor: (Track) -> List<MenuAction>,
    modifier: Modifier = Modifier
) {
    var open by rememberSaveable(albums) { mutableStateOf<String?>(null) }
    val groups = remember(tracks, albums) {
        groupByName(tracks, if (albums) "Unknown album" else "Unknown artist") {
            if (albums) it.album else it.artist
        }
    }
    val group = groups.firstOrNull { it.name == open }

    if (group == null) {
        val shown = groups.filter { it.name.contains(query.trim(), ignoreCase = true) }
        LazyColumn(modifier.fillMaxSize()) {
            items(count = shown.size, key = { shown[it].name }) { index ->
                val entry = shown[index]
                ListItem(
                    modifier = Modifier.clickable { open = entry.name },
                    leadingContent = {
                        CoverArt(entry.items.first().mediaStoreId, Modifier.size(56.dp), maxPx = 160)
                    },
                    headlineContent = {
                        Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = { Text("${entry.items.size} songs") }
                )
            }
        }
        return
    }

    BackHandler { open = null }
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
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = { open = null }) { Text("← Back") }
                Text(
                    group.name,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Row {
                    TextButton(onClick = { player.play(songs, 0) }) { Text("Play") }
                    TextButton(onClick = { player.playShuffled(songs) }) { Text("Shuffle") }
                }
            }
        }
        items(count = songs.size, key = { songs[it].id }) { index ->
            val track = songs[index]
            ListItem(
                modifier = Modifier
                    .swipeActions(track.id, onRight = { player.playNext(listOf(track)) })
                    .clickable { player.play(songs, index) },
                headlineContent = {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = { Text(track.artist ?: "Unknown artist", maxLines = 1) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDuration(track.durationMs))
                        TrackMenu(menuFor(track))
                    }
                }
            )
        }
    }
}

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
