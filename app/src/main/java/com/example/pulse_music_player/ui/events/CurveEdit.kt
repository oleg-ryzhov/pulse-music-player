package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.defaultCurve
import com.example.pulse_music_player.data.repo.tidyCurve
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Editing rules for the energy curve. Pure Kotlin, so they can be tested without a phone.
 *
 * An edited curve always has a point at the very start and one at the very end of the event.
 * Those two keep their time and can only change height. Points between them stay in order
 * and at least one step apart.
 */

const val MAX_CURVE_POINTS = 24

/** Times snap to this step: 5 seconds for events up to 10 minutes, otherwise 1 minute. */
fun curveStepMs(durationMs: Long): Long = if (durationMs <= 10 * 60_000L) 5_000L else 60_000L

fun curveStepLabel(durationMs: Long): String {
    val step = curveStepMs(durationMs)
    return if (step < 60_000L) "${step / 1000} s" else "${step / 60_000} min"
}

private fun snap(offsetMs: Long, durationMs: Long): Long {
    val step = curveStepMs(durationMs)
    return (offsetMs + step / 2).floorDiv(step) * step
}

/** A curve after a point was added or removed, and which point is selected now. */
data class CurveChange(val points: List<EnergyPoint>, val selected: Int)

/**
 * Makes a stored curve ready for editing: inside the event, sorted, and with a point at the
 * start and at the end. The curve looks the same, because it was flat outside its points.
 * An empty curve becomes the default ramp.
 */
fun normalizeCurve(points: List<EnergyPoint>, durationMs: Long): List<EnergyPoint> {
    val tidy = tidyCurve(points, durationMs)
    if (tidy.isEmpty()) return defaultCurve(durationMs)
    val start =
        if (tidy.first().offsetMs > 0) listOf(EnergyPoint(0, tidy.first().energy)) else emptyList()
    val end =
        if (tidy.last().offsetMs < durationMs) {
            listOf(EnergyPoint(durationMs, tidy.last().energy))
        } else {
            emptyList()
        }
    return start + tidy + end
}

/** Adds a point. Null when the curve is full or the spot is within one step of another point. */
fun addPoint(
    points: List<EnergyPoint>,
    offsetMs: Long,
    energy: Int,
    durationMs: Long
): CurveChange? {
    if (points.size >= MAX_CURVE_POINTS) return null
    val step = curveStepMs(durationMs)
    val at = snap(offsetMs, durationMs).coerceIn(0, durationMs)
    if (points.any { abs(it.offsetMs - at) < step }) return null
    val next = (points + EnergyPoint(at, energy.coerceIn(0, 100))).sortedBy { it.offsetMs }
    return CurveChange(next, next.indexOfFirst { it.offsetMs == at })
}

/** Only points between the first and the last can be removed. */
fun canRemove(points: List<EnergyPoint>, index: Int): Boolean = index in 1 until points.lastIndex

/** Removes a point. Null when it cannot be removed. The point before it is selected next. */
fun removePoint(points: List<EnergyPoint>, index: Int): CurveChange? {
    if (!canRemove(points, index)) return null
    return CurveChange(points.filterIndexed { i, _ -> i != index }, index - 1)
}

/**
 * Moves a point. Energy is kept from 0 to 100. The time snaps to the step and is kept
 * between the neighbours. The first and last points keep their time.
 */
fun movePoint(
    points: List<EnergyPoint>,
    index: Int,
    offsetMs: Long,
    energy: Int,
    durationMs: Long
): List<EnergyPoint> {
    val old = points.getOrNull(index) ?: return points
    val newEnergy = energy.coerceIn(0, 100)
    val newOffset = if (index == 0 || index == points.lastIndex) {
        old.offsetMs
    } else {
        val step = curveStepMs(durationMs)
        val low = points[index - 1].offsetMs + step
        val high = points[index + 1].offsetMs - step
        if (low > high) old.offsetMs else snap(offsetMs, durationMs).coerceIn(low, high)
    }
    if (newOffset == old.offsetMs && newEnergy == old.energy) return points
    return points.toMutableList().also { it[index] = EnergyPoint(newOffset, newEnergy) }
}

/** Pixel position inside the plot: time runs left to right, energy 100 is at the top. */
fun xForOffset(offsetMs: Long, durationMs: Long, width: Float): Float =
    if (durationMs <= 0) 0f else (width * (offsetMs.toDouble() / durationMs)).toFloat()

fun yForEnergy(energy: Int, height: Float): Float = height * (1f - energy / 100f)

fun offsetForX(x: Float, durationMs: Long, width: Float): Long =
    if (width <= 0f) 0L else (x.toDouble() / width * durationMs).toLong().coerceIn(0, durationMs)

fun energyForY(y: Float, height: Float): Int =
    if (height <= 0f) 0 else ((1f - y / height) * 100f).roundToInt().coerceIn(0, 100)

/** The point closest to the touch, if it is within [radius] pixels. */
fun nearestPoint(
    points: List<EnergyPoint>,
    durationMs: Long,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    radius: Float
): Int? {
    var best = -1
    var bestDistance = Float.MAX_VALUE
    for (index in points.indices) {
        val point = points[index]
        val distance = hypot(
            x - xForOffset(point.offsetMs, durationMs, width),
            y - yForEnergy(point.energy, height)
        )
        if (distance < bestDistance) {
            best = index
            bestDistance = distance
        }
    }
    return if (best >= 0 && bestDistance <= radius) best else null
}

/** "1:05:00" from an hour on, otherwise "5:30". */
fun formatOffset(offsetMs: Long): String {
    val total = (offsetMs / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}

/** A wait, rounded up to whole seconds: "12 s", or "4:05 min" from a minute on. */
fun formatWait(waitMs: Long): String {
    val seconds = (waitMs + 999) / 1000
    return if (seconds < 60) "$seconds s" else "${formatOffset(seconds * 1000)} min"
}

/** Keeps a curve as text, so a screen can hold it across rotation. */
fun encodeCurve(points: List<EnergyPoint>): String =
    points.joinToString(";") { "${it.offsetMs}:${it.energy}" }

/** The reverse of [encodeCurve]. Parts that cannot be read are skipped. */
fun decodeCurve(text: String): List<EnergyPoint> =
    text.split(";").mapNotNull { part ->
        val bits = part.split(":")
        val offset = bits.getOrNull(0)?.toLongOrNull()
        val energy = bits.getOrNull(1)?.toIntOrNull()
        if (bits.size == 2 && offset != null && energy != null) EnergyPoint(offset, energy) else null
    }
