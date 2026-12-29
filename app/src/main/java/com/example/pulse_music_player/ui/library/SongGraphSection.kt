package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.db.TrackGraph
import com.example.pulse_music_player.data.graph.toMeasures
import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.engine.graph.energyGraph
import com.example.pulse_music_player.engine.graph.movedTo
import com.example.pulse_music_player.ui.events.CurveInset
import com.example.pulse_music_player.ui.events.CurveTimeAxis
import com.example.pulse_music_player.ui.events.curveColors
import com.example.pulse_music_player.ui.events.drawCurve
import com.example.pulse_music_player.ui.events.offsetForX
import com.example.pulse_music_player.ui.events.xForOffset

/** How much of the song is heard before the big moment when trying it out. */
private const val LEAD_IN_MS = 5_000L

/**
 * The song's energy over time and its big moment, which the user can move by touching the
 * graph, typing a time or stepping by a second. [energy] is the user's own energy, or null.
 * [suggestions] are Pulse's own ideas for the big moment, the best one first.
 * [onValid] says whether the typed time can be saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongGraphSection(
    track: Track,
    graph: TrackGraph?,
    energy: Int?,
    momentMs: Long?,
    momentByUser: Boolean,
    suggestions: List<Long>,
    onMoment: (Long?) -> Unit,
    onSuggestion: (Long?) -> Unit,
    onPlayFrom: (Long) -> Unit,
    onValid: (Boolean) -> Unit
) {
    val measured = graph != null && graph.loudness.isNotEmpty()
    // The moment moves in whole seconds, so this is as far as it can go.
    val lastMs = wholeSecond(track.durationMs.coerceAtLeast(0))

    var text by remember(track.id) { mutableStateOf(momentText(momentMs)) }
    // Follows changes from outside. A text that already means this second is left as typed.
    LaunchedEffect(momentMs) {
        if (parseMoment(text) != momentMs?.let(::wholeSecond)) text = momentText(momentMs)
    }
    val typed = parseMoment(text)
    // A moment that is stored already never stops the rest of the sheet from being saved.
    val valid = text.isBlank() ||
        (typed != null && (typed <= track.durationMs || typed == momentMs?.let(::wholeSecond)))
    LaunchedEffect(track.id, valid) { onValid(valid) }

    /** For the graph and the buttons: replaces whatever is in the field. */
    fun choose(ms: Long) {
        val second = wholeSecond(ms).coerceIn(0, lastMs)
        text = momentText(second)
        onMoment(second)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Energy over the song", style = MaterialTheme.typography.titleMedium)
        when {
            graph == null -> SmallText("Not measured yet. Pulse measures songs in the background.")
            !measured -> SmallText("This song could not be measured.")
            else -> EnergyGraph(graph, energy, track.durationMs, momentMs, suggestions) { choose(it) }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    val ms = parseMoment(it)
                    if (it.isBlank()) {
                        onMoment(null)
                    } else if (ms != null && ms <= track.durationMs) {
                        onMoment(ms)
                    }
                },
                modifier = Modifier.weight(1f),
                label = { Text("Big moment") },
                placeholder = { Text("m:ss") },
                singleLine = true,
                isError = !valid,
                supportingText = if (valid) null else {
                    { Text("Use minutes:seconds, up to ${formatDuration(track.durationMs)}.") }
                },
                // The number keyboards of many phones have no colon.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
            )
            TextButton(
                onClick = { momentMs?.let { choose(it - 1_000) } },
                enabled = momentMs != null
            ) { Text("−1 s") }
            TextButton(
                onClick = { momentMs?.let { choose(it + 1_000) } },
                enabled = momentMs != null
            ) { Text("+1 s") }
        }

        momentState(momentMs, momentByUser, measured)?.let { SmallText(it) }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { momentMs?.let { onPlayFrom((it - LEAD_IN_MS).coerceAtLeast(0)) } },
                enabled = momentMs != null
            ) { Text("Play from 5 s before") }
        }

        if (suggestions.isNotEmpty()) {
            SmallText("Pulse's suggestions, the best one first")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEachIndexed { index, ms ->
                    FilterChip(
                        selected = momentMs?.let(::wholeSecond) == ms,
                        onClick = {
                            text = momentText(ms)
                            onSuggestion(ms)
                        },
                        label = { Text("${index + 1}.  ${formatDuration(ms)}") }
                    )
                }
            }
        }
    }
}

