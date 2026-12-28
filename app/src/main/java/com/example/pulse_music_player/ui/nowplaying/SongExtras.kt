package com.example.pulse_music_player.ui.nowplaying

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.playback.PlayerState
import com.example.pulse_music_player.ui.components.IconLabel
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.FAVORITE_TAG
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Where the current song is, in ms, asked from the player twice a second. Set it after a jump,
 * so the screen does not show the old place until the next answer.
 */
@Composable
internal fun rememberPosition(player: PlayerController, state: PlayerState): MutableLongState {
    val position = remember(state.mediaStoreId) { mutableLongStateOf(player.positionMs()) }
    LaunchedEffect(state.mediaStoreId, state.isPlaying) {
        while (true) {
            position.longValue = player.positionMs()
            delay(500)
        }
    }
    return position
}

/** The heart: marks the current song as a favorite. */
@Composable
internal fun FavoriteButton(mediaStoreId: Long?) {
    val container = (LocalContext.current.applicationContext as PulseApp).container
    val tracks by container.libraryRepository.tracks.collectAsState(initial = emptyList())
    val tags by container.tagRepository.tagsByTrack.collectAsState(initial = emptyMap())
    val scope = rememberCoroutineScope()
    val id = tracks.firstOrNull { it.mediaStoreId == mediaStoreId }?.id
    val favorite = id != null && FAVORITE_TAG in tags[id].orEmpty()

    IconToggleButton(
        checked = favorite,
        onCheckedChange = { on ->
            if (id != null) scope.launch { container.tagRepository.setTag(id, FAVORITE_TAG, on) }
        },
        enabled = id != null
    ) {
        Icon(
            if (favorite) PulseIcons.Heart else PulseIcons.HeartOutline,
            contentDescription = "Favorite"
        )
    }
}

/** Stops the music after a while. Shows the time when that will be. */
@Composable
internal fun SleepTimerButton() {
    val context = LocalContext.current
    val player = (context.applicationContext as PulseApp).container.playerController
    val sleepAt by player.sleepAt.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { choosing = true }) {
            val until = sleepAt?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
            IconLabel(PulseIcons.Sleep, if (until == null) "Sleep timer" else "Stops at $until")
        }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            listOf(15, 30, 45, 60, null).forEach { minutes ->
                DropdownMenuItem(
                    text = { Text(if (minutes == null) "Off" else "$minutes minutes") },
                    onClick = {
                        player.setSleepTimer(minutes)
                        choosing = false
                    }
                )
            }
        }
    }
}
