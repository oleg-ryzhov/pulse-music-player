package com.example.pulse_music_player.data.files

import android.content.IntentSender
import com.example.pulse_music_player.engine.files.Place
import com.example.pulse_music_player.engine.files.moveMessage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the screen has to show or do about files. */
data class FileChangeState(
    /** Android's question, waiting to be shown once. */
    val question: IntentSender? = null,
    /** A message to show once, after a change. */
    val message: String? = null,
    /** Goes up after every move, so the screen can untick the songs. */
    val movesDone: Int = 0,
    /** Goes up after every change of folders, so they are read again. */
    val version: Int = 0
)

/**
 * Carries a move from the tap to its end. It lives as long as the app, so turning the phone
 * while Android asks for permission loses nothing and moves nothing twice. All functions must
 * be called from the main thread.
 */
class FileChanges(private val mover: SongMover, private val onError: (Throwable) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(FileChangeState())
    val state: StateFlow<FileChangeState> = _state.asStateFlow()

    val canMove get() = mover.canMove

    /** The move that waits for Android's answer. */
    private var waiting: MoveRequest? = null

    /** True while a question is prepared or files are moved. */
    private var busy = false

    val lastMadeFolders get() = mover.lastMadeFolders

    suspend fun madeFolders(): List<Place> = mover.madeFolders()

    fun createFolder(folder: Place) = change("The folder could not be made") {
        mover.createFolder(folder)
        // It may have been made somewhere else than the user is, so say where.
        _state.update { it.copy(message = "${folder.name} made in ${folder.parent.name}") }
    }

    fun removeFolder(folder: Place) = change("The folder could not be removed") {
        mover.removeFolder(folder)
        _state.update { it.copy(message = "Folder removed") }
    }

    /**
     * Starts a move: asks Android first, if any file has to move. A second tap while one move
     * is on its way does nothing but say so. A question that never got an answer is replaced.
     */
    fun request(move: MoveRequest) {
        if (busy) {
            _state.update { it.copy(message = "Pulse is still moving songs") }
            return
        }
        if (move.trackIds.size > SongFiles.MAX_FILES) {
            _state.update {
                it.copy(message = "Android moves at most 2,000 songs at once. Move fewer songs.")
            }
            return
        }
        busy = true
        waiting = null
        scope.launch {
            try {
                val question = mover.permissionFor(move)
                if (question == null) {
                    run(move)
                } else {
                    waiting = move
                    busy = false
                    _state.update { it.copy(question = question) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e, "The songs could not be moved")
            }
        }
    }

    /** Hands out the question once, so a new screen does not ask again. */
    fun takeQuestion(): IntentSender? = state.value.question.also {
        if (it != null) _state.update { state -> state.copy(question = null) }
    }

    /** Android's answer. Without permission nothing is changed. */
    fun answered(allowed: Boolean) {
        val move = waiting ?: return
        waiting = null
        if (!allowed || busy) return
        busy = true
        scope.launch {
            try {
                run(move)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e, "The songs could not be moved")
            }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private suspend fun run(move: MoveRequest) {
        val result = mover.move(move)
        val message = when (move) {
            is MoveRequest.Songs -> moveMessage(result, move.target.name, false, false)
            is MoveRequest.Folder -> {
                val to = Place(move.from.volume, move.toPath)
                val renamed = to.parent.sameAs(move.from.parent)
                // A renamed folder is named by itself, a moved one by where it went.
                val name = if (renamed) to.name else to.parent.name
                moveMessage(result, name, true, renamed)
            }
        }
        busy = false
        _state.update {
            it.copy(message = message, movesDone = it.movesDone + 1, version = it.version + 1)
        }
    }

    private fun fail(error: Exception, message: String) {
        onError(error)
        busy = false
        _state.update { it.copy(message = message, version = it.version + 1) }
    }

    /** A change of folders that needs no permission. */
    private fun change(failure: String, work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
                _state.update { it.copy(version = it.version + 1) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                _state.update { it.copy(message = failure, version = it.version + 1) }
            }
        }
    }
}
