package com.example.pulse_music_player

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.data.backup.BackupProblem
import com.example.pulse_music_player.data.backup.BackupRepository
import com.example.pulse_music_player.data.backup.BackupState
import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.db.PlacedSong
import com.example.pulse_music_player.data.db.Playlist
import com.example.pulse_music_player.data.db.PlaylistItem
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.db.VolumePoint
import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.data.scan.MediaScanner
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exports a library, loses all of it, scans again and restores. Uses real MediaStore files. */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private lateinit var context: Context
    private lateinit var db: PulseDatabase
    private lateinit var file: File
    private val songs = mutableListOf<Uri>()

    @Before
    fun setUp() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        db = emptyDatabase()
        file = File(context.cacheDir, "round-trip.json").apply { delete() }
        listOf("pulse_test_a.wav" to 2, "pulse_test_b.wav" to 3, "Тест_песня.wav" to 4)
            .forEach { (name, seconds) -> songs += addSong(name, seconds) }
    }

    @After
    fun tearDown() {
        songs.forEach { context.contentResolver.delete(it, null, null) }
        if (::db.isInitialized) db.close()
        if (::file.isInitialized) file.delete()
    }

    @Test
    fun everythingComesBackAfterLosingTheDatabase() = runBlocking {
        val tracks = scan(db)
        val (a, b, c) = tracks
        TagRepository(db).addTags(listOf(a.id, c.id), listOf("favorite", "спокойное"))
        db.trackDao().update(
            a.copy(energy = 77, energySource = EnergySource.USER, bpm = 120, dropOffsetMs = 1_500,
                genre = "", customTitle = "Always", customArtist = "Bon Jovi", momentByUser = true)
        )
        val order = listOf(c, a, c, b)
        val mix = playlist(db, "Новый год", 1_000, order)
        playlist(db, "Empty", 2_000, emptyList())
        val events = EventRepository(db)
        val eventId = events.create("Midnight", 3_600_000, 1_800_000_000_000, mix)!!
        val curve = listOf(EnergyPoint(0, 70), EnergyPoint(1_800_000, 35), EnergyPoint(3_600_000, 90))
        events.saveCurve(eventId, curve)
        events.savePivot(Pivot(eventId, 1_800_000, 480_000, PivotStyle.SMOOTH_RISE, a.id, 1_500))
        db.eventDao().insertPlacedSongs(listOf(PlacedSong(eventId = eventId, trackId = c.id, atOffsetMs = 60_000)))
        db.eventDao().insertVolumePoints(listOf(VolumePoint(eventId = eventId, offsetMs = 5_000, gainDb = -1.3f)))

        val exported = backup(db).let { it.export(Uri.fromFile(file)); it.finished() }
        assertEquals(BackupState.Exported(songs = 3, playlists = 2, events = 1), exported)

        // Everything is lost, and the new database hands out other ids.
        db.close()
        db = emptyDatabase()
        db.trackDao().insert(Track(mediaStoreId = -1, uri = "x", fileTitle = "Shift ids", durationMs = 1))
        scan(db, reversed = true)

        val repository = backup(db)
        repository.openFile(Uri.fromFile(file))
        val preview = repository.finished() as BackupState.Preview
        assertEquals(3, preview.summary.songsFound)
        assertEquals(0, db.playlistDao().getAll().size) // A preview changes nothing.

        repository.confirmRestore()
        assertTrue(repository.finished() is BackupState.Restored)

        val byId = db.trackDao().getAll().associateBy { it.id }
        val restored = byId.values.single { it.mediaStoreId == a.mediaStoreId }
        assertEquals(77, restored.energy)
        assertEquals(EnergySource.USER, restored.energySource)
        assertEquals(120, restored.bpm)
        assertEquals(1_500L, restored.dropOffsetMs)
        assertEquals("", restored.genre)
        assertEquals("Always" to "Bon Jovi", restored.title to restored.artist)
        assertEquals(a.fileTitle, restored.fileTitle)
        assertTrue(restored.momentByUser)
        assertEquals(
            listOf("favorite", "спокойное"),
            db.tagDao().tagsForTrack(restored.id).map { it.name }.sorted()
        )
        val playlists = db.playlistDao().getAll()
        assertEquals(listOf("Новый год", "Empty"), playlists.map { it.name })
        assertEquals(
            order.map { it.mediaStoreId },
            db.playlistDao().itemsFor(playlists[0].id).map { byId.getValue(it.trackId).mediaStoreId }
        )
        val event = db.eventDao().getAll().single()
        assertEquals("Midnight", event.name)
        assertEquals(1_800_000_000_000, event.startAt)
        assertEquals(playlists[0].id, event.poolPlaylistId)
        assertEquals(curve, db.eventDao().curvePoints(event.id).map { EnergyPoint(it.offsetMs, it.energy) })
        val pivot = db.eventDao().pivotFor(event.id)!!
        assertEquals(restored.id, pivot.dropTrackId)
        assertEquals(PivotStyle.SMOOTH_RISE, pivot.style)
        val placed = db.eventDao().placedSongs(event.id).single()
        assertEquals(c.mediaStoreId, byId.getValue(placed.trackId).mediaStoreId)
        assertEquals(60_000L, placed.atOffsetMs)
        assertEquals(-1.3f, db.eventDao().volumePoints(event.id).single().gainDb)

        // A second restore of the same file adds nothing.
        repository.dismiss()
        repository.openFile(Uri.fromFile(file))
        assertTrue((repository.finished() as BackupState.Preview).summary.changesNothing)
    }

    @Test
    fun aRestoreBeforeAllMusicIsHereCanBeFinishedLater() = runBlocking {
        val (a, b, c) = scan(db)
        val mix = playlist(db, "Mix", 1_000, listOf(a, b, c))
        val only = playlist(db, "Only A", 2_000, listOf(a))
        val events = EventRepository(db)
        val first = events.create("Midnight", 3_600_000, null, only)!!
        events.savePivot(Pivot(first, 1_800_000, 480_000, PivotStyle.HARD_DROP, a.id, 1_500))
        events.create("Later", 3_600_000, 5, mix)
        backup(db).let { it.export(Uri.fromFile(file)); it.finished() }

        db.close()
        db = emptyDatabase()
        db.trackDao().insertAll(listOf(b, c).map { it.copy(id = 0) })
        restore()
        assertEquals(listOf("Mix"), db.playlistDao().getAll().map { it.name })
        val bare = db.eventDao().getAll().single { it.name == "Midnight" }
        assertEquals(null, bare.poolPlaylistId)

        db.trackDao().insert(a.copy(id = 0))
        restore()
        val playlists = db.playlistDao().getAll()
        assertEquals(listOf("Mix", "Only A"), playlists.map { it.name })
        assertEquals(3, db.playlistDao().itemsFor(playlists[0].id).size)
        assertEquals(playlists[1].id, db.eventDao().getById(bare.id)!!.poolPlaylistId)
        val pivot = db.eventDao().pivotFor(bare.id)!!
        assertEquals(a.mediaStoreId, db.trackDao().getById(pivot.dropTrackId!!)!!.mediaStoreId)
        assertEquals(1_500L, pivot.dropOffsetMs)
        assertEquals(2, db.eventDao().getAll().size)
    }

    private suspend fun restore() {
        val repository = backup(db)
        repository.openFile(Uri.fromFile(file))
        repository.finished()
        repository.confirmRestore()
        assertTrue(repository.finished() is BackupState.Restored)
    }

    @Test
    fun aDamagedFileChangesNothing() = runBlocking {
        scan(db)
        file.writeText("{\"kind\":\"pulse-library\",\"version\":1,\"tracks\":[")
        val repository = backup(db)
        repository.openFile(Uri.fromFile(file))
        assertEquals(BackupState.Failed(BackupProblem.NOT_A_BACKUP), repository.finished())
        repository.confirmRestore()
        assertEquals(0, db.playlistDao().getAll().size)
    }

    private fun emptyDatabase() =
        Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java).build()

    private fun backup(database: PulseDatabase) =
        BackupRepository(database, MediaScanner(context.contentResolver), context.contentResolver, "test")

    private suspend fun BackupRepository.finished(): BackupState = withTimeout(20_000) {
        state.first {
            it != BackupState.Idle && it != BackupState.Exporting &&
                it != BackupState.Reading && it != BackupState.Restoring
        }
    }

    /** Adds only this test's songs, in the order they were created. */
    private suspend fun scan(database: PulseDatabase, reversed: Boolean = false): List<Track> {
        val ids = songs.map { ContentUris.parseId(it) }
        val found = MediaScanner(context.contentResolver).scan()
            .filter { it.mediaStoreId in ids }.sortedBy { ids.indexOf(it.mediaStoreId) }
        assertEquals(songs.size, found.size)
        database.trackDao().insertAll(if (reversed) found.reversed() else found)
        return database.trackDao().getAll().filter { it.mediaStoreId in ids }
            .sortedBy { ids.indexOf(it.mediaStoreId) }
    }

    private suspend fun playlist(
        database: PulseDatabase, name: String, createdAt: Long, tracks: List<Track>
    ): Long {
        val id = database.playlistDao().insert(Playlist(name = name, createdAt = createdAt))
        tracks.forEachIndexed { position, track ->
            database.playlistDao().insertItem(
                PlaylistItem(playlistId = id, trackId = track.id, position = position)
            )
        }
        return id
    }

    /** A silent WAV file in the phone's Music folder. */
    private fun addSong(name: String, seconds: Int): Uri {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PulseTest/")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        )!!
        resolver.openOutputStream(uri)!!.use { it.write(silentWav(seconds)) }
        resolver.update(
            uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null
        )
        return uri
    }

    private fun silentWav(seconds: Int): ByteArray {
        val rate = 8_000
        val size = rate * 2 * seconds
        val temp = File(context.cacheDir, "silent.wav")
        RandomAccessFile(temp, "rw").use { out ->
            fun int(value: Int) = out.writeInt(Integer.reverseBytes(value))
            fun short(value: Int) = out.writeShort(java.lang.Short.reverseBytes(value.toShort()).toInt())
            out.setLength(0)
            out.writeBytes("RIFF"); int(36 + size); out.writeBytes("WAVEfmt "); int(16)
            short(1); short(1); int(rate); int(rate * 2); short(2); short(16)
            out.writeBytes("data"); int(size)
            out.setLength(44L + size)
        }
        return temp.readBytes().also { temp.delete() }
    }
}
