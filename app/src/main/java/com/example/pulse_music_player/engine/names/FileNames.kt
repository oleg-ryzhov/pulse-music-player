package com.example.pulse_music_player.engine.names

/** Android allows 255 bytes in a file name. A little less leaves room for its own additions. */
private const val MAX_NAME_BYTES = 240

/** What to put in place of the characters a file name can't have. */
private val replacements = mapOf(
    '/' to "-", '\\' to "-", ':' to " -", '|' to "-", '"' to "'", '<' to "(", '>' to ")",
    '?' to "", '*' to ""
)

/** The file name "Artist - Title" with the ending of [oldName], such as ".mp3". */
fun songFileName(title: String, artist: String, oldName: String): String {
    val dot = oldName.lastIndexOf('.')
    val ending = if (dot > 0) oldName.substring(dot) else ""
    val name = buildString {
        for (c in "$artist - $title") append(replacements[c] ?: if (c.code < 32 || c.code == 127) "" else c)
    }.replace(Regex("\\s+"), " ").trim()
        // A leading dot would hide the file from the phone's music index.
        .trimStart('.', ' ').trimEnd('.', ' ')
    return cutToBytes(name, MAX_NAME_BYTES - ending.toByteArray().size) + ending
}

/**
 * [wanted], or "name (2).mp3" and so on when it is in [taken], a set of lower-case names in
 * the same folder. Phone storage does not tell capitals apart.
 */
fun freeFileName(wanted: String, taken: Set<String>): String {
    if (wanted.lowercase() !in taken) return wanted
    val dot = wanted.lastIndexOf('.').takeIf { it > 0 } ?: wanted.length
    return generateSequence(2) { it + 1 }
        .map { "${wanted.take(dot)} ($it)${wanted.drop(dot)}" }
        .first { it.lowercase() !in taken }
}

/** Shortens [text] without cutting a letter in half. Cyrillic letters take two bytes each. */
private fun cutToBytes(text: String, max: Int): String {
    var bytes = 0
    var end = 0
    while (end < text.length) {
        val next = end + Character.charCount(text.codePointAt(end))
        bytes += text.substring(end, next).toByteArray().size
        if (bytes > max) return text.take(end).trimEnd()
        end = next
    }
    return text
}

/** A file to rename. [folder] only has to be the same text for files in the same folder. */
data class WantedFile(val id: Long, val folder: String, val current: String, val wanted: String)

/**
 * Chooses the new name of every file, by [WantedFile.id], so that no two files in a folder
 * get the same one. [existing] holds the names that are in each folder now. Files that
 * already have their name are left out, also when only the capitals are different: Android
 * accepts such a change without making it.
 */
fun planFileNames(files: List<WantedFile>, existing: Map<String, Collection<String>>): Map<Long, String> {
    val taken = existing.mapValues { (_, names) -> names.mapTo(HashSet()) { it.lowercase() } }.toMutableMap()
    val result = LinkedHashMap<Long, String>()
    for (file in files) {
        val names = taken.getOrPut(file.folder) { HashSet() }
        // Its own name is no obstacle, also when it was numbered before: "Song (2).mp3".
        names.remove(file.current.lowercase())
        val name = freeFileName(file.wanted, names)
        names += name.lowercase()
        if (!name.equals(file.current, ignoreCase = true)) result[file.id] = name
    }
    return result
}
