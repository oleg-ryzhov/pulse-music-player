package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.repo.isValidDuration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Date, time and length helpers for events. Pure Kotlin, so they can be tested. */

/** The time of day a new event gets when only the date has been picked. */
val DEFAULT_START_TIME: LocalTime = LocalTime.of(20, 0)

/**
 * The date picker gives midnight UTC of the chosen day. This turns it into a start
 * time on that day in [zone], keeping the time of day of [previousStart].
 */
fun startOnDate(pickedUtcMillis: Long, previousStart: Long?, zone: ZoneId): Long {
    val date = Instant.ofEpochMilli(pickedUtcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    val time = previousStart
        ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
        ?: DEFAULT_START_TIME
    return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
}

/** The same day as [start] in [zone], at [hour]:[minute]. */
fun startAtTime(start: Long, hour: Int, minute: Int, zone: ZoneId): Long =
    Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        .atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

/** What the date picker needs to show the day of [start]: midnight UTC of that day. */
fun pickerDate(start: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Length in milliseconds from the two text fields. Empty counts as 0. Null if not allowed. */
fun parseEventLength(hours: String, minutes: String): Long? {
    val h = if (hours.isBlank()) 0 else hours.trim().toIntOrNull() ?: return null
    val m = if (minutes.isBlank()) 0 else minutes.trim().toIntOrNull() ?: return null
    if (h < 0 || m !in 0..59) return null
    return (h * 3_600_000L + m * 60_000L).takeIf { isValidDuration(it) }
}

fun formatEventLength(durationMs: Long): String {
    val total = durationMs / 60_000
    val hours = total / 60
    val minutes = total % 60
    return when {
        hours == 0L -> "$minutes min"
        minutes == 0L -> "$hours h"
        else -> "$hours h $minutes min"
    }
}

/** Date in the phone's language, time in the phone's 12 or 24 hour style. */
fun formatEventStart(
    start: Long,
    zone: ZoneId,
    is24Hour: Boolean,
    locale: Locale = Locale.getDefault()
): String {
    val moment = Instant.ofEpochMilli(start).atZone(zone)
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val time = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale)
    return "${date.format(moment)}, ${time.format(moment)}"
}
