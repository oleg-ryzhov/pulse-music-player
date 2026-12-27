package com.example.pulse_music_player

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.Playlist
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Tag
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.db.TrackTag
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PulseDatabaseTest {
    private lateinit var db: PulseDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndQueryTrack() {
        runBlocking {
            val id = db.trackDao().insert(
                Track(mediaStoreId = 1, uri = "content://media/1", fileTitle = "Song", durationMs = 180_000)
            )
            val loaded = db.trackDao().getById(id)
            assertNotNull(loaded)
            assertEquals("Song", loaded!!.title)
            assertNull(loaded.energy)
            assertEquals(EnergySource.FILE, loaded.energySource)
            assertEquals(1, db.trackDao().count())
        }
    }

    @Test
    fun tagsAreLinkedToTracks() {
        runBlocking {
            val trackId = db.trackDao().insert(
                Track(mediaStoreId = 2, uri = "content://media/2", fileTitle = "A", durationMs = 1000)
            )
            val tagId = db.tagDao().insert(Tag(name = "euphoric"))
            db.tagDao().addToTrack(TrackTag(trackId, tagId))
            val tags = db.tagDao().tagsForTrack(trackId)
            assertEquals(listOf("euphoric"), tags.map { it.name })
        }
    }

    @Test
    fun deletingEventRemovesItsPivot() {
        runBlocking {
            val event = Event(name = "NYE", durationMs = 3_600_000, createdAt = 0)
            val eventId = db.eventDao().insert(event)
            db.eventDao().savePivot(Pivot(eventId = eventId, atOffsetMs = 1_800_000))
            assertNotNull(db.eventDao().pivotFor(eventId))
            db.eventDao().delete(event.copy(id = eventId))
            assertNull(db.eventDao().pivotFor(eventId))
        }
    }

    @Test
    fun deletingPoolPlaylistClearsEventPool() {
        runBlocking {
            val playlist = Playlist(name = "Pool", createdAt = 0)
            val playlistId = db.playlistDao().insert(playlist)
            val eventId = db.eventDao().insert(
                Event(name = "E", durationMs = 1000, poolPlaylistId = playlistId, createdAt = 0)
            )
            db.playlistDao().delete(playlist.copy(id = playlistId))
            assertNull(db.eventDao().getById(eventId)!!.poolPlaylistId)
        }
    }
}