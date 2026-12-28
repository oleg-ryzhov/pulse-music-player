package com.example.pulse_music_player.engine.names

/**
 * A song's name after cleaning. [artist] is null when nothing says who it is by. When
 * [sure] is false the name is a guess, and the user should look at it before it is used.
 */
data class CleanName(val title: String, val artist: String?, val sure: Boolean)

/** Web addresses and @names of the bots and sites that files were downloaded from. */
private val links = Regex(
    "[\\[(]?\\s*(?:https?://\\S+|www\\.\\S+|(?:t\\.me|vk\\.com)/\\S+|@\\w*?bot(?=_|\\b)|@\\w{3,}|" +
        "\\b[\\w-]+\\.(?:com|ru|net|org|info|cc)\\b)\\s*[\\])]?",
    RegexOption.IGNORE_CASE
)
private val extension = Regex("\\.(?:mp3|m4a|flac|ogg|opus|wav|aac|wma)$", RegexOption.IGNORE_CASE)

/**
 * "01. ", "3) " or "07 " in front of a name. A plain number stays, for "21 Guns", and so
 * does "7 - ", because it could be an artist.
 */
private val trackNumber = Regex("^(?:\\d{1,3}[.)]\\s+|0\\d\\s+(?:-\\s+)?)(?=\\S)")

private val brackets = Regex("\\(([^()]*)\\)|\\[([^\\[\\]]*)]")

/** After a dash these can't be a song of their own, as in "Bohemian Rhapsody - Remastered 2011". */
private val recordingWord = Regex("\\b(?:remaster(?:ed)?|version|edit|remix)\\b", RegexOption.IGNORE_CASE)

/** Brackets made only of these words (and years) say nothing about the song. */
private val labelWords = setOf(
    "official", "music", "video", "audio", "lyric", "lyrics", "lyrical", "with", "hd", "hq", "4k",
    "1080p", "720p", "clip", "visualizer", "visualiser", "mv", "m/v", "explicit", "full", "song",
    "original", "version", "high", "quality", "on", "screen", "new", "free", "download",
    "клип", "официальный", "официальное", "видео", "аудио", "текст", "премьера", "клипа"
)

/** A bracket needs one of these too, so that "(New Song)" or "(On Video)" is not lost lightly. */
private val strongLabels = setOf(
    "official", "video", "audio", "lyric", "lyrics", "hd", "hq", "4k", "1080p", "720p", "clip",
    "visualizer", "visualiser", "mv", "m/v", "explicit", "download", "клип", "официальный", "видео",
    "аудио", "текст", "премьера"
)

/** The same labels at the end of a name, without brackets. */
private val openLabel = Regex(
    "\\s*[-|]?\\s*\\b(?:official\\s+(?:music\\s+|lyrics?\\s+)?(?:video|audio)|lyrics?\\s+video)\\s*$",
    RegexOption.IGNORE_CASE
)

private val guest = Regex("^(?:ft|feat|featuring)\\b\\.?\\s*(.+)$", RegexOption.IGNORE_CASE)
private val cover = Regex("^(?:cover(?:\\s+by)?\\s+(.+)|(.+?)\\s+cover)$", RegexOption.IGNORE_CASE)

/** Brackets with one of these belong to the name, because they say which recording it is. */
private val versionWord = Regex(
    "\\b(?:remix|mix|live|acoustic|remaster(?:ed)?|version|edit|instrumental|unplugged|demo|" +
        "reprise|ремикс|кавер)\\b",
    RegexOption.IGNORE_CASE
)

private val nobody = setOf("", "unknown", "unknown artist", "<unknown>", "various artists", "va")
private val dash = Regex("\\s+[-\u2013\u2014]\\s+")
private val gap = Regex("\\s{2,}")
private val spaces = Regex("\\s+")

/** Short words that stay small inside an English title. */
private val smallWords = setOf(
    "a", "an", "and", "as", "at", "but", "by", "for", "in", "nor", "of", "on", "or", "the", "to"
)

/** For comparing names: only letters and digits count, in lower case and without "the". */
fun nameKey(name: String): String =
    name.lowercase().removePrefix("the ").filter(Char::isLetterOrDigit)

/** The artists a library mentions clearly, as [nameKey]s. They help to read unclear names. */
fun knownArtists(songs: List<Pair<String, String?>>): Set<String> = buildSet {
    for ((title, artist) in songs) {
        artistLine(artist)?.let { add(nameKey(it)) }
        val parts = title.replace('_', ' ').split(dash)
        if (parts.size == 2) add(nameKey(parts[0].replace(trackNumber, "")))
    }
    // Two letters or fewer would be found by accident.
    removeAll { it.length < 3 }
}

