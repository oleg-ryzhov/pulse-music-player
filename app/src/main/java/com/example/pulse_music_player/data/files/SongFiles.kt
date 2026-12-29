package com.example.pulse_music_player.data.files

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.pulse_music_player.data.repo.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** What renaming and moving share: asking Android for permission and changing music files. */
object SongFiles {
    /** Older phones ask for every single file, so there Pulse does not change files at all. */
    val canChange = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Android refuses to ask for more files than this at once. */
    const val MAX_FILES = 2_000

    /** The address of a file on its own storage, because an SD card has another one. */
    fun uri(mediaStoreId: Long, storage: String?): Uri {
        val songs = if (storage != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(storage)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        return ContentUris.withAppendedId(songs, mediaStoreId)
    }

    /**
     * Android's own question whether Pulse may change these files. It must be answered with
     * yes before the files are changed. Null when there is nothing to ask for.
     */
    fun writeRequest(resolver: ContentResolver, uris: List<Uri>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return MediaStore.createWriteRequest(resolver, uris).intentSender
    }

    /** Changes one file. A failure goes to [onError] and must not stop the other files. */
    fun update(
        resolver: ContentResolver, uri: Uri, values: ContentValues, onError: (Throwable) -> Unit
    ): Boolean = try {
        resolver.update(uri, values, null, null) > 0
    } catch (e: Exception) {
        // Android throws several kinds here: no permission, a name in use, a missing card.
        onError(e)
        false
    }

    /** Runs a change to its end even if the screen closes, and then reads the files again. */
    suspend fun <T> finish(library: LibraryRepository, change: suspend () -> T): T =
        withContext(NonCancellable + Dispatchers.IO) {
            val result = change()
            withContext(Dispatchers.Main) { library.rescan() }
            result
        }
}
