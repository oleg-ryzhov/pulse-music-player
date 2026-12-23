package com.example.pulse_music_player.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.playback.EventConductor
import com.example.pulse_music_player.playback.LiveEvent
import com.example.pulse_music_player.playback.PlayerController
import kotlinx.coroutines.delay

/** Countdown, what is on and what comes next, while an event plays. */
@Composable
fun LivePanel(live: LiveEvent, conductor: EventConductor, player: PlayerController) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val time = (now - live.anchorMs).coerceAtLeast(0)
    val index = live.plan.indexOfLast { it.startOffsetMs <= time }
    val pivot = live.pivotAtMs?.takeIf { it > time }

    Column(Modifier.padding(vertical = 8.dp)) {
        Text(if (pivot != null) "Pivot in" else "Event ends in")
        Text(
            formatOffset((pivot ?: live.durationMs) - time + 999),
            style = MaterialTheme.typography.displayMedium
        )
        live.plan.getOrNull(index)?.let {
            Text("Now: ${live.tracks[it.trackId]?.title}", style = MaterialTheme.typography.titleMedium)
        }
        live.plan.getOrNull(index + 1)?.let { Text("Next: ${live.tracks[it.trackId]?.title}") }
        Text(if (live.paused) "Paused. Resuming jumps back to the schedule." else "On plan")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { player.togglePlayPause() }) {
                Text(if (live.paused) "Resume" else "Pause")
            }
            OutlinedButton(onClick = { conductor.skip() }, enabled = !live.paused) { Text("Skip") }
            TextButton(
                onClick = {
                    conductor.stop()
                    player.pause()
                }
            ) { Text("Stop event") }
        }
    }
}
