package com.example.pulse_music_player.ui.nowplaying

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.ui.library.FAVORITE_TAG
import java.util.Date
import kotlinx.coroutines.launch

/** The favourite button and the sleep timer for Now Playing. */
@Composable
fun SongExtras(mediaStoreId: Long?, eventRunning: Boolean) {
    val context = LocalContext.current
    val container = (context.applicationContext as PulseApp).container
    val tracks by container.libraryRepository.tracks.collectAsState(initial = emptyList())
    val tags by container.tagRepository.tagsByTrack.collectAsState(initial = emptyMap())
    val sleepAt by container.playerController.sleepAt.collectAsState()
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    val id = tracks.firstOrNull { it.mediaStoreId == mediaStoreId }?.id
    val favorite = id != null && FAVORITE_TAG in tags[id].orEmpty()

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(
            onClick = {
                if (id != null) {
                    scope.launch { container.tagRepository.setTag(id, FAVORITE_TAG, !favorite) }
                }
            },
            enabled = id != null
        ) { Text(if (favorite) "★ Favorite" else "☆ Favorite") }

        if (!eventRunning) {
            Box {
                TextButton(onClick = { choosing = true }) {
                    val until = sleepAt?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
                    Text(if (until == null) "Sleep timer" else "Sleeps at $until")
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    listOf(15, 30, 45, 60, null).forEach { minutes ->
                        DropdownMenuItem(
                            text = { Text(if (minutes == null) "Off" else "$minutes minutes") },
                            onClick = {
                                container.playerController.setSleepTimer(minutes)
                                choosing = false
                            }
                        )
                    }
                }
            }
        }
    }
}
