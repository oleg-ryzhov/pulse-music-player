package com.example.pulse_music_player.ui.library

import com.example.pulse_music_player.ui.icons.PulseIcons
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.PlaylistSummary
import com.example.pulse_music_player.data.repo.MAX_PLAYLIST_NAME
import com.example.pulse_music_player.data.repo.cleanPlaylistName

/**
 * Shown above the list while tracks are being selected. [onRemove] only inside a playlist,
 * [onMove] only where files can be moved.
 */
@Composable
fun SelectionBar(
    count: Int,
    onSelectAll: () -> Unit,
    onPlayNext: () -> Unit,
    onQueue: () -> Unit,
    onAdd: () -> Unit,
    onTag: () -> Unit,
    onCancel: () -> Unit,
    onRemove: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancel) {
                    Icon(PulseIcons.Close, contentDescription = "Stop selecting")
                }
                Text(
                    "$count selected",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onSelectAll) { Text("Select all") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                TextButton(onClick = onPlayNext, enabled = count > 0) { Text("Play next") }
                TextButton(onClick = onQueue, enabled = count > 0) { Text("Queue") }
                TextButton(onClick = onAdd, enabled = count > 0) { Text("Add to…") }
                TextButton(onClick = onTag, enabled = count > 0) { Text("Tag…") }
                if (onMove != null) {
                    TextButton(onClick = onMove, enabled = count > 0) { Text("Move to folder…") }
                }
                if (onRemove != null) {
                    TextButton(onClick = onRemove, enabled = count > 0) { Text("Remove") }
                }
            }
        }
    }
}

/** Pick an existing playlist, or type a name to make a new one. */
@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistSummary>,
    onPick: (PlaylistSummary) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                playlists.forEach { playlist ->
                    Text(
                        text = "${playlist.name} (${playlist.trackCount})",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(playlist) }
                            .padding(vertical = 12.dp)
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_PLAYLIST_NAME) },
                    label = { Text("New playlist name") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name) },
                enabled = cleanPlaylistName(name) != null
            ) { Text("Create and add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
