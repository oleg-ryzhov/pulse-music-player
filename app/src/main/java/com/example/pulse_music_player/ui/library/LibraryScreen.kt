package com.example.pulse_music_player.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.files.FileChanges
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.isShortScreen
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import kotlinx.coroutines.launch

/** The four ways to look at the same music. The phone's own folders come first. */
private enum class Section(val label: String) {
    FOLDERS("Folders"), SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists")
}

/**
 * The Music tab: every song on the phone, by folder, song, album or artist. Search, the
 * song menu and choosing several songs work the same in all four.
 */
@Composable
fun LibraryScreen(
    repository: LibraryRepository,
    tagRepository: TagRepository,
    playlistRepository: PlaylistRepository,
    player: PlayerController,
    songGraphs: SongGraphs,
    fileChanges: FileChanges,
    modifier: Modifier = Modifier
) {
    // Null until the database answers, so the saved scroll position is not lost.
    val loadedTracks by repository.tracks.collectAsState(initial = null)
    val loadedTags by tagRepository.tagsByTrack.collectAsState(initial = null)
    val allTags by tagRepository.allTags.collectAsState(initial = emptyList())
    val scanState by repository.scanState.collectAsState()
    val playing by player.state.collectAsState()
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var sectionIndex by rememberSaveable { mutableIntStateOf(0) }
    val section = Section.entries[sectionIndex]
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // The ticked songs in the order they were ticked, or null when none are being chosen.
    var selected by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var addIds by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var tagIds by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var detailsId by rememberSaveable { mutableStateOf<Long?>(null) }
    // The songs to move, while the folder for them is being picked.
    var moveIds by rememberSaveable { mutableStateOf<LongArray?>(null) }
    // What is being done to a folder: its kind and the shown path.
    var folderTask by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    fun startTask(kind: FolderTask, path: String) {
        folderTask = arrayListOf(kind.name, path)
    }
    // The songs stay ticked until a move really happened.
    val changes by fileChanges.state.collectAsState()
    var movesSeen by rememberSaveable { mutableIntStateOf(changes.movesDone) }
    LaunchedEffect(changes.movesDone) {
        if (changes.movesDone != movesSeen) selected = null
        movesSeen = changes.movesDone
    }
    val folderMenu = if (!fileChanges.canMove) null else FolderMenu(
        onNewFolder = { startTask(FolderTask.NEW, it) },
        onRename = { startTask(FolderTask.RENAME, it) },
        onMove = { startTask(FolderTask.MOVE, it) },
        onRemove = { startTask(FolderTask.REMOVE, it) }
    )
    // True after the user asked for a scan. The one at every start says nothing when it is done.
    var askedToScan by rememberSaveable { mutableStateOf(false) }

    fun closeSearch() {
        searching = false
        query = ""
    }

    fun scan() {
        askedToScan = true
        repository.rescan()
    }

    // Scan once per app start. The menu covers later scans.
    LaunchedEffect(Unit) { if (repository.scanState.value == ScanState.Idle) repository.rescan() }
    LaunchedEffect(scanState) {
        val done = scanState as? ScanState.Done ?: return@LaunchedEffect
        if (askedToScan) Toast.makeText(context, scanResult(done), Toast.LENGTH_SHORT).show()
        askedToScan = false
    }

    val tracks = loadedTracks
    val tagsByTrack = loadedTags
    // The saved scroll positions wait inside this until everything is loaded.
    val sections = rememberSaveableStateHolder()

    val list = SongList(
        player = player,
        playingId = playing.mediaStoreId,
        selected = remember(selected) { selected?.toHashSet() },
        menuFor = { track ->
            val favorite = FAVORITE_TAG in tagsByTrack?.get(track.id).orEmpty()
            listOfNotNull(
                MenuAction("Play next") { player.playNext(listOf(track)) },
                MenuAction("Add to queue") { player.addToQueue(listOf(track)) },
                MenuAction("Add to playlist…") { addIds = longArrayOf(track.id) },
                MenuAction(if (favorite) "Remove from favorites" else "Add to favorites") {
                    scope.launch { tagRepository.setTag(track.id, FAVORITE_TAG, !favorite) }
                },
                MenuAction("Move to folder…") { moveIds = longArrayOf(track.id) }
                    .takeIf { fileChanges.canMove },
                MenuAction("Song details") { detailsId = track.id }
            )
        },
        onAddToPlaylist = { songs -> addIds = songs.map { it.id }.toLongArray() },
        onToggle = { track ->
            focus.clearFocus()
            val now = selected ?: LongArray(0)
            selected = if (track.id in now) now.filter { it != track.id }.toLongArray()
            else now + track.id
        },
        selectionBar = { shown ->
            val ids = selected ?: LongArray(0)
            fun ticked(): List<Track> {
                val byId = tracks.orEmpty().associateBy { it.id }
                return ids.toList().mapNotNull { byId[it] }
            }
            SelectionBar(
                count = ids.size,
                // Adds every song now shown, and keeps the ones ticked in other places.
                onSelectAll = {
                    val before = ids.toHashSet()
                    selected = ids + shown.map { it.id }.filter { it !in before }
                },
                onPlayNext = {
                    player.playNext(ticked())
                    selected = null
                },
                onQueue = {
                    player.addToQueue(ticked())
                    selected = null
                },
                onAdd = { addIds = ids },
                onTag = { tagIds = ids },
                onCancel = { selected = null },
                onMove = if (fileChanges.canMove) {
                    { moveIds = ids }
                } else null
            )
        },
        // With words in the search, back first leaves an album that was found with them.
        backTaken = selected != null || (searching && query.isBlank())
    )

    // Android asks the handler that was added last. So the ones inside the folders and albums
    // come before these, and they step aside when [SongList.backTaken] says so.
    BackHandler(enabled = searching) { closeSearch() }
    BackHandler(enabled = selected != null) { selected = null }

    val actions: @Composable () -> Unit = {
        IconButton(onClick = { searching = true }) {
            Icon(PulseIcons.Search, contentDescription = "Search")
        }
        TrackMenu(
            listOf(MenuAction("Look for new music", scanState != ScanState.Scanning) { scan() })
        )
    }
    val sectionTabs: @Composable () -> Unit = {
        SectionTabs(section) {
            selected = null
            sectionIndex = it.ordinal
        }
    }

    Column(modifier.fillMaxSize()) {
        if (searching) {
            SearchField(query, onChange = { query = it }, onClose = { closeSearch() })
            if (!isShortScreen()) sectionTabs()
        } else if (isShortScreen()) {
            // Held sideways every row counts, so the tabs take the place of the title.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { sectionTabs() }
                actions()
            }
        } else {
            ScreenTitle("Music") { actions() }
            sectionTabs()
        }

        if (scanState is ScanState.Failed) {
            Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Could not look for new music.",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { scan() }) { Text("Try again") }
            }
        }

        when {
            tracks == null || tagsByTrack == null -> {}
            tracks.isEmpty() -> NoMusic(scanning = scanState == ScanState.Scanning) { scan() }
            // A search has a place of its own, so closing it leads back to the same folder.
            else -> sections.SaveableStateProvider(
                if (section == Section.FOLDERS && query.isNotBlank()) "Found" else section.name
            ) {
                when (section) {
                    Section.FOLDERS ->
                        if (query.isBlank()) {
                            FoldersView(list, tracks, repository, fileChanges, folderMenu)
                        } else {
                            FoundSongs(list, tracks, query)
                        }
                    Section.SONGS -> SongsView(
                        list = list,
                        tracks = tracks,
                        tagsByTrack = tagsByTrack,
                        allTags = allTags.map { it.name },
                        query = query,
                        onSelect = {
                            focus.clearFocus()
                            selected = LongArray(0)
                        }
                    )
                    Section.ALBUMS -> GroupsView(list, tracks, albums = true, query)
                    Section.ARTISTS -> GroupsView(list, tracks, albums = false, query)
                }
            }
        }
    }

    FileChangeDialogs(
        tracks = tracks,
        library = repository,
        changes = fileChanges,
        moveIds = moveIds,
        task = folderTask,
        onMoveClosed = { moveIds = null },
        onTaskClosed = { folderTask = null }
    )

    // Reads the song from the live list, so the details also survive rotation.
    TrackDialogs(
        addIds = addIds,
        tagIds = tagIds,
        details = detailsId?.let { id -> tracks?.firstOrNull { it.id == id } },
        playlistRepository = playlistRepository,
        tagRepository = tagRepository,
        songGraphs = songGraphs,
        playerController = player,
        onAddClosed = { done ->
            addIds = null
            if (done) selected = null
        },
        onTagClosed = { done ->
            tagIds = null
            if (done) selected = null
        },
        onDetailsClosed = { detailsId = null }
    )
}

