package com.example.pulse_music_player.ui.events

import kotlin.math.abs
import com.example.pulse_music_player.data.db.Pivot
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.repo.EnergyPoint

private val HitRadius = 32.dp
private const val ENERGY_NUDGE = 5

/**
 * Edits an event's energy curve on a graph. Tap empty space to add a point, tap a point to
 * select it, drag a point to move it. The buttons under the graph move the selected point in
 * small steps. Nothing is stored here: [onDone] hands back the new curve. With a [relative]
 * graph only the shape counts, so the numbers are not shown.
 */
@Composable
fun CurveEditor(
    initial: List<EnergyPoint>,
    initialPivot: Pivot?,
    eventId: Long,
    durationMs: Long,
    relative: Boolean,
    pivotSheet: @Composable (Pivot?, (Pivot) -> Unit, () -> Unit) -> Unit,
    onDone: (List<EnergyPoint>, Pivot?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Kept as text so a rotation does not lose the edits.
    var text by rememberSaveable { mutableStateOf(encodeCurve(normalizeCurve(initial, durationMs))) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    // Empty text means no Pivot.
    var pivotText by rememberSaveable { mutableStateOf(initialPivot?.let { encodePivot(it) } ?: "") }
    var editingPivot by rememberSaveable { mutableStateOf(false) }
    val pivot = remember(pivotText) { decodePivot(pivotText, eventId) }
    val latestPivot by rememberUpdatedState(pivot)

    val points = remember(text) { decodeCurve(text) }
    // The gesture code below keeps running while the curve changes, so it reads the latest curve here.
    val latest by rememberUpdatedState(points)
    val colors = curveColors()
    val step = curveStepMs(durationMs)
    val stepLabel = curveStepLabel(durationMs)
    val current = selected?.takeIf { it in points.indices }

    BackHandler(onBack = onCancel)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Energy curve", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Up means more energetic music. Tap the graph to add a point, tap a point to select it, " +
                "drag it to move it. The music follows this line. Drag the Pivot line to move " +
                "the big moment.",
            style = MaterialTheme.typography.bodyMedium
        )

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
                .semantics { contentDescription = "Energy curve graph" }
                .pointerInput(durationMs) {
                    val pad = CurveInset.toPx()
                    val radius = HitRadius.toPx()
                    detectTapGestures { tap ->
                        val width = size.width - 2 * pad
                        val height = size.height - 2 * pad
                        val x = tap.x - pad
                        val y = tap.y - pad
                        val list = latest
                        val hit = nearestPoint(list, durationMs, x, y, width, height, radius)
                        if (hit != null) {
                            selected = hit
                            note = null
                        } else {
                            val added = addPoint(
                                list,
                                offsetForX(x, durationMs, width),
                                energyForY(y, height),
                                durationMs
                            )
                            if (added != null) {
                                text = encodeCurve(added.points)
                                selected = added.selected
                                note = null
                            } else {
                                note = if (list.size >= MAX_CURVE_POINTS) {
                                    "The curve can have at most $MAX_CURVE_POINTS points."
                                } else {
                                    "That is too close to another point."
                                }
                            }
                        }
                    }
                }
                .pointerInput(durationMs) {
                    val pad = CurveInset.toPx()
                    val radius = HitRadius.toPx()
                    var dragging: Int? = null
                    // Set while the Pivot line is dragged: the Pivot as it was at the start.
                    var movingPivot: Pivot? = null
                    detectDragGestures(
                        onDragStart = { start ->
                            dragging = nearestPoint(
                                latest,
                                durationMs,
                                start.x - pad,
                                start.y - pad,
                                size.width - 2 * pad,
                                size.height - 2 * pad,
                                radius
                            )?.also {
                                selected = it
                                note = null
                            }
                            movingPivot = latestPivot?.takeIf {
                                dragging == null && abs(
                                    start.x - pad -
                                        xForOffset(it.atOffsetMs, durationMs, size.width - 2 * pad)
                                ) <= radius
                            }
                        },
                        onDragEnd = { dragging = null; movingPivot = null },
                        onDragCancel = { dragging = null; movingPivot = null },
                        onDrag = { change, _ ->
                            val index = dragging
                            movingPivot?.let {
                                val offset = offsetForX(
                                    change.position.x - pad, durationMs, size.width - 2 * pad
                                )
                                pivotText = encodePivot(
                                    movePivot(it, offset, durationMs)
                                )
                            }
                            if (index != null) {
                                val width = size.width - 2 * pad
                                val height = size.height - 2 * pad
                                text = encodeCurve(
                                    movePoint(
                                        latest,
                                        index,
                                        offsetForX(change.position.x - pad, durationMs, width),
                                        energyForY(change.position.y - pad, height),
                                        durationMs
                                    )
                                )
                            }
                        }
                    )
                }
        ) {
            drawCurve(
                points, durationMs, colors, selected = current, showPoints = true, pivot = pivot
            )
        }
        CurveTimeAxis(durationMs)

        Text("Start from a shape", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CurveTemplate.entries.forEach { template ->
                AssistChip(
                    onClick = {
                        text = encodeCurve(template.curve(durationMs, pivot?.atOffsetMs))
                        selected = null
                        note = null
                    },
                    label = { Text(template.title) }
                )
            }
        }
        Text(
            "Replaces the curve above, with its peak at the Pivot. You can change it afterwards.",
            style = MaterialTheme.typography.bodySmall
        )

        if (pivot == null) {
            OutlinedButton(onClick = { editingPivot = true }) { Text("Add Pivot") }
        } else {
            Text(
                "Pivot at ${formatOffset(pivot.atOffsetMs)}",
                style = MaterialTheme.typography.titleSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editingPivot = true }) { Text("Pivot settings") }
                TextButton(onClick = { pivotText = "" }) { Text("Remove Pivot") }
            }
        }

        if (current != null) {
            val point = points[current]
            val isEnd = current == 0 || current == points.lastIndex
            Text(
                "Point ${current + 1} of ${points.size}: ${formatOffset(point.offsetMs)}" +
                    if (relative) "" else ", energy ${point.energy}",
                style = MaterialTheme.typography.titleSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        text = encodeCurve(
                            movePoint(points, current, point.offsetMs - step, point.energy, durationMs)
                        )
                    },
                    enabled = !isEnd,
                    modifier = Modifier.weight(1f)
                ) { Text("Earlier $stepLabel") }
                OutlinedButton(
                    onClick = {
                        text = encodeCurve(
                            movePoint(points, current, point.offsetMs + step, point.energy, durationMs)
                        )
                    },
                    enabled = !isEnd,
                    modifier = Modifier.weight(1f)
                ) { Text("Later $stepLabel") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        text = encodeCurve(
                            movePoint(points, current, point.offsetMs, point.energy - ENERGY_NUDGE, durationMs)
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (relative) "Lower" else "Energy -$ENERGY_NUDGE") }
                OutlinedButton(
                    onClick = {
                        text = encodeCurve(
                            movePoint(points, current, point.offsetMs, point.energy + ENERGY_NUDGE, durationMs)
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (relative) "Higher" else "Energy +$ENERGY_NUDGE") }
            }
            if (isEnd) {
                Text(
                    "The first and last points stay at the start and end of the event.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(
                onClick = {
                    removePoint(points, current)?.let {
                        text = encodeCurve(it.points)
                        selected = it.selected
                    }
                },
                enabled = canRemove(points, current)
            ) { Text("Remove point") }
        }

        note?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onDone(points, pivot) },
                enabled = pivot == null ||
                    pivotProblem(pivot.atOffsetMs, durationMs) == null
            ) { Text("Done") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }

    if (editingPivot) {
        pivotSheet(
            pivot,
            {
                pivotText = encodePivot(it)
                editingPivot = false
            },
            { editingPivot = false }
        )
    }
}
