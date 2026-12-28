package com.example.pulse_music_player.data.names

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.scan.FileDetails
import com.example.pulse_music_player.engine.names.WantedFile
import com.example.pulse_music_player.engine.names.planFileNames
import com.example.pulse_music_player.engine.names.songFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** The name a song should get. */
data class NewName(val trackId: Long, val title: String, val artist: String)

/** How many songs got a new name, and how many of their files could or could not follow. */
data class RenameResult(val songs: Int, val filesRenamed: Int, val filesFailed: Int)

/**
 * Changes song names in Pulse and the names of the files on the phone. The music and the
 * names stored inside the files are never touched.
 */
class SongRenamer(
    private val database: PulseDatabase,
    private val library: LibraryRepository,
    private val resolver: ContentResolver,
    private val log: RenameLog,
    private val onError: (Throwable) -> Unit
) {
    /** Older phones ask for every single file, so there only the names in Pulse change. */
    val canRenameFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /**
     * Android's own question whether Pulse may change these songs' files. It must be answered
     * with yes before [rename] or [undo] is called with files. Null when there is nothing to
     * ask for.
     */
    suspend fun permissionFor(trackIds: Collection<Long>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val ids = trackIds.toSet()
        val details = library.fileDetails()
        val uris = database.trackDao().getAll().filter { it.id in ids }
            .mapNotNull { track -> details[track.mediaStoreId]?.let { fileUri(track.mediaStoreId, it) } }
        if (uris.isEmpty()) return null
        return MediaStore.createWriteRequest(resolver, uris).intentSender
    }

    /** Gives songs new names, all in Pulse at once, then file by file on the phone. */
    suspend fun rename(names: List<NewName>, withFiles: Boolean): RenameResult = finish {
        val details = library.fileDetails()
        val tracks = database.trackDao().getAll().associateBy { it.id }
        val wanted = names.filter { it.trackId in tracks }.associateBy { it.trackId }
        val newFiles = if (!withFiles || !canRenameFiles) emptyMap() else planFileNames(
            files = wanted.values.mapNotNull { name ->
                val file = details[tracks.getValue(name.trackId).mediaStoreId]
                val current = file?.fileName ?: return@mapNotNull null
                WantedFile(
                    name.trackId, place(file), current, songFileName(name.title, name.artist, current)
                )
            },
            existing = details.values.groupBy(::place) { it.fileName.orEmpty() }
        )

        // Saved before anything changes, so even a crash in the middle can be undone.
        log.add(
            wanted.keys.map { id ->
                val track = tracks.getValue(id)
                val newFile = newFiles[id]
                OldName(
                    id, track.mediaStoreId, track.customTitle, track.customArtist,
                    oldFile = newFile?.let { details[track.mediaStoreId]?.fileName }, newFile = newFile,
                    newTitle = wanted.getValue(id).title, newArtist = wanted.getValue(id).artist
                )
            }
        )
        database.withTransaction {
            for ((id, name) in wanted) {
                // Read again: the song analysis may have changed the song in the meantime.
                val track = database.trackDao().getById(id) ?: continue
                database.trackDao().update(
                    track.copy(customTitle = name.title, customArtist = name.artist)
                )
            }
        }
        val done = newFiles.count { (id, name) ->
            val mediaId = tracks.getValue(id).mediaStoreId
            renameFile(mediaId, details.getValue(mediaId), name)
        }
        RenameResult(wanted.size, done, newFiles.size - done)
    }

    /** The songs that [undo] would change, or an empty list when there is nothing to undo. */
    suspend fun undoable(): List<Long> = withContext(Dispatchers.IO) {
        log.read().lastOrNull().orEmpty().map { it.trackId }
    }

    /**
     * Takes back the last [rename]. Songs and files that were renamed again since then are left
     * alone. Files that fail stay undoable for one more try. When that changes nothing either,
     * they are given up, or they would stand in the way of undoing the renames before them.
     */
    suspend fun undo(withFiles: Boolean): RenameResult = finish {
        val old = log.read().lastOrNull().orEmpty()
        val details = library.fileDetails()
        var songs = 0
        database.withTransaction {
            for (name in old) {
                val track = database.trackDao().getById(name.trackId) ?: continue
                if (track.mediaStoreId != name.mediaStoreId) continue
                // Null in entries of version 1.4, which did not save the new name.
                val changedSince = name.newTitle != null &&
                    (track.customTitle != name.newTitle || track.customArtist != name.newArtist)
                if (changedSince) continue
                database.trackDao().update(
                    track.copy(customTitle = name.customTitle, customArtist = name.customArtist)
                )
                songs++
            }
        }
        var done = 0
        val failed = mutableListOf<OldName>()
        // Backwards, so a name that one file took over from another is free again in time.
        for (name in old.asReversed()) {
            val file = details[name.mediaStoreId] ?: continue
            if (name.oldFile == null || file.fileName != name.newFile) continue
            if (withFiles && renameFile(name.mediaStoreId, file, name.oldFile)) done++
            else failed.add(0, name.copy(newTitle = NAMES_DONE, newArtist = NAMES_DONE))
        }
        if (failed.isEmpty() || songs + done == 0) log.removeLast() else log.replaceLast(failed)
        RenameResult(songs, done, failed.size)
    }

    /** Runs a change to its end even if the screen closes, and then reads the files again. */
    private suspend fun finish(change: suspend () -> RenameResult): RenameResult =
        withContext(NonCancellable + Dispatchers.IO) {
            val result = change()
            withContext(Dispatchers.Main) { library.rescan() }
            result
        }

    /** Renames one file. A failure is written to the error log and does not stop the others. */
    private fun renameFile(mediaStoreId: Long, file: FileDetails, name: String): Boolean = try {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
        resolver.update(fileUri(mediaStoreId, file), values, null, null) > 0
    } catch (e: Exception) {
        // Android throws several kinds here: no permission, a name in use, a missing card.
        onError(e)
        false
    }

    /** The address of a file on its own storage, because an SD card has another one. */
    private fun fileUri(mediaStoreId: Long, file: FileDetails): Uri {
        val storage = file.storage
        val songs = if (storage != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(storage)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        return ContentUris.withAppendedId(songs, mediaStoreId)
    }

    private fun place(file: FileDetails) = "${file.storage}/${file.folder}".lowercase()

    companion object {
        /** Android refuses to ask for more files than this at once. */
        const val MAX_FILES = 2_000

        /** No song has an empty title, so with this the next undo only looks at the file. */
        private const val NAMES_DONE = ""
    }
}
