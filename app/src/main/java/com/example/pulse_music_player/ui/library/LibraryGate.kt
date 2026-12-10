package com.example.pulse_music_player.ui.library

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.pulse_music_player.data.db.Track
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.ScanState
import com.example.pulse_music_player.playback.PlayerController

private val audioPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun Context.hasAudioPermission(): Boolean =
    checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED

/** Library tab until S06: asks for permission, scans, and shows the track count. */
@Composable
fun LibraryGate(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val container = (context.applicationContext as PulseApp).container
    val repository = container.libraryRepository

    var granted by remember { mutableStateOf(context.hasAudioPermission()) }
    var denied by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { result ->
        granted = result
        denied = !result
    }

    // Check again when the user comes back from the system settings.
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = context.hasAudioPermission()
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (granted) {
            ScanStatus(repository)
            val tracks by repository.tracks.collectAsState(initial = emptyList())
            PlaybackTest(container.playerController, tracks)
        } else {
            Text(
                text = "Pulse needs access to your audio files to build the library.",
                textAlign = TextAlign.Center
            )
            Button(onClick = { launcher.launch(audioPermission) }) {
                Text("Allow access")
            }
            if (denied) {
                Text(
                    text = "If no prompt appears, allow the permission in system settings.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                    )
                }) {
                    Text("Open settings")
                }
            }
        }
    }
}

@Composable
private fun ScanStatus(repository: LibraryRepository) {
    val state by repository.scanState.collectAsState()
    val tracks by repository.tracks.collectAsState(initial = emptyList())

    // Scan once per app start. The button covers later rescans.
    LaunchedEffect(Unit) {
        if (repository.scanState.value == ScanState.Idle) repository.rescan()
    }

    Text(text = "${tracks.size} tracks", style = MaterialTheme.typography.headlineMedium)
    Text(
        text = when (val s = state) {
            ScanState.Idle -> ""
            ScanState.Scanning -> "Scanning..."
            is ScanState.Done ->
                "Added ${s.added}, updated ${s.updated}, removed ${s.removed} in ${s.tookMs} ms"
            is ScanState.Failed -> "Scan failed: ${s.message}"
        },
        textAlign = TextAlign.Center
    )
    Button(onClick = { repository.rescan() }, enabled = state != ScanState.Scanning) {
        Text("Rescan")
    }
}

/** Temporary controls to test the playback service. S06 and S07 replace them. */
@Composable
private fun PlaybackTest(player: PlayerController, tracks: List<Track>) {
    val state by player.state.collectAsState()

    // Reconnect so the screen shows what is already playing.
    LaunchedEffect(Unit) { player.connect() }

    Text(
        text = state.title?.let { title ->
            state.artist?.let { "$title - $it" } ?: title
        } ?: "Nothing playing",
        textAlign = TextAlign.Center
    )
    state.error?.let { Text("Playback error: $it") }
    Button(onClick = { player.play(tracks) }, enabled = tracks.isNotEmpty()) {
        Text("Play from the first track")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { player.previous() }) { Text("Previous") }
        TextButton(onClick = { player.togglePlayPause() }) {
            Text(if (state.isPlaying) "Pause" else "Play")
        }
        TextButton(onClick = { player.next() }) { Text("Next") }
    }
}