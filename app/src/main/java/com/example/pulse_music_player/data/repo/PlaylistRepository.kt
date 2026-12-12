package com.example.pulse_music_player.data.repo

import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.Playlist
import com.example.pulse_music_player.data.db.PlaylistItem
import com.example.pulse_music_player.data.db.PlaylistSummary
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One row of a playlist. itemId identifies the row, track is what it plays. */
data class PlaylistEntry(val itemId: Long, val track: Track)

const val MAX_PLAYLIST_NAME = 60

/** Trims and collapses spaces. Returns null when nothing is left. */
fun cleanPlaylistName(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").take(MAX_PLAYLIST_NAME).trim().ifEmpty { null }

/** Playlist reads and writes. Call the write functions from the main thread. */
class PlaylistRepository(private val database: PulseDatabase) {
    private val dao = database.playlistDao()
    private val trackDao = database.trackDao()

    // Outlives the screen, so leaving it right after a change does not cancel the save.
    // Room does the database work off the main thread.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Writes run one at a time, in the order they were requested.
    private val writes = Mutex()

    val playlists: Flow<List<PlaylistSummary>> = dao.observeSummaries()

    fun entries(playlistId: Long): Flow<List<PlaylistEntry>> =
        combine(dao.observeItems(playlistId), trackDao.observeAll()) { items, tracks ->
            val byId = tracks.associateBy { it.id }
            items.mapNotNull { item -> byId[item.trackId]?.let { PlaylistEntry(item.id, it) } }
        }

    fun create(name: String) {
        val clean = cleanPlaylistName(name) ?: return
        write { dao.insert(Playlist(name = clean, createdAt = System.currentTimeMillis())) }
    }

    fun rename(playlistId: Long, name: String) {
        val clean = cleanPlaylistName(name) ?: return
        write { dao.rename(playlistId, clean) }
    }

    fun delete(playlistId: Long) = write { dao.deleteById(playlistId) }

    /** Makes a playlist that already holds these tracks. Both happen or neither does. */
    fun createWithTracks(name: String, trackIds: List<Long>) {
        val clean = cleanPlaylistName(name) ?: return
        write {
            database.withTransaction {
                val id = dao.insert(
                    Playlist(name = clean, createdAt = System.currentTimeMillis())
                )
                append(id, trackIds)
            }
        }
    }

    /**
     * Adds to the end, in the given order. A track already in the playlist is skipped.
     * onDone gets the number really added, on the main thread.
     */
    fun addTracks(playlistId: Long, trackIds: List<Long>, onDone: (Int) -> Unit = {}) {
        write { onDone(database.withTransaction { append(playlistId, trackIds) }) }
    }

    /** Call inside a transaction. Returns how many tracks were added. */
    private suspend fun append(playlistId: Long, trackIds: List<Long>): Int {
        if (dao.getById(playlistId) == null) return 0
        val items = dao.itemsFor(playlistId)
        val present = items.mapTo(HashSet()) { it.trackId }
        var position = (items.maxOfOrNull { it.position } ?: -1) + 1
        var added = 0
        for (trackId in trackIds.distinct()) {
            if (trackId in present || trackDao.getById(trackId) == null) continue
            dao.insertItem(
                PlaylistItem(playlistId = playlistId, trackId = trackId, position = position++)
            )
            added++
        }
        return added
    }

    fun remove(itemId: Long) = write { dao.deleteItemById(itemId) }

    /** itemIds is the whole playlist in its new order. */
    fun reorder(itemIds: List<Long>) = write {
        database.withTransaction {
            itemIds.forEachIndexed { position, itemId -> dao.setPosition(itemId, position) }
        }
    }

    private fun write(action: suspend () -> Unit) {
        scope.launch { writes.withLock { action() } }
    }
}
