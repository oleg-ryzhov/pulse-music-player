package com.example.pulse_music_player.data.db

import androidx.room.ColumnInfo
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
    /** The names in the music file. Every rescan refreshes them. Show [title] and [artist]. */
    @ColumnInfo(name = "title") val fileTitle: String,
    @ColumnInfo(name = "artist") val fileArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val durationMs: Long,
    /** 0 to 100. Null means unknown (the planner treats it as 50). */
    val energy: Int? = null,
    val bpm: Int? = null,
    val dropOffsetMs: Long? = null,
    val energySource: EnergySource = EnergySource.FILE,
    /**
     * Names corrected by the user or the mass rename. Null means the file's name is used. An
     * empty artist means that the user cleared it.
     */
    val customTitle: String? = null,
    val customArtist: String? = null,
    /** True when the user chose [dropOffsetMs]. The song analysis must not change it then. */
    @ColumnInfo(defaultValue = "0") val momentByUser: Boolean = false
) {
    val title: String get() = customTitle ?: fileTitle
    val artist: String? get() = (customArtist ?: fileArtist)?.ifBlank { null }
}

/**
 * What the analysis measured in a song, one byte (0 to 255) per step. The parts are kept
 * apart, so the energy formula can be changed without decoding the whole library again.
 */
@Entity(
    tableName = "track_graphs",
    foreignKeys = [
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
class TrackGraph(
    @PrimaryKey val trackId: Long,
    /** Graphs from an older analysis are measured again. */
    val analysisVersion: Int,
    val stepMs: Int,
    val loudness: ByteArray,
    val brightness: ByteArray,
    val activity: ByteArray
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
    val pinned: Boolean = false,
    /** Where in the song it starts playing. */
    @ColumnInfo(defaultValue = "0") val songStartMs: Long = 0,
    /** How long it plays together with the song before it. */
    @ColumnInfo(defaultValue = "0") val overlapMs: Long = 0
)

/** A song the user put at a fixed time in an event. */
@Entity(
    tableName = "placed_songs",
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
data class PlacedSong(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val trackId: Long,
    val atOffsetMs: Long
)

/** A point of an event's volume graph. 0 dB leaves the song as it is. */
@Entity(
    tableName = "volume_points",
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
data class VolumePoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventId: Long,
    val offsetMs: Long,
    val gainDb: Float
)