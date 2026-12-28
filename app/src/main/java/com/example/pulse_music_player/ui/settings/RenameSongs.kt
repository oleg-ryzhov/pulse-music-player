package com.example.pulse_music_player.ui.settings

import android.app.Activity
import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pulse_music_player.data.names.NameReview
import com.example.pulse_music_player.data.names.NameRow
import com.example.pulse_music_player.data.names.ReviewState
import kotlinx.coroutines.launch

/** Opens the screen where all song names can be cleaned up together. */
@Composable
internal fun RenameSongsSection(review: NameReview) {
    var open by rememberSaveable { mutableStateOf(false) }

    Section("Song names") {
        LinkRow("Clean up song names", "Shows every new name first, and can be undone") {
            open = true
        }
    }

    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(
                dismissOnClickOutside = false, usePlatformDefaultWidth = false
            )
        ) {
            Surface(Modifier.fillMaxSize()) { RenameSongs(review, onClose = { open = false }) }
        }
    }
}

/** The list of new names, with everything that can be done to them. */
@Composable
private fun RenameSongs(review: NameReview, onClose: () -> Unit) {
    val state by review.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showUnsure by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { review.load() }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { review.answered(allowed = it.resultCode == Activity.RESULT_OK) }

    fun start(undo: Boolean) {
        scope.launch {
            review.begin(undo)?.let { permission.launch(IntentSenderRequest.Builder(it).build()) }
        }
    }

    val shown = remember(state.rows, showUnsure) { state.rows.filter { it.sure != showUnsure } }
    val unsure = state.rows.count { !it.sure }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Song names",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClose) { Text("Close") }
        }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Progress(state, onStop = review::stopLookup)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showUnsure,
                onClick = { showUnsure = false },
                label = { Text("Ready (${state.rows.size - unsure})") }
            )
            FilterChip(
                selected = showUnsure,
                onClick = { showUnsure = true },
                label = { Text("To check ($unsure)") }
            )
        }
        if (showUnsure && unsure > 0) {
            Text(
                "Tap a song to type its name, or get help:",
                style = MaterialTheme.typography.bodySmall
            )
            Row {
                TextButton(onClick = review::startLookup, enabled = !state.busy) {
                    Text("Search online")
                }
                TextButton(onClick = { asking = true }, enabled = !state.busy) {
                    Text("Ask an AI chat")
                }
            }
            Text(
                "Search online sends these song names, and nothing else, to musicbrainz.org.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (shown.isNotEmpty()) {
            val allTicked = shown.all { it.ticked || !it.complete }
            TextButton(
                onClick = { review.setAllTicked(shown.mapTo(HashSet()) { it.id }, !allTicked) },
                enabled = !state.renaming
            ) { Text(if (allTicked) "Untick all" else "Tick all") }
        } else if (!state.loading) {
            Text(if (showUnsure) "Nothing to check." else "No names to change here.")
        }

        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { row ->
                RenameRow(
                    row = row,
                    enabled = !state.renaming,
                    onTick = { review.setTicked(row.id, it) },
                    onEdit = { editing = row.id }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { confirming = true },
                enabled = !state.busy && state.chosen.isNotEmpty()
            ) { Text("Rename ${state.chosen.size}") }
            if (state.undoable > 0) {
                TextButton(onClick = { start(undo = true) }, enabled = !state.busy) {
                    Text("Undo last (${state.undoable})")
                }
            }
        }
    }

    state.rows.find { it.id == editing }?.let { row ->
        EditNameDialog(
            row = row,
            onSave = { title, artist ->
                review.edit(row.id, title, artist)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
    if (asking) AskAiDialog(review, onDismiss = { asking = false })
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Rename ${state.chosen.size} songs?") },
            text = {
                Text(
                    if (review.canRenameFiles) {
                        "The files on the phone will be called \"Artist - Title\". Android asks " +
                            "you to allow it. The music does not change, and you can undo this here."
                    } else {
                        "This Android version only lets Pulse change the names inside Pulse. " +
                            "The files keep their names."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    start(undo = false)
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } }
        )
    }
}

/** What Pulse is doing right now, if anything. */
@Composable
private fun Progress(state: ReviewState, onStop: () -> Unit) {
    val lookup = state.lookup
    when {
        lookup != null -> Column {
            val (done, all) = lookup
            LinearProgressIndicator(
                progress = { done.toFloat() / all }, modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Song ${done + 1} of $all. Keep Pulse open.", Modifier.weight(1f))
                TextButton(onClick = onStop) { Text("Stop") }
            }
        }
        state.loading || state.renaming -> Column {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (state.renaming) "Renaming…" else "Reading song names…")
        }
    }
}

/** One song: the new title large, the artist below it, and the old name underneath. */
@Composable
private fun RenameRow(
    row: NameRow, enabled: Boolean, onTick: (Boolean) -> Unit, onEdit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onEdit)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = row.ticked,
            onCheckedChange = onTick,
            enabled = enabled && row.complete
        )
        Column(Modifier.weight(1f)) {
            Text(
                row.title.ifBlank { "No title found" },
                style = MaterialTheme.typography.titleMedium
            )
            Text(row.artist.ifBlank { "No artist found" })
            Text(
                "Was: " + (row.fileName ?: row.oldTitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Lets the user type the name of one song. */
@Composable
private fun EditNameDialog(
    row: NameRow, onSave: (title: String, artist: String) -> Unit, onDismiss: () -> Unit
) {
    var title by rememberSaveable { mutableStateOf(row.title.ifBlank { row.oldTitle }) }
    var artist by rememberSaveable { mutableStateOf(row.artist) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Song name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Title") }, singleLine = true
                )
                OutlinedTextField(
                    value = artist, onValueChange = { artist = it },
                    label = { Text("Artist") }, singleLine = true
                )
                Text(
                    "Now: " + (row.fileName ?: row.oldTitle),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, artist) },
                enabled = title.isNotBlank() && artist.isNotBlank()
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Copies the unclear names for an AI chat, and takes its answer back. */
@Composable
private fun AskAiDialog(review: NameReview, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // The ids of the copied songs, saved because the user leaves Pulse in between.
    var ids by rememberSaveable { mutableStateOf(LongArray(0)) }
    var answer by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ask an AI chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. Copy the names. 2. Paste them into any AI chat. 3. Paste its answer here.")
                TextButton(onClick = {
                    val (text, order) = review.questions()
                    ids = order.toLongArray()
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Song names", text)))
                        context.toast("${order.size} names copied")
                    }
                }) { Text("Copy the names") }
                OutlinedTextField(
                    value = answer, onValueChange = { answer = it },
                    label = { Text("The answer") },
                    modifier = Modifier.heightIn(max = 200.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val count = review.takeAnswer(answer, ids.toList())
                    context.toast("$count names read. Tick the ones that are right.")
                    if (count > 0) onDismiss()
                },
                enabled = ids.isNotEmpty() && answer.isNotBlank()
            ) { Text("Use the answer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
