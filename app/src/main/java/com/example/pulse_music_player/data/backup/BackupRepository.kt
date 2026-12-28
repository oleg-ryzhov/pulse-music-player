package com.example.pulse_music_player.data.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.CurvePoint
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PlacedSong
import com.example.pulse_music_player.data.db.Playlist
import com.example.pulse_music_player.data.db.PlaylistItem
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Tag
import com.example.pulse_music_player.data.db.TrackTag
import com.example.pulse_music_player.data.db.VolumePoint
import com.example.pulse_music_player.data.repo.EnergyPoint
import com.example.pulse_music_player.data.repo.cleanEventName
import com.example.pulse_music_player.data.repo.defaultCurve
import com.example.pulse_music_player.data.repo.isValidDuration
import com.example.pulse_music_player.data.repo.isValidPivot
import com.example.pulse_music_player.data.repo.normalizeTag
import com.example.pulse_music_player.data.repo.tidyCurve
import com.example.pulse_music_player.data.scan.FileDetails
import com.example.pulse_music_player.data.scan.MediaScanner
import java.io.ByteArrayOutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a restore will do, or did. */
data class RestoreSummary(
    val exportedAt: Long,
    val songsFound: Int,
    /** Titles, so the user can look for them. */
    val songsMissing: List<String>,
    val songsUnclear: List<String>,
    /** Songs that get energy, tags or other details back. */
    val songsChanged: Int,
    val playlistsAdded: List<String>,
    val playlistsKept: Int,
    val playlistsSkipped: List<String>,
    val eventsAdded: List<String>,
    val eventsKept: Int,
    /** Playlists that were here with songs missing, and get them back. */
    val playlistsExtended: List<String> = emptyList(),
    /** Playlists in the file that will still lack songs, because those are not on the phone. */
    val playlistsIncomplete: List<String> = emptyList(),
    /** Events that get their playlist or Pivot song back. */
    val eventsCompleted: List<String> = emptyList(),
    /** Events whose playlist cannot come back yet. */
    val eventsWithoutPlaylist: List<String> = emptyList()
) {
    val changesNothing: Boolean
        get() = songsChanged == 0 && playlistsAdded.isEmpty() && playlistsExtended.isEmpty() &&
            eventsAdded.isEmpty() && eventsCompleted.isEmpty()
}

enum class BackupProblem {
    /** The music permission is missing, or the media library did not answer. */
    NO_MUSIC_ACCESS,
    EMPTY_LIBRARY,
    CANNOT_WRITE,

    /** The file was written, but reading it back gave something else. */
    NOT_VERIFIED,
    CANNOT_READ,
    NOT_A_BACKUP,
    TOO_NEW,
    FAILED
}

sealed interface BackupState {
    data object Idle : BackupState
    data object Exporting : BackupState
    data class Exported(val songs: Int, val playlists: Int, val events: Int) : BackupState
    data object Reading : BackupState

    /** Waiting for [BackupRepository.confirmRestore]. Nothing has changed yet. */
    data class Preview(val summary: RestoreSummary, internal val backup: Backup) : BackupState
    data object Restoring : BackupState
    data class Restored(val summary: RestoreSummary) : BackupState
    data class Failed(val problem: BackupProblem) : BackupState
}

/** Far more than a large library needs. */
private const val MAX_FILE_BYTES = 30 * 1024 * 1024

