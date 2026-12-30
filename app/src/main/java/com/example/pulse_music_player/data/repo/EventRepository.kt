package com.example.pulse_music_player.data.repo

import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.CurvePoint
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.PlacedSong
import com.example.pulse_music_player.data.db.PlanItem
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.engine.Placement
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Everything stored about one event. */
data class EventDetails(
    val event: Event,
    val curve: List<EnergyPoint>,
    val pivot: Pivot?,
    val plan: List<PlanItem>,
    /** Songs the user gave a fixed time. */
    val placed: List<Placement> = emptyList(),
    /** Where a relative graph lands. Null when the curve's numbers count as they are. */
    val relative: EnergyRange? = null
)

/**
 * Event reads and writes. A stored plan is deleted when something it was built from
 * changes (duration, pool, curve, relative graph or Pivot), so an out-of-date plan is never played.
 * Renaming or moving the start time keeps it, because plan times count from the start.
 */
class EventRepository(
    private val database: PulseDatabase,
    /** Only tests go without it. */
    private val relativeGraphs: RelativeGraphStore? = null
) {
    private val dao = database.eventDao()
    private val playlistDao = database.playlistDao()
    private val trackDao = database.trackDao()

    /** Events with a start time come first, earliest first. */
    val events: Flow<List<Event>> = dao.observeAll()

    suspend fun load(eventId: Long): EventDetails? = database.withTransaction {
        val event = dao.getById(eventId) ?: return@withTransaction null
        EventDetails(
            event = event,
            curve = dao.curvePoints(eventId).map { EnergyPoint(it.offsetMs, it.energy) },
            pivot = dao.pivotFor(eventId),
            plan = dao.planItems(eventId),
            placed = dao.placedSongs(eventId).map { Placement(it.trackId, it.atOffsetMs) }
        )
    }?.copy(relative = relativeGraphs?.load(eventId))

    /** Returns the new id, or null when the name or duration is not acceptable. */
    suspend fun create(
        name: String,
        durationMs: Long,
        startAt: Long? = null,
        poolPlaylistId: Long? = null
    ): Long? {
        val clean = cleanEventName(name) ?: return null
        if (!isValidDuration(durationMs)) return null
        return write {
            val id = dao.insert(
                Event(
                    name = clean,
                    startAt = startAt,
                    durationMs = durationMs,
                    poolPlaylistId = existingPool(poolPlaylistId),
                    createdAt = System.currentTimeMillis()
                )
            )
            dao.insertCurvePoints(rows(id, defaultCurve(durationMs)))
            id
        }
    }

    /** Saves name, start time, duration and pool. False when nothing was saved. */
    suspend fun update(event: Event): Boolean {
        val clean = cleanEventName(event.name) ?: return false
        if (!isValidDuration(event.durationMs)) return false
        return write {
            val old = dao.getById(event.id) ?: return@write false
            val new = event.copy(
                name = clean,
                poolPlaylistId = existingPool(event.poolPlaylistId),
                createdAt = old.createdAt
            )
            dao.update(new)
            if (new.durationMs != old.durationMs || new.poolPlaylistId != old.poolPlaylistId) {
                dao.deletePlan(new.id)
            }
            true
        }
    }

    /** The database removes the event's curve, Pivot and plan with it. */
    suspend fun delete(eventId: Long) = withContext(NonCancellable) {
        write { dao.getById(eventId)?.let { dao.delete(it) } }
        relativeGraphs?.save(eventId, null)
        Unit
    }

    /** Null turns the relative graph off. False when it could not be saved. */
    suspend fun saveRelative(eventId: Long, range: EnergyRange?): Boolean =
        withContext(NonCancellable) {
            val store = relativeGraphs ?: return@withContext false
            if (store.load(eventId) == range) return@withContext true
            // The plan goes first, so that an old plan can never stay with the new setting.
            write { dao.deletePlan(eventId) }
            store.save(eventId, range)
        }

    /** Replaces the whole curve. False for an empty curve or a missing event. */
    suspend fun saveCurve(eventId: Long, points: List<EnergyPoint>): Boolean = write {
        val event = dao.getById(eventId) ?: return@write false
        val tidy = tidyCurve(points, event.durationMs)
        if (tidy.isEmpty()) return@write false
        val old = dao.curvePoints(eventId).map { EnergyPoint(it.offsetMs, it.energy) }
        if (tidy != old) {
            dao.deleteCurvePoints(eventId)
            dao.insertCurvePoints(rows(eventId, tidy))
            dao.deletePlan(eventId)
        }
        true
    }

    /** Adds or replaces the event's Pivot. False when it does not fit inside the event. */
    suspend fun savePivot(pivot: Pivot): Boolean = write {
        val event = dao.getById(pivot.eventId) ?: return@write false
        if (!isValidPivot(pivot.atOffsetMs, pivot.buildUpMs, event.durationMs)) {
            return@write false
        }
        // A drop track that has left the library means "choose one automatically".
        val dropTrack = pivot.dropTrackId?.takeIf { trackDao.getById(it) != null }
        val new = pivot.copy(dropTrackId = dropTrack)
        if (new != dao.pivotFor(pivot.eventId)) {
            dao.savePivot(new)
            dao.deletePlan(pivot.eventId)
        }
        true
    }

    suspend fun removePivot(eventId: Long) = write {
        if (dao.pivotFor(eventId) != null) {
            dao.deletePivot(eventId)
            dao.deletePlan(eventId)
        }
    }

    /** Replaces the plan. False if the event or one of the tracks no longer exists. */
    suspend fun savePlan(eventId: Long, items: List<PlanItem>): Boolean = write {
        if (dao.getById(eventId) == null) return@write false
        if (items.any { trackDao.getById(it.trackId) == null }) return@write false
        dao.deletePlan(eventId)
        dao.insertPlanItems(items.map { it.copy(id = 0, eventId = eventId) })
        true
    }

    /**
     * Replaces the songs with a fixed time. The plan stays: keeping a song where it already is
     * changes nothing, and in every other case the caller plans again or a warning is shown.
     */
    suspend fun savePlacedSongs(eventId: Long, songs: List<Placement>): Boolean = write {
        if (dao.getById(eventId) == null) return@write false
        dao.deletePlacedSongs(eventId)
        dao.insertPlacedSongs(
            songs.filter { trackDao.getById(it.trackId) != null }
                .map { PlacedSong(eventId = eventId, trackId = it.trackId, atOffsetMs = it.atMs) }
        )
        true
    }

    suspend fun clearPlan(eventId: Long) = write { dao.deletePlan(eventId) }

    private suspend fun existingPool(playlistId: Long?): Long? =
        playlistId?.takeIf { playlistDao.getById(it) != null }

    private fun rows(eventId: Long, points: List<EnergyPoint>): List<CurvePoint> =
        points.map { CurvePoint(eventId = eventId, offsetMs = it.offsetMs, energy = it.energy) }

    /** One transaction. Once started it finishes, even if the screen that asked is closed. */
    private suspend fun <R> write(block: suspend () -> R): R =
        withContext(NonCancellable) { database.withTransaction { block() } }
}
