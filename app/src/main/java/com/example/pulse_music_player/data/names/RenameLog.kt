package com.example.pulse_music_player.data.names

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * How a song was named before a change. The file names are null if the file was not renamed.
 * [newTitle] and [newArtist] are the names it got, or null in the entries of version 1.4.
 */
data class OldName(
    val trackId: Long,
    val mediaStoreId: Long,
    val customTitle: String?,
    val customArtist: String?,
    val oldFile: String?,
    val newFile: String?,
    val newTitle: String? = null,
    val newArtist: String? = null
)

/** Remembers the old names of every mass rename in a small file, so it can be undone later. */
class RenameLog(private val file: File) {

    /** All renames, the newest last. A damaged file counts as empty. */
    @Synchronized
    fun read(): List<List<OldName>> = try {
        if (file.exists()) decode(file.readText()) else emptyList()
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    @Synchronized
    fun add(names: List<OldName>) = write(read() + listOf(names))

    @Synchronized
    fun removeLast() = write(read().dropLast(1))

    /** Puts [names] in place of the newest rename, when only a part of it was undone. */
    @Synchronized
    fun replaceLast(names: List<OldName>) = write(read().dropLast(1) + listOf(names))

    private fun write(all: List<List<OldName>>) {
        // Written next to the old file first, so a crash can't leave half a file behind.
        val next = File(file.path + ".new")
        next.writeText(encode(all))
        // Unlike renameTo, this replaces an existing file on every system, and says why it failed.
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun encode(all: List<List<OldName>>) = JSONArray(
        all.map { names ->
            JSONArray(
                names.map {
                    // JSONObject leaves out a value that is null.
                    JSONObject().put("track", it.trackId).put("media", it.mediaStoreId)
                        .put("title", it.customTitle).put("artist", it.customArtist)
                        .put("old", it.oldFile).put("new", it.newFile)
                        .put("newTitle", it.newTitle).put("newArtist", it.newArtist)
                }
            )
        }
    ).toString()

    private fun decode(text: String): List<List<OldName>> {
        val all = JSONArray(text)
        return (0 until all.length()).map { index ->
            val names = all.getJSONArray(index)
            (0 until names.length()).map {
                val item = names.getJSONObject(it)
                fun text(key: String) = if (item.has(key)) item.getString(key) else null
                OldName(
                    item.getLong("track"), item.getLong("media"),
                    text("title"), text("artist"), text("old"), text("new"),
                    text("newTitle"), text("newArtist")
                )
            }
        }
    }
}
