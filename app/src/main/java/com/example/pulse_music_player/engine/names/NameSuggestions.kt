package com.example.pulse_music_player.engine.names

/** A song as it is named now. The custom names are the ones set in Pulse, if there are any. */
data class NamedSong(
    val id: Long,
    val fileTitle: String,
    val fileArtist: String?,
    val customTitle: String?,
    val customArtist: String?,
    val fileName: String?
)

/** A better name for the song [id]. An empty [title] means that Pulse has no idea. */
data class NameSuggestion(val id: Long, val title: String, val artist: String?, val sure: Boolean)

/**
 * Suggests a name for every song whose name, or whose file's name, should change. Songs
 * that are fine already are left out. With [filesCanChange] false the names of the files
 * do not matter, because Pulse could never correct them.
 */
fun suggestNames(songs: List<NamedSong>, filesCanChange: Boolean = true): List<NameSuggestion> {
    val known = knownArtists(
        songs.map { (it.customTitle ?: it.fileTitle) to (it.customArtist ?: it.fileArtist) }
    )
    return songs.mapNotNull { song ->
        val name = betterName(song, known)
        val same = name != null && name.title == (song.customTitle ?: song.fileTitle) &&
            name.artist == (song.customArtist ?: song.fileArtist)?.ifEmpty { null }
        val fileIsFine = !filesCanChange || name?.artist == null || song.fileName == null ||
            isNamed(song.fileName, songFileName(name.title, name.artist, song.fileName))
        when {
            name == null -> NameSuggestion(song.id, "", null, sure = false)
            // Without an artist a song is unfinished, unless the user cleared the artist.
            same && (name.artist != null || song.customArtist == "") && fileIsFine -> null
            else -> NameSuggestion(song.id, name.title, name.artist, name.sure)
        }
    }
}

/** The best name Pulse can find. A part that the user chose already is never replaced. */
private fun betterName(song: NamedSong, known: Set<String>): CleanName? {
    if (song.customTitle != null && song.customArtist != null) {
        // Only the file may still need its name. An empty artist was cleared by the user.
        val artist = song.customArtist.ifEmpty { null }
        return CleanName(song.customTitle, artist, sure = artist != null)
    }
    val line = song.customArtist ?: song.fileArtist
    val fromTitle = cleanName(song.fileTitle, line, known)
    // The file name can know the artist when the names inside the file do not.
    val found = if (fromTitle?.artist != null) fromTitle
    else song.fileName?.let { cleanName(it, line, known) }?.takeIf { it.artist != null } ?: fromTitle

    val title = song.customTitle ?: found?.title ?: return null
    val artist = if (song.customArtist != null) song.customArtist.ifEmpty { null }
    else found?.artist ?: song.fileArtist
    return CleanName(title, artist, sure = found != null && found.sure && artist != null)
}

/**
 * True for [wanted] itself and for its numbered copies, such as "A - B (2).mp3". Capitals
 * don't count, because Android does not rename a file when nothing else is different.
 */
private fun isNamed(current: String, wanted: String): Boolean {
    if (current.equals(wanted, ignoreCase = true)) return true
    val dot = wanted.lastIndexOf('.').takeIf { it > 0 } ?: wanted.length
    val start = wanted.take(dot)
    val end = wanted.drop(dot)
    return current.startsWith(start, ignoreCase = true) && current.endsWith(end, ignoreCase = true) &&
        current.length > start.length + end.length &&
        current.substring(start.length, current.length - end.length).matches(Regex(" \\(\\d+\\)"))
}

/** A numbered list of unclear names, to be pasted into any AI chat. */
fun questionText(names: List<String>): String = buildString {
    appendLine("These are names of music files. Find the real artist and song title of each one.")
    appendLine("Answer with one line per song, exactly like this: 1. Artist - Title")
    appendLine("Leave out the songs you do not know.")
    appendLine()
    names.forEachIndexed { index, name -> appendLine("${index + 1}. $name") }
}

private val answerLine =
    Regex("^\\W*(\\d{1,5})[.):]\\W*?(\\S.*?)\\s+[-\u2013\u2014]\\s+(\\S.*?)[\\s*]*$")

/**
 * Reads the answer to [questionText]: number (from 1) to artist and title. Lines that do not
 * fit are skipped. A number that comes twice is left out, because one of them is wrong.
 */
fun readAnswer(text: String, count: Int): Map<Int, Pair<String, String>> =
    text.lines().mapNotNull { line ->
        answerLine.find(line)?.destructured?.let { (number, artist, title) ->
            number.toInt() to (artist.trim('*', ' ') to title.trim('*', ' '))
        }
    }.filter { it.first in 1..count }
        .groupBy({ it.first }, { it.second })
        .filterValues { it.size == 1 }
        .mapValues { it.value.single() }
