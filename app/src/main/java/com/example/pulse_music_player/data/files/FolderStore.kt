package com.example.pulse_music_player.data.files

import com.example.pulse_music_player.engine.files.Place
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Remembers the folders made in Pulse in a small file. Android only tells a music player
 * about folders that have audio in them, so an empty one would be invisible without this.
 */
class FolderStore(private val file: File) {

    /** The remembered folders. A damaged file counts as empty. */
    @Synchronized
    fun read(): List<Place> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            val all = JSONArray(file.readText())
            (0 until all.length()).map {
                val item = all.getJSONObject(it)
                Place(item.getString("volume"), item.getString("path"))
            }
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    @Synchronized
    fun add(folders: Collection<Place>) {
        val all = read().toMutableList()
        for (folder in folders) if (all.none { it.sameAs(folder) }) all += folder
        write(all)
    }

    @Synchronized
    fun remove(folders: Collection<Place>) =
        write(read().filterNot { old -> folders.any { it.sameAs(old) } })

    private fun write(all: List<Place>) {
        val text = JSONArray(all.map { JSONObject().put("volume", it.volume).put("path", it.path) })
        // Written next to the old file first, so a crash can't leave half a file behind.
        val next = File(file.path + ".new")
        next.writeText(text.toString())
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