/** Exports the library's data to a file and merges it back. Never touches music files. */
class BackupRepository(
    private val database: PulseDatabase,
    private val scanner: MediaScanner,
    private val resolver: ContentResolver,
    private val appVersion: String,
    /** Keeps the technical reason for the error log; the screen shows a plain one. */
    private val onError: (Throwable) -> Unit = {}
) {
    // Lives as long as the app, so leaving the screen does not stop a restore halfway.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    // Only the newest request may report. A cancelled one can still be stuck in a storage app.
    private var request = 0
    private var job: Job? = null

    private class Problem(val reason: BackupProblem, cause: Throwable? = null) :
        Exception(reason.name, cause)

    private val busy: Boolean
        get() = when (_state.value) {
            BackupState.Exporting, BackupState.Reading, BackupState.Restoring -> true
            else -> false
        }

    /** Writes everything to [target], then reads it back to be sure it can be restored. */
    fun export(target: Uri) = run(BackupState.Exporting) {
        val backup = collect()
        val text = writeBackup(backup)
        attempt(BackupProblem.CANNOT_WRITE) {
            // "wt" empties the file first, in case a longer one is being replaced.
            val stream = resolver.openOutputStream(target, "wt") ?: throw Problem(BackupProblem.CANNOT_WRITE)
            stream.use { it.write(text.toByteArray()) }
        }
        val written = attempt(BackupProblem.NOT_VERIFIED) { readText(target) }
        if (readBackup(written) != ReadResult.Ok(backup)) throw Problem(BackupProblem.NOT_VERIFIED)
        BackupState.Exported(backup.tracks.size, backup.playlists.size, backup.events.size)
    }

    /** Reads a file and works out what restoring it would do. Changes nothing. */
    fun openFile(source: Uri) = run(BackupState.Reading) {
        val text = attempt(BackupProblem.CANNOT_READ) { readText(source) }
        val backup = when (val result = readBackup(text)) {
            is ReadResult.Ok -> result.backup
            ReadResult.TooNew -> throw Problem(BackupProblem.TOO_NEW)
            ReadResult.Unreadable -> throw Problem(BackupProblem.NOT_A_BACKUP)
        }
        BackupState.Preview(merge(backup, apply = false), backup)
    }

    fun confirmRestore() {
        val preview = _state.value as? BackupState.Preview ?: return
        run(BackupState.Restoring) { BackupState.Restored(merge(preview.backup, apply = true)) }
    }

    /** Closes a result, or turns down a preview. */
    fun dismiss() {
        if (!busy) _state.value = BackupState.Idle
    }

    /** Gives up on a file that does not load or save. A restore is not interrupted. */
    fun cancel() {
        if (_state.value != BackupState.Exporting && _state.value != BackupState.Reading) return
        request++
        job?.cancel()
        _state.value = BackupState.Idle
    }

    /** Call everything here from the main thread. A second request while one runs is ignored. */
    private fun run(working: BackupState, action: suspend () -> BackupState) {
        if (busy) return
        _state.value = working
        val number = ++request
        job = scope.launch {
            val result = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Problem) {
                onError(e)
                BackupState.Failed(e.reason)
            } catch (e: Exception) {
                onError(e)
                BackupState.Failed(BackupProblem.FAILED)
            }
            withContext(Dispatchers.Main) { if (number == request) _state.value = result }
        }
    }

    private inline fun <T> attempt(reason: BackupProblem, action: () -> T): T = try {
        action()
    } catch (e: Problem) {
        throw e
    } catch (e: Exception) {
        // Storage apps throw many kinds of errors here, not only IOException.
        throw Problem(reason, e)
    }

    private fun readText(source: Uri): String {
        val stream = resolver.openInputStream(source) ?: throw Problem(BackupProblem.CANNOT_READ)
        // The picker offers every file, so a video chosen by mistake must not fill the memory.
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        stream.use {
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
                if (out.size() > MAX_FILE_BYTES) throw Problem(BackupProblem.NOT_A_BACKUP)
            }
        }
        return out.toByteArray().decodeToString()
    }

    private fun files(): Map<Long, FileDetails> =
        attempt(BackupProblem.NO_MUSIC_ACCESS) { scanner.fileDetails() }

    private suspend fun collect(): Backup {
        val files = files()
        return database.withTransaction {
            val tracks = database.trackDao().getAll()
            // Without file names the export could not be matched to the music later.
            if (tracks.isNotEmpty() && files.isEmpty()) throw Problem(BackupProblem.NO_MUSIC_ACCESS)
            val place = tracks.withIndex().associate { (index, track) -> track.id to index }
            val tags = database.tagDao().allTrackTagNames().groupBy({ it.trackId }, { it.name })
            val playlists = database.playlistDao().getAll()
            val playlistPlace = playlists.withIndex().associate { (index, it) -> it.id to index }
            val items = database.playlistDao().allItems().groupBy { it.playlistId }
            val eventDao = database.eventDao()

            Backup(
                appVersion = appVersion,
                exportedAt = System.currentTimeMillis(),
                tracks = tracks.map { track ->
                    val file = files[track.mediaStoreId]
                    BackupTrack(
                        fileName = file?.fileName?.withoutHalfCharacters(),
                        folder = file?.folder?.withoutHalfCharacters(),
                        sizeBytes = file?.sizeBytes,
                        durationMs = track.durationMs,
                        mediaStoreId = track.mediaStoreId,
                        title = track.fileTitle.withoutHalfCharacters(),
                        artist = track.fileArtist?.withoutHalfCharacters(),
                        album = track.album?.withoutHalfCharacters(),
                        genre = track.genre?.withoutHalfCharacters(),
                        year = track.year,
                        energy = track.energy,
                        energySource = track.energySource,
                        bpm = track.bpm,
                        momentMs = track.dropOffsetMs,
                        tags = tags[track.id].orEmpty().map { it.withoutHalfCharacters() },
                        customTitle = track.customTitle?.withoutHalfCharacters(),
                        customArtist = track.customArtist?.withoutHalfCharacters(),
                        momentByUser = track.momentByUser
                    )
                },
                playlists = playlists.map { playlist ->
                    BackupPlaylist(
                        name = playlist.name.withoutHalfCharacters(),
                        createdAt = playlist.createdAt,
                        songs = items[playlist.id].orEmpty().map { place.getValue(it.trackId) }
                    )
                },
                events = eventDao.getAll().map { event ->
                    BackupEvent(
                        name = event.name.withoutHalfCharacters(),
                        startAt = event.startAt,
                        durationMs = event.durationMs,
                        createdAt = event.createdAt,
                        playlist = event.poolPlaylistId?.let { playlistPlace[it] },
                        curve = eventDao.curvePoints(event.id).map { EnergyPoint(it.offsetMs, it.energy) },
                        pivot = eventDao.pivotFor(event.id)?.let {
                            BackupPivot(
                                it.atOffsetMs, it.buildUpMs, it.style,
                                it.dropTrackId?.let(place::get), it.dropOffsetMs
                            )
                        },
                        placed = eventDao.placedSongs(event.id).map {
                            BackupPlacedSong(place.getValue(it.trackId), it.atOffsetMs)
                        },
                        volume = eventDao.volumePoints(event.id).map {
                            BackupVolumePoint(it.offsetMs, it.gainDb)
                        }
                    )
                }
            )
        }
    }

    /**
     * Works out the merge from the library as it is now and, with [apply], saves it. All of it
     * is one transaction, so a failure leaves everything as it was.
     */
    private suspend fun merge(backup: Backup, apply: Boolean): RestoreSummary {
        val files = files()
        return database.withTransaction {
            val trackDao = database.trackDao()
            val tagDao = database.tagDao()
            val playlistDao = database.playlistDao()
            val eventDao = database.eventDao()

            val tracks = trackDao.getAll().associateBy { it.id }
            if (tracks.isEmpty()) throw Problem(BackupProblem.EMPTY_LIBRARY)
            // Without the permission Android answers with an empty list, not an error.
            if (files.isEmpty()) throw Problem(BackupProblem.NO_MUSIC_ACCESS)
            val matches = matchSongs(backup.tracks, tracks.values.map { track ->
                val file = files[track.mediaStoreId]
                LibrarySong(
                    track.id, track.mediaStoreId, file?.fileName, file?.folder, file?.sizeBytes,
                    track.durationMs, track.fileTitle, track.fileArtist
                )
            })

            val tagsNow = tagDao.allTrackTagNames().groupBy({ it.trackId }, { it.name })
            var songsChanged = 0
            for ((index, trackId) in matches.found) {
                val saved = backup.tracks[index]
                val track = tracks.getValue(trackId)
                val merged = mergeTrack(track, saved, files[track.mediaStoreId]?.genre)
                val newTags = saved.tags.mapNotNull(::normalizeTag).toSet() - tagsNow[trackId].orEmpty().toSet()
                if (merged == track && newTags.isEmpty()) continue
                songsChanged++
                if (!apply) continue
                if (merged != track) trackDao.update(merged)
                for (name in newTags) {
                    tagDao.insert(Tag(name = name)) // Ignored when the tag already exists.
                    tagDao.getByName(name)?.let { tagDao.addToTrack(TrackTag(trackId, it.id)) }
                }
            }

            val items = playlistDao.allItems().groupBy { it.playlistId }
            val steps = planPlaylists(
                backup.playlists,
                playlistDao.getAll().map { playlist ->
                    CurrentPlaylist(
                        playlist.id, playlist.name, items[playlist.id].orEmpty().map { it.trackId },
                        playlist.createdAt
                    )
                },
                matches.found
            )
            val playlistIds = steps.map { step ->
                when (step) {
                    is PlaylistStep.Keep -> step.id
                    PlaylistStep.Skip -> null
                    is PlaylistStep.Extend -> {
                        if (apply) {
                            // The new list holds every song the old one had, in the same order.
                            items[step.id].orEmpty().forEach { playlistDao.deleteItem(it) }
                            fillPlaylist(step.id, step.trackIds)
                        }
                        step.id
                    }
                    is PlaylistStep.Add -> if (!apply) null else {
                        playlistDao.insert(Playlist(name = step.name, createdAt = step.createdAt))
                            .also { fillPlaylist(it, step.trackIds) }
                    }
                }
            }

            val events = backup.events.filter { isValidDuration(it.durationMs) }
            val eventSteps = planEvents(
                events,
                eventDao.getAll().map { event ->
                    val pivot = eventDao.pivotFor(event.id)
                    CurrentEvent(
                        event.id, event.durationMs, event.createdAt,
                        hasPlaylist = event.poolPlaylistId != null,
                        pivot = pivot?.let { CurrentPivot(it.atOffsetMs, it.dropTrackId != null) },
                        placed = eventDao.placedSongs(event.id).map {
                            CurrentPlacedSong(it.trackId, it.atOffsetMs)
                        },
                        hasVolume = eventDao.volumePoints(event.id).isNotEmpty()
                    )
                },
                playlistFound = { steps[it] != PlaylistStep.Skip },
                found = matches.found
            )
            if (apply) {
                events.forEachIndexed { index, event ->
                    val playlistId = event.playlist?.let { playlistIds[it] }
                    when (val step = eventSteps[index]) {
                        EventStep.Keep -> Unit
                        EventStep.Add -> addEvent(event, playlistId, matches.found)
                        is EventStep.Complete -> completeEvent(step, event, playlistId, matches.found)
                    }
                }
            }
            fun eventNames(wanted: (EventStep) -> Boolean) =
                events.filterIndexed { index, _ -> wanted(eventSteps[index]) }.map { it.name }

            fun titles(places: List<Int>) = places.map { place ->
                val track = backup.tracks[place]
                val title = track.customTitle ?: track.title
                (track.customArtist ?: track.artist)?.ifBlank { null }?.let { "$it - $title" } ?: title
            }
            RestoreSummary(
                exportedAt = backup.exportedAt,
                songsFound = matches.found.size,
                songsMissing = titles(matches.missing),
                songsUnclear = titles(matches.unclear),
                songsChanged = songsChanged,
                playlistsAdded = steps.filterIsInstance<PlaylistStep.Add>().map { it.name },
                playlistsKept = steps.count { it is PlaylistStep.Keep },
                playlistsSkipped = backup.playlists.filterIndexed { index, _ ->
                    steps[index] == PlaylistStep.Skip
                }.map { it.name },
                eventsAdded = eventNames { it == EventStep.Add },
                eventsKept = eventSteps.count { it == EventStep.Keep },
                playlistsExtended = steps.filterIsInstance<PlaylistStep.Extend>().map { it.name },
                playlistsIncomplete = backup.playlists.filterIndexed { index, playlist ->
                    steps[index] != PlaylistStep.Skip && playlist.songs.any { it !in matches.found }
                }.map { it.name },
                eventsCompleted = eventNames { it is EventStep.Complete },
                eventsWithoutPlaylist = events.filterIndexed { index, event ->
                    eventSteps[index] == EventStep.Add &&
                        event.playlist != null && steps[event.playlist] == PlaylistStep.Skip
                }.map { it.name }
            )
        }
    }

    private suspend fun fillPlaylist(playlistId: Long, trackIds: List<Long>) {
        trackIds.forEachIndexed { position, trackId ->
            database.playlistDao().insertItem(
                PlaylistItem(playlistId = playlistId, trackId = trackId, position = position)
            )
        }
    }

    private suspend fun addPlacedSongs(eventId: Long, songs: List<CurrentPlacedSong>) {
        database.eventDao().insertPlacedSongs(
            songs.map { PlacedSong(eventId = eventId, trackId = it.trackId, atOffsetMs = it.atOffsetMs) }
        )
    }

    private suspend fun addVolumeGraph(eventId: Long, points: List<BackupVolumePoint>) {
        database.eventDao().insertVolumePoints(
            points.map { VolumePoint(eventId = eventId, offsetMs = it.offsetMs, gainDb = it.gainDb) }
        )
    }

    private suspend fun completeEvent(
        step: EventStep.Complete, saved: BackupEvent, playlistId: Long?, found: Map<Int, Long>
    ) {
        val dao = database.eventDao()
        val event = dao.getById(step.id) ?: return
        if (step.playlist) dao.update(event.copy(poolPlaylistId = playlistId))
        if (step.dropTrack) {
            dao.pivotFor(step.id)?.let {
                dao.savePivot(
                    it.copy(
                        dropTrackId = saved.pivot?.dropTrack?.let(found::get),
                        dropOffsetMs = saved.pivot?.dropOffsetMs
                    )
                )
            }
        }
        addPlacedSongs(step.id, step.placed)
        if (step.volume) addVolumeGraph(step.id, saved.volumeGraph(event.durationMs))
        dao.deletePlan(step.id) // It was made without them.
    }

    private suspend fun addEvent(event: BackupEvent, playlistId: Long?, found: Map<Int, Long>) {
        val dao = database.eventDao()
        val id = dao.insert(
            Event(
                name = cleanEventName(event.name) ?: "Event",
                startAt = event.startAt,
                durationMs = event.durationMs,
                poolPlaylistId = playlistId,
                createdAt = event.createdAt
            )
        )
        val curve = tidyCurve(event.curve, event.durationMs).ifEmpty { defaultCurve(event.durationMs) }
        dao.insertCurvePoints(
            curve.map { CurvePoint(eventId = id, offsetMs = it.offsetMs, energy = it.energy) }
        )
        addPlacedSongs(id, event.placedSongs(found, event.durationMs))
        addVolumeGraph(id, event.volumeGraph(event.durationMs))
        val pivot = event.pivot ?: return
        if (!isValidPivot(pivot.atOffsetMs, pivot.buildUpMs, event.durationMs)) return
        val dropTrackId = pivot.dropTrack?.let { found[it] }
        dao.savePivot(
            Pivot(
                eventId = id,
                atOffsetMs = pivot.atOffsetMs,
                buildUpMs = pivot.buildUpMs,
                style = pivot.style,
                dropTrackId = dropTrackId,
                dropOffsetMs = pivot.dropOffsetMs.takeIf { dropTrackId != null }
            )
        )
    }
}
