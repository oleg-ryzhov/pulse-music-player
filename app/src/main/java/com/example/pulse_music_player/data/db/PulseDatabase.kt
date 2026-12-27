package com.example.pulse_music_player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** Everything Pulse remembers. A change to the tables needs a migration in Migrations.kt. */
@Database(
    entities = [
        Track::class,
        Tag::class,
        TrackTag::class,
        Playlist::class,
        PlaylistItem::class,
        Event::class,
        CurvePoint::class,
        Pivot::class,
        PlanItem::class,
        TrackGraph::class,
        PlacedSong::class,
        VolumePoint::class
    ],
    version = 2,
    exportSchema = true
)
abstract class PulseDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun trackGraphDao(): TrackGraphDao
    abstract fun tagDao(): TagDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun eventDao(): EventDao

    companion object {
        fun build(context: Context): PulseDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                PulseDatabase::class.java,
                "pulse.db"
            )
                // Never use destructive migration here: it wipes tags, playlists and events.
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}