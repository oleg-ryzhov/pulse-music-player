package com.example.pulse_music_player.data.repo

import java.util.Locale

const val MAX_TAG_LENGTH = 30
const val MIN_BPM = 30
const val MAX_BPM = 300

/** Tags are stored lowercase with single spaces, so "Chill" and "chill " are one tag. */
fun normalizeTag(raw: String): String? =
    raw.trim()
        .trimStart('#')
        .trim()
        .replace(Regex("\\s+"), " ")
        .lowercase(Locale.ROOT)
        .take(MAX_TAG_LENGTH)
        .trim()
        .takeIf { it.isNotEmpty() }

/** "chill, Euphoric" -> [chill, euphoric]. Commas and new lines separate tags. */
fun parseTagInput(text: String): List<String> =
    text.split(',', '\n').mapNotNull(::normalizeTag).distinct()

/** value is null for an empty field. valid is false for anything outside 30 to 300. */
data class BpmInput(val value: Int?, val valid: Boolean)

fun parseBpm(text: String): BpmInput {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return BpmInput(null, true)
    val number = trimmed.toIntOrNull()
    return if (number != null && number in MIN_BPM..MAX_BPM) {
        BpmInput(number, true)
    } else {
        BpmInput(null, false)
    }
}
