package com.example.pulse_music_player.data.names

import android.content.IntentSender
import com.example.pulse_music_player.data.db.TrackDao
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.engine.names.NamedSong
import com.example.pulse_music_player.engine.names.questionText
import com.example.pulse_music_player.engine.names.readAnswer
import com.example.pulse_music_player.engine.names.suggestNames
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One song on the review screen: how it is named now, and the name it may get. */
data class NameRow(
    val id: Long,
    val oldTitle: String,
    val oldArtist: String?,
    val fileName: String?,
    val lengthMs: Long,
    val title: String,
    val artist: String,
    /** False when the user should look at the name before using it. */
    val sure: Boolean,
    val ticked: Boolean
) {
    /** A file can only be called "Artist - Title" when both are known. */
    val complete get() = title.isNotBlank() && artist.isNotBlank()
}

/** Everything the review screen shows. */
data class ReviewState(
    val loading: Boolean = true,
    val rows: List<NameRow> = emptyList(),
    /** Songs checked with MusicBrainz so far, and how many there are. Null when not checking. */
    val lookup: Pair<Int, Int>? = null,
    val renaming: Boolean = false,
    val message: String? = null,
    /** How many songs the last rename changed, which can still be undone. */
    val undoable: Int = 0
) {
    /** The songs that would be renamed now. Android limits how many files go at once. */
    val chosen get() = rows.filter { it.ticked && it.complete }.take(SongRenamer.MAX_FILES)
    val busy get() = loading || renaming || lookup != null
}

/**
 * The work behind the review screen. It belongs to the app and not to the screen, so typed
 * names and a running lookup survive a rotation or a visit to another tab.
 */
