package com.example.pulse_music_player.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.repo.EnergyRange
import kotlin.math.roundToInt

/**
 * The switch for a relative graph, and the part of the playlist's energy where it lands.
 * [range] is null when it is off, and [whenTurnedOn] is where the slider begins.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelativeGraphSetting(
    range: EnergyRange?,
    whenTurnedOn: EnergyRange,
    onChange: (EnergyRange?) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().toggleable(range != null, role = Role.Switch) {
                onChange(if (it) whenTurnedOn else null)
            },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Relative graph")
                Text(
                    "Only the shape counts. Calm and energetic are measured against the songs " +
                        "in this playlist.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = range != null, onCheckedChange = null)
        }
        if (range != null) {
            Text("The graph lands around: ${rangeWords(range)}")
            RangeSlider(
                value = range.low.toFloat()..range.high.toFloat(),
                onValueChange = {
                    onChange(EnergyRange(it.start.roundToInt(), it.endInclusive.roundToInt()))
                },
                valueRange = 0f..100f,
                modifier = Modifier.semantics { contentDescription = "Where the graph lands" }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Calmest songs", style = MaterialTheme.typography.labelSmall)
                Text("Most energetic", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The range in words, because its numbers would look like the energy of a song. */
internal fun rangeWords(range: EnergyRange): String {
    val low = levelWord(range.low)
    val high = levelWord(range.high)
    return if (low == high) low else "$low to $high"
}

private fun levelWord(level: Int): String = when {
    level < 20 -> "very calm"
    level < 40 -> "calm"
    level <= 60 -> "medium"
    level <= 80 -> "energetic"
    else -> "very energetic"
}
