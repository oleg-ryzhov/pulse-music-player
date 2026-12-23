package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PivotStyle
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil

/** Editing rules for the Pivot. Pure Kotlin, so they can be tested without a phone. */

/** Same as the default in the Pivot table. */
const val DEFAULT_BUILD_UP_MS = 8 * 60_000L

/** A build-up and a drop need tracks at or above this energy (assumed, see HANDOFF). */
const val HIGH_ENERGY = 80

/** What the planner uses for a track without an energy value. */
const val UNKNOWN_ENERGY = 50

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val MAX_BUILD_UP_MINUTES = 24 * 60

/** The facts about a track that the warnings need. */
data class PoolTrackInfo(val id: Long, val energy: Int?, val durationMs: Long)

/** A first Pivot for an event: three quarters of the way in, with the usual build-up. */
fun defaultPivot(eventId: Long, durationMs: Long): Pivot {
    val at = durationMs * 3 / 4 / MINUTE * MINUTE
    return Pivot(eventId = eventId, atOffsetMs = at, buildUpMs = minOf(DEFAULT_BUILD_UP_MS, at))
}

/** Time after the start from two text fields. Empty counts as 0. Null if not a time. */
fun parsePivotOffset(hours: String, minutes: String): Long? {
    val h = if (hours.isBlank()) 0 else hours.trim().toIntOrNull() ?: return null
    val m = if (minutes.isBlank()) 0 else minutes.trim().toIntOrNull() ?: return null
    if (h !in 0..24 || m !in 0..59) return null
    return h * HOUR + m * MINUTE
}

/** A clock time from two text fields. The hour is required. Null if not a time. */
fun parseClock(hour: String, minute: String): Pair<Int, Int>? {
    val h = hour.trim().toIntOrNull() ?: return null
    val m = if (minute.isBlank()) 0 else minute.trim().toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h to m
}

/** Build-up length in milliseconds from whole minutes. Null if empty or not allowed. */
fun parseBuildUp(minutes: String): Long? {
    val m = minutes.trim().toIntOrNull() ?: return null
    return if (m in 0..MAX_BUILD_UP_MINUTES) m * MINUTE else null
}

/**
 * How long after the event starts a wall-clock time comes: the first time at or after the
 * start, so 00:30 for an event that starts at 23:00 is the next day.
 */
fun pivotOffsetFromClock(startAt: Long, hour: Int, minute: Int, zone: ZoneId): Long {
    val startDay = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate()
    val startMinute = startAt - Math.floorMod(startAt, MINUTE)
    var moment = startDay.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    if (moment < startMinute) {
        moment = startDay.plusDays(1).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    }
    return (moment - startAt).coerceAtLeast(0)
}

/** The wall-clock hour and minute that is [offsetMs] after the start. */
fun clockOfOffset(startAt: Long, offsetMs: Long, zone: ZoneId): Pair<Int, Int> {
    val moment = Instant.ofEpochMilli(startAt + offsetMs).atZone(zone)
    return moment.hour to moment.minute
}

/**
 * What is wrong with these values, in words for the person, or null when the Pivot can be
 * saved. Agrees with [com.example.pulse_music_player.data.repo.isValidPivot], which the
 * repository uses when saving.
 */
fun pivotProblem(atOffsetMs: Long?, buildUpMs: Long?, durationMs: Long): String? {
    if (atOffsetMs == null) return "Enter a valid time."
    if (atOffsetMs < 0 || atOffsetMs >= durationMs) {
        return "The Pivot must fall inside the event (0:00 to ${formatOffset(durationMs)})."
    }
    if (buildUpMs == null) return "Enter the build-up in whole minutes, from 0 to $MAX_BUILD_UP_MINUTES."
    if (buildUpMs > atOffsetMs) {
        return "The build-up (${formatEventLength(buildUpMs)}) is longer than the time " +
            "before the Pivot (${formatEventLength(atOffsetMs)})."
    }
    return null
}

/**
 * Things that may go wrong when the music is planned. They do not stop a save.
 * [pool] is null while the playlist is still loading.
 */