class NameReview(
    private val renamer: SongRenamer,
    private val library: LibraryRepository,
    private val trackDao: TrackDao,
    private val musicBrainz: MusicBrainz,
    private val onError: (Throwable) -> Unit
) {
    // The main thread, so that changes to the state never overlap. Heavy work moves away.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lookupJob: Job? = null

    /** The change that waits for Android's question. It must be the one the user agreed to. */
    private var waiting: Change? = null

    private val _state = MutableStateFlow(ReviewState())
    val state: StateFlow<ReviewState> = _state.asStateFlow()

    val canRenameFiles get() = renamer.canRenameFiles

    /**
     * Finds the songs whose names can be better. What the user typed or ticked before stays.
     * Does nothing while other work is running.
     */
    fun load() {
        if (_state.value.renaming || _state.value.lookup != null) return
        scope.launch { reload(message = null) }
    }

    private suspend fun reload(message: String?) {
        _state.update { it.copy(loading = true, message = message) }
        try {
            val files = library.fileDetails()
            val rows = withContext(Dispatchers.Default) {
                val tracks = trackDao.getAll().associateBy { it.id }
                val songs = tracks.values.map {
                    NamedSong(
                        it.id, it.fileTitle, it.fileArtist, it.customTitle, it.customArtist,
                        files[it.mediaStoreId]?.fileName
                    )
                }
                suggestNames(songs, filesCanChange = renamer.canRenameFiles).map { name ->
                    val track = tracks.getValue(name.id)
                    val artist = name.artist.orEmpty()
                    NameRow(
                        id = name.id,
                        oldTitle = track.title,
                        oldArtist = track.artist,
                        fileName = files[track.mediaStoreId]?.fileName,
                        lengthMs = track.durationMs,
                        title = name.title,
                        artist = artist,
                        sure = name.sure && artist.isNotEmpty(),
                        ticked = name.sure && artist.isNotEmpty()
                    )
                }.sortedBy { it.oldTitle.lowercase() }
            }
            val undoable = renamer.undoable().size
            _state.update { state ->
                val before = state.rows.associateBy { it.id }
                // A row stays as the user left it, unless the song was renamed meanwhile.
                val merged = rows.map { new ->
                    before[new.id]?.takeIf {
                        it.oldTitle == new.oldTitle && it.oldArtist == new.oldArtist &&
                            it.fileName == new.fileName
                    } ?: new
                }
                state.copy(loading = false, rows = merged, undoable = undoable)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
            _state.update { it.copy(loading = false, message = "The songs could not be read. Try again.") }
        }
    }

    fun setTicked(id: Long, on: Boolean) = change(id) { it.copy(ticked = on && it.complete) }

    /** Ticks or unticks all of [ids] at once. */
    fun setAllTicked(ids: Set<Long>, on: Boolean) = _state.update { state ->
        state.copy(rows = state.rows.map {
            if (it.id in ids) it.copy(ticked = on && it.complete) else it
        })
    }

    /** Takes a name that the user typed, which counts as sure. */
    fun edit(id: Long, title: String, artist: String) = change(id) {
        val edited = it.copy(title = title.trim(), artist = artist.trim())
        edited.copy(sure = edited.complete, ticked = edited.complete)
    }

    private fun change(id: Long, edit: (NameRow) -> NameRow) = _state.update { state ->
        state.copy(rows = state.rows.map { if (it.id == id) edit(it) else it })
    }

    /** Looks up every unsure name at MusicBrainz. Each one takes a second or a few. */
    fun startLookup() {
        if (_state.value.busy) return
        val unsure = _state.value.rows.filter { !it.sure }
        if (unsure.isEmpty()) return
        lookupJob = scope.launch {
            var found = 0
            var failures = 0
            var message: String? = null
            try {
                for ((index, row) in unsure.withIndex()) {
                    _state.update { it.copy(lookup = index to unsure.size, message = null) }
                    try {
                        val name = musicBrainz.find(
                            row.title.ifEmpty { row.oldTitle },
                            row.artist.ifEmpty { null }, row.lengthMs
                        )
                        failures = 0
                        if (name != null) {
                            // Names that the user typed in the meantime are better than these.
                            change(row.id) {
                                if (it != row) it else it.copy(
                                    title = name.title, artist = name.artist,
                                    sure = name.sure, ticked = name.sure
                                )
                            }
                            found++
                        }
                    } catch (e: IOException) {
                        // One failure can be bad luck. Several mean no internet, or a pause
                        // that MusicBrainz wants, so asking on and on would not help.
                        if (++failures == MAX_FAILURES) {
                            onError(e)
                            message = "MusicBrainz does not answer. Check the internet and try again later."
                            break
                        }
                        delay(FAILURE_PAUSE_MS)
                    }
                }
                if (message == null) message = "MusicBrainz knew $found of ${unsure.size} songs."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                message = "The check stopped because of an error."
            } finally {
                _state.update { it.copy(lookup = null, message = message) }
            }
        }
    }

    fun stopLookup() {
        lookupJob?.cancel()
    }

    /** The unsure names as text for an AI chat, with the ids in the order of the numbers. */
    fun questions(): Pair<String, List<Long>> {
        val unsure = _state.value.rows.filter { !it.sure }
        val names = unsure.map { row ->
            // The file name often says more than the title does.
            listOfNotNull(row.oldArtist, row.oldTitle).joinToString(" - ") +
                (row.fileName?.let { " [$it]" } ?: "")
        }
        return questionText(names) to unsure.map { it.id }
    }

    /** Fills in the answer to [questions]. Returns how many songs got a name. */
    fun takeAnswer(text: String, ids: List<Long>): Int {
        val names = readAnswer(text, ids.size)
        // Not ticked: an AI can invent a name, so the user should look at them first.
        for ((number, name) in names) {
            change(ids[number - 1]) { it.copy(artist = name.first, title = name.second, ticked = false) }
        }
        return names.size
    }

    /** A mass rename, or the undo of the last one. */
    private class Change(val verb: String, val run: suspend (withFiles: Boolean) -> RenameResult)

    /**
     * Starts renaming the chosen songs, or taking back the last rename. When Android has to be
     * asked first, its question is returned: show it, and give the answer to [answered]. From
     * here on the review is busy, so no second change can start before the answer comes.
     */
    suspend fun begin(undo: Boolean): IntentSender? {
        if (_state.value.busy) return null
        val names = _state.value.chosen.map { NewName(it.id, it.title, it.artist) }
        if (!undo && names.isEmpty()) return null
        _state.update { it.copy(renaming = true, message = null) }
        waiting = if (undo) Change("Changed back") { renamer.undo(it) }
        else Change("Renamed") { renamer.rename(names, it) }
        val question = try {
            renamer.permissionFor(if (undo) renamer.undoable() else names.map { it.trackId })
        } catch (e: CancellationException) {
            // The screen was closed or turned before the question could be shown.
            giveUp(message = null)
            throw e
        } catch (e: Exception) {
            // Renaming only inside Pulse now would silently leave the files as they are.
            onError(e)
            giveUp("Nothing was changed, because Android did not answer.")
            return null
        }
        if (question == null) work(withFiles = false)
        return question
    }

    /** The user's answer to Android's question from [begin]. */
    fun answered(allowed: Boolean) = when {
        !allowed -> giveUp("Nothing was changed, because Android did not allow it.")
        // Android closed Pulse while the question was open, so the names are gone.
        waiting == null -> giveUp("Nothing was changed, because Pulse was restarted. Please try again.")
        else -> work(withFiles = true)
    }

    private fun giveUp(message: String?) {
        waiting = null
        _state.update { it.copy(renaming = false, message = message) }
    }

    /** Runs the [waiting] change and then looks at the names again. */
    private fun work(withFiles: Boolean) {
        val (verb, change) = waiting?.let { it.verb to it.run } ?: return
        waiting = null
        scope.launch {
            val message = try {
                val result = change(withFiles)
                "$verb ${result.songs} songs and ${result.filesRenamed} files." +
                    if (result.filesFailed == 0) "" else {
                        " ${result.filesFailed} files kept their name; see the error log."
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                "Something went wrong: ${e.message}"
            } finally {
                _state.update { it.copy(renaming = false) }
            }
            reload(message)
        }
    }

    private companion object {
        const val MAX_FAILURES = 3
        const val FAILURE_PAUSE_MS = 5_000L
    }
}
