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
import com.example.pulse_music_player.data.files.FileChanges
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.data.scan.FileDetails
import com.example.pulse_music_player.engine.files.MUSIC_FOLDER
import com.example.pulse_music_player.engine.files.Place
import com.example.pulse_music_player.engine.files.canHoldMusic
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.IconLabel
import com.example.pulse_music_player.ui.components.IconTile
import com.example.pulse_music_player.ui.components.ItemRow
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import kotlin.coroutines.cancellation.CancellationException

/** The folders of the phone, with the empty ones made in Pulse. */
internal class FolderModel(
    val files: List<FiledSong<Track>>,
    /** The shown paths of the folders made in Pulse. */
    val empty: List<String>,
    private val storages: Map<String, String>,
    private val made: List<Place>
) {
    fun content(path: String): FolderContent<Track> = folderContent(files, path, empty)

    /** Null for the list of storages. */
    fun place(shown: String): Place? = placeOf(shown, storages)

    /** Every folder that has songs in it, and every one made in Pulse. */
    val places: List<Place> by lazy {
        files.map { it.folder }.distinct().mapNotNull(::place) + made
    }

    /** True for an empty folder made in Pulse, which can be removed again. */
    fun canRemove(folder: SubFolder<Track>): Boolean {
        val place = place(folder.path) ?: return false
        return folder.songs.isEmpty() && content(folder.path).folders.isEmpty() &&
            made.any { it.sameAs(place) }
    }
}

/** Reads where the files are. Null while loading, and when [failed] is then true. */
internal class LoadedFolders(val model: FolderModel?, val failed: Boolean, val retry: () -> Unit)

/** The folders, read again when songs come or go, after a scan and after a change in Pulse. */
@Composable
internal fun rememberFolders(
    tracks: List<Track>,
    library: LibraryRepository,
    changes: FileChanges
): LoadedFolders {
    val scan by library.scanState.collectAsState()
    val change by changes.state.collectAsState()
    var details by remember { mutableStateOf(library.lastFileDetails) }
    var made by remember { mutableStateOf(changes.lastMadeFolders) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // Only a changed set of songs matters. The song list itself changes all the time while
    // songs are being measured. A finished scan matters too: files may have been moved.
    val songIds = remember(tracks) { tracks.mapTo(HashSet()) { it.mediaStoreId } }
    LaunchedEffect(songIds, scan is ScanState.Scanning, change.version, attempt) {
        failed = false
        try {
            details = library.fileDetails()
            made = changes.madeFolders()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val loadedDetails = details
    val loadedMade = made
    val model = remember(tracks, loadedDetails, loadedMade) {
        if (loadedDetails == null || loadedMade == null) null
        else folderModel(tracks, loadedDetails, loadedMade)
    }
    return LoadedFolders(model, failed) { attempt++ }
}

/** What can be done to folders. Null on phones where Pulse can't move files. */
class FolderMenu(
    val onNewFolder: (inside: String) -> Unit,
    val onRename: (path: String) -> Unit,
    val onMove: (path: String) -> Unit,
    val onRemove: (path: String) -> Unit
)

/**
 * The phone's own folders, as a file manager shows them: first the folders, then the songs in
 * the order of their file names. Folders without music are left out, because Android only
 * tells a music player about music files. Folders made in Pulse are shown even while empty.
 */
@Composable
internal fun FoldersView(
    list: SongList,
    tracks: List<Track>,
    library: LibraryRepository,
    changes: FileChanges,
    menu: FolderMenu?,
    modifier: Modifier = Modifier
) {
    val loaded = rememberFolders(tracks, library, changes)
    var wanted by rememberSaveable { mutableStateOf("") }

    val model = loaded.model
    if (model == null) {
        if (loaded.failed) {
            EmptyState(PulseIcons.Folder, "Could not read the phone's folders", modifier) {
                Button(onClick = loaded.retry) { Text("Try again") }
            }
        } else {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val top = remember(model) { topFolder(model.files, model.empty) }
    val path = remember(model, wanted) { existingFolder(model.files, wanted, model.empty) }
    val content = remember(model, path) { model.content(path) }
    val all = remember(content) { content.all }
    BackHandler(enabled = path != top && !list.backTaken) {
        wanted = path.substringBeforeLast('/', "")
    }

    // Remembers how far each folder was scrolled, for going back up.
    val scrollStates = rememberSaveableStateHolder()
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { FolderPath(path, top, onOpen = { wanted = it }) }
            if (menu != null && list.selected == null) {
                TextButton(onClick = { menu.onNewFolder(path) }) {
                    IconLabel(PulseIcons.Add, "New folder")
                }
            }
        }
        SongListHeader(list, all)
        if (content.folders.isEmpty() && content.songs.isEmpty()) {
            EmptyState(
                PulseIcons.Folder, "This folder is empty",
                text = "Move songs here from a song's menu."
            )
        } else {
            scrollStates.SaveableStateProvider(path) {
                LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize()) {
                    items(count = content.folders.size, key = { content.folders[it].path }) { index ->
                        val folder = content.folders[index]
                        FolderRow(list, model, folder, menu, onOpen = { wanted = folder.path })
                    }
                    items(count = content.songs.size, key = { content.songs[it].id }) { index ->
                        ListedSong(list, content.songs, index)
                    }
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

/** Joins the songs in the library and the folders made in Pulse with where their files are. */
private fun folderModel(
    tracks: List<Track>,
    details: Map<Long, FileDetails>,
    made: List<Place>
): FolderModel {
    // A song without details was deleted a moment ago, and the next scan removes it.
    val known = tracks.mapNotNull { track -> details[track.mediaStoreId]?.let { track to it } }
    // Named together with the songs, so both call a card the same.
    val places = known.map { (_, file) -> file.storage to file.folder } +
        made.map { it.volume to it.path }
    val paths = folderPaths(places)
    val files = known.mapIndexed { index, (track, file) ->
        FiledSong(paths[index], file.fileName ?: track.title, track)
    }
    return FolderModel(files, paths.drop(known.size), storageNames(places, paths), made)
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
private fun FolderRow(
    list: SongList,
    model: FolderModel,
    folder: SubFolder<Track>,
    menu: FolderMenu?,
    onOpen: () -> Unit
) {
    val player = list.player
    ItemRow(
        title = folder.name,
        detail = if (folder.songs.isEmpty()) "Empty" else songCount(folder.songs.size),
        onClick = onOpen,
        leading = { IconTile(PulseIcons.Folder) }
    ) {
        if (list.selected == null) {
            val any = folder.songs.isNotEmpty()
            val actions = mutableListOf(
                MenuAction("Play", any) { player.play(folder.songs, 0) },
                MenuAction("Play next", any) { player.playNext(folder.songs) },
                MenuAction("Add to queue", any) { player.addToQueue(folder.songs) },
                MenuAction("Add to playlist…", any) { list.onAddToPlaylist(folder.songs) }
            )
            val place = model.place(folder.path)
            // A whole storage has an empty path, and can't be changed.
            if (menu != null && place != null && place.path.isNotEmpty()) {
                if (canHoldMusic(place.parent.path)) {
                    actions += MenuAction("Rename…") { menu.onRename(folder.path) }
                }
                // Music itself has nowhere to go: everything it could move to is inside it.
                if (!place.path.equals("$MUSIC_FOLDER/", ignoreCase = true)) {
                    actions += MenuAction("Move to…") { menu.onMove(folder.path) }
                }
                if (model.canRemove(folder)) {
                    actions += MenuAction("Remove folder") { menu.onRemove(folder.path) }
                }
            }
            TrackMenu(actions)
        }
    }
}
