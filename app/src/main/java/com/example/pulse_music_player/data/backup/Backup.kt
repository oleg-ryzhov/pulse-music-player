package com.example.pulse_music_player.data.backup

import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.repo.EnergyPoint
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The export file: everything Pulse knows about the library, without the music.
 * No Android imports, so it can be tested without a phone.
 */

/** Raise this when an older Pulse could not read the new file correctly. */
const val BACKUP_VERSION = 1

private const val BACKUP_KIND = "pulse-library"

data class Backup(
    val appVersion: String,
    val exportedAt: Long,
    val tracks: List<BackupTrack>,
    val playlists: List<BackupPlaylist>,
    val events: List<BackupEvent>
)

data class BackupTrack(
    /** Null when the phone's media library did not know the file. */
    val fileName: String?,
    val folder: String?,
    val sizeBytes: Long?,
    val durationMs: Long,
    val mediaStoreId: Long,
    /** The names in the music file, which help to find the song again. */
    val title: String,
    val artist: String?,
    val album: String?,
    val genre: String?,
    val year: Int?,
    val energy: Int?,
    val energySource: EnergySource,
    val bpm: Int?,
    val momentMs: Long?,
    val tags: List<String>,
    // Added with database version 2. Older files do not have them.
    val customTitle: String? = null,
    val customArtist: String? = null,
    val momentByUser: Boolean = false
)

/** [songs] are places in [Backup.tracks], in playing order. A song may appear twice. */
data class BackupPlaylist(val name: String, val createdAt: Long, val songs: List<Int>)

data class BackupEvent(
    val name: String,
    val startAt: Long?,
    val durationMs: Long,
    val createdAt: Long,
    /** A place in [Backup.playlists]. */
    val playlist: Int?,
    val curve: List<EnergyPoint>,
    val pivot: BackupPivot?,
    // Added with database version 2. Older files do not have them.
    val placed: List<BackupPlacedSong> = emptyList(),
    val volume: List<BackupVolumePoint> = emptyList()
)

/** [track] is a place in [Backup.tracks]. */
data class BackupPlacedSong(val track: Int, val atOffsetMs: Long)

data class BackupVolumePoint(val offsetMs: Long, val gainDb: Float)

data class BackupPivot(
    val atOffsetMs: Long,
    val buildUpMs: Long,
    val style: PivotStyle,
    /** A place in [Backup.tracks]. */
    val dropTrack: Int?,
    val dropOffsetMs: Long?
)

/**
 * Replaces half characters, which a name cut in the middle of an emoji can hold. They cannot
 * be written to a file, so one such name would make every export fail its check.
 */
fun String.withoutHalfCharacters(): String {
    if (none { it.isSurrogate() }) return this
    return buildString(length) {
        var index = 0
        val text = this@withoutHalfCharacters
        while (index < text.length) {
            val char = text[index]
            if (char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
                append(char).append(text[index + 1])
                index++
            } else {
                append(if (char.isSurrogate()) '\uFFFD' else char)
            }
            index++
        }
    }
}

sealed interface ReadResult {
    data class Ok(val backup: Backup) : ReadResult

    /** Made by a newer Pulse, so parts of it could be misunderstood. */
    data object TooNew : ReadResult

    /** Not a Pulse file, cut off, or edited into something that makes no sense. */
    data object Unreadable : ReadResult
}

fun writeBackup(backup: Backup): String = JSONObject()
    .put("kind", BACKUP_KIND)
    .put("version", BACKUP_VERSION)
    .put("appVersion", backup.appVersion)
    .put("exportedAt", backup.exportedAt)
    .put("tracks", array(backup.tracks) { track ->
        JSONObject()
            .put("fileName", track.fileName)
            .put("folder", track.folder)
            .put("sizeBytes", track.sizeBytes)
            .put("durationMs", track.durationMs)
            .put("mediaStoreId", track.mediaStoreId)
            .put("title", track.title)
            .put("artist", track.artist)
            .put("album", track.album)
            .put("genre", track.genre)
            .put("year", track.year)
            .put("energy", track.energy)
            .put("energySource", track.energySource.name)
            .put("bpm", track.bpm)
            .put("momentMs", track.momentMs)
            .put("tags", array(track.tags) { it })
            .put("customTitle", track.customTitle)
            .put("customArtist", track.customArtist)
            .put("momentByUser", track.momentByUser)
    })
    .put("playlists", array(backup.playlists) { playlist ->
        JSONObject()
            .put("name", playlist.name)
            .put("createdAt", playlist.createdAt)
            .put("songs", array(playlist.songs) { it })
    })
    .put("events", array(backup.events) { event ->
        JSONObject()
            .put("name", event.name)
            .put("startAt", event.startAt)
            .put("durationMs", event.durationMs)
            .put("createdAt", event.createdAt)
            .put("playlist", event.playlist)
            .put("curve", array(event.curve) {
                JSONObject().put("offsetMs", it.offsetMs).put("energy", it.energy)
            })
            .put("pivot", event.pivot?.let {
                JSONObject()
                    .put("atOffsetMs", it.atOffsetMs)
                    .put("buildUpMs", it.buildUpMs)
                    .put("style", it.style.name)
                    .put("dropTrack", it.dropTrack)
                    .put("dropOffsetMs", it.dropOffsetMs)
            })
            .put("placed", array(event.placed) {
                JSONObject().put("track", it.track).put("atOffsetMs", it.atOffsetMs)
            })
            .put("volume", array(event.volume) {
                JSONObject().put("offsetMs", it.offsetMs).put("gainDb", it.gainDb.toDouble())
            })
    })
    .toString(1)

