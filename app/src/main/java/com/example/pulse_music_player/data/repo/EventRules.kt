package com.example.pulse_music_player.data.repo

/** Limits and tidying for events. Pure Kotlin, so it can be tested without a phone. */

const val MAX_EVENT_NAME = 60
const val MIN_EVENT_DURATION_MS = 60_000L
const val MAX_EVENT_DURATION_MS = 24 * 60 * 60_000L

/** One point of the energy curve: how energetic the music should be at this time. */
data class EnergyPoint(val offsetMs: Long, val energy: Int)

/** From a low to a high energy, both 0 to 100. */
data class EnergyRange(val low: Int, val high: Int)

/** From the lowest to the highest point of a curve. */
fun rangeOf(curve: List<EnergyPoint>): EnergyRange =
    if (curve.isEmpty()) EnergyRange(0, 100)
    else EnergyRange(curve.minOf { it.energy }, curve.maxOf { it.energy })

/** Keeps a range as text, for storing it and across a rotation. */
fun encodeRange(range: EnergyRange): String = "${range.low}-${range.high}"

/** The reverse of [encodeRange]. Null when the text is not a range. */
fun decodeRange(text: String): EnergyRange? {
    val numbers = text.split("-").map { it.toIntOrNull() ?: return null }
    if (numbers.size != 2 || numbers.any { it !in 0..100 } || numbers[0] > numbers[1]) return null
    return EnergyRange(numbers[0], numbers[1])
}

/** Trims and collapses spaces. Returns null when nothing is left. */
fun cleanEventName(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").take(MAX_EVENT_NAME).trim().ifEmpty { null }

fun isValidDuration(durationMs: Long): Boolean =
    durationMs in MIN_EVENT_DURATION_MS..MAX_EVENT_DURATION_MS

/** A new event starts with a simple ramp up. */
fun defaultCurve(durationMs: Long): List<EnergyPoint> =
    listOf(EnergyPoint(0, 40), EnergyPoint(durationMs, 80))

/**
 * Keeps every point inside the event and energy inside 0 to 100, sorted by time.
 * Of two points at the same time, the later one in the input wins.
 */
fun tidyCurve(points: List<EnergyPoint>, durationMs: Long): List<EnergyPoint> =
    points
        .associate { it.offsetMs.coerceIn(0, durationMs) to it.energy.coerceIn(0, 100) }
        .map { EnergyPoint(it.key, it.value) }
        .sortedBy { it.offsetMs }

/** The Pivot is inside the event, and its build-up does not start before the event does. */
fun isValidPivot(atOffsetMs: Long, buildUpMs: Long, durationMs: Long): Boolean =
    atOffsetMs in 0 until durationMs && buildUpMs in 0..atOffsetMs
