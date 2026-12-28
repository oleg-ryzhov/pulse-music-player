package com.example.pulse_music_player.data.repo

import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.scan.FileDetails
import com.example.pulse_music_player.data.scan.MediaScanner
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How far the search for music on the phone is. */
sealed interface ScanState {
    data object Idle : ScanState
    data object Scanning : ScanState
    data class Done(
        val added: Int,
        val updated: Int,
        val removed: Int,
        val tookMs: Long
    ) : ScanState
    data class Failed(val message: String) : ScanState
}

/**
 * [old] with what the music file says now. Everything Pulse or the user added stays, except
 * a big moment that a file with a new length may not have any more.
 */
internal fun refreshed(old: Track, file: Track): Track {
    val moment = old.dropOffsetMs.takeIf {
        old.durationMs == file.durationMs ||
            (old.momentByUser && it != null && it < file.durationMs)
    }
    return old.copy(
        uri = file.uri,
        fileTitle = file.fileTitle,
        fileArtist = file.fileArtist,
        album = file.album,
        genre = old.genre ?: file.genre,
        year = file.year,
        durationMs = file.durationMs,
        dropOffsetMs = moment,
        // A moment that was lost here was not removed by the user, so Pulse may suggest one.
        momentByUser = old.momentByUser && moment == old.dropOffsetMs
    )
}

/** Keeps the song list in the database in step with the music files on the phone. */
class LibraryRepository(
    private val database: PulseDatabase,
    private val scanner: MediaScanner,
    /** Called after every successful scan. */
    private val onScanned: () -> Unit = {}
) {
    // Lives as long as the app, so switching tabs or rotating does not cancel a scan.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    val tracks: Flow<List<Track>> = database.trackDao().observeAll()

    /** The last answer of [fileDetails], so the folders show at once when they are opened again. */
    @Volatile
    var lastFileDetails: Map<Long, FileDetails>? = null
        private set

    /** MediaStore id to where the file is now. Throws when the phone does not answer. */
    suspend fun fileDetails(): Map<Long, FileDetails> =
        withContext(Dispatchers.IO) { scanner.fileDetails() }.also { lastFileDetails = it }

    /** Call only when the audio permission is granted, and from the main thread. */
    fun rescan() {
        if (_scanState.value == ScanState.Scanning) return
        _scanState.value = ScanState.Scanning
        scope.launch {
            _scanState.value = try {
                sync().also { onScanned() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun sync(): ScanState.Done {
        val start = System.currentTimeMillis()
        val found = scanner.scan()
        val dao = database.trackDao()
        var added = 0
        var updated = 0
        var removed = 0

        database.withTransaction {
            val existing = dao.getAll().associateBy { it.mediaStoreId }

            val newTracks = found.filter { it.mediaStoreId !in existing }
            dao.insertAll(newTracks)
            added = newTracks.size

            for (file in found) {
                val old = existing[file.mediaStoreId] ?: continue
                val merged = refreshed(old, file)
                if (merged != old) {
                    dao.update(merged)
                    // The music itself changed, so it has to be measured again.
                    if (merged.durationMs != old.durationMs) {
                        database.trackGraphDao().delete(old.id)
                    }
                    updated++
                }
            }

            // An empty result could be a temporary MediaStore problem. Deleting would
            // also wipe tags and playlist entries, so keep everything in that case.
            if (found.isNotEmpty()) {
                val foundIds = found.mapTo(HashSet()) { it.mediaStoreId }
                for (old in existing.values) {
                    if (old.mediaStoreId !in foundIds) {
                        dao.delete(old)
                        removed++
                    }
                }
            }

            // Tags that only removed tracks used should not stay as suggestions.
            if (removed > 0) database.tagDao().deleteUnused()
        }

        return ScanState.Done(added, updated, removed, System.currentTimeMillis() - start)
    }
}
