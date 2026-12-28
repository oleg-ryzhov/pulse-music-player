package com.example.pulse_music_player.ui.nowplaying

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.components.UNKNOWN_ARTIST
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.swipeActions

/** The bar above the tabs, only there while a song is loaded. Tap it to open Now Playing. */
@Composable
fun MiniPlayer(
    player: PlayerController,
    state: PlayerState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    val active = state.mediaStoreId != null
    val error = state.error
    // An error must be seen even when no song could be loaded.
    if (!active && error == null) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column {
            if (active) SongProgress(player, state)
            Row(
                modifier = Modifier
                    // Swipe left for the next track, right for the previous one.
                    .swipeActions(state.mediaStoreId, onRight = onPrevious, onLeft = onNext)
                    .clickable(enabled = active, onClickLabel = "Open player", onClick = onOpen)
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (active) {
                    CoverArt(
                        mediaStoreId = state.mediaStoreId,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(48.dp),
                        maxPx = 160
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (active) state.title ?: "Unknown title" else "Nothing playing",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = error?.let { "Playback error: $it" }
                            ?: state.artist ?: UNKNOWN_ARTIST,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onPlayPause, enabled = active) {
                    Icon(
                        imageVector = if (state.isPlaying) PulseIcons.Pause else PulseIcons.Play,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                IconButton(onClick = onNext, enabled = active) {
                    Icon(PulseIcons.Next, contentDescription = "Next")
                }
            }
        }
    }
}

/** A thin line that shows how far the song is. On its own, so only the line redraws. */
@Composable
private fun SongProgress(player: PlayerController, state: PlayerState) {
    val position by rememberPosition(player, state)
    val duration = state.durationMs.coerceAtLeast(1)
    LinearProgressIndicator(
        progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        strokeCap = StrokeCap.Butt,
        gapSize = 0.dp,
        drawStopIndicator = {},
        // Screen readers get the time from Now Playing. Here it would only repeat itself.
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .clearAndSetSemantics {}
    )
}