/** The artist line of a file without the junk in it, or null when it names nobody. */
private fun artistLine(artist: String?): String? =
    // Download sites and bots like to put their own address here.
    artist?.replace(links, " ")?.let { undouble(tidy(it)) }?.removeSuffix(" - Topic")?.takeIf(::isSomebody)

/**
 * Works out the real name of a song from the title and artist its file has now, or null
 * when the title holds no name at all. [known] comes from [knownArtists].
 */
fun cleanName(title: String, artist: String?, known: Set<String> = emptySet()): CleanName? {
    var sure = true
    val line = artistLine(artist)

    // Double spaces are kept until the name is split: they often stand where a dash was.
    // Links go first, because "@music_bot" must still be one word, and again for "x.ru_Queen".
    var text = title.replace(extension, "").replace(links, " ").replace('_', ' ').replace("&amp;", "&")
        .replace("&#39;", "'").replace("&quot;", "\"").replace(links, " ").trim()
    text = text.replace(trackNumber, "")
    if (undouble(text) != text) {
        // Files with everything twice have the artist twice too. Else it is a real name,
        // such as "Monday, Monday", and must not be cut.
        val artistTwice = artist != null && tidy(artist).let { undouble(it) != it }
        if (artistTwice) text = undouble(text) else sure = false
    }
    if (isCode(text) && (line == null || text.length > MAX_NUMBER_TITLE)) return null

    // Brackets are taken out first, so a dash or a gap inside them does not split the name.
    val kept = mutableListOf<String>()
    var coverBy: String? = null
    text = brackets.replace(text) { match ->
        val inside = tidy(match.groupValues[1] + match.groupValues[2])
        val guestName = guest.find(inside)?.groupValues?.get(1)
        val coverName = cover.find(inside)?.let { it.groupValues[1] + it.groupValues[2] }
        when {
            inside.isEmpty() || isLabel(inside) -> Unit
            guestName != null -> kept += "(ft. $guestName)"
            coverName != null -> {
                kept += "($coverName cover)"
                coverBy = coverName
            }
            else -> {
                kept += "($inside)"
                // It could be part of the name or an advertisement.
                if (!versionWord.containsMatchIn(inside)) sure = false
            }
        }
        // A bracket in front of the name leaves nothing behind; one inside leaves a gap.
        if (match.range.first == 0) "" else "  "
    }.trim().replace(openLabel, "").trim()

    val split = splitName(text, line, known)
    var name = split?.title ?: text
    var by = split?.artist ?: line
    if (split != null && !split.sure) sure = false

    if (by == null || split == null) {
        // "The Offspring Self Esteem": an artist the library knows, stuck to the title.
        attachedArtist(name, line?.let { setOf(nameKey(it)) } ?: known)?.let { (found, rest) ->
            // With an artist line "Bad Company" could be a song named after its band.
            by = line ?: found
            name = rest
            sure = false
        }
    }
    if (coverBy != null) {
        // The file names the band that wrote the song, but someone else plays it here.
        by = coverBy
        sure = false
    }
    if (by == null) sure = false

    val base = titleCase(fixApostrophes(tidy(name)))
    if (base.none(Char::isLetterOrDigit)) return null
    val cleaned = (listOf(base) + kept).joinToString(" ")
    // Capital letters alone are no reason to rename: "bad guy" is written like that.
    val original = title.trim()
    return CleanName(
        title = if (cleaned.equals(original, ignoreCase = true)) original else cleaned,
        artist = by?.let(::tidy),
        sure = sure
    )
}

private class Split(val title: String, val artist: String, val sure: Boolean)

/** Cuts "Artist - Title", or "Title  Artist" with a gap where some bots leave out the dash. */
private fun splitName(text: String, line: String?, known: Set<String>): Split? {
    fun isArtist(part: String) =
        nameKey(part).let { it.isNotEmpty() && (it == line?.let(::nameKey) || it in known) }

    val dashed = text.split(dash, limit = 2).map(::tidy)
    if (dashed.size == 2 && dashed.all { it.isNotEmpty() }) {
        val (first, second) = dashed
        val again = dash.containsMatchIn(second)
        // The file's own artist line settles the order. A list of names is weaker proof.
        if (line != null && nameKey(second) == nameKey(line) && nameKey(first) != nameKey(line)) {
            return Split(first, second, sure = true)
        }
        if (isArtist(second) && !isArtist(first)) return Split(first, second, sure = false)
        if (line != null && versionWord.containsMatchIn(second)) {
            val (firstKey, lineKey) = nameKey(first) to nameKey(line)
            // "Queen - Under Pressure Live" with the line "Queen & David Bowie" is still clear.
            val agrees = firstKey.isNotEmpty() && (firstKey in lineKey || lineKey in firstKey)
            // "Bohemian Rhapsody - Remastered 2011" by Queen has no artist in its title at all.
            if (!agrees) {
                return Split("$first - $second", line, recordingWord.containsMatchIn(second))
            }
        }
        return Split(second, first, sure = !again)
    }

    val parts = text.split(gap).map(::tidy).filter { it.isNotEmpty() }
    if (parts.size != 2) return null
    val (first, second) = parts
    return when {
        isArtist(second) && !isArtist(first) -> Split(first, second, sure = true)
        isArtist(first) && !isArtist(second) -> Split(second, first, sure = true)
        // With an artist line the gap is more likely just an extra space.
        line != null -> null
        else -> Split(first, second, sure = false)
    }
}

