package com.example.pulse_music_player.data.names

import com.example.pulse_music_player.engine.names.nameKey
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A recording that MusicBrainz, a free public music encyclopedia, knows. */
data class Recording(val title: String, val artist: String, val lengthMs: Long?, val score: Int)

/** What a lookup found. [sure] is false when the user should check it. */
data class FoundName(val title: String, val artist: String, val sure: Boolean)

/** How far the length of a file may be from the length MusicBrainz knows. */
private const val LENGTH_TOLERANCE_MS = 4_000L

/** Below this MusicBrainz itself thinks that the result does not fit well. */
private const val MIN_SCORE = 80

/** Everything in brackets, which files and MusicBrainz often write differently. */
private val brackets = Regex("\\s*[(\\[][^)\\]]*[)\\]]")

/**
 * The recording that fits the song, or null. Only the same title and artist count as sure.
 * With another or no artist the length must fit too, because many songs share a title.
 */
fun bestRecording(
    title: String, artist: String?, lengthMs: Long, found: List<Recording>
): FoundName? {
    val good = found.filter { it.score >= MIN_SCORE }
    val wanted = nameKey(title)
    val short = nameKey(title.replace(brackets, ""))
    fun sameTitle(it: Recording) = nameKey(it.title) == wanted ||
        (short.isNotEmpty() && nameKey(it.title.replace(brackets, "")) == short)
    fun sameLength(it: Recording) =
        it.lengthMs != null && abs(it.lengthMs - lengthMs) <= LENGTH_TOLERANCE_MS

    if (artist != null) {
        val byArtist = good.filter { nameKey(it.artist) == nameKey(artist) }
        byArtist.firstOrNull { nameKey(it.title) == wanted }
            ?.let { return FoundName(it.title, it.artist, sure = true) }
        // The song's own brackets stay, because they can say which recording this is.
        byArtist.firstOrNull(::sameTitle)?.let { return FoundName(title, it.artist, sure = true) }
        // "You're Gonna Go" for "You're Gonna Go Far, Kid": a title that was cut off.
        byArtist.firstOrNull { short.length >= 6 && nameKey(it.title).startsWith(short) }
            ?.let { return FoundName(it.title, it.artist, sure = false) }
    }
    return good.firstOrNull { sameTitle(it) && sameLength(it) }
        ?.let { FoundName(it.title, it.artist, sure = false) }
        ?: if (artist == null) bestGlued(title, found, ::sameLength) else null
}

/**
 * For a name that holds the artist too, but without a dash, such as "Queen Innuendo": the
 * recording whose artist and title give the same letters. The score does not count here,
 * because MusicBrainz gives covers with a longer name a better one.
 */
private fun bestGlued(
    name: String, found: List<Recording>, sameLength: (Recording) -> Boolean
): FoundName? {
    val wanted = nameKey(name.replace(brackets, ""))
    // The brackets are kept, because they can say "Live" or "Remix".
    val extra = brackets.findAll(name).joinToString("") { it.value }
    fun result(it: Recording, sure: Boolean) =
        FoundName(if (brackets in it.title) it.title else it.title + extra, it.artist, sure)

    val same = found.filter {
        wanted == nameKey("${it.artist} ${it.title}") || wanted == nameKey("${it.title} ${it.artist}")
    }
    // The length decides if it is sure: "Loose Song" could be the song "Song" by "Loose".
    same.firstOrNull(sameLength)?.let { return result(it, sure = true) }
    same.firstOrNull()?.let { return result(it, sure = false) }
    // The end of the title is missing. Some letters of it must be there, not just the artist.
    return found.firstOrNull {
        nameKey("${it.artist} ${it.title}").startsWith(wanted) &&
            wanted.length >= nameKey(it.artist).length + 6
    }?.let { result(it, sure = false) }
}

/** MusicBrainz writes curly apostrophes and special dashes, which are awkward in file names. */
private fun plainSigns(text: String) =
    text.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u2010', '-').trim()

/** Reads the answer of a MusicBrainz recording search. */
fun readRecordings(json: String): List<Recording> {
    val list = JSONObject(json).optJSONArray("recordings") ?: return emptyList()
    return (0 until list.length()).mapNotNull { index ->
        val item = list.getJSONObject(index)
        val credit = item.optJSONArray("artist-credit") ?: return@mapNotNull null
        // Several artists come as parts, with the words between them, such as " feat. ".
        val artist = (0 until credit.length()).joinToString("") {
            val part = credit.getJSONObject(it)
            val name = part.optString("name").ifEmpty {
                part.optJSONObject("artist")?.optString("name").orEmpty()
            }
            name + part.optString("joinphrase")
        }.let(::plainSigns)
        val title = plainSigns(item.optString("title"))
        if (title.isEmpty() || artist.isEmpty()) return@mapNotNull null
        Recording(
            title = title,
            artist = artist,
            lengthMs = item.optLong("length").takeIf { it > 0 },
            score = item.optInt("score")
        )
    }
}

/** The search for a song with a known artist. Quotes keep the words of a name together. */
fun recordingQuery(title: String, artist: String): String {
    fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    return "recording:${quoted(withoutBrackets(title))} AND artist:${quoted(artist)}"
}

private fun withoutBrackets(title: String) = title.replace(brackets, "").ifBlank { title }

/**
 * Asks MusicBrainz for song names. It sends only a title and an artist, and nothing about
 * the user or the phone.
 */
class MusicBrainz(private val appVersion: String) {
    private var lastRequestAt = 0L

    /** Throws an [IOException] when there is no answer. */
    suspend fun find(title: String, artist: String?, lengthMs: Long): FoundName? {
        if (artist != null) {
            val found = search("query=" + encoded(recordingQuery(title, artist)))
            bestRecording(title, artist, lengthMs, found)?.let { return it }
        }
        // The artist line can hold an uploader, so the title gets a second chance alone.
        // "dismax" looks for the words in titles and in artists, for names without a dash.
        val found = search("dismax=true&query=" + encoded(withoutBrackets(title)))
        return bestRecording(title, null, lengthMs, found)
    }

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    /** One search. The server is often too busy for a moment, so it is asked a few times. */
    private suspend fun search(query: String): List<Recording> {
        repeat(BUSY_RETRIES) {
            request(query)?.let { return it }
            delay(BUSY_WAIT_MS)
        }
        return request(query) ?: throw IOException("MusicBrainz is busy")
    }

    /** The recordings, or null when the server is busy. */
    private suspend fun request(query: String): List<Recording>? {
        // MusicBrainz blocks apps that ask more than once a second.
        val wait = lastRequestAt + REQUEST_GAP_MS - System.currentTimeMillis()
        delay(wait.coerceIn(0, REQUEST_GAP_MS))
        lastRequestAt = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            val url = URL(
                "https://musicbrainz.org/ws/2/recording?fmt=json&limit=25&$query"
            )
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                // The app's name only. No contact address, because that would be personal.
                connection.setRequestProperty("User-Agent", "PulseMusicPlayer/$appVersion")
                if (connection.responseCode == HttpURLConnection.HTTP_UNAVAILABLE) {
                    return@withContext null
                }
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("MusicBrainz answered ${connection.responseCode}")
                }
                readRecordings(connection.inputStream.use { it.readBytes().decodeToString() })
            } finally {
                connection.disconnect()
            }
        }
    }

    private companion object {
        const val REQUEST_GAP_MS = 1_200L
        const val TIMEOUT_MS = 15_000
        const val BUSY_RETRIES = 5
        const val BUSY_WAIT_MS = 2_000L
    }
}
