package com.example.pulse_music_player.ui.playlists

import com.example.pulse_music_player.data.repo.TagRepository
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.MAX_PLAYLIST_NAME
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.cleanPlaylistName
import com.example.pulse_music_player.playback.PlayerController
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.pulse_music_player.ui.components.EmptyState
import com.example.pulse_music_player.ui.components.IconTile
import com.example.pulse_music_player.ui.components.ItemRow
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.MenuAction
import com.example.pulse_music_player.ui.library.TrackMenu

/** Playlists tab: the list of playlists, or one playlist when it is open. */
@Composable
fun PlaylistsScreen(
    repository: PlaylistRepository,
    library: LibraryRepository,
    tagRepository: TagRepository,
    player: PlayerController,
    songGraphs: SongGraphs,
    modifier: Modifier = Modifier
) {
    // Null until the database answers.
    val playlists by repository.playlists.collectAsState(initial = null)
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }

    val loaded = playlists ?: return
    val open = loaded.firstOrNull { it.id == openId }
    if (open != null) {
        PlaylistDetailScreen(
            playlist = open,
            repository = repository,
            library = library,
            tagRepository = tagRepository,
            player = player,
            songGraphs = songGraphs,
            onBack = { openId = null },
            modifier = modifier
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTitle("Playlists") {
            IconButton(onClick = { creating = true }) {
                Icon(PulseIcons.Add, contentDescription = "New playlist")
            }
        }

        if (loaded.isEmpty()) {
            EmptyState(
                PulseIcons.Playlists,
                "No playlists yet",
                modifier = Modifier.weight(1f),
                text = "Make one here, or press and hold songs in Music to add them."
            ) {
                Button(onClick = { creating = true }) { Text("New playlist") }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(count = loaded.size, key = { loaded[it].id }) { index ->
                    val playlist = loaded[index]
                    ItemRow(
                        title = playlist.name,
                        detail = songCount(playlist.trackCount),
                        onClick = { openId = playlist.id },
                        leading = { IconTile(PulseIcons.Playlists) }
                    ) {
                        TrackMenu(
                            listOf(
                                MenuAction("Rename") { renamingId = playlist.id },
                                MenuAction("Delete") { deletingId = playlist.id }
                            )
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "New playlist",
            initial = "",
            onDismiss = { creating = false },
            onConfirm = {
                repository.create(it)
                creating = false
            }
        )
    }

    loaded.firstOrNull { it.id == renamingId }?.let { playlist ->
        NameDialog(
            title = "Rename playlist",
            initial = playlist.name,
            onDismiss = { renamingId = null },
            onConfirm = {
                repository.rename(playlist.id, it)
                renamingId = null
            }
        )
    }

    loaded.firstOrNull { it.id == deletingId }?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete playlist?") },
            text = { Text("\"${playlist.name}\" will be removed. Your music files stay.") },
            confirmButton = {
                TextButton(onClick = {
                    repository.delete(playlist.id)
                    deletingId = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingId = null }) { Text("Cancel") }
            }
        )
    }
}

/** Asks for a playlist's name, for a new one or to rename one. */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_PLAYLIST_NAME) },
                label = { Text("Name") },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = cleanPlaylistName(name) != null
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
