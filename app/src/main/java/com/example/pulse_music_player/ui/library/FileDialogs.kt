package com.example.pulse_music_player.ui.library

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.files.FileChanges
import com.example.pulse_music_player.data.files.MoveRequest
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.engine.files.MUSIC_FOLDER
import com.example.pulse_music_player.engine.files.Place
import com.example.pulse_music_player.engine.files.canHoldMusic
import com.example.pulse_music_player.engine.files.folderMoveProblem
import com.example.pulse_music_player.engine.files.folderNameProblem
import com.example.pulse_music_player.ui.components.IconTile
import com.example.pulse_music_player.ui.components.ItemRow
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons

/** What a folder's menu or the New folder button asked for. */
internal enum class FolderTask { NEW, RENAME, MOVE, REMOVE }

/** Said wherever a whole folder gets a new path. */
private const val OTHER_FILES_STAY =
    "Covers and other files that are not songs stay in the old folder, because Android only " +
        "lets Pulse change music."

/**
 * Everything on screen that belongs to moving files: Android's question, the message at the
 * end, the folder picker and the small dialogs. [task] is a [FolderTask] name and a shown
 * folder path. It must always be composed, or Android's answer would be lost.
 */
@Composable
internal fun FileChangeDialogs(
    tracks: List<Track>?,
    library: LibraryRepository,
    changes: FileChanges,
    moveIds: LongArray?,
    task: List<String>?,
    onMoveClosed: () -> Unit,
    onTaskClosed: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val state by changes.state.collectAsState()

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { changes.answered(allowed = it.resultCode == Activity.RESULT_OK) }
    LaunchedEffect(state.question) {
        changes.takeQuestion()?.let { permission.launch(IntentSenderRequest.Builder(it).build()) }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            changes.messageShown()
        }
    }

    if (tracks == null || (moveIds == null && task == null)) return
    val loaded = rememberFolders(tracks, library, changes)
    if (loaded.failed) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, "Could not read the phone's folders", Toast.LENGTH_LONG).show()
            onMoveClosed()
            onTaskClosed()
        }
    }
    val model = loaded.model ?: return

    if (moveIds != null) {
        MoveSongs(model, changes, moveIds, onMoveClosed)
    }
    if (task != null) {
        val (kind, path) = task
        when (FolderTask.valueOf(kind)) {
            FolderTask.NEW -> NewFolder(model, changes, path, onTaskClosed) {}
            FolderTask.RENAME -> RenameFolder(model, changes, path, onTaskClosed)
            FolderTask.MOVE -> MoveFolder(model, changes, path, onTaskClosed)
            FolderTask.REMOVE -> RemoveFolder(model, changes, path, onTaskClosed)
        }
    }
}

/** The ids of the songs in the folder [from] and below it. */
private fun FolderModel.songsIn(from: Place): List<Long> =
    files.filter { place(it.folder)?.isWithin(from) == true }.map { it.song.id }

/** The Music folder of the storage [root], written as the phone writes it. */
private fun FolderModel.musicFolder(root: String): String =
    content(root).folders.firstOrNull { it.name.equals(MUSIC_FOLDER, ignoreCase = true) }?.path
        ?: "$root/$MUSIC_FOLDER"

/**
 * Asks for the name of a new folder inside [inside], or inside Music where Android allows no
 * music folder there. [onMade] gets the shown path of the new folder.
 */