fun pivotWarnings(
    hasPlaylist: Boolean,
    pool: List<PoolTrackInfo>?,
    buildUpMs: Long,
    dropTrackId: Long?
): List<String> {
    if (!hasPlaylist) {
        return listOf("This event has no playlist, so there is no music to plan the Pivot with.")
    }
    if (pool == null) return emptyList()
    if (pool.isEmpty()) return listOf("The playlist is empty.")

    val warnings = mutableListOf<String>()
    if (dropTrackId != null) {
        val drop = pool.firstOrNull { it.id == dropTrackId }
        if (drop == null) {
            warnings += "The chosen drop track is not in this playlist."
        } else if ((drop.energy ?: UNKNOWN_ENERGY) < HIGH_ENERGY) {
            val level = drop.energy?.let { "has energy $it" } ?: "has no energy set (counts as $UNKNOWN_ENERGY)"
            warnings += "The drop track $level. A drop works best with energy $HIGH_ENERGY or more."
        }
    }

    val average = pool.map { it.durationMs }.average()
    if (buildUpMs > 0 && average > 0) {
        val needed = ceil(buildUpMs / average).toInt() + if (dropTrackId == null) 1 else 0
        val available = pool.count { it.id != dropTrackId && (it.energy ?: UNKNOWN_ENERGY) >= HIGH_ENERGY }
        if (available < needed) {
            val have = if (available == 1) "Only 1 track has" else "Only $available tracks have"
            warnings += "$have energy $HIGH_ENERGY or more; a ${formatEventLength(buildUpMs)} " +
                "build-up needs about $needed."
        }
    }
    return warnings
}

fun pivotStyleLabel(style: PivotStyle): String = when (style) {
    PivotStyle.HARD_DROP -> "Hard drop"
    PivotStyle.SMOOTH_RISE -> "Smooth rise"
    PivotStyle.COUNTDOWN -> "Countdown"
}

/** One line for the event screen. [clockText] is the wall-clock time, when the event has a start. */
fun pivotSummary(pivot: Pivot, clockText: String?, dropTitle: String?): String {
    val time = if (clockText != null) {
        "$clockText (${formatOffset(pivot.atOffsetMs)} after the start)"
    } else {
        "${formatOffset(pivot.atOffsetMs)} after the start"
    }
    val buildUp = if (pivot.buildUpMs == 0L) "no build-up" else "build-up ${formatEventLength(pivot.buildUpMs)}"
    val drop = when {
        pivot.dropTrackId == null -> "drop track chosen automatically"
        else -> "drop track: ${dropTitle ?: "chosen track"}"
    }
    return listOf(time, buildUp, pivotStyleLabel(pivot.style), drop).joinToString(" · ")
}

/** Keeps a Pivot as text, so a screen can hold it across rotation. */
fun encodePivot(pivot: Pivot): String = listOf(
    pivot.atOffsetMs.toString(),
    pivot.buildUpMs.toString(),
    pivot.style.name,
    pivot.dropTrackId?.toString() ?: "-",
    pivot.dropOffsetMs?.toString() ?: "-"
).joinToString(";")

/** The reverse of [encodePivot]. Null when the text cannot be read. */
fun decodePivot(text: String, eventId: Long): Pivot? {
    val bits = text.split(";")
    if (bits.size != 5) return null
    val at = bits[0].toLongOrNull() ?: return null
    val buildUp = bits[1].toLongOrNull() ?: return null
    val style = PivotStyle.entries.firstOrNull { it.name == bits[2] } ?: return null
    val track = if (bits[3] == "-") null else (bits[3].toLongOrNull() ?: return null)
    val dropOffset = if (bits[4] == "-") null else (bits[4].toLongOrNull() ?: return null)
    return Pivot(eventId, at, buildUp, style, track, dropOffset)
}

/**
 * The Pivot after being dragged to [offsetMs]. It snaps like a curve point and stays inside
 * the event. [wantedBuildUpMs] is the build-up before the drag; it shrinks only while there
 * is not enough time before the Pivot.
 */
fun movePivot(pivot: Pivot, offsetMs: Long, durationMs: Long, wantedBuildUpMs: Long): Pivot {
    val step = curveStepMs(durationMs)
    val last = (durationMs - 1) / step * step
    val at = ((offsetMs + step / 2).floorDiv(step) * step).coerceIn(0, last)
    return pivot.copy(atOffsetMs = at, buildUpMs = minOf(wantedBuildUpMs, at))
}

/** How high the build-up climbs before the Pivot. A hard drop holds back, so the jump is felt. */
fun peakFor(style: PivotStyle): Int = when (style) {
    PivotStyle.HARD_DROP -> 75
    PivotStyle.SMOOTH_RISE -> 95
    PivotStyle.COUNTDOWN -> 90
}
