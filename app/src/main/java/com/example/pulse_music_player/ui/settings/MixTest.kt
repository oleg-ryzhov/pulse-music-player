package com.example.pulse_music_player.ui.settings

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.mix.MixState
import com.example.pulse_music_player.data.mix.TestMix
import com.example.pulse_music_player.data.mix.TestMixer
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.LibrarySort
import com.example.pulse_music_player.ui.library.formatDuration
import com.example.pulse_music_player.ui.library.search
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SONGS_IN_MIX = 3

/** Joins three songs into one file, so the transitions can be judged by ear. */
@Composable
internal fun MixTestSection(mixer: TestMixer, library: LibraryRepository, player: PlayerController) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }

    Section("Mix test") {
        LinkRow("Join 3 songs", "Makes one file with smooth transitions, so you can judge them") {
            // Listening to the mix pauses the player, which would throw an event off.
            if (player.eventRunning) context.toast("Stop the event first") else open = true
        }
    }

    // Kept here, not in the dialog, so they outlive the screens inside it.
    var picked by rememberSaveable { mutableStateOf(LongArray(0)) }
    var query by rememberSaveable { mutableStateOf("") }
    // Read out here: inside a Dialog the context is no longer the activity.
    val lifecycle = (context as? ComponentActivity)?.lifecycle
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = mixer.saveCopy(uri)
                context.toast(if (saved) "Copy saved" else "The copy could not be saved")
            }
        }
    }

    if (!open) return
    val state by mixer.state.collectAsState()
    val working = state is MixState.Checking || state is MixState.Mixing
    val close = { open = false }

    Dialog(
        // Back does nothing while working, so the work is not lost from sight.
        onDismissRequest = {
            if (!working) {
                if (state is MixState.Failed) mixer.dismiss()
                close()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !working,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Mix test", style = MaterialTheme.typography.headlineSmall)
                when (val current = state) {
                    MixState.Idle -> SongChooser(
                        library = library,
                        picked = picked,
                        onPicked = { picked = it },
                        query = query,
                        onQuery = { query = it },
                        onMake = mixer::start,
                        onClose = close
                    )
                    is MixState.Checking -> Working(mixer::cancel) {
                        LinearProgressIndicator(
                            progress = { current.share },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Checking song ${current.song} of ${current.songs}, " +
                                "${(current.share * 100).roundToInt()}%"
                        )
                    }
                    is MixState.Mixing -> Working(mixer::cancel) {
                        val share = current.share.coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { share },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Mixing, ${(share * 100).toInt()}%")
                    }
                    is MixState.Done -> MixResult(
                        mix = current.mix,
                        player = player,
                        lifecycle = lifecycle,
                        onSave = {
                            try {
                                saver.launch("Pulse mix test.m4a")
                            } catch (e: ActivityNotFoundException) {
                                context.toast("No app on this phone can save files")
                            }
                        },
                        onAgain = mixer::dismiss,
                        onClose = close
                    )
                    is MixState.Failed -> {
                        Text(mixFailureText(current.song, current.noSpace))
                        Button(onClick = mixer::dismiss) { Text("OK") }
                    }
                }
            }
        }
    }
}

/** Shows a short message at the bottom of the screen. */
internal fun Context.toast(text: String) {
    Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
}

