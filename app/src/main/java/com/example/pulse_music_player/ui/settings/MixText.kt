package com.example.pulse_music_player.ui.settings

import com.example.pulse_music_player.ui.library.formatDuration
import java.util.Locale
import kotlin.math.roundToLong

/** The words and numbers for the mix test. Pure Kotlin, so they can be tested. */

private const val EVENT_MS = 4 * 3_600_000L
private const val LEAD_IN_MS = 10_000L

fun sizeText(bytes: Long): String = String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)

fun resultLine(lengthMs: Long, sizeBytes: Long, workMs: Long): String =
    "${formatDuration(lengthMs)} long, ${sizeText(sizeBytes)}, made in ${formatDuration(workMs)}"

/** What a whole event would cost, judging by this mix. Null when the mix has no length. */
fun eventEstimate(lengthMs: Long, sizeBytes: Long, workMs: Long): String? {
    if (lengthMs <= 0) return null
    val times = EVENT_MS.toDouble() / lengthMs
    val minutes = (workMs * times / 60_000).roundToLong().coerceAtLeast(1)
    val megabytes = (sizeBytes * times / 1_000_000).roundToLong()
    return "A 4-hour mix would take about $minutes min and $megabytes MB"
}

fun mixFailureText(song: String?, noSpace: Boolean): String = when {
    song != null -> "Pulse can't read \"$song\". Choose another song."
    noSpace -> "Not enough free space on the phone."
    else -> "The mix could not be made. You can share the error log in Settings."
}

/** Where to start listening to hear the join at [joinMs]. */
fun listenFrom(joinMs: Long): Long = (joinMs - LEAD_IN_MS).coerceAtLeast(0)
