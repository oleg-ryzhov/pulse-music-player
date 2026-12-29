package com.example.pulse_music_player.data.mix

import com.example.pulse_music_player.engine.PlannedTrack
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How the player id of a mix begins. Not a number, unlike the ids of songs. */
const val MIX_ID = "mix-"

/**
 * The finished mix of an event: one file, and the plan it was made from. It knows its own
 * titles, so it can be played even after the library or the plan has changed.
 */
data class EventMix(
    val eventId: Long,
    val name: String,
    val file: File,
    val lengthMs: Long,
    val pivotAtMs: Long?,
    val plan: List<PlannedTrack>,
    val titles: Map<Long, String>
) {
    /** The id in the player. The saved queue and Auto volume leave a mix alone because of it. */
    val mediaId get() = MIX_ID + eventId

    /** False when the mix is out of date. The energy is not heard, so it does not count. */
    fun isMadeFrom(other: List<PlannedTrack>, pivotAt: Long?) =
        pivotAtMs == pivotAt && plan.map { it.copy(energy = 0) } == other.map { it.copy(energy = 0) }
}

/** Keeps the mixes of events in [folder]: the music, and next to it a description. */
class EventMixStore(private val folder: File) {
    fun audio(eventId: Long) = File(folder, "event-$eventId.m4a")

    /** The mix while it is being made. */
    fun unfinished(eventId: Long) = File(folder, "event-$eventId.part")
    private fun description(eventId: Long) = File(folder, "event-$eventId.json")
    private fun newDescription(eventId: Long) = File(folder, "event-$eventId.json.new")

    /** Null when there is no mix, or when it is damaged. */
    fun read(eventId: Long): EventMix? = try {
        val file = audio(eventId)
        val text = description(eventId)
        if (!file.exists() || !text.exists()) null else {
            val json = JSONObject(text.readText())
            val songs = json.getJSONArray("songs")
            val titles = HashMap<Long, String>()
            val plan = (0 until songs.length()).map {
                val song = songs.getJSONObject(it)
                val id = song.getLong("track")
                titles[id] = song.getString("title")
                PlannedTrack(
                    id, song.getLong("start"), song.getLong("length"), 0, song.getLong("from"),
                    song.getLong("overlap")
                )
            }
            EventMix(
                eventId, json.getString("name"), file, json.getLong("length"),
                if (json.has("pivot")) json.getLong("pivot") else null, plan, titles
            )
        }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    /** Makes the [unfinished] file the event's mix. */
    fun finish(mix: EventMix) {
        val songs = mix.plan.map {
            JSONObject().put("track", it.trackId).put("start", it.startOffsetMs)
                .put("length", it.durationMs).put("from", it.songStartMs).put("overlap", it.overlapMs)
                .put("title", mix.titles[it.trackId].orEmpty())
        }
        val json = JSONObject().put("name", mix.name).put("length", mix.lengthMs)
            .put("songs", JSONArray(songs))
        mix.pivotAtMs?.let { json.put("pivot", it) }
        val text = newDescription(mix.eventId)
        text.writeText(json.toString())
        // Without its description a mix does not count. So a crash in between can never leave
        // new music with the old description.
        description(mix.eventId).delete()
        Files.move(
            unfinished(mix.eventId).toPath(), audio(mix.eventId).toPath(),
            StandardCopyOption.REPLACE_EXISTING
        )
        Files.move(text.toPath(), description(mix.eventId).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    fun delete(eventId: Long) {
        description(eventId).delete()
        audio(eventId).delete()
        unfinished(eventId).delete()
        newDescription(eventId).delete()
    }

    /**
     * Deletes what is left of mixes that were stopped by Android or an empty battery. Such a
     * file can be hundreds of megabytes. Only to be called while no mix is being made.
     */
    fun deleteUnfinished() {
        folder.listFiles { _, name ->
            name.startsWith("event-") && (name.endsWith(".part") || name.endsWith(".json.new"))
        }?.forEach { it.delete() }
    }
}