/** Tapping or dragging sideways chooses the big moment. Vertical drags scroll the sheet. */
@Composable
private fun EnergyGraph(
    graph: TrackGraph,
    energy: Int?,
    durationMs: Long,
    momentMs: Long?,
    suggestions: List<Long>,
    onChoose: (Long) -> Unit
) {
    val colors = curveColors()
    val points = remember(graph, energy, durationMs) { graphPoints(graph, energy, durationMs) }
    // The gesture code keeps running across recompositions, so it reads the latest one here.
    val choose by rememberUpdatedState(onChoose)
    val description = "Energy over the song. " +
        (momentMs?.let { "Big moment at ${formatDuration(it)}. " } ?: "No big moment. ") +
        "Tap or drag sideways to move it."

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = description }
                .pointerInput(durationMs) {
                    val pad = CurveInset.toPx()
                    detectTapGestures { tap ->
                        choose(offsetForX(tap.x - pad, durationMs, size.width - 2 * pad))
                    }
                }
                .pointerInput(durationMs) {
                    val pad = CurveInset.toPx()
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        choose(offsetForX(change.position.x - pad, durationMs, size.width - 2 * pad))
                    }
                }
        ) {
            drawCurve(points, durationMs, colors, selected = null, showPoints = false)
            if (durationMs > 0) {
                inset(CurveInset.toPx()) {
                    // Thin and pale, so they are not taken for the chosen moment.
                    for (ms in suggestions) {
                        val x = xForOffset(ms, durationMs, size.width)
                        drawLine(
                            colors.selected.copy(alpha = 0.45f),
                            Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx()
                        )
                    }
                }
            }
            if (momentMs != null && durationMs > 0) {
                inset(CurveInset.toPx()) {
                    val x = xForOffset(momentMs.coerceIn(0, durationMs), durationMs, size.width)
                    drawLine(colors.selected, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                    drawCircle(colors.selected, radius = 8.dp.toPx(), center = Offset(x, 0f))
                }
            }
        }
        CurveTimeAxis(durationMs)
    }
}

/** Each value sits in the middle of its step. */
private fun graphPoints(graph: TrackGraph, energy: Int?, durationMs: Long): List<EnergyPoint> {
    val measured = energyGraph(graph.toMeasures())
    val shown = if (energy == null) measured else movedTo(measured, energy)
    return shown.mapIndexed { step, value ->
        val middle = step.toLong() * graph.stepMs + graph.stepMs / 2
        EnergyPoint(middle.coerceAtMost(durationMs.coerceAtLeast(0)), value)
    }
}

/** Who chose the big moment, or null when there is nothing to say yet. */
private fun momentState(momentMs: Long?, byUser: Boolean, measured: Boolean): String? = when {
    byUser -> if (momentMs != null) "Set by you" else "Removed by you"
    momentMs != null -> "Suggested by Pulse"
    measured -> "Pulse found no clear big moment"
    else -> null
}

/** Drops the part of a second, because the field shows whole seconds. */
private fun wholeSecond(ms: Long): Long = ms / 1000 * 1000

/** The big moment as minutes:seconds, or nothing when there is none. */
private fun momentText(ms: Long?): String = ms?.let(::formatDuration) ?: ""

/** Text in the small style of this section. */
@Composable
private fun SmallText(text: String) = Text(text, style = MaterialTheme.typography.bodySmall)
