package com.example.pulse_music_player.data.backup

import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.repo.EnergyPoint
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    private val full = BackupTrack(
        fileName = "Песня \"live\" 🎵.mp3", folder = "Music/Рок/", sizeBytes = 5_000_000_000L,
        durationMs = 200_000, mediaStoreId = 7, title = "Первая\nвторая \"строка\" \\ / 🔥",
        artist = "Кино", album = "Альбом", genre = "Rock", year = 1988, energy = 0,
        energySource = EnergySource.USER, bpm = 128, momentMs = 0, tags = listOf("тег", "a \"b\"", "🎉"),
        customTitle = "Группа крови", customArtist = "Кино", momentByUser = true
    )
    private val bare = BackupTrack(
        fileName = null, folder = null, sizeBytes = null, durationMs = 0, mediaStoreId = 8,
        title = "", artist = null, album = null, genre = null, year = null, energy = null,
        energySource = EnergySource.FILE, bpm = null, momentMs = null, tags = emptyList()
    )
    private val emptyGenre = bare.copy(mediaStoreId = 9, genre = "")

    private val backup = Backup(
        appVersion = "1.0",
        exportedAt = 1_798_000_000_000,
        tracks = listOf(full, bare, emptyGenre),
        playlists = listOf(
            BackupPlaylist("Новый год 🎄", 1, listOf(2, 0, 2)),
            BackupPlaylist("Empty", 2, emptyList())
        ),
        events = listOf(
            BackupEvent(
                "Party", 5, 3_600_000, 3, 0,
                listOf(EnergyPoint(0, 40), EnergyPoint(3_600_000, 80)),
                BackupPivot(1_800_000, 480_000, PivotStyle.COUNTDOWN, 1, 1_000),
                listOf(BackupPlacedSong(2, 60_000)), listOf(BackupVolumePoint(5_000, -1.3f))
            ),
            BackupEvent("Later", null, 60_000, 4, null, emptyList(), null),
            BackupEvent(
                "No drop", null, 3_600_000, 5, 1, emptyList(),
                BackupPivot(600_000, 0, PivotStyle.HARD_DROP, null, null)
            )
        )
    )

    private val text = writeBackup(backup)

    private fun edited(change: JSONObject.() -> Unit): ReadResult =
        readBackup(JSONObject(text).apply(change).toString())

    private fun JSONObject.first(key: String) = getJSONArray(key).getJSONObject(0)

    @Test
    fun roundTripKeepsEverything() {
        assertEquals(ReadResult.Ok(backup), readBackup(text))
    }

    @Test
    fun filesFromBeforeDatabaseVersion2CanBeRead() {
        val old = edited {
            first("tracks").apply { remove("customTitle"); remove("customArtist"); remove("momentByUser") }
            first("events").apply { remove("placed"); remove("volume") }
        }
        val read = (old as ReadResult.Ok).backup
        assertEquals(full.copy(customTitle = null, customArtist = null, momentByUser = false), read.tracks[0])
        assertEquals(emptyList<BackupPlacedSong>(), read.events[0].placed)
    }

    @Test
    fun emptyGenreDoesNotBecomeNull() {
        val read = (readBackup(text) as ReadResult.Ok).backup
        assertEquals("", read.tracks[2].genre)
        assertEquals(null, read.tracks[1].genre)
    }

    @Test
    fun leadingByteOrderMarkIsAccepted() {
        assertEquals(ReadResult.Ok(backup), readBackup("\uFEFF$text"))
    }

    @Test
    fun brokenOrForeignTextIsUnreadable() {
        val bad = listOf(
            text.substring(0, text.length / 2), text.trimEnd().dropLast(1), "", "[]", "hello",
            "{}", "{\"name\":\"other\"}"
        )
        bad.forEach { assertEquals(it, ReadResult.Unreadable, readBackup(it)) }
    }

    @Test
    fun wrongKindIsUnreadable() {
        assertEquals(ReadResult.Unreadable, edited { put("kind", "other") })
    }

    @Test
    fun unknownNamesAreUnreadable() {
        assertEquals(ReadResult.Unreadable, edited { first("tracks").put("energySource", "GUESS") })
        assertEquals(
            ReadResult.Unreadable,
            edited { first("events").getJSONObject("pivot").put("style", "BOOM") }
        )
    }

    @Test
    fun placesOutsideTheFileAreUnreadable() {
        assertEquals(
            ReadResult.Unreadable,
            edited { first("playlists").getJSONArray("songs").put(3) }
        )
        assertEquals(
            ReadResult.Unreadable,
            edited { first("playlists").getJSONArray("songs").put(-1) }
        )
        assertEquals(ReadResult.Unreadable, edited { first("events").put("playlist", 2) })
        assertEquals(
            ReadResult.Unreadable,
            edited { first("events").getJSONObject("pivot").put("dropTrack", 3) }
        )
    }

    @Test
    fun newerVersionIsTooNew() {
        assertEquals(ReadResult.TooNew, edited { put("version", 2) })
    }

    @Test
    fun extraKeysAreIgnored() {
        assertEquals(
            ReadResult.Ok(backup),
            edited {
                put("extra", "x")
                first("tracks").put("rating", 5)
                first("events").put("colour", "red")
            }
        )
    }
}