/** Folders, Songs, Albums and Artists. They scroll when large letters make them too wide. */
@Composable
private fun SectionTabs(section: Section, onChange: (Section) -> Unit) {
    val tabs: @Composable () -> Unit = {
        Section.entries.forEach { entry ->
            Tab(
                selected = section == entry,
                onClick = { onChange(entry) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
    if (LocalDensity.current.fontScale > 1.2f) {
        PrimaryScrollableTabRow(
            selectedTabIndex = section.ordinal,
            containerColor = Color.Transparent,
            edgePadding = 0.dp,
            tabs = tabs
        )
    } else {
        PrimaryTabRow(
            selectedTabIndex = section.ordinal,
            containerColor = Color.Transparent,
            tabs = tabs
        )
    }
}

/** What a scan found, in words: "2 new songs, 1 removed". */
private fun scanResult(done: ScanState.Done): String {
    val parts = listOfNotNull(
        done.added.takeIf { it > 0 }?.let { if (it == 1) "1 new song" else "$it new songs" },
        done.removed.takeIf { it > 0 }?.let { "$it removed" }
    )
    return if (parts.isEmpty()) "No new songs" else parts.joinToString(", ")
}

/** Takes the place of the title while searching. The keyboard opens by itself. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    // Not when coming back to an old search, where the keyboard would cover the results.
    LaunchedEffect(Unit) { if (query.isEmpty()) requester.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .focusRequester(requester),
        placeholder = { Text("Title, artist or album") },
        singleLine = true,
        leadingIcon = {
            IconButton(onClick = onClose) {
                Icon(PulseIcons.Back, contentDescription = "Close search")
            }
        },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }) {
                    Icon(PulseIcons.Close, contentDescription = "Clear search")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

/** Shown instead of all lists until the first music is found. */
@Composable
private fun NoMusic(scanning: Boolean, onScan: () -> Unit) {
    if (scanning) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Looking for music…", Modifier.padding(top = 16.dp))
            }
        }
    } else {
        EmptyState(
            PulseIcons.Library,
            "No music on this phone",
            text = "Copy some songs to the phone, then look again."
        ) { Button(onClick = onScan) { Text("Look again") } }
    }
}