/** Pick exactly three songs. [picked] holds their ids in the order they were tapped. */
@Composable
private fun SongChooser(
    library: LibraryRepository,
    picked: LongArray,
    onPicked: (LongArray) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onMake: (List<Track>) -> Unit,
    onClose: () -> Unit
) {
    val tracks by library.tracks.collectAsState(initial = null)
    val all = tracks
    if (all == null) {
        Text("Loading songs…")
        TextButton(onClick = onClose) { Text("Close") }
        return
    }
    val byId = remember(all) { all.associateBy { it.id } }
    // A song removed by a rescan drops out of the selection.
    val chosen = picked.toList().mapNotNull { byId[it] }
    val ids = chosen.map { it.id }
    val shown = remember(all, query) { all.search(query, LibrarySort.TITLE) }

    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        label = { Text("Search songs") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Text("Choose 3 songs in the order they should play. ${chosen.size} of 3 chosen.")
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            items(count = shown.size, key = { shown[it].id }) { index ->
                val track = shown[index]
                val order = ids.indexOf(track.id)
                ListItem(
                    modifier = Modifier.toggleable(
                        value = order >= 0,
                        enabled = order >= 0 || ids.size < SONGS_IN_MIX,
                        role = Role.Checkbox,
                        onValueChange = { on ->
                            onPicked((if (on) ids + track.id else ids - track.id).toLongArray())
                        }
                    ),
                    headlineContent = {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Text(
                            track.artist ?: "Unknown artist",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingContent = if (order < 0) null else {
                        {
                            Text(
                                "${order + 1}",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    colors = rowColors()
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) {
            TextButton(onClick = onClose) { Text("Close") }
            Button(
                enabled = chosen.size == SONGS_IN_MIX,
                onClick = { onMake(chosen) }
            ) { Text("Make the mix") }
        }
    }
}

/** Progress and a way out. The screen stays on while this shows. */
@Composable
private fun Working(onCancel: () -> Unit, progress: @Composable () -> Unit) {
    KeepScreenOn()
    progress()
    OutlinedButton(onClick = onCancel) { Text("Cancel") }
}

/** Stops the screen from turning off while this is shown. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** The finished mix, with buttons to play it and to save a copy. */
@Composable
private fun MixResult(
    mix: TestMix,
    player: PlayerController,
    lifecycle: Lifecycle?,
    onSave: () -> Unit,
    onAgain: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val playback = remember(mix) {
        MixPlayback(context.applicationContext, mix.file, player::pause)
    }
    DisposableEffect(playback, lifecycle) {
        playback.load()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) playback.pause()
        }
        lifecycle?.addObserver(observer)
        // Headphones pulled out: don't carry on through the speaker.
        val unplugged = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = playback.pause()
        }
        val app = context.applicationContext
        ContextCompat.registerReceiver(
            app, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            app.unregisterReceiver(unplugged)
            lifecycle?.removeObserver(observer)
            playback.release()
        }
    }
    LaunchedEffect(playback, playback.playing) {
        while (playback.playing) {
            playback.update()
            delay(250)
        }
    }

    // The mix pauses when the screen turns off.
    if (playback.playing) KeepScreenOn()

    var dragged by remember(playback) { mutableStateOf<Float?>(null) }
    val length = playback.durationMs.coerceAtLeast(0)
    val shown = dragged?.toLong() ?: playback.positionMs.coerceIn(0, length)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(resultLine(mix.lengthMs, mix.sizeBytes, mix.checkMs, mix.workMs))
        eventEstimate(mix.lengthMs, mix.sizeBytes, mix.workMs)?.let { Text(it) }

        mix.joinsMs.zip(mix.titles.zipWithNext()).forEach { (join, titles) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${titles.first} → ${titles.second}", modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { playback.playFrom(listenFrom(join)) },
                    enabled = playback.ready
                ) { Text("Play") }
            }
        }

        Slider(
            value = shown.toFloat(),
            onValueChange = { dragged = it },
            onValueChangeFinished = {
                dragged?.let { playback.seekTo(it.toLong()) }
                dragged = null
            },
            valueRange = 0f..length.coerceAtLeast(1).toFloat(),
            enabled = playback.ready
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(formatDuration(shown), style = MaterialTheme.typography.bodySmall)
            IconButton(
                onClick = { if (playback.playing) playback.pause() else playback.play() },
                enabled = playback.ready
            ) {
                Icon(
                    imageVector = if (playback.playing) PulseIcons.Pause else PulseIcons.Play,
                    contentDescription = if (playback.playing) "Pause" else "Play the mix"
                )
            }
            Text(formatDuration(length), style = MaterialTheme.typography.bodySmall)
        }
        if (playback.broken) {
            Text("The mix can't be played here.", color = MaterialTheme.colorScheme.error)
        }

        Button(onClick = onSave) { Text("Save a copy") }
        OutlinedButton(onClick = onAgain) { Text("Choose other songs") }
        TextButton(onClick = onClose) { Text("Close") }
    }
}

/**
 * Plays the mix file, apart from Pulse's own player. Call from the main thread.
 * [ready] is true only while the MediaPlayer is prepared, so every call checks it first.
 */
private class MixPlayback(
    context: Context,
    private val file: File,
    private val pauseMusic: () -> Unit
) {
    var ready by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var broken by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set

    private var media: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focus: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        // Every kind of loss is negative. Playing again is left to the person.
        .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
        .build()

    fun load() {
        val created = MediaPlayer()
        media = created
        try {
            created.setAudioAttributes(attributes)
            created.setOnPreparedListener {
                durationMs = it.duration.toLong()
                ready = true
            }
            created.setOnCompletionListener {
                playing = false
                positionMs = durationMs
                audio.abandonAudioFocusRequest(focus)
            }
            created.setOnErrorListener { _, _, _ ->
                fail()
                true
            }
            created.setDataSource(file.path)
            created.prepareAsync()
        } catch (e: IOException) {
            fail()
        } catch (e: IllegalStateException) {
            fail()
        } catch (e: IllegalArgumentException) {
            fail()
        }
    }

    fun play() = whenReady { player ->
        pauseMusic()
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            player.start()
            playing = true
        }
    }

    fun pause() {
        if (!playing) return
        playing = false
        whenReady { player ->
            player.pause()
            positionMs = player.currentPosition.toLong()
        }
        audio.abandonAudioFocusRequest(focus)
    }

    fun seekTo(ms: Long) = whenReady { player ->
        player.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
        positionMs = ms
    }

    fun playFrom(ms: Long) {
        seekTo(ms)
        play()
    }

    fun update() = whenReady { positionMs = it.currentPosition.toLong() }

    fun release() {
        ready = false
        playing = false
        media?.release()
        media = null
        audio.abandonAudioFocusRequest(focus)
    }

    private fun fail() {
        broken = true
        ready = false
        playing = false
        audio.abandonAudioFocusRequest(focus)
    }

    private fun whenReady(action: (MediaPlayer) -> Unit) {
        val player = media ?: return
        if (!ready) return
        try {
            action(player)
        } catch (e: IllegalStateException) {
            fail()
        }
    }
}