@Composable
private fun NewFolder(
    model: FolderModel,
    changes: FileChanges,
    inside: String,
    onDismiss: () -> Unit,
    onMade: (String) -> Unit
) {
    val here = model.place(inside)
    val allowed = here != null && canHoldMusic(here.path)
    // The list of storages has no storage of its own, so the built-in one is taken.
    val parent = if (allowed) inside
    else model.musicFolder(inside.substringBefore('/').ifEmpty { "Internal storage" })
    val used = model.content(parent).folders.map { it.name }

    NameDialog(
        title = "New folder",
        note = if (allowed) "In ${parent.substringAfterLast('/')}."
        else "Android only lets Pulse make music folders inside Music, so it goes there.",
        initial = "",
        confirm = "Create",
        problem = { folderNameProblem(it, used) },
        onConfirm = { name ->
            model.place(parent)?.let {
                changes.createFolder(it.child(name))
                onMade("$parent/$name")
            }
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

@Composable
private fun RenameFolder(
    model: FolderModel, changes: FileChanges, path: String, onDismiss: () -> Unit
) {
    val from = model.place(path) ?: return
    val used = model.content(path.substringBeforeLast('/')).folders
        .map { it.name }.filter { !it.equals(from.name, ignoreCase = true) }
    NameDialog(
        title = "Rename folder",
        note = OTHER_FILES_STAY,
        initial = from.name,
        confirm = "Rename",
        problem = { typed ->
            folderNameProblem(typed, used)
                ?: folderMoveProblem(from, from.parent.child(typed.trim()), model.places)
        },
        onConfirm = { name ->
            val to = from.parent.child(name)
            changes.request(MoveRequest.Folder(model.songsIn(from), from, to.path))
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

/** A dialog with one name field. [problem] says why a name can't be used. */
@Composable
private fun NameDialog(
    title: String,
    note: String,
    initial: String,
    confirm: String,
    problem: (String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val wrong = problem(name)
    // Nothing is wrong yet while the field is as it was opened.
    val shownProblem = wrong.takeIf { name != initial }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    isError = shownProblem != null,
                    supportingText = shownProblem?.let { { Text(it) } },
                    singleLine = true
                )
                Text(note, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = wrong == null) {
                Text(confirm)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RemoveFolder(
    model: FolderModel, changes: FileChanges, path: String, onDismiss: () -> Unit
) {
    val place = model.place(path) ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove ${place.name}?") },
        text = { Text("The folder is empty. No files are deleted.") },
        confirmButton = {
            TextButton(onClick = {
                changes.removeFolder(place)
                onDismiss()
            }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Picks the folder for the songs [ids]. */
@Composable
private fun MoveSongs(
    model: FolderModel, changes: FileChanges, ids: LongArray, onDismiss: () -> Unit
) {
    val wanted = ids.toHashSet()
    val songs = model.files.filter { it.song.id in wanted }
    val roots = songs.map { it.folder.substringBefore('/') }.distinct()
    FolderPicker(
        model = model,
        changes = changes,
        title = "Move ${songCount(ids.size)}",
        roots = roots,
        hidden = null,
        note = { root ->
            val elsewhere = songs.count { it.folder.substringBefore('/') != root }
            if (elsewhere == 0) null
            else "${songCount(elsewhere)} on another storage will not move: Pulse can't move " +
                "between the built-in storage and the SD card yet."
        },
        problem = { target ->
            val there = songs.filter { it.folder.substringBefore('/') == target.substringBefore('/') }
            if (there.all { it.folder.equals(target, ignoreCase = true) }) {
                "These songs are in this folder already."
            } else null
        },
        onPick = { target ->
            model.place(target)?.let { changes.request(MoveRequest.Songs(ids.toList(), it)) }
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

/** Picks the folder that the folder [path] is moved into. */
@Composable
private fun MoveFolder(
    model: FolderModel, changes: FileChanges, path: String, onDismiss: () -> Unit
) {
    val from = model.place(path) ?: return
    // Where the folder would be inside the picked one.
    fun destination(target: String) = model.place(target)?.child(from.name)
    FolderPicker(
        model = model,
        changes = changes,
        title = "Move ${from.name}",
        roots = listOf(path.substringBefore('/')),
        hidden = path,
        note = { OTHER_FILES_STAY },
        problem = { target ->
            destination(target)?.let { folderMoveProblem(from, it, model.places) }
        },
        onPick = { target ->
            destination(target)?.let {
                changes.request(MoveRequest.Folder(model.songsIn(from), from, it.path))
            }
            onDismiss()
        },
        onDismiss = onDismiss
    )
}

/**
 * Browses the Music folder of one of the storages in [roots], because songs can only be moved
 * there. The folder [hidden] and what is in it can't be opened.
 */
@Composable
private fun FolderPicker(
    model: FolderModel,
    changes: FileChanges,
    title: String,
    roots: List<String>,
    hidden: String?,
    note: (root: String) -> String?,
    problem: (target: String) -> String?,
    onPick: (target: String) -> Unit,
    onDismiss: () -> Unit
) {
    // The open folder, or "" while the storage has to be picked first.
    var open by rememberSaveable {
        mutableStateOf(roots.singleOrNull()?.let { model.musicFolder(it) }.orEmpty())
    }
    var naming by rememberSaveable { mutableStateOf(false) }
    // Music is the highest folder that can be picked.
    val atTop = open.count { it == '/' } <= 1
    fun up() {
        when {
            !atTop -> open = open.substringBeforeLast('/')
            open.isNotEmpty() && roots.size > 1 -> open = ""
            else -> onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { up() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                ScreenTitle(title, onBack = { up() }) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
                Text(
                    if (open.isEmpty()) "Which storage?" else open.replace("/", " › "),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                val folders = if (open.isEmpty()) emptyList() else {
                    model.content(open).folders.filter { it.path != hidden }
                }
                LazyColumn(Modifier.weight(1f)) {
                    if (open.isEmpty()) {
                        items(roots) { root ->
                            ItemRow(
                                title = root,
                                detail = MUSIC_FOLDER,
                                onClick = { open = model.musicFolder(root) },
                                leading = { IconTile(PulseIcons.Folder) }
                            )
                        }
                    } else {
                        items(folders, key = { it.path }) { folder ->
                            ItemRow(
                                title = folder.name,
                                detail = if (folder.songs.isEmpty()) "Empty"
                                else songCount(folder.songs.size),
                                onClick = { open = folder.path },
                                leading = { IconTile(PulseIcons.Folder) }
                            )
                        }
                    }
                }
                if (open.isNotEmpty()) {
                    val wrong = problem(open)
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOfNotNull(wrong, note(open.substringBefore('/'))).forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(onClick = { onPick(open) }, enabled = wrong == null) {
                                Text("Move here")
                            }
                            TextButton(onClick = { naming = true }) { Text("New folder") }
                        }
                    }
                }
            }
        }
    }

    if (naming) {
        NewFolder(model, changes, open, onDismiss = { naming = false }, onMade = { open = it })
    }
}