fun readBackup(text: String): ReadResult = try {
    // Some editors and drives put an invisible mark at the start of a text file.
    val root = JSONObject(text.removePrefix("\uFEFF"))
    when {
        root.optString("kind") != BACKUP_KIND -> ReadResult.Unreadable
        root.getInt("version") > BACKUP_VERSION -> ReadResult.TooNew
        else -> {
            val backup = parse(root)
            if (referencesFit(backup)) ReadResult.Ok(backup) else ReadResult.Unreadable
        }
    }
} catch (e: JSONException) {
    ReadResult.Unreadable
} catch (e: IllegalArgumentException) {
    ReadResult.Unreadable // An unknown energy source or Pivot style.
} catch (e: StackOverflowError) {
    ReadResult.Unreadable // Thousands of brackets inside each other.
}

private fun parse(root: JSONObject) = Backup(
    appVersion = root.getString("appVersion"),
    exportedAt = root.getLong("exportedAt"),
    tracks = root.getJSONArray("tracks").objects { track ->
        BackupTrack(
            fileName = track.stringOrNull("fileName"),
            folder = track.stringOrNull("folder"),
            sizeBytes = track.longOrNull("sizeBytes"),
            durationMs = track.getLong("durationMs"),
            mediaStoreId = track.getLong("mediaStoreId"),
            title = track.getString("title"),
            artist = track.stringOrNull("artist"),
            album = track.stringOrNull("album"),
            genre = track.stringOrNull("genre"),
            year = track.intOrNull("year"),
            energy = track.intOrNull("energy"),
            energySource = EnergySource.valueOf(track.getString("energySource")),
            bpm = track.intOrNull("bpm"),
            momentMs = track.longOrNull("momentMs"),
            tags = track.getJSONArray("tags").let { tags -> List(tags.length(), tags::getString) },
            customTitle = track.stringOrNull("customTitle"),
            customArtist = track.stringOrNull("customArtist"),
            momentByUser = track.optBoolean("momentByUser")
        )
    },
    playlists = root.getJSONArray("playlists").objects { playlist ->
        BackupPlaylist(
            name = playlist.getString("name"),
            createdAt = playlist.getLong("createdAt"),
            songs = playlist.getJSONArray("songs").let { songs -> List(songs.length(), songs::getInt) }
        )
    },
    events = root.getJSONArray("events").objects { event ->
        BackupEvent(
            name = event.getString("name"),
            startAt = event.longOrNull("startAt"),
            durationMs = event.getLong("durationMs"),
            createdAt = event.getLong("createdAt"),
            playlist = event.intOrNull("playlist"),
            curve = event.getJSONArray("curve").objects {
                EnergyPoint(it.getLong("offsetMs"), it.getInt("energy"))
            },
            pivot = if (event.isNull("pivot")) null else event.getJSONObject("pivot").let {
                BackupPivot(
                    atOffsetMs = it.getLong("atOffsetMs"),
                    buildUpMs = it.getLong("buildUpMs"),
                    style = PivotStyle.valueOf(it.getString("style")),
                    dropTrack = it.intOrNull("dropTrack"),
                    dropOffsetMs = it.longOrNull("dropOffsetMs")
                )
            },
            placed = event.optJSONArray("placed")?.objects {
                BackupPlacedSong(it.getInt("track"), it.getLong("atOffsetMs"))
            }.orEmpty(),
            volume = event.optJSONArray("volume")?.objects {
                BackupVolumePoint(it.getLong("offsetMs"), it.getDouble("gainDb").toFloat())
            }.orEmpty()
        )
    }
)

/** Every place a playlist or event points to exists in the file. */
private fun referencesFit(backup: Backup): Boolean {
    val tracks = backup.tracks.indices
    return backup.playlists.all { playlist -> playlist.songs.all { it in tracks } } &&
        backup.events.all { event ->
            (event.playlist == null || event.playlist in backup.playlists.indices) &&
                (event.pivot?.dropTrack == null || event.pivot.dropTrack in tracks) &&
                event.placed.all { it.track in tracks }
        }
}

private fun <T> array(items: List<T>, toJson: (T) -> Any): JSONArray =
    JSONArray().also { array -> items.forEach { array.put(toJson(it)) } }

private fun <T> JSONArray.objects(read: (JSONObject) -> T): List<T> =
    List(length()) { read(getJSONObject(it)) }

private fun JSONObject.stringOrNull(key: String): String? = if (isNull(key)) null else getString(key)
private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
