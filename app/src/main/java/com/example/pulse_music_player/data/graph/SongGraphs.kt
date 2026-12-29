package com.example.pulse_music_player.data.graph

import android.content.Context
import android.media.MediaCodec
import android.net.Uri
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.audio.AutoVolumeStore
import com.example.pulse_music_player.audio.MeasuredSong
import com.example.pulse_music_player.audio.SongMeter
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.db.TrackGraph
import com.example.pulse_music_player.engine.graph.ANALYSIS_VERSION
import com.example.pulse_music_player.engine.graph.GRAPH_STEP_MS
import com.example.pulse_music_player.engine.graph.SongMeasures
import com.example.pulse_music_player.engine.graph.suggestMomentMs
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WORK = "song-graphs"

/** Songs measured at the same time. More would slow the phone down. */
private const val AT_ONCE = 2

/** Before a song that failed is tried once more. The phone's decoders may have been busy. */
private const val RETRY_MS = 3_000L

/** How much of the library has been measured. */
data class GraphProgress(
    val songs: Int,
    /** Includes the [unreadable] ones. */
    val measured: Int,
    val unreadable: Int,
    val working: Boolean
)

/** The stored graph in the form the energy formula uses. */
fun TrackGraph.toMeasures() = SongMeasures(stepMs, loudness, brightness, activity)

/**
 * Measures the whole library in the background. Every finished song is saved at once, so
 * after a stop the work goes on with the next song.
 */
class SongGraphs(
    context: Context,
    private val database: PulseDatabase,
    /** Returns when nothing more urgent needs the processor, such as making a mix. */
    private val waitForTurn: suspend () -> Unit = {},
    private val onError: (Throwable) -> Unit
) {
    private val appContext = context.applicationContext
    private val dao = database.trackGraphDao()
    private val meter = SongMeter(appContext)
    private val volumes = AutoVolumeStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Not needed until a song has to be measured or the progress is shown.
    private val work by lazy { WorkManager.getInstance(appContext) }

    /** Built on first use, like [work]. */
    val progress: Flow<GraphProgress> by lazy {
        combine(
            dao.observeCounts(ANALYSIS_VERSION),
            work.getWorkInfosForUniqueWorkFlow(WORK)
                .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
                .distinctUntilChanged()
        ) { counts, working ->
            GraphProgress(counts.songs, counts.measured, counts.unreadable, working)
        }
    }

    /** Null until the song is measured. It has no steps when the song could not be read. */
    fun graph(trackId: Long): Flow<TrackGraph?> = dao.observe(trackId)

    /** Measures what is missing. Does nothing while that is already happening. */
    fun start() {
        scope.launch {
            try {
                refreshMoments()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
        enqueue(ExistingWorkPolicy.KEEP)
    }

    /**
     * Suggests the big moments again from the stored graphs, because a new version of Pulse
     * may choose better ones. Moments that the user chose or removed are left alone.
     */
    internal suspend fun refreshMoments() {
        for (graph in dao.getAll()) {
            val best = suggestMomentMs(graph.toMeasures())
            database.withTransaction {
                val track = database.trackDao().getById(graph.trackId) ?: return@withTransaction
                val moment = best?.takeIf { it < track.durationMs }
                if (!track.momentByUser && track.dropOffsetMs != moment) {
                    database.trackDao().update(track.copy(dropOffsetMs = moment))
                }
            }
        }
    }

    /** For a tap on the button: does not wait for the system, and tries unreadable songs again. */
    fun startNow() {
        scope.launch {
            dao.deleteUnreadable()
            enqueue(ExistingWorkPolicy.REPLACE)
        }
    }

    private fun enqueue(policy: ExistingWorkPolicy) {
        scope.launch {
            if (dao.missing(ANALYSIS_VERSION, System.currentTimeMillis()).isEmpty()) return@launch
            val request = OneTimeWorkRequestBuilder<SongGraphWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                .build()
            work.enqueueUniqueWork(WORK, policy, request)
        }
    }

    /** Returns when every song that can be opened is measured. */
    internal suspend fun measureMissing() = coroutineScope {
        // Being measured now, or impossible to open in this run.
        val taken = HashSet<Long>()

        // Asked again for every song, so the songs of a new event come first at once.
        suspend fun next(): Track? {
            val waiting = dao.missing(ANALYSIS_VERSION, System.currentTimeMillis())
            val id = synchronized(taken) { waiting.firstOrNull(taken::add) } ?: return null
            // Null when it was deleted a moment ago. The next song is asked for then.
            return database.trackDao().getById(id) ?: next()
        }

        repeat(AT_ONCE) {
            launch {
                while (true) {
                    waitForTurn()
                    val track = next() ?: break
                    // A rescan may ask for this song again while the others are measured.
                    if (measure(track)) synchronized(taken) { taken.remove(track.id) }
                }
            }
        }
    }

    /** False when the song cannot be measured now. It is tried again in another run. */
    private suspend fun measure(track: Track): Boolean {
        val uri = track.uri.toUri()
        try {
            withContext(Dispatchers.IO) {
                appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.close()
            } ?: return false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }

        val song = try {
            measureTwice(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
            if (e is MediaCodec.CodecException && e.isBusy()) return false
            null
        }
        // An empty graph marks a song that cannot be read, so it is not tried forever.
        val measures = song?.measures
            ?: SongMeasures(GRAPH_STEP_MS, ByteArray(0), ByteArray(0), ByteArray(0))
        save(track, measures)
        song?.loudnessDb?.let { volumes.saveLoudness(track.mediaStoreId.toString(), it) }
        return true
    }

    private suspend fun measureTwice(uri: Uri): MeasuredSong = try {
        meter.measure(uri)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        delay(RETRY_MS)
        meter.measure(uri)
    }

    private fun MediaCodec.CodecException.isBusy() = isTransient ||
        errorCode == MediaCodec.CodecException.ERROR_INSUFFICIENT_RESOURCE ||
        errorCode == MediaCodec.CodecException.ERROR_RECLAIMED

    private suspend fun save(measured: Track, measures: SongMeasures) {
        // The phone's own idea of the length can be shorter, or missing.
        val moment = suggestMomentMs(measures)?.takeIf { it < measured.durationMs }
        database.withTransaction {
            // Read again: the user or a rescan may have changed the song since.
            val track = database.trackDao().getById(measured.id) ?: return@withTransaction
            if (track.durationMs != measured.durationMs) return@withTransaction
            dao.save(
                TrackGraph(
                    track.id, ANALYSIS_VERSION, measures.stepMs,
                    measures.loudness, measures.brightness, measures.activity
                )
            )
            if (!track.momentByUser && track.dropOffsetMs != moment) {
                database.trackDao().update(track.copy(dropOffsetMs = moment))
            }
        }
    }
}

/** Lets the system run the measuring, also when the app is closed. */
class SongGraphWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        (applicationContext as PulseApp).container.songGraphs.measureMissing()
        return Result.success()
    }
}
