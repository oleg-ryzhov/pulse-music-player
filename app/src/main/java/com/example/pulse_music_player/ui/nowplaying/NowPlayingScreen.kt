package com.example.pulse_music_player.ui.nowplaying

import kotlin.math.abs
import com.example.pulse_music_player.PulseApp
import androidx.media3.common.Player
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.formatDuration
import kotlinx.coroutines.delay

/** Full-screen player: cover art, seek bar, controls and the queue. */
@OptIn(ExperimentalMaterial3Api::class)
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
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose) {
                    Icon(PulseIcons.Down, contentDescription = "Close")
                }
                TextButton(onClick = { showQueue = true }) { Text("Queue") }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CoverArt(
                    state.mediaStoreId,
                    Modifier
                        .aspectRatio(1f)
                        // Swipe sideways to change track, down to close.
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
                        }
                )
            }

            Text(
                text = state.title ?: "Nothing playing",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = state.artist ?: "Unknown artist",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            state.error?.let {
                Text("Playback error: $it", color = MaterialTheme.colorScheme.error)
            }

            SeekBar(player, state, locked = eventRunning)

            SongExtras(state.mediaStoreId, eventRunning)

            if (!eventRunning) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    FilterChip(
                        selected = state.shuffled,
                        onClick = { player.toggleShuffle() },
                        label = { Text("Shuffle") }
                    )
                    FilterChip(
                        selected = state.repeatMode != Player.REPEAT_MODE_OFF,
                        onClick = { player.cycleRepeat() },
                        label = {
                            Text(
                                when (state.repeatMode) {
                                    Player.REPEAT_MODE_ALL -> "Repeat all"
                                    Player.REPEAT_MODE_ONE -> "Repeat one"
                                    else -> "Repeat off"
                                }
                            )
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
            }
        }
    }

    if (showQueue) {
        QueueScreen(player, state, eventRunning, onClose = { showQueue = false })
    }
}

@Composable
private fun SeekBar(player: PlayerController, state: PlayerState, locked: Boolean) {
    var position by remember(state.mediaStoreId) { mutableLongStateOf(player.positionMs()) }
    // Set while the finger is on the slider, so updates do not pull the thumb back.
    var dragged by remember(state.mediaStoreId) { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)

    LaunchedEffect(state.mediaStoreId, state.isPlaying) {
        while (true) {
            position = player.positionMs()
            delay(500)
        }
    }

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
        enabled = duration > 0 && !locked
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatDuration(shown), style = MaterialTheme.typography.bodySmall)
        Text(formatDuration(duration), style = MaterialTheme.typography.bodySmall)
    }
}
