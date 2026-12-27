package com.example.pulse_music_player.ui.library

/**
 * Reads a time the user typed: "75" (seconds), "3:05" or "1:02:03". Returns milliseconds,
 * or null when the text is not a time.
 */
fun parseMoment(text: String): Long? {
    val parts = text.trim().split(':')
    if (parts.size > 3) return null
    // Digits only, so a sign is refused. toIntOrNull refuses empty and huge numbers.
    val numbers = parts.map { part ->
        part.takeIf { it.all { c -> c in '0'..'9' } }?.toIntOrNull() ?: return null
    }
    if (numbers.drop(1).any { it > 59 }) return null
    return numbers.fold(0L) { total, number -> total * 60 + number } * 1000
}
