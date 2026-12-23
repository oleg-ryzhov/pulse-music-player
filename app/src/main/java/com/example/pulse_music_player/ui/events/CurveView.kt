package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.engine.curveWithPivot
import com.example.pulse_music_player.data.db.Pivot
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.data.repo.EnergyPoint

/** Space around the plot, so points on the edge are fully drawn and can be touched. */
val CurveInset: Dp = 12.dp

internal class CurveColors(
    val grid: Color,
    val line: Color,
    val fill: Color,
    val point: Color,
    val selected: Color
)

@Composable
internal fun curveColors(): CurveColors {
    val scheme = MaterialTheme.colorScheme
    return CurveColors(
        grid = scheme.outlineVariant,
        line = scheme.primary,
        fill = scheme.primary.copy(alpha = 0.15f),
        point = scheme.primary,
        selected = scheme.tertiary
    )
}

/**
 * Draws the curve over the whole drawing area, with [CurveInset] kept free around it.
 * Points are drawn only when [showPoints] is true. [selected] is drawn larger.
 */
internal fun DrawScope.drawCurve(
    points: List<EnergyPoint>,
    durationMs: Long,
    colors: CurveColors,
    selected: Int?,
    showPoints: Boolean,
    pivot: Pivot? = null
) {
    inset(CurveInset.toPx()) {
        val width = size.width
        val height = size.height
        val gridWidth = 1.dp.toPx()

        drawRect(color = colors.grid, style = Stroke(width = gridWidth))
        for (i in 1..3) {
            val fraction = i / 4f
            drawLine(colors.grid, Offset(0f, height * fraction), Offset(width, height * fraction), gridWidth)
            drawLine(colors.grid, Offset(width * fraction, 0f), Offset(width * fraction, height), gridWidth)
        }

        if (points.isEmpty() || durationMs <= 0) return@inset

        if (pivot != null) {
            val at = xForOffset(pivot.atOffsetMs, durationMs, width)
            val from = xForOffset(pivot.atOffsetMs - pivot.buildUpMs, durationMs, width)
            drawRect(
                color = colors.selected.copy(alpha = 0.2f),
                topLeft = Offset(from, 0f),
                size = Size(at - from, height)
            )
            drawLine(colors.selected, Offset(at, 0f), Offset(at, height), 3.dp.toPx())
            drawCircle(colors.selected, radius = 8.dp.toPx(), center = Offset(at, 0f))

            // The rise the music follows into the Pivot, on top of the drawn curve.
            val shaped = curveWithPivot(points, pivot.atOffsetMs, pivot.buildUpMs, peakFor(pivot.style))
                .filter { it.offsetMs in pivot.atOffsetMs - pivot.buildUpMs..pivot.atOffsetMs }
            shaped.zipWithNext().forEach { (a, b) ->
                drawLine(
                    colors.selected,
                    Offset(xForOffset(a.offsetMs, durationMs, width), yForEnergy(a.energy, height)),
                    Offset(xForOffset(b.offsetMs, durationMs, width), yForEnergy(b.energy, height)),
                    3.dp.toPx()
                )
            }
        }

        val fill = Path()
        val line = Path()
        points.forEachIndexed { index, point ->
            val x = xForOffset(point.offsetMs, durationMs, width)
            val y = yForEnergy(point.energy, height)
            if (index == 0) {
                fill.moveTo(x, height)
                fill.lineTo(x, y)
                line.moveTo(x, y)
            } else {
                fill.lineTo(x, y)
                line.lineTo(x, y)
            }
        }
        fill.lineTo(xForOffset(points.last().offsetMs, durationMs, width), height)
        fill.close()
        drawPath(fill, colors.fill)
        drawPath(
            line,
            colors.line,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        if (showPoints) {
            points.forEachIndexed { index, point ->
                val center = Offset(
                    xForOffset(point.offsetMs, durationMs, width),
                    yForEnergy(point.energy, height)
                )
                if (index == selected) {
                    drawCircle(colors.selected, radius = 10.dp.toPx(), center = center)
                } else {
                    drawCircle(colors.point, radius = 6.dp.toPx(), center = center)
                }
            }
        }
    }
}

/** Start, middle and end time under a curve, lined up with the plot. */
@Composable
fun CurveTimeAxis(durationMs: Long, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelSmall
    Box(modifier.fillMaxWidth().padding(horizontal = CurveInset)) {
        Text(formatOffset(0), Modifier.align(Alignment.CenterStart), style = style)
        Text(formatOffset(durationMs / 2), Modifier.align(Alignment.Center), style = style)
        Text(formatOffset(durationMs), Modifier.align(Alignment.CenterEnd), style = style)
    }
}

/** The energy curve of an event, read only. Energy 100 is at the top. */
@Composable
fun CurveView(
    points: List<EnergyPoint>,
    durationMs: Long,
    modifier: Modifier = Modifier,
    pivot: Pivot? = null
) {
    val colors = curveColors()
    val shown = remember(points, durationMs) { normalizeCurve(points, durationMs) }
    val description =
        "Energy curve from ${shown.first().energy} at the start to ${shown.last().energy} at the end"
    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = description }
        ) {
            drawCurve(shown, durationMs, colors, selected = null, showPoints = false, pivot = pivot)
        }
        CurveTimeAxis(durationMs)
    }
}
