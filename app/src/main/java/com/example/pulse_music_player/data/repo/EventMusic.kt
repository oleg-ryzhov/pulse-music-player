package com.example.pulse_music_player.data.repo

import com.example.pulse_music_player.data.db.PlanItem
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.graph.toMeasures
import com.example.pulse_music_player.engine.Candidate
import com.example.pulse_music_player.engine.PivotAim
import com.example.pulse_music_player.engine.PlanRequest
import com.example.pulse_music_player.engine.PlanRow
import com.example.pulse_music_player.engine.PlanWarning
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.SongShape
import com.example.pulse_music_player.engine.checkPlan
import com.example.pulse_music_player.engine.effectiveEnergy
import com.example.pulse_music_player.engine.planEvent
import com.example.pulse_music_player.engine.planStillFits
import com.example.pulse_music_player.engine.relativeCurve
import com.example.pulse_music_player.engine.songShape
import com.example.pulse_music_player.engine.usualEnergies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Energies this close count as equal, so Regenerate has something to choose between. */
private const val TIE_TOLERANCE = 5

/** How long two songs play together when one ends and the next begins. */
const val SONG_OVERLAP_MS = 6_000L

/** An event with the songs it can use and all that is known about their sound. */
class EventMusic(
    val details: EventDetails,
    val tracks: Map<Long, Track>,
    val shapes: Map<Long, SongShape>
) {
    private val pivot = details.pivot
    private val length = details.event.durationMs

    /**
     * Placed songs of an event that was made shorter may lie behind its end, and others may
     * have been taken out of the playlist. They count again when that is undone.
     */
    private val placed = details.placed.filter { it.atMs < length && it.trackId in tracks }

    private val candidates = tracks.values.associate { track ->
        // A place chosen for this event only counts more than the song's own moment.
        val chosen = pivot?.dropOffsetMs?.takeIf { track.id == pivot.dropTrackId }
        track.id to Candidate(
            track.id, track.artist, track.energy, track.durationMs,
            chosen ?: track.dropOffsetMs, shapes[track.id]
        )
    }

    /** The energies of the playlist, or null when the graph is not relative. */
    private val usual = details.relative?.let { usualEnergies(candidates.values) }

    /** The curve the plan follows. The drawn one, unless the graph is relative. */
    private val curve =
        if (usual == null) details.curve else relativeCurve(details.curve, details.relative!!, usual)

    /** Among songs that are much alike, a small difference in energy already counts. */
    private val tolerance =
        if (usual == null) TIE_TOLERANCE
        else (TIE_TOLERANCE * (usual.high - usual.low) / 100).coerceAtLeast(1)

    /** Songs without a graph are planned by their one energy value only. */
    val unmeasured: Int = tracks.size - shapes.size

    /** The plan in the database. Empty when there is none, or when it cannot be played now. */
    val storedPlan: List<PlannedTrack> = run {
        val plan = details.plan.mapNotNull { item ->
            candidates[item.trackId]?.let {
                PlannedTrack(
                    item.trackId, item.startOffsetMs, item.durationMs, it.effectiveEnergy,
                    item.songStartMs, item.overlapMs
                )
            }
        }
        plan.takeIf {
            planStillFits(
                details.plan.map { it.trackId }, rows(plan), tracks.keys,
                plan.firstOrNull()?.overlapMs ?: 0
            )
        }.orEmpty()
    }

    /** A plan for the whole event, or for the rest of it from [fromMs]. Can take a while. */
    suspend fun plan(
        seed: Int,
        fromMs: Long = 0,
        used: Set<Long> = emptySet(),
        lastTrackId: Long? = null,
        pivotAtMs: Long? = pivot?.atOffsetMs,
        pivotTrackId: Long? = pivot?.dropTrackId
    ): List<PlannedTrack> = withContext(Dispatchers.Default) {
        planEvent(
            PlanRequest(
                candidates.values.toList(), curve, length, seed,
                pivotAtMs?.let { PivotAim(it, pivotTrackId) }, placed, tolerance,
                SONG_OVERLAP_MS, fromMs, used, tracks[lastTrackId]?.artist
            )
        ).tracks
    }

    fun warnings(plan: List<PlannedTrack>): List<PlanWarning> =
        checkPlan(rows(plan), length, pivot?.atOffsetMs, placed)

    private fun rows(plan: List<PlannedTrack>) = plan.mapIndexed { index, item ->
        val song = candidates[item.trackId]
        PlanRow(
            song?.artist, item.startOffsetMs, item.durationMs, item.trackId, item.songStartMs,
            plan.getOrNull(index + 1)?.overlapMs ?: 0, song?.momentMs,
            song?.shape?.endMs ?: song?.durationMs
        )
    }
}

/** Reads events together with the music they can use. */
class EventMusicLoader(
    private val database: PulseDatabase,
    private val events: EventRepository,
    private val playlists: PlaylistRepository
) {
    /** Null when the event is gone or has no playlist. */
    suspend fun load(eventId: Long): EventMusic? = withContext(Dispatchers.Default) {
        val details = events.load(eventId) ?: return@withContext null
        val poolId = details.event.poolPlaylistId ?: return@withContext null
        val tracks = playlists.entries(poolId).first().map { it.track }.associateBy { it.id }
        val shapes = HashMap<Long, SongShape>()
        for (graph in database.trackGraphDao().getAll()) {
            val track = tracks[graph.trackId] ?: continue
            songShape(graph.toMeasures(), track.energy, track.durationMs)?.let { shapes[track.id] = it }
        }
        EventMusic(details, tracks, shapes)
    }
}

/** For storing a plan. */
fun PlannedTrack.toPlanItem(eventId: Long) = PlanItem(
    eventId = eventId, trackId = trackId, startOffsetMs = startOffsetMs, durationMs = durationMs,
    songStartMs = songStartMs, overlapMs = overlapMs
)
