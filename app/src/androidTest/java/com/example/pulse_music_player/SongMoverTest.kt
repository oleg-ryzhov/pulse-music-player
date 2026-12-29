package com.example.pulse_music_player

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.files.FolderStore
import com.example.pulse_music_player.data.files.MoveRequest
import com.example.pulse_music_player.data.files.SongMover
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.scan.MediaScanner
import com.example.pulse_music_player.engine.files.MoveResult
import com.example.pulse_music_player.engine.files.PRIMARY_VOLUME
import com.example.pulse_music_player.engine.files.Place
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Moves real files on the phone. Only files this test inserted are moved and deleted. They
 * belong to the app, so Android asks no permission question.
 */
@RunWith(AndroidJUnit4::class)
class SongMoverTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val database = Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java).build()
    private val library = LibraryRepository(database, MediaScanner(resolver))
    private val remembered = File(context.cacheDir, "mover-test-folders.json")
    private val errors = mutableListOf<Throwable>()
    private val mover =
        SongMover(context, database, library, FolderStore(remembered)) { errors += it }

    /** A folder of its own for every run, below Music. */
    private val base = "Music/PulseMoverTest${System.currentTimeMillis()}/"
    private val inserted = mutableListOf<Uri>()

    @After
    fun tearDown() {
        inserted.forEach { resolver.delete(it, null, null) }
        remembered.delete()
        // File.delete only removes empty folders.
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory()
        listOf("${base}from/", "${base}to/", base).forEach { File(root, it).delete() }
        // The database stays open: the scan after a move may still be writing to it.
    }

    @Test
    fun aMovedSongKeepsItsIdAndItsBytes() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val bytes = wav(1)
        val (mediaId, trackId) = insert("${base}from/", "Song.wav", bytes)

        val request = MoveRequest.Songs(listOf(trackId), Place(PRIMARY_VOLUME, "${base}to/"))
        assertEquals(MoveResult(1, 0, 0), mover.move(request))

        assertEquals(emptyList<Throwable>(), errors)
        val (folder, name) = fileOf(mediaId)
        assertEquals("${base}to/", folder)
        assertEquals("Song.wav", name)
        assertArrayEquals(bytes, read(mediaId))
    }

    @Test
    fun aTakenNameGetsANumber() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val moving = wav(2)
        val staying = wav(3)
        val (mediaId, trackId) = insert("${base}from/", "Song.wav", moving)
        val (otherId, _) = insert("${base}to/", "Song.wav", staying)

        val request = MoveRequest.Songs(listOf(trackId), Place(PRIMARY_VOLUME, "${base}to/"))
        assertEquals(MoveResult(1, 0, 0), mover.move(request))

        assertEquals("${base}to/" to "Song (2).wav", fileOf(mediaId))
        assertEquals("${base}to/" to "Song.wav", fileOf(otherId))
        assertArrayEquals(moving, read(mediaId))
        assertArrayEquals(staying, read(otherId))
    }

    /** A very short silent song. [marker] makes each one different. */
    private fun wav(marker: Int): ByteArray {
        val size = 8_000
        val data = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        data.putInt(16).putShort(1).putShort(1).putInt(8_000)
        data.putInt(16_000).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(size)
        data.put(marker.toByte())
        return data.array()
    }

    /** Adds a file to the phone and its song to the library. Returns both ids. */
    private suspend fun insert(folder: String, name: String, bytes: ByteArray): Pair<Long, Long> {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        inserted += uri
        resolver.openOutputStream(uri)!!.use { it.write(bytes) }
        val mediaId = uri.lastPathSegment!!.toLong()
        database.trackDao().insertAll(
            listOf(
                Track(
                    mediaStoreId = mediaId, uri = uri.toString(), fileTitle = name,
                    fileArtist = null, album = null, genre = null, year = null, durationMs = 500
                )
            )
        )
        return mediaId to database.trackDao().getAll().first { it.mediaStoreId == mediaId }.id
    }

    /** The folder and name MediaStore has for the file with this id. */
    private suspend fun fileOf(mediaId: Long): Pair<String?, String?> {
        val file = library.fileDetails().getValue(mediaId)
        return file.folder to file.fileName
    }

    private fun read(mediaId: Long): ByteArray {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
            .appendPath(mediaId.toString()).build()
        return resolver.openInputStream(uri)!!.use { it.readBytes() }
    }
}
