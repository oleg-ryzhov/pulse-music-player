package com.example.pulse_music_player.ui.events

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.mix.EventMix
import com.example.pulse_music_player.data.mix.EventMixState
import com.example.pulse_music_player.data.mix.EventMixer
import com.example.pulse_music_player.ui.settings.mixFailureText
import com.example.pulse_music_player.ui.settings.sizeText
import com.example.pulse_music_player.ui.settings.toast
import kotlinx.coroutines.launch

/** 256 kbps. */
private const val BYTES_PER_MS = 32L

/**
 * Making the one file with the whole evening, and what can be done with it. [mix] is the
 * finished one, if any, and [upToDate] is false when the plan has changed since.
 */
@Composable
fun EventMixSection(
    eventId: Long,
    planMs: Long,
    mixer: EventMixer,
    mix: EventMix?,
    upToDate: Boolean,
    enabled: Boolean,
    onCreate: () -> Unit,
    onPlayOld: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by mixer.state.collectAsState()
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        if (uri != null) {
            context.toast("Saving the copy…")
            scope.launch {
                val saved = mixer.saveCopy(eventId, uri)
                context.toast(if (saved) "Copy saved" else "The copy could not be saved")
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Final mix", style = MaterialTheme.typography.titleMedium)
        val working = state as? EventMixState.Working
        if (working != null) {
            if (working.eventId != eventId) {
                Text("Pulse is making the mix of another event.")
                return@Column
            }
            LinearProgressIndicator(progress = { working.share }, modifier = Modifier.fillMaxWidth())
            Text(
                (if (working.checking) "Checking songs" else "Mixing") +
                    ", ${(working.share * 100).toInt()}%. You can turn the screen off."
            )
            OutlinedButton(onClick = mixer::cancel) { Text("Cancel") }
            return@Column
        }
        (state as? EventMixState.Failed)?.takeIf { it.eventId == eventId }?.let {
            Text(mixFailureText(it.song, it.noSpace), color = MaterialTheme.colorScheme.error)
        }
        when {
            mix == null -> Text(
                "One file with all songs and smooth transitions, about " +
                    "${sizeText(planMs * BYTES_PER_MS)}. Without it, the event plays song by song."
            )
            upToDate -> Text(
                "Ready: ${formatOffset(mix.lengthMs)}, ${sizeText(mix.file.length())}. The event " +
                    "plays this file. Tap a song below to hear how it comes in."
            )
            else -> Text(
                "Out of date: the plan has changed since the mix was made. The event plays song " +
                    "by song until you create a new one.",
                color = MaterialTheme.colorScheme.error
            )
        }
        if (mix == null || !upToDate) {
            Button(onClick = onCreate, enabled = enabled) { Text("Create final mix") }
        }
        if (mix != null) {
            if (!upToDate) {
                OutlinedButton(onClick = onPlayOld, enabled = enabled) { Text("Play the old mix anyway") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        try {
                            saver.launch("${mix.name}.m4a")
                        } catch (e: ActivityNotFoundException) {
                            context.toast("No app on this phone can save files")
                        }
                    }
                ) { Text("Save a copy") }
                TextButton(onClick = onDelete, enabled = enabled) { Text("Delete the mix") }
            }
        }
    }
}
