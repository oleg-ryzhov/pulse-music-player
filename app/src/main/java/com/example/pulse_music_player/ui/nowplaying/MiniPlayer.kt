package com.example.pulse_music_player.ui.nowplaying

import com.example.pulse_music_player.ui.swipeActions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.icons.PulseIcons

/** The bar above the tabs. Tap it to open Now Playing. */
@Composable
fun MiniPlayer(
    state: PlayerState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    val active = state.mediaStoreId != null

    Surface(modifier = Modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                // Swipe left for the next track, right for the previous one.
                .swipeActions(state.mediaStoreId, onRight = onPrevious, onLeft = onNext)
                .clickable(enabled = active, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (active) {
                CoverArt(
                    mediaStoreId = state.mediaStoreId,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(48.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (active) state.title ?: "Unknown title" else "Nothing playing",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val error = state.error
                if (active || error != null) {
                    Text(
                        text = error?.let { "Playback error: $it" }
                            ?: state.artist ?: "Unknown artist",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onPlayPause, enabled = active) {
                Icon(
                    imageVector = if (state.isPlaying) PulseIcons.Pause else PulseIcons.Play,
                    contentDescription = if (state.isPlaying) "Pause" else "Play"
                )
            }
            IconButton(onClick = onNext, enabled = active) {
                Icon(PulseIcons.Next, contentDescription = "Next")
            }
        }
    }
}
