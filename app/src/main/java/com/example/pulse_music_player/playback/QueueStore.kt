package com.example.pulse_music_player.playback

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.pulse_music_player.data.db.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.queueDataStore by preferencesDataStore(name = "queue")

private val IDS = stringPreferencesKey("ids")
private val INDEX = intPreferencesKey("index")
private val POSITION = longPreferencesKey("position_ms")

/** Remembers the queue so it survives the app being killed. */
class QueueStore(context: Context) {
    private val store = context.applicationContext.queueDataStore

    // Outlives the service, so a save started just before it stops still finishes.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun saveAsync(queue: SavedQueue) {
        scope.launch { save(queue) }
    }

    suspend fun save(queue: SavedQueue) {
        try {
            store.edit {
                it[IDS] = encodeIds(queue.ids)
                it[INDEX] = queue.index
                it[POSITION] = queue.positionMs
            }
        } catch (e: java.io.IOException) {
            // Losing one save is fine. The next one overwrites it.
        }
    }

    suspend fun load(): SavedQueue? {
        val prefs = try {
            store.data.first()
        } catch (e: java.io.IOException) {
            return null
        }
        val ids = decodeIds(prefs[IDS])
        if (ids.isEmpty()) return null
        return SavedQueue(ids, prefs[INDEX] ?: 0, prefs[POSITION] ?: 0)
    }
}

/** Shared by the controller (new queue) and the service (restored queue). */
fun Track.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaStoreId.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        )
        .build()
