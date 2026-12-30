package com.example.pulse_music_player.ui.events

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.engine.canMovePivot
import com.example.pulse_music_player.playback.EventConductor
import com.example.pulse_music_player.playback.LiveEvent
import com.example.pulse_music_player.playback.PlayerController
import java.time.ZoneId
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
        if (index < 0) live.plan.firstOrNull()?.let {
            Text(
                "Not enough music, so it starts in ${(it.startOffsetMs - time + 999) / 1000} s",
                style = MaterialTheme.typography.titleMedium
            )
        }
        live.plan.getOrNull(index)?.let {
            Text("Now: ${live.title(it.trackId)}", style = MaterialTheme.typography.titleMedium)
        }
        live.plan.getOrNull(index + 1)?.let { Text("Next: ${live.title(it.trackId)}") }
        val at = live.pivotAtMs
        // In a mix every time is fixed, so there is nothing to move or skip.
        if (at != null && pivot != null && live.mix == null) {
            val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
            val clock = formatEventStart(live.anchorMs + at, ZoneId.systemDefault(), is24Hour)
            Text("Move the Pivot ($clock)")
            Row(Modifier.fillMaxWidth()) {
                listOf(-5, -1, 1, 5).forEach { minutes ->
                    val delta = minutes * 60_000L
                    TextButton(
                        onClick = { conductor.movePivot(delta) },
                        enabled = !live.paused &&
                            canMovePivot(live.plan, time, at, at + delta, live.durationMs),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (minutes > 0) "+$minutes min" else "−${-minutes} min") }
                }
            }
        }
        Text(if (live.paused) "Paused. Resuming jumps back to the schedule." else if (live.mix != null) "On plan, playing the final mix" else "On plan")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { player.togglePlayPause() }) {
                Text(if (live.paused) "Resume" else "Pause")
            }
            if (live.mix == null) {
                OutlinedButton(onClick = { conductor.skip() }, enabled = !live.paused) { Text("Skip") }
            }
            TextButton(
                onClick = {
                    conductor.stop()
                    player.pause()
                }
            ) { Text("Stop event") }
        }
    }
}
