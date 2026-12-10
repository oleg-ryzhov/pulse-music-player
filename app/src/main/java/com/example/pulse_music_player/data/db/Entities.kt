package com.example.pulse_music_player.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class EnergySource { FILE, USER }

enum class PivotStyle { HARD_DROP, SMOOTH_RISE, COUNTDOWN }

@Entity(
    tableName = "tracks",
    indices = [Index(value = ["mediaStoreId"], unique = true)]
)
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaStoreId: Long,
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val durationMs: Long,
    /** 0 to 100. Null means unknown (the planner treats it as 50). */
    val energy: Int? = null,
    val bpm: Int? = null,
    val dropOffsetMs: Long? = null,
    val energySource: EnergySource = EnergySource.FILE
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name"], unique = true)]
)
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "track_tags",
    primaryKeys = ["trackId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Tag::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tagId")]
)
data class TrackTag(
    val trackId: Long,
    val tagId: Long
)

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlistId"), Index("trackId")]
)
data class PlaylistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

@Entity(
    tableName = "events",
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["poolPlaylistId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("poolPlaylistId")]
)
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Epoch millis. Null until the user picks a time. */
    val startAt: Long? = null,
    val durationMs: Long,
    val poolPlaylistId: Long? = null,
    val createdAt: Long
)

@Entity(
    tableName = "curve_points",
    foreignKeys = [
        ForeignKey(
            entity = Event::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("eventId")]
)
data class CurvePoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val offsetMs: Long,
    val energy: Int
)

/** At most one Pivot per event, so eventId is the primary key. */
@Entity(
    tableName = "pivots",
    foreignKeys = [
        ForeignKey(
            entity = Event::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["dropTrackId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("dropTrackId")]
)
data class Pivot(
    @PrimaryKey val eventId: Long,
    val atOffsetMs: Long,
    val buildUpMs: Long = 8 * 60 * 1000L,
    val style: PivotStyle = PivotStyle.HARD_DROP,
    val dropTrackId: Long? = null,
    val dropOffsetMs: Long? = null
)

@Entity(
    tableName = "plan_items",
    foreignKeys = [
        ForeignKey(
            entity = Event::class,
            parentColumns = ["id"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("eventId"), Index("trackId")]
)
data class PlanItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val trackId: Long,
    val startOffsetMs: Long,
    val durationMs: Long,
    val pinned: Boolean = false
)