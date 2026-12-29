package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PivotStyle
import java.time.Instant
import java.time.ZoneId

/** Editing rules for the Pivot. Pure Kotlin, so they can be tested without a phone. */

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** The facts about a track that the warnings need. */
data class PoolTrackInfo(val id: Long, val hasMoment: Boolean)

/**
 * A first Pivot for an event: three quarters of the way in. The build-up and the style are
 * still stored, but not used any more: the curve the user draws decides what comes before.
 */
fun defaultPivot(eventId: Long, durationMs: Long): Pivot {
    val at = durationMs * 3 / 4 / MINUTE * MINUTE
    return Pivot(eventId = eventId, atOffsetMs = at, buildUpMs = 0)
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
fun pivotProblem(atOffsetMs: Long?, durationMs: Long): String? {
    if (atOffsetMs == null) return "Enter a valid time."
    if (atOffsetMs < 0 || atOffsetMs >= durationMs) {
        return "The Pivot must fall inside the event (0:00 to ${formatOffset(durationMs)})."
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
    pivotTrackId: Long?
): List<String> {
    if (!hasPlaylist) {
        return listOf("This event has no playlist, so there is no music to plan the Pivot with.")
    }
    if (pool == null) return emptyList()
    if (pool.isEmpty()) return listOf("The playlist is empty.")

    return when {
        pivotTrackId == null && pool.none { it.hasMoment } ->
            listOf("No song in this playlist has a big moment yet. Set one in a song's details.")
        pivotTrackId == null -> emptyList()
        pool.none { it.id == pivotTrackId } -> listOf("The chosen song is not in this playlist.")
        pool.none { it.id == pivotTrackId && it.hasMoment } -> listOf(
            "The chosen song has no big moment, so its beginning will play at the Pivot. " +
                "Set the moment in the song's details."
        )
        else -> emptyList()
    }
}

/** One line for the event screen. [clockText] is the wall-clock time, when the event has a start. */
fun pivotSummary(pivot: Pivot, clockText: String?, dropTitle: String?): String {
    val time = if (clockText != null) {
        "$clockText (${formatOffset(pivot.atOffsetMs)} after the start)"
    } else {
        "${formatOffset(pivot.atOffsetMs)} after the start"
    }
    val song = when {
        pivot.dropTrackId == null -> "Pivot song chosen automatically"
        else -> "Pivot song: ${dropTitle ?: "chosen song"}"
    }
    return "$time · $song"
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
 * the event. A stored build-up has to fit before the Pivot, or it could not be saved.
 */
fun movePivot(pivot: Pivot, offsetMs: Long, durationMs: Long): Pivot {
    val step = curveStepMs(durationMs)
    val last = (durationMs - 1) / step * step
    val at = ((offsetMs + step / 2).floorDiv(step) * step).coerceIn(0, last)
    return pivot.copy(atOffsetMs = at, buildUpMs = minOf(pivot.buildUpMs, at))
}
