package com.example.pulse_music_player.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.pulse_music_player.data.backup.BackupRepository
import com.example.pulse_music_player.data.backup.BackupState
import com.example.pulse_music_player.data.backup.RestoreSummary
import com.example.pulse_music_player.diagnostics.ErrorLog
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Export, restore and the error log. */
@Composable
internal fun DataSections(backupRepository: BackupRepository, errorLog: ErrorLog) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) backupRepository.export(uri) }
    val opener = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) backupRepository.openFile(uri) }

    Section("Your data") {
        LinkRow("Export library data", "Saves names, tags, playlists and events to a file. Not the music.") {
            context.tryOpen("No app on this phone can save files") {
                exporter.launch(exportFileName(LocalDateTime.now()))
            }
        }
        HorizontalDivider()
        LinkRow("Restore from file", "Brings playlists and details back. Nothing is deleted.") {
            // Storage apps report odd types for JSON, so every file is offered.
            context.tryOpen("No app on this phone can open files") { opener.launch(arrayOf("*/*")) }
        }
    }

    Section("Help") {
        LinkRow("Share error log", "Sends crash details to an app you choose") {
            scope.launch {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Pulse error log")
                    .putExtra(Intent.EXTRA_TEXT, errorLog.report())
                context.tryOpen("No app on this phone can share text") {
                    context.startActivity(Intent.createChooser(send, "Share error log"))
                }
            }
        }
    }

    BackupDialogs(backupRepository)
}

/** Runs [open], or says why nothing happened. */
private fun Context.tryOpen(failure: String, open: () -> Unit) {
    try {
        open()
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, failure, Toast.LENGTH_SHORT).show()
    } catch (e: RuntimeException) {
        // Android refused, for example because the text is too large to hand over.
        Toast.makeText(this, failure, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun BackupDialogs(repository: BackupRepository) {
    val state by repository.state.collectAsState()
    when (val current = state) {
        BackupState.Idle -> Unit
        BackupState.Exporting -> WorkingDialog("Saving…", repository::cancel)
        BackupState.Reading -> WorkingDialog("Reading the file…", repository::cancel)
        BackupState.Restoring -> WorkingDialog("Restoring…")
        is BackupState.Exported -> MessageDialog(
            "Library data saved",
            exportedText(current.songs, current.playlists, current.events),
            repository::dismiss
        )
        is BackupState.Preview -> PreviewDialog(
            current.summary, repository::confirmRestore, repository::dismiss
        )
        is BackupState.Restored -> AlertDialog(
            onDismissRequest = repository::dismiss,
            title = { Text("Library data restored") },
            text = { SummaryText(current.summary, done = true) },
            confirmButton = { TextButton(onClick = repository::dismiss) { Text("OK") } }
        )
        is BackupState.Failed -> MessageDialog(
            "That did not work",
            problemMessage(current.problem),
            repository::dismiss
        )
    }
}

/** Stays until the work is done. [onCancel] is null when it must not be interrupted. */
@Composable
private fun WorkingDialog(label: String, onCancel: (() -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        text = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Text(label)
            }
        },
        confirmButton = {
            if (onCancel != null) TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}

@Composable
private fun MessageDialog(title: String, message: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } }
    )
}

@Composable
private fun PreviewDialog(summary: RestoreSummary, onRestore: () -> Unit, onClose: () -> Unit) {
    val nothing = summary.changesNothing
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (nothing) "Nothing to restore" else "Restore this file?") },
        text = { SummaryText(summary, done = false) },
        confirmButton = {
            if (nothing) {
                TextButton(onClick = onClose) { Text("Close") }
            } else {
                TextButton(onClick = onRestore) { Text("Restore") }
            }
        },
        dismissButton = if (nothing) null else {
            { TextButton(onClick = onClose) { Text("Cancel") } }
        }
    )
}

@Composable
private fun SummaryText(summary: RestoreSummary, done: Boolean) {
    Column(
        modifier = Modifier
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (summary.changesNothing) {
            Text("Everything in the file is already here or not on this phone.")
        }
        summaryLines(summary, done, ZoneId.systemDefault()).forEach { Text(it) }
        if (!summary.changesNothing) {
            Text(if (done) "Nothing was deleted." else "Nothing you have now is deleted.")
        }
    }
}
