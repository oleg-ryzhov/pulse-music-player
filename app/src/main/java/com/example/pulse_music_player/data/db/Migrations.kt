package com.example.pulse_music_player.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Only adds columns and tables, so nothing the user made is touched. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tracks` ADD COLUMN `customTitle` TEXT")
        db.execSQL("ALTER TABLE `tracks` ADD COLUMN `customArtist` TEXT")
        db.execSQL("ALTER TABLE `tracks` ADD COLUMN `momentByUser` INTEGER NOT NULL DEFAULT 0")
        // Version 1 had no analysis, so any moment in it was chosen by the user.
        db.execSQL("UPDATE `tracks` SET `momentByUser` = 1 WHERE `dropOffsetMs` IS NOT NULL")

        db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `songStartMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `plan_items` ADD COLUMN `overlapMs` INTEGER NOT NULL DEFAULT 0")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `track_graphs` (`trackId` INTEGER NOT NULL, " +
                "`analysisVersion` INTEGER NOT NULL, `stepMs` INTEGER NOT NULL, " +
                "`loudness` BLOB NOT NULL, `brightness` BLOB NOT NULL, `activity` BLOB NOT NULL, " +
                "PRIMARY KEY(`trackId`), FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `placed_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`eventId` INTEGER NOT NULL, `trackId` INTEGER NOT NULL, `atOffsetMs` INTEGER NOT NULL, " +
                "FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_placed_songs_eventId` ON `placed_songs` (`eventId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_placed_songs_trackId` ON `placed_songs` (`trackId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `volume_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`eventId` INTEGER NOT NULL, `offsetMs` INTEGER NOT NULL, `gainDb` REAL NOT NULL, " +
                "FOREIGN KEY(`eventId`) REFERENCES `events`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_volume_points_eventId` ON `volume_points` (`eventId`)")
    }
}
