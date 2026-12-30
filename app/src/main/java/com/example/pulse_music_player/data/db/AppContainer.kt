package com.example.pulse_music_player

import com.example.pulse_music_player.playback.EventConductor
import android.content.Context
import com.example.pulse_music_player.data.backup.BackupRepository
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.files.FileChanges
import com.example.pulse_music_player.data.files.FolderStore
import com.example.pulse_music_player.data.files.SongMover
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.mix.EventMixState
import com.example.pulse_music_player.data.mix.EventMixer
import com.example.pulse_music_player.data.mix.MixState
import com.example.pulse_music_player.data.mix.TestMixer
import com.example.pulse_music_player.data.names.MusicBrainz
import com.example.pulse_music_player.data.names.NameReview
import com.example.pulse_music_player.data.names.RenameLog
import com.example.pulse_music_player.data.names.SongRenamer
import com.example.pulse_music_player.data.repo.EventMusicLoader
import com.example.pulse_music_player.data.repo.EventRepository
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.data.repo.PlaylistRepository
import com.example.pulse_music_player.data.repo.RelativeGraphStore
import com.example.pulse_music_player.data.repo.TagRepository
import com.example.pulse_music_player.data.scan.MediaScanner
import com.example.pulse_music_player.diagnostics.ErrorLog
import com.example.pulse_music_player.playback.PlayerController
import kotlinx.coroutines.flow.first

/** Hand-written dependency holder (no Hilt). Repositories get added here in later sessions. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val errorLog: ErrorLog by lazy { ErrorLog(appContext) }

    val database: PulseDatabase by lazy { PulseDatabase.build(appContext) }

    val trackDao get() = database.trackDao()
    val tagDao get() = database.tagDao()
    val playlistDao get() = database.playlistDao()
    val eventDao get() = database.eventDao()

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(database, MediaScanner(appContext.contentResolver)) { songGraphs.start() }
    }

    val songGraphs: SongGraphs by lazy {
        SongGraphs(
            appContext, database,
            waitForTurn = {
                testMixer.state.first { it !is MixState.Checking && it !is MixState.Mixing }
                eventMixer.state.first { it !is EventMixState.Working }
            },
            onError = errorLog::record
        )
    }

    private val appVersion: String by lazy {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "?"
    }

    val backupRepository: BackupRepository by lazy {
        BackupRepository(
            database, MediaScanner(appContext.contentResolver), appContext.contentResolver,
            appVersion, errorLog::record
        )
    }

    val testMixer: TestMixer by lazy { TestMixer(appContext, errorLog::record) }

    val eventMixer: EventMixer by lazy { EventMixer(appContext, errorLog::record) }

    val songRenamer: SongRenamer by lazy {
        SongRenamer(
            database, libraryRepository, appContext.contentResolver,
            RenameLog(appContext.filesDir.resolve("old-names.json")), errorLog::record
        )
    }

    val songMover: SongMover by lazy {
        SongMover(
            appContext, database, libraryRepository,
            FolderStore(appContext.filesDir.resolve("folders.json")), errorLog::record
        )
    }

    val fileChanges: FileChanges by lazy { FileChanges(songMover, errorLog::record) }

    val nameReview: NameReview by lazy {
        NameReview(songRenamer, libraryRepository, trackDao, MusicBrainz(appVersion), errorLog::record)
    }

    val tagRepository: TagRepository by lazy { TagRepository(database) }

    val playlistRepository: PlaylistRepository by lazy { PlaylistRepository(database) }

    val eventRepository: EventRepository by lazy {
        EventRepository(database, RelativeGraphStore(appContext))
    }

    val eventMusic: EventMusicLoader by lazy {
        EventMusicLoader(database, eventRepository, playlistRepository)
    }

    val playerController: PlayerController by lazy { PlayerController(appContext) }

    val eventConductor: EventConductor by lazy { EventConductor(playerController) }
}
