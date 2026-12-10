package com.example.pulse_music_player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        PlanItem::class
    ],
    version = 1,
    exportSchema = false // Turn on and set a schema folder at checkpoint C1 (Dec 15).
)
abstract class PulseDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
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
                // Allowed until Dec 15 (C1). Remove it then and write real migrations.
                .fallbackToDestructiveMigration()
                .build()
    }
}