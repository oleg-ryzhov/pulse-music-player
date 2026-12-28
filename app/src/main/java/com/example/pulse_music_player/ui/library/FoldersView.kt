package com.example.pulse_music_player.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.data.scan.FileDetails
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.IconTile
import com.example.pulse_music_player.ui.components.ItemRow
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import kotlin.coroutines.cancellation.CancellationException

/**
 * The phone's own folders, as a file manager shows them: first the folders, then the songs in
 * the order of their file names. Folders without music are left out, because Android only
 * tells a music player about music files.
 */
@Composable
internal fun FoldersView(
    list: SongList,
    tracks: List<Track>,
    library: LibraryRepository,
    modifier: Modifier = Modifier
) {
    val scan by library.scanState.collectAsState()
    var details by remember { mutableStateOf(library.lastFileDetails) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // Only a changed set of songs matters. The song list itself changes all the time while
    // songs are being measured. A finished scan matters too: files may have been moved.
    val songIds = remember(tracks) { tracks.mapTo(HashSet()) { it.mediaStoreId } }
    LaunchedEffect(songIds, scan is ScanState.Scanning, attempt) {
        failed = false
        try {
            details = library.fileDetails()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    var wanted by rememberSaveable { mutableStateOf("") }

    val loadedDetails = details
    if (loadedDetails == null) {
        if (failed) {
            EmptyState(PulseIcons.Folder, "Could not read the phone's folders", modifier) {
                Button(onClick = { attempt++ }) { Text("Try again") }
            }
        } else {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val files = remember(tracks, loadedDetails) { filedSongs(tracks, loadedDetails) }
    val top = remember(files) { topFolder(files) }
    val path = remember(files, wanted) { existingFolder(files, wanted) }
    val content = remember(files, path) { folderContent(files, path) }
    val all = remember(content) { content.all }
    BackHandler(enabled = path != top && !list.backTaken) {
        wanted = path.substringBeforeLast('/', "")
    }

    // Remembers how far each folder was scrolled, for going back up.
    val scrollStates = rememberSaveableStateHolder()
    Column(modifier.fillMaxSize()) {
        FolderPath(path, top, onOpen = { wanted = it })
        SongListHeader(list, all)
        scrollStates.SaveableStateProvider(path) {
            LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize()) {
                items(count = content.folders.size, key = { content.folders[it].path }) { index ->
                    val folder = content.folders[index]
                    FolderRow(list, folder, onOpen = { wanted = folder.path })
                }
                items(count = content.songs.size, key = { content.songs[it].id }) { index ->
                    ListedSong(list, content.songs, index)
                }
            }
        }
    }
}

/** The songs from every folder that match a search. */
@Composable
internal fun FoundSongs(list: SongList, tracks: List<Track>, query: String) {
    val found = remember(tracks, query) { tracks.search(query, LibrarySort.TITLE) }
    Column(Modifier.fillMaxSize()) {
        SongListHeader(list, found)
        if (found.isEmpty()) {
            EmptyState(PulseIcons.Search, "No songs match", text = "Try another word.")
        } else {
            // Another search starts at the top of its own list.
            key(query) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(count = found.size, key = { found[it].id }) {
                        ListedSong(list, found, it)
                    }
                }
            }
        }
    }
}

/** Joins the songs in the library with where their files are. */
private fun filedSongs(
    tracks: List<Track>,
    details: Map<Long, FileDetails>
): List<FiledSong<Track>> {
    // A song without details was deleted a moment ago, and the next scan removes it.
    val known = tracks.mapNotNull { track -> details[track.mediaStoreId]?.let { track to it } }
    val paths = folderPaths(known.map { (_, file) -> file.storage to file.folder })
    return known.mapIndexed { index, (track, file) ->
        FiledSong(paths[index], file.fileName ?: track.title, track)
    }
}

/** Where the user is, such as "Internal storage › Music › Rock". Tapping a part goes there. */
@Composable
private fun FolderPath(path: String, top: String, onOpen: (String) -> Unit) {
    val scroll = rememberScrollState()
    // The open folder is the last part, so it must be in sight when the path is long.
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(
        Modifier.horizontalScroll(scroll).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (top.isEmpty()) PathPart("Storage", open = path.isEmpty()) { onOpen("") }
        val parts = if (path.isEmpty()) emptyList() else path.split('/')
        parts.forEachIndexed { index, name ->
            if (index > 0 || top.isEmpty()) {
                Icon(
                    PulseIcons.Forward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            PathPart(name, open = index == parts.lastIndex) {
                onOpen(parts.take(index + 1).joinToString("/"))
            }
        }
    }
}

/** One folder of the path. The [open] one is where the user is, so it cannot be pressed. */
@Composable
private fun PathPart(name: String, open: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = !open,
        colors = ButtonDefaults.textButtonColors(
            disabledContentColor = MaterialTheme.colorScheme.onSurface
        )
    ) { Text(name, maxLines = 1) }
}

/** A folder in the list. Its menu works on all songs in it and in the folders below. */
@Composable
private fun FolderRow(list: SongList, folder: SubFolder<Track>, onOpen: () -> Unit) {
    val player = list.player
    ItemRow(
        title = folder.name,
        detail = songCount(folder.songs.size),
        onClick = onOpen,
        leading = { IconTile(PulseIcons.Folder) }
    ) {
        if (list.selected == null) {
            TrackMenu(
                listOf(
                    MenuAction("Play") { player.play(folder.songs, 0) },
                    MenuAction("Play next") { player.playNext(folder.songs) },
                    MenuAction("Add to queue") { player.addToQueue(folder.songs) },
                    MenuAction("Add to playlist…") { list.onAddToPlaylist(folder.songs) }
                )
            )
        }
    }
}
