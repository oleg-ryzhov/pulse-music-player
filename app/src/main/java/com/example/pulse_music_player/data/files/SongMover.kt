package com.example.pulse_music_player.data.files

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.engine.files.MovePlan
import com.example.pulse_music_player.engine.files.MoveResult
import com.example.pulse_music_player.engine.files.PRIMARY_VOLUME
import com.example.pulse_music_player.engine.files.Place
import com.example.pulse_music_player.engine.files.SongFile
import com.example.pulse_music_player.engine.files.normalFolder
import com.example.pulse_music_player.engine.files.planFolderMoves
import com.example.pulse_music_player.engine.files.planSongMoves
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the user wants moved. [trackIds] are fixed when asked, as Android allows only those. */
sealed interface MoveRequest {
    val trackIds: List<Long>

    /** Puts songs into one folder. */
    data class Songs(override val trackIds: List<Long>, val target: Place) : MoveRequest

    /** Gives the folder [from] and everything in it the path [toPath] on the same storage. */
    data class Folder(
        override val trackIds: List<Long>, val from: Place, val toPath: String
    ) : MoveRequest
}

/**
 * Moves music files between the folders of the phone and makes new folders. A file keeps its
 * MediaStore id, so its tags and playlist places stay. Nothing is ever copied or deleted.
 */
class SongMover(
    context: Context,
    private val database: PulseDatabase,
    private val library: LibraryRepository,
    private val store: FolderStore,
    private val onError: (Throwable) -> Unit
) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    val canMove = SongFiles.canChange

    /** The last answer of [madeFolders], so the folders show at once when opened again. */
    @Volatile
    var lastMadeFolders: List<Place>? = null
        private set

    /** The folders made in Pulse, on the storages that are in the phone now. */
    suspend fun madeFolders(): List<Place> = withContext(Dispatchers.IO) {
        // Folders are only made where songs can be moved.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val present = MediaStore.getExternalVolumeNames(appContext)
        store.read().filter { it.volume in present }
    }.also { lastMadeFolders = it }

    /** Makes a folder. It comes into being on the phone at the latest with its first song. */
    suspend fun createFolder(folder: Place) = withContext(Dispatchers.IO) {
        store.add(listOf(folder))
        makeDirectory(folder)
    }

    /** Forgets an empty folder made in Pulse. Its directory only goes if nothing is in it. */
    suspend fun removeFolder(folder: Place) = withContext(Dispatchers.IO) {
        store.remove(listOf(folder))
        deleteEmptyDirectory(folder)
    }

    /**
     * Android's own question whether Pulse may move these songs. It must be answered with yes
     * before [move] is called. Null when no file has to move.
     */
    suspend fun permissionFor(request: MoveRequest): IntentSender? = withContext(Dispatchers.IO) {
        val (plan, files) = plan(request)
        SongFiles.writeRequest(
            resolver,
            plan.moves.mapNotNull { move -> files[move.trackId]?.let { SongFiles.uri(it.first, it.second) } }
        )
    }

    /** Moves the files one by one. A file that fails does not stop the others. */
    suspend fun move(request: MoveRequest): MoveResult = SongFiles.finish(library) {
        val (plan, files) = plan(request)
        var moved = 0
        for (move in plan.moves) {
            val (mediaStoreId, volume) = files[move.trackId] ?: continue
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, move.path)
                move.newName?.let { put(MediaStore.MediaColumns.DISPLAY_NAME, it) }
            }
            if (SongFiles.update(resolver, SongFiles.uri(mediaStoreId, volume), values, onError)) moved++
        }
        val failed = plan.moves.size - moved
        // When every file failed, the folder stays as it was.
        if (request is MoveRequest.Folder && (moved > 0 || failed == 0)) {
            try {
                carryFolders(request, everything = failed == 0)
            } catch (e: IOException) {
                // The songs have moved already, so this must not look like a failed move.
                onError(e)
            }
        }
        // Songs that disappeared since the user asked count as skipped.
        MoveResult(moved, failed, request.trackIds.size - plan.moves.size)
    }

    /**
     * Moves the remembered folders along with their folder. While some songs are still in the
     * old place, the old folders are remembered too.
     */
    private fun carryFolders(request: MoveRequest.Folder, everything: Boolean) {
        val old = store.read().filter { it.isWithin(request.from) }
        val new = old.map {
            Place(it.volume, request.toPath + it.path.substring(request.from.path.length))
        }
        if (everything) store.remove(old)
        store.add(new)
        new.forEach(::makeDirectory)
        if (everything) old.sortedByDescending { it.path.length }.forEach(::deleteEmptyDirectory)
    }

    /** The plan for a request, and the MediaStore id and storage of every song in it. */
    private suspend fun plan(request: MoveRequest): Pair<MovePlan, Map<Long, Pair<Long, String>>> {
        val details = library.fileDetails()
        val all = details.mapValues { (mediaStoreId, file) ->
            SongFile(
                mediaStoreId,
                Place(file.storage ?: PRIMARY_VOLUME, normalFolder(file.folder.orEmpty())),
                file.fileName
            )
        }
        val wanted = request.trackIds.toHashSet()
        val files = HashMap<Long, Pair<Long, String>>()
        val songs = database.trackDao().getAll().filter { it.id in wanted }.mapNotNull { track ->
            val file = all[track.mediaStoreId] ?: return@mapNotNull null
            files[track.id] = track.mediaStoreId to file.place.volume
            file.copy(trackId = track.id)
        }
        val plan = when (request) {
            is MoveRequest.Songs -> planSongMoves(songs, request.target, all.values)
            is MoveRequest.Folder -> planFolderMoves(songs, request.from, request.toPath, all.values)
        }
        return plan to files
    }

    /** Where a folder is in the file system, or null when its storage can't be found. */
    private fun directory(folder: Place): File? {
        val root = when {
            folder.volume == PRIMARY_VOLUME -> Environment.getExternalStorageDirectory()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                appContext.getSystemService(StorageManager::class.java).storageVolumes
                    .firstOrNull { it.mediaStoreVolumeName == folder.volume }?.directory
            else -> null
        }
        return root?.let { File(it, folder.path) }
    }

    /** Only a try: Android may refuse, and the folder then comes with its first song. */
    private fun makeDirectory(folder: Place) {
        try {
            directory(folder)?.mkdirs()
        } catch (e: SecurityException) {
            onError(e)
        }
    }

    /** File.delete only removes a directory with nothing in it, so no file can be lost. */
    private fun deleteEmptyDirectory(folder: Place) {
        try {
            directory(folder)?.takeIf { it.isDirectory }?.delete()
        } catch (e: SecurityException) {
            onError(e)
        }
    }
}
