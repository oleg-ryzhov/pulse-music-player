package com.example.pulse_music_player.ui.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.formatDuration
import kotlin.math.abs

/** Full-screen player: cover, title, seek bar and controls, with the queue one tap away. */
@Composable
fun NowPlayingScreen(player: PlayerController, state: PlayerState, onClose: () -> Unit) {
    var showQueue by remember { mutableStateOf(false) }
    val container = (LocalContext.current.applicationContext as PulseApp).container
    // Shuffle, repeat and queue edits would break an event's timing.
    val eventRunning = container.eventConductor.state.collectAsState().value != null
    BackHandler(onBack = onClose)

    // A Surface also stops taps from reaching the screen underneath.
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .safeDrawingPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(PulseIcons.Down, contentDescription = "Close player")
                }
                Text(
                    if (eventRunning) "Event running" else "Now playing",
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showQueue = true }) {
                    Icon(PulseIcons.Queue, contentDescription = "Queue")
                }
            }

            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                if (maxWidth > maxHeight) {
                    // Held sideways there is no room for the controls below the cover.
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Cover(player, state, eventRunning, onClose, Modifier.fillMaxHeight())
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Controls(player, state, eventRunning)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Cover(player, state, eventRunning, onClose)
                        }
                        Controls(player, state, eventRunning)
                    }
                }
            }
        }
    }

    if (showQueue) {
        QueueScreen(player, state, eventRunning, onClose = { showQueue = false })
    }
}

/** The cover of the song. Swipe sideways to change the song, down to close the player. */
@Composable
private fun Cover(
    player: PlayerController,
    state: PlayerState,
    eventRunning: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    CoverArt(
        state.mediaStoreId,
        modifier
            .aspectRatio(1f)
            .pointerInput(eventRunning) {
                var x = 0f
                var y = 0f
                detectDragGestures(
                    onDragStart = { x = 0f; y = 0f },
                    onDragEnd = {
                        if (abs(x) > abs(y)) {
                            if (x < -size.width / 4) player.next()
                            else if (x > size.width / 4 && !eventRunning) player.previous()
                        } else if (y > size.height / 4) {
                            onClose()
                        }
                    }
                ) { change, amount ->
                    change.consume()
                    x += amount.x
                    y += amount.y
                }
            },
        corner = 20.dp
    )
}

/** Everything under the cover. */
@Composable
private fun Controls(player: PlayerController, state: PlayerState, eventRunning: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = state.title ?: "Nothing playing",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (state.mediaStoreId != null) {
                Text(
                    text = state.artist ?: UNKNOWN_ARTIST,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        FavoriteButton(state.mediaStoreId)
    }
    state.error?.let {
        Text("Playback error: $it", color = MaterialTheme.colorScheme.error)
    }

    SeekBar(player, state, locked = eventRunning)

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // An event decides the order itself. The space stays, so the other buttons do not move.
        if (eventRunning) Spacer(Modifier.size(48.dp)) else ShuffleButton(player, state)
        IconButton(
            onClick = { player.previous() },
            enabled = !eventRunning,
            modifier = Modifier.size(56.dp)
        ) {
            Icon(PulseIcons.Previous, "Previous", Modifier.size(36.dp))
        }
        FilledIconButton(
            onClick = { player.togglePlayPause() },
            modifier = Modifier.size(72.dp)
        ) {
            Icon(
                imageVector = if (state.isPlaying) PulseIcons.Pause else PulseIcons.Play,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                modifier = Modifier.size(40.dp)
            )
        }
        IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
            Icon(PulseIcons.Next, "Next", Modifier.size(36.dp))
        }
        if (eventRunning) Spacer(Modifier.size(48.dp)) else RepeatButton(player, state)
    }

    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        if (!eventRunning) SleepTimerButton()
    }
}

/** Coloured while the queue is shuffled. */
@Composable
private fun ShuffleButton(player: PlayerController, state: PlayerState) {
    IconToggleButton(checked = state.shuffled, onCheckedChange = { player.toggleShuffle() }) {
        Icon(PulseIcons.Shuffle, contentDescription = "Shuffle")
    }
}

/** Goes round: off, all songs, this song. Coloured while it is on. */
@Composable
private fun RepeatButton(player: PlayerController, state: PlayerState) {
    val label = when (state.repeatMode) {
        Player.REPEAT_MODE_ALL -> "Repeat all"
        Player.REPEAT_MODE_ONE -> "Repeat one"
        else -> "Repeat off"
    }
    IconToggleButton(
        checked = state.repeatMode != Player.REPEAT_MODE_OFF,
        onCheckedChange = { player.cycleRepeat() },
        modifier = Modifier.semantics { contentDescription = label }
    ) {
        Icon(
            if (state.repeatMode == Player.REPEAT_MODE_ONE) PulseIcons.RepeatOne
            else PulseIcons.Repeat,
            contentDescription = null
        )
    }
}

/** The slider with the time. [locked] while an event runs, because its timing is planned. */
@Composable
private fun SeekBar(player: PlayerController, state: PlayerState, locked: Boolean) {
    var position by rememberPosition(player, state)
    // Set while the finger is on the slider, so updates do not pull the thumb back.
    var dragged by remember(state.mediaStoreId) { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)
    val shown = dragged?.toLong() ?: position.coerceIn(0, duration)

    Slider(
        value = shown.toFloat(),
        onValueChange = { dragged = it },
        onValueChangeFinished = {
            dragged?.let {
                player.seekTo(it.toLong())
                position = it.toLong()
            }
            dragged = null
        },
        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        enabled = duration > 0 && !locked,
        modifier = Modifier.semantics { contentDescription = "Position in the song" }
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatDuration(shown), style = MaterialTheme.typography.bodySmall)
        Text(formatDuration(duration), style = MaterialTheme.typography.bodySmall)
    }
}
