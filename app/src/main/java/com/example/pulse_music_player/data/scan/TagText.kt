package com.example.pulse_music_player.data.scan

/**
 * Repairs Cyrillic tags that were written as Windows-1251 and read as Latin-1
 * (for example "Àóäèî" instead of "Аудио"). Anything with a plain English letter,
 * or fewer than three accented letters, is left alone.
 */
fun repairCyrillic(value: String): String {
    var accented = 0
    for (c in value) {
        when {
            c in 'a'..'z' || c in 'A'..'Z' -> return value
            c in '\u00C0'..'\u00FF' -> accented++
            c == '\u00A8' || c == '\u00B8' -> Unit // Ё and ё
            c.code > 127 -> return value
        }
    }
    if (accented < 3) return value
    return String(value.toByteArray(Charsets.ISO_8859_1), charset("windows-1251"))
}
