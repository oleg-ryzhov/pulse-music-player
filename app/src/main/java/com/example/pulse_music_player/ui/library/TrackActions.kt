package com.example.pulse_music_player.ui.library

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.data.repo.parseTagInput
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.icons.PulseIcons
import kotlinx.coroutines.launch

/** One entry of a row's three-dot menu. */
class MenuAction(val label: String, val enabled: Boolean = true, val run: () -> Unit)

/** The three-dot menu of a song, a folder, a playlist or a screen. */
@Composable
fun TrackMenu(actions: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                PulseIcons.More,
                contentDescription = "More options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    enabled = action.enabled,
                    onClick = {
                        open = false
                        action.run()
                    }
                )
            }
        }
    }
}

/**
 * The dialogs behind "Add to playlist", "Tag" and "Song details", shared by the library
 * and playlist screens. A null argument means that dialog is closed.
 */
@Composable
fun TrackDialogs(
    addIds: LongArray?,
    tagIds: LongArray?,
    details: Track?,
    playlistRepository: PlaylistRepository,
    tagRepository: TagRepository,
    songGraphs: SongGraphs,
    playerController: PlayerController,
    onAddClosed: (done: Boolean) -> Unit,
    onTagClosed: (done: Boolean) -> Unit,
    onDetailsClosed: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val renamer = (context as PulseApp).container.songRenamer
    val playlists by playlistRepository.playlists.collectAsState(initial = emptyList())
    val tags by tagRepository.allTags.collectAsState(initial = emptyList())

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    if (details != null) {
        TrackSheet(
            track = details,
            tagRepository = tagRepository,
            renamer = renamer,
            songGraphs = songGraphs,
            playerController = playerController,
            onDismiss = onDetailsClosed
        )
    }

    if (addIds != null) {
        val ids = addIds.toList()
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlist ->
                playlistRepository.addTracks(playlist.id, ids) { added ->
                    toast("Added $added of ${ids.size} to ${playlist.name}")
                }
                onAddClosed(true)
            },
            onCreate = { name ->
                playlistRepository.createWithTracks(name, ids)
                toast("Playlist created")
                onAddClosed(true)
            },
            onDismiss = { onAddClosed(false) }
        )
    }

    if (tagIds != null) {
        var text by rememberSaveable { mutableStateOf("") }
        val ids = tagIds.toList()
        fun add(names: List<String>) {
            scope.launch {
                val changed = tagRepository.addTags(ids, names)
                toast("Tagged $changed of ${ids.size}")
                onTagClosed(true)
            }
        }
        AlertDialog(
            onDismissRequest = { onTagClosed(false) },
            title = { Text("Add tags") },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("New tags, comma separated") },
                        singleLine = true
                    )
                    Box {
                        TrackTagPicker(tags.map { it.name }) { add(listOf(it)) }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { add(parseTagInput(text)) },
                    enabled = parseTagInput(text).isNotEmpty()
                ) { Text("Add tags") }
            },
            dismissButton = { TextButton(onClick = { onTagClosed(false) }) { Text("Cancel") } }
        )
    }
}

/** A menu of the tags that exist already. Shows nothing when there are none. */
@Composable
private fun TrackTagPicker(names: List<String>, onPick: (String) -> Unit) {
    if (names.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Use an existing tag") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        names.forEach { name ->
            DropdownMenuItem(
                text = { Text(name) },
                onClick = {
                    open = false
                    onPick(name)
                }
            )
        }
    }
}
