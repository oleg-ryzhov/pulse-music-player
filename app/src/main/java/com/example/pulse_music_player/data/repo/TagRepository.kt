package com.example.pulse_music_player.data.repo

import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Tag
import com.example.pulse_music_player.data.db.TrackTag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What the track sheet can change. */
data class TrackEdit(
    val energy: Int?,
    val energySource: EnergySource,
    val bpm: Int?,
    val genre: String?,
    /** Null leaves the big moment as it is, also when the analysis finds one meanwhile. */
    val moment: MomentEdit? = null,
    /** Null leaves the names as they are. */
    val name: NameEdit? = null
)

/** Names that replace the ones in the file. Null means: use the file's own name again. */
data class NameEdit(val title: String?, val artist: String?)

/** [ms] is where the big moment begins, or null for a song without one. */
data class MomentEdit(val ms: Long?, val byUser: Boolean)

/** Reads and changes what the user can edit about a song: its details and tags. */
class TagRepository(private val database: PulseDatabase) {
    private val trackDao = database.trackDao()
    private val tagDao = database.tagDao()

    /** Every tag that exists, for suggestions. */
    val allTags: Flow<List<Tag>> = tagDao.observeAll()

    /** Track id to tag names. Tracks without tags are not in the map. */
    val tagsByTrack: Flow<Map<Long, Set<String>>> =
        tagDao.observeTrackTagNames().map { rows ->
            rows.groupBy({ it.trackId }, { it.name }).mapValues { it.value.toSet() }
        }

    suspend fun tagsFor(trackId: Long): List<Tag> = tagDao.tagsForTrack(trackId)

    /** Adds tags to every track and removes none. Returns how many tracks got a new tag. */
    suspend fun addTags(trackIds: List<Long>, tagNames: Collection<String>): Int =
        withContext(NonCancellable) {
            database.withTransaction {
                val wanted = tagNames.mapNotNull(::normalizeTag).toSet()
                var changed = 0
                for (trackId in trackIds) {
                    if (trackDao.getById(trackId) == null) continue
                    val has = tagDao.tagsForTrack(trackId).mapTo(HashSet()) { it.name }
                    val missing = wanted - has
                    for (name in missing) {
                        tagDao.insert(Tag(name = name))
                        val tag = tagDao.getByName(name) ?: continue
                        tagDao.addToTrack(TrackTag(trackId, tag.id))
                    }
                    if (missing.isNotEmpty()) changed++
                }
                changed
            }
        }

    /** Puts one tag on a track or takes it off, leaving its other tags. */
    suspend fun setTag(trackId: Long, tagName: String, on: Boolean) {
        if (on) {
            addTags(listOf(trackId), listOf(tagName))
            return
        }
        val name = normalizeTag(tagName) ?: return
        withContext(NonCancellable) {
            database.withTransaction {
                val tag = tagDao.getByName(name) ?: return@withTransaction
                tagDao.removeFromTrack(TrackTag(trackId, tag.id))
                tagDao.deleteUnused()
            }
        }
    }

    /**
     * Saves the edit and the track's tag set together. The track row is read again here,
     * so a rescan that ran while the sheet was open is not overwritten.
     */
    suspend fun save(trackId: Long, edit: TrackEdit, tagNames: Collection<String>) {
        database.withTransaction {
            val track = trackDao.getById(trackId) ?: return@withTransaction
            trackDao.update(
                track.copy(
                    energy = edit.energy?.coerceIn(0, 100),
                    energySource = edit.energySource,
                    bpm = edit.bpm,
                    genre = edit.genre,
                    dropOffsetMs = if (edit.moment != null) edit.moment.ms else track.dropOffsetMs,
                    momentByUser = edit.moment?.byUser ?: track.momentByUser,
                    customTitle = if (edit.name != null) edit.name.title else track.customTitle,
                    customArtist = if (edit.name != null) edit.name.artist else track.customArtist
                )
            )

            val wanted = tagNames.mapNotNull(::normalizeTag).toSet()
            val current = tagDao.tagsForTrack(trackId)
            val currentNames = current.mapTo(HashSet()) { it.name }

            for (tag in current) {
                if (tag.name !in wanted) tagDao.removeFromTrack(TrackTag(trackId, tag.id))
            }
            for (name in wanted - currentNames) {
                tagDao.insert(Tag(name = name)) // Ignored when the tag already exists.
                val tag = tagDao.getByName(name) ?: continue
                tagDao.addToTrack(TrackTag(trackId, tag.id))
            }
            tagDao.deleteUnused()
        }
    }
}
