package com.example.pulse_music_player.data.repo

import androidx.room.withTransaction
import com.example.pulse_music_player.data.db.EnergySource
import com.example.pulse_music_player.data.db.PulseDatabase
import com.example.pulse_music_player.data.db.Tag
import com.example.pulse_music_player.data.db.TrackTag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What the track sheet can change. Title, artist and album always come from the file. */
data class TrackEdit(
    val energy: Int?,
    val energySource: EnergySource,
    val bpm: Int?,
    val genre: String?
)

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
                    genre = edit.genre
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
