package com.example.pulse_music_player

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.audio.AutoVolumeStore
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.PlanItem
import com.example.pulse_music_player.data.db.Playlist
import com.example.pulse_music_player.data.db.PlaylistItem
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.engine.graph.ANALYSIS_VERSION
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Measures real files with the phone's own decoders. */
@RunWith(AndroidJUnit4::class)
class SongGraphsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "graphs-test")
    private val errors = mutableListOf<Throwable>()
    private lateinit var database: PulseDatabase
    private lateinit var graphs: SongGraphs

    @Before
    fun setUp() {
        folder.mkdirs()
        database = Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java).build()
        graphs = SongGraphs(context, database) { errors += it }
    }

    @After
    fun tearDown() {
        database.close()
        folder.deleteRecursively()
    }

    /** 40 quiet seconds, then 30 loud ones. */
    private fun song(name: String): File {
        val rate = 44_100
        val data = ByteBuffer.allocate(44 + 70 * rate * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + 70 * rate * 2).put("WAVEfmt ".toByteArray())
        data.putInt(16).putShort(1).putShort(1).putInt(rate)
        data.putInt(rate * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(70 * rate * 2)
        for (i in 0 until 70 * rate) {
            val level = if (i < 40 * rate) 0.02 else 0.7
            data.putShort((level * sin(2 * PI * 440 * i / rate) * 32767).toInt().toShort())
        }
        return File(folder, name).apply { writeBytes(data.array()) }
    }

    private suspend fun add(id: Long, file: File, change: Track.() -> Track = { this }): Long =
        database.trackDao().insert(
            Track(
                mediaStoreId = -id, uri = Uri.fromFile(file).toString(), fileTitle = "$id",
                durationMs = 70_000
            ).change()
        )

    @Test
    fun theLibraryIsMeasuredAndAMomentOfTheUserStays() = runBlocking {
        val file = song("a.wav")
        val plain = add(1, file)
        val chosen = add(2, file) { copy(dropOffsetMs = 12_000, momentByUser = true) }
        val broken = add(3, File(folder, "broken.mp3").apply { writeText("not music") })
        val gone = add(4, File(folder, "gone.mp3"))

        graphs.measureMissing()

        val graph = graphs.graph(plain).first()!!
        assertEquals(ANALYSIS_VERSION, graph.analysisVersion)
        assertEquals(70, graph.loudness.size)
        val moment = database.trackDao().getById(plain)!!.dropOffsetMs!!
        assertTrue("$moment", abs(moment - 40_000) <= 1_000)
        assertNotNull(AutoVolumeStore(context).loudness("-1"))

        assertEquals(12_000L, database.trackDao().getById(chosen)!!.dropOffsetMs)
        assertEquals(70, graphs.graph(chosen).first()!!.loudness.size)

        // A broken file is not tried again, a missing one is.
        assertEquals(0, graphs.graph(broken).first()!!.loudness.size)
        assertEquals(1, errors.size)
        assertNull(graphs.graph(gone).first())
        val counts = database.trackGraphDao().observeCounts(ANALYSIS_VERSION).first()
        assertEquals(listOf(4, 3, 1), listOf(counts.songs, counts.measured, counts.unreadable))
        assertEquals(listOf(gone), database.trackGraphDao().missing(ANALYSIS_VERSION, 0))
    }

    @Test
    fun songsOfComingEventsAreFirst() = runBlocking {
        val file = File(folder, "none")
        val (other, old, pooled, planned) = (1L..4L).map { add(it, file) }
        val playlist = database.playlistDao().insert(Playlist(name = "p", createdAt = 0))
        database.playlistDao().insertItem(
            PlaylistItem(playlistId = playlist, trackId = pooled, position = 0)
        )
        val dao = database.eventDao()
        val coming = dao.insert(
            Event(name = "new", startAt = 900, durationMs = 200, poolPlaylistId = playlist, createdAt = 0)
        )
        val over = dao.insert(Event(name = "old", startAt = 100, durationMs = 200, createdAt = 0))
        dao.insertPlanItems(
            listOf(
                PlanItem(eventId = coming, trackId = planned, startOffsetMs = 0, durationMs = 1),
                PlanItem(eventId = over, trackId = old, startOffsetMs = 0, durationMs = 1)
            )
        )
        assertEquals(
            listOf(planned, pooled, other, old),
            database.trackGraphDao().missing(ANALYSIS_VERSION, 1_000)
        )
    }
}
