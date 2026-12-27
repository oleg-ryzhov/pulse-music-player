package com.example.pulse_music_player

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.data.db.MIGRATION_1_2
import com.example.pulse_music_player.data.db.PivotStyle
import com.example.pulse_music_player.data.db.PulseDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val NAME = "migration-test.db"

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(instrumentation, PulseDatabase::class.java)

    @After
    fun tearDown() {
        instrumentation.targetContext.deleteDatabase(NAME)
    }

    @Test
    fun version1DataSurvives() {
        helper.createDatabase(NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO tracks (id, mediaStoreId, uri, title, artist, genre, durationMs, energy, " +
                    "bpm, dropOffsetMs, energySource) VALUES " +
                    "(5, 50, 'u5', 'Песня', 'Кино', 'Rock', 200000, 80, 120, 90000, 'USER'), " +
                    "(6, 60, 'u6', 'Always', NULL, NULL, 300000, NULL, NULL, NULL, 'FILE')"
            )
            db.execSQL("INSERT INTO tags (id, name) VALUES (1, 'favorite')")
            db.execSQL("INSERT INTO track_tags (trackId, tagId) VALUES (6, 1)")
            db.execSQL("INSERT INTO playlists (id, name, createdAt) VALUES (3, 'Party', 1000)")
            db.execSQL(
                "INSERT INTO playlist_items (id, playlistId, trackId, position) " +
                    "VALUES (1, 3, 6, 0), (2, 3, 5, 1), (3, 3, 6, 2)"
            )
            db.execSQL(
                "INSERT INTO events (id, name, startAt, durationMs, poolPlaylistId, createdAt) " +
                    "VALUES (9, 'Midnight', 5, 3600000, 3, 2000)"
            )
            db.execSQL("INSERT INTO curve_points (id, eventId, offsetMs, energy) VALUES (1, 9, 0, 70)")
            db.execSQL(
                "INSERT INTO pivots (eventId, atOffsetMs, buildUpMs, style, dropTrackId, dropOffsetMs) " +
                    "VALUES (9, 1800000, 480000, 'SMOOTH_RISE', 5, 90000)"
            )
            db.execSQL(
                "INSERT INTO plan_items (id, eventId, trackId, startOffsetMs, durationMs, pinned) " +
                    "VALUES (1, 9, 6, 0, 300000, 1)"
            )
        }
        helper.runMigrationsAndValidate(NAME, 2, true, MIGRATION_1_2).close()

        val db = Room.databaseBuilder(instrumentation.targetContext, PulseDatabase::class.java, NAME)
            .addMigrations(MIGRATION_1_2).build()
        try {
            runBlocking {
                val (first, second) = db.trackDao().getAll().sortedBy { it.id }
                assertEquals("Песня" to "Кино", first.title to first.artist)
                assertEquals(listOf(80, 120), listOf(first.energy, first.bpm))
                assertEquals(90_000L, first.dropOffsetMs)
                assertTrue(first.momentByUser)
                assertFalse(second.momentByUser)
                assertEquals(null, second.customTitle)
                assertEquals(listOf("favorite"), db.tagDao().tagsForTrack(6).map { it.name })
                assertEquals("Party", db.playlistDao().getAll().single().name)
                assertEquals(listOf(6L, 5L, 6L), db.playlistDao().itemsFor(3).map { it.trackId })
                val event = db.eventDao().getAll().single()
                assertEquals(3L, event.poolPlaylistId)
                assertEquals(70, db.eventDao().curvePoints(9).single().energy)
                assertEquals(PivotStyle.SMOOTH_RISE, db.eventDao().pivotFor(9)!!.style)
                val item = db.eventDao().planItems(9).single()
                assertTrue(item.pinned)
                assertEquals(0L, item.songStartMs)
            }
        } finally {
            db.close()
        }
    }
}
