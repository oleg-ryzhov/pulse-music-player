package com.example.pulse_music_player.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Insert
    suspend fun insert(track: Track): Long

    @Insert
    suspend fun insertAll(tracks: List<Track>): List<Long>

    @Update
    suspend fun update(track: Track)

    @Delete
    suspend fun delete(track: Track)

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getById(id: Long): Track?

    @Query("SELECT * FROM tracks WHERE mediaStoreId = :mediaStoreId")
    suspend fun getByMediaStoreId(mediaStoreId: Long): Track?

    @Query("SELECT * FROM tracks ORDER BY COALESCE(customTitle, title) COLLATE NOCASE")
    fun observeAll(): Flow<List<Track>>

    @Query("SELECT * FROM tracks")
    suspend fun getAll(): List<Track>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun count(): Int
}

/** One tag on one track, for filtering the library. */
data class TrackTagName(
    val trackId: Long,
    val name: String
)

@Dao
interface TagDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: Tag): Long

    @Query("SELECT * FROM tags WHERE name = :name")
    suspend fun getByName(name: String): Tag?

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Tag>>

    @Query(
        "SELECT track_tags.trackId AS trackId, tags.name AS name FROM track_tags " +
                "INNER JOIN tags ON tags.id = track_tags.tagId"
    )
    fun observeTrackTagNames(): Flow<List<TrackTagName>>

    @Query(
        "SELECT track_tags.trackId AS trackId, tags.name AS name FROM track_tags " +
                "INNER JOIN tags ON tags.id = track_tags.tagId ORDER BY tags.name"
    )
    suspend fun allTrackTagNames(): List<TrackTagName>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToTrack(link: TrackTag)

    @Delete
    suspend fun removeFromTrack(link: TrackTag)

    /** Removes tags that no track uses any more, so they stop showing as suggestions. */
    @Query("DELETE FROM tags WHERE id NOT IN (SELECT tagId FROM track_tags)")
    suspend fun deleteUnused()

    @Query(
        "SELECT tags.* FROM tags " +
                "INNER JOIN track_tags ON tags.id = track_tags.tagId " +
                "WHERE track_tags.trackId = :trackId " +
                "ORDER BY tags.name COLLATE NOCASE"
    )
    suspend fun tagsForTrack(trackId: Long): List<Tag>
}

/** A playlist row with its track count, for the Playlists tab. */
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int
)

@Dao
interface PlaylistDao {
    @Insert
    suspend fun insert(playlist: Playlist): Long

    @Update
    suspend fun update(playlist: Playlist)

    @Delete
    suspend fun delete(playlist: Playlist)

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getById(id: Long): Playlist?

    @Query("SELECT * FROM playlists ORDER BY createdAt")
    fun observeAll(): Flow<List<Playlist>>

    @Query("SELECT * FROM playlists ORDER BY createdAt, id")
    suspend fun getAll(): List<Playlist>

    @Query("SELECT * FROM playlist_items ORDER BY position, id")
    suspend fun allItems(): List<PlaylistItem>

    @Insert
    suspend fun insertItem(item: PlaylistItem): Long

    @Update
    suspend fun updateItem(item: PlaylistItem)

    @Delete
    suspend fun deleteItem(item: PlaylistItem)

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position")
    suspend fun itemsFor(playlistId: Long): List<PlaylistItem>

    @Query(
        "SELECT playlists.id AS id, playlists.name AS name, " +
                "COUNT(playlist_items.id) AS trackCount FROM playlists " +
                "LEFT JOIN playlist_items ON playlist_items.playlistId = playlists.id " +
                "GROUP BY playlists.id ORDER BY playlists.createdAt, playlists.id"
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position, id")
    fun observeItems(playlistId: Long): Flow<List<PlaylistItem>>

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE playlist_items SET position = :position WHERE id = :itemId")
    suspend fun setPosition(itemId: Long, position: Int)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun deleteItemById(itemId: Long)
}

@Dao
interface EventDao {
    @Insert
    suspend fun insert(event: Event): Long

    @Update
    suspend fun update(event: Event)

    @Delete
    suspend fun delete(event: Event)

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun getById(id: Long): Event?

    @Query("SELECT * FROM events ORDER BY startAt IS NULL, startAt")
    fun observeAll(): Flow<List<Event>>

    @Query("SELECT * FROM events ORDER BY createdAt, id")
    suspend fun getAll(): List<Event>

    // Curve points
    @Insert
    suspend fun insertCurvePoints(points: List<CurvePoint>)

    @Query("SELECT * FROM curve_points WHERE eventId = :eventId ORDER BY offsetMs")
    suspend fun curvePoints(eventId: Long): List<CurvePoint>

    @Query("DELETE FROM curve_points WHERE eventId = :eventId")
    suspend fun deleteCurvePoints(eventId: Long)

    // Pivot (one per event; saving again replaces it)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePivot(pivot: Pivot)

    @Query("SELECT * FROM pivots WHERE eventId = :eventId")
    suspend fun pivotFor(eventId: Long): Pivot?

    @Query("DELETE FROM pivots WHERE eventId = :eventId")
    suspend fun deletePivot(eventId: Long)

    // Placed songs
    @Insert
    suspend fun insertPlacedSongs(songs: List<PlacedSong>)

    @Query("SELECT * FROM placed_songs WHERE eventId = :eventId ORDER BY atOffsetMs, id")
    suspend fun placedSongs(eventId: Long): List<PlacedSong>

    @Query("DELETE FROM placed_songs WHERE eventId = :eventId")
    suspend fun deletePlacedSongs(eventId: Long)

    // Volume graph
    @Insert
    suspend fun insertVolumePoints(points: List<VolumePoint>)

    @Query("SELECT * FROM volume_points WHERE eventId = :eventId ORDER BY offsetMs, id")
    suspend fun volumePoints(eventId: Long): List<VolumePoint>

    // Plan items
    @Insert
    suspend fun insertPlanItems(items: List<PlanItem>)

    @Query("SELECT * FROM plan_items WHERE eventId = :eventId ORDER BY startOffsetMs")
    suspend fun planItems(eventId: Long): List<PlanItem>

    @Query("DELETE FROM plan_items WHERE eventId = :eventId")
    suspend fun deletePlan(eventId: Long)
}