/** Finds one of [artists] at the start or the end of [text]. Returns it and what is left. */
private fun attachedArtist(text: String, artists: Set<String>): Pair<String, String>? {
    val words = tidy(text).split(' ')
    // The longest name first, so "Guns N' Roses" is not found as "Guns".
    for (count in words.size - 1 downTo 1) {
        val start = words.take(count).joinToString(" ")
        if (nameKey(start) in artists) return start to words.drop(count).joinToString(" ")
        val end = words.takeLast(count).joinToString(" ")
        if (nameKey(end) in artists) return end to words.dropLast(count).joinToString(" ")
    }
    return null
}

/** The longest number that is still taken for a real title, such as "1979". */
private const val MAX_NUMBER_TITLE = 4

/** Only digits, or a long file code such as "a81f03bc77". */
private fun isCode(text: String): Boolean {
    val packed = text.filterNot { it == ' ' || it == '-' }
    return packed.isNotEmpty() && (
        packed.all(Char::isDigit) ||
            (packed.length >= 8 && packed.count(Char::isDigit) >= 3 &&
                packed.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' })
        )
}

private fun isLabel(inside: String): Boolean {
    val words = inside.lowercase().split(' ', ',', '|').filter { it.isNotEmpty() }
    return words.any { it in strongLabels } &&
        words.all { it in labelWords || (it.length == 4 && it.all(Char::isDigit)) }
}

private fun isSomebody(artist: String) = artist.trim().lowercase() !in nobody

/** Single spaces, and nothing loose at the ends. */
private fun tidy(text: String): String =
    text.replace(spaces, " ").trim { it == ' ' || it == '-' || it == '|' || it == ',' || it == '\u2013' }

/** "Chop Suey!, Chop Suey!" becomes "Chop Suey!". */
private fun undouble(text: String): String {
    val half = (text.length - 2) / 2
    return if (half > 0 && text.length == half * 2 + 2 && text.startsWith(", ", half) &&
        text.take(half).equals(text.takeLast(half), ignoreCase = true)
    ) text.take(half) else text
}

private val lostApostrophes = listOf(
    "\\b(I|you|we|they) (ve|ll|re|d)\\b", "\\b(I) (m)\\b", "\\b(he|she|it|that) (ll)\\b",
    "\\b(don|can|won|isn|wasn|didn|doesn|couldn|wouldn|shouldn|ain|aren|haven|hasn|weren) (t)\\b",
    "\\b(it|that|what|let|he|she|there|here|who) (s)\\b"
).map { Regex(it, RegexOption.IGNORE_CASE) }

/** Puts back apostrophes that a file name lost ("I ve") or has in the wrong place ("Your'e"). */
private fun fixApostrophes(text: String): String =
    lostApostrophes.fold(text.replace('\u2019', '\'')) { value, lost -> lost.replace(value, "$1'$2") }
        .replace(Regex("\\b(you)r'e\\b", RegexOption.IGNORE_CASE), "$1're")

/** English capitals. Words with a capital inside, such as "NEONI", and other alphabets stay. */
private fun titleCase(text: String): String {
    if (text.any { it.isLetter() && it.code > 0x24F }) return text
    val words = text.split(' ')
    return words.mapIndexed { index, word ->
        val small = word.lowercase() in smallWords
        when {
            small && index != 0 && index != words.lastIndex && !words[index - 1].endsWith(':') ->
                // "A" in capitals can be a letter with a meaning, as in "Vitamin A Day".
                if (word == word.uppercase()) word else word.lowercase()
            word == word.lowercase() -> {
                val first = word.indexOfFirst(Char::isLetter)
                // "5ive" and "2nd" keep their small letter.
                if (first < 0 || word.take(first).any(Char::isDigit)) word
                else word.take(first) + word[first].uppercase() + word.drop(first + 1)
            }
            else -> word
        }
    }.joinToString(" ")
}
