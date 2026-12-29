package com.example.pulse_music_player.ui.library

import com.example.pulse_music_player.engine.files.PRIMARY_VOLUME
import com.example.pulse_music_player.engine.files.Place
import com.example.pulse_music_player.engine.files.normalFolder

/** A song and where its file is, such as "Internal storage/Music/Rock" and "Dream On.mp3". */
data class FiledSong<T>(val folder: String, val fileName: String, val song: T)

/** A folder inside the open one. [songs] also has the songs of the folders inside it. */
data class SubFolder<T>(val name: String, val path: String, val songs: List<T>)

/** What the open folder shows: first its folders, then its own songs, both by name. */
data class FolderContent<T>(val folders: List<SubFolder<T>>, val songs: List<T>) {
    /** Every song in this folder and below it, in the order of the screen. */
    val all: List<T> get() = folders.flatMap { it.songs } + songs
}

private const val INTERNAL = "Internal storage"

/** Before Android 10 the folder is a full path: the built-in storage, or a card by its id. */
private val fullPath = Regex("^/storage/(?:emulated/\\d+|([^/]+))(?:/(.*))?$")

/**
 * The full folder path to show for each file, starting with the storage it is on.
 * [places] holds the storage id (null before Android 10) and the folder of each file.
 */
fun folderPaths(places: List<Pair<String?, String?>>): List<String> {
    val split = places.map { (storage, folder) ->
        val old = fullPath.find(folder.orEmpty())
        when {
            storage != null || old == null -> (storage ?: PRIMARY_VOLUME) to folder.orEmpty()
            else -> old.groupValues[1].ifEmpty { PRIMARY_VOLUME } to old.groupValues[2]
        }
    }
    val cards = split.map { it.first }.filter { it != PRIMARY_VOLUME }.distinct()
    return split.map { (storage, folder) ->
        val root = when {
            storage == PRIMARY_VOLUME -> INTERNAL
            cards.size == 1 -> "SD card"
            // Two cards or USB sticks must not be shown as one.
            else -> "SD card $storage"
        }
        val inside = folder.trim('/')
        if (inside.isEmpty()) root else "$root/$inside"
    }
}

/**
 * The storage id behind every first part of a shown path, such as "SD card".
 * [places] and [paths] are what [folderPaths] was given and what it answered.
 */
fun storageNames(places: List<Pair<String?, String?>>, paths: List<String>): Map<String, String> =
    paths.indices.associate { paths[it].substringBefore('/') to (places[it].first ?: PRIMARY_VOLUME) }

/** The storage and folder behind a shown path, or null when the storage is not known. */
fun placeOf(shown: String, storages: Map<String, String>): Place? {
    val root = shown.substringBefore('/')
    val volume = storages[root] ?: PRIMARY_VOLUME.takeIf { root == INTERNAL } ?: return null
    return Place(volume, normalFolder(shown.substringAfter('/', "")))
}

/** The other way: the shown path of [place], or null when its storage is not known. */
fun shownPath(place: Place, storages: Map<String, String>): String? {
    val root = storages.entries.firstOrNull { it.value == place.volume }?.key
        ?: INTERNAL.takeIf { place.volume == PRIMARY_VOLUME } ?: return null
    val inside = place.path.trim('/')
    return if (inside.isEmpty()) root else "$root/$inside"
}

/*
 * In the functions below, [empty] holds the shown paths of the folders made in Pulse. They
 * are listed even while no song is in them.
 */

/** Where the folder view starts: inside the only storage, or "" for a list of storages. */
fun <T> topFolder(files: List<FiledSong<T>>, empty: List<String> = emptyList()): String =
    (files.map { it.folder } + empty).map { it.substringBefore('/') }.distinct()
        .singleOrNull().orEmpty()

/** [wanted], or the closest folder above it that still exists. */
fun <T> existingFolder(
    files: List<FiledSong<T>>, wanted: String, empty: List<String> = emptyList()
): String {
    val top = topFolder(files, empty)
    var path = wanted
    while (path.isNotEmpty() && path != top) {
        if (files.any { isWithin(it.folder, path) } || empty.any { isWithin(it, path) }) return path
        path = path.substringBeforeLast('/', "")
    }
    return top
}

private fun isWithin(folder: String, path: String) = folder == path || folder.startsWith("$path/")

/** The folders and songs directly inside [path]. "" is the list of storages. */
fun <T> folderContent(
    files: List<FiledSong<T>>, path: String, empty: List<String> = emptyList()
): FolderContent<T> {
    val prefix = if (path.isEmpty()) "" else "$path/"
    fun child(folder: String) = folder.removePrefix(prefix).substringBefore('/')
    fun isBelow(folder: String) = folder.startsWith(prefix) && folder != path

    val filesBelow = files.filter { isBelow(it.folder) }.groupBy { child(it.folder) }
    val emptyBelow = empty.filter(::isBelow).groupBy(::child)
    val folders = (filesBelow.keys + emptyBelow.keys)
        .map { name ->
            val below = folderContent(
                filesBelow[name].orEmpty(), prefix + name, emptyBelow[name].orEmpty()
            )
            SubFolder(name, prefix + name, below.all)
        }
        .sortedWith(compareBy(NaturalOrder) { it.name })
    val songs = files.filter { it.folder == path }
        .sortedWith(compareBy(NaturalOrder) { it.fileName })
        .map { it.song }
    return FolderContent(folders, songs)
}

/** Sorts names as file managers do: ignoring case, and "2" before "10". */
object NaturalOrder : Comparator<String> {
    private val parts = Regex("[0-9]+|[^0-9]+")

    override fun compare(a: String, b: String): Int {
        val left = parts.findAll(a.lowercase()).map { it.value }.toList()
        val right = parts.findAll(b.lowercase()).map { it.value }.toList()
        for ((x, y) in left.zip(right)) {
            val result = if (x[0] in '0'..'9' && y[0] in '0'..'9') compareNumbers(x, y) else x.compareTo(y)
            if (result != 0) return result
        }
        return left.size - right.size
    }

    /** Compares digits as text, because a file name can hold a number too long for Long. */
    private fun compareNumbers(x: String, y: String): Int {
        val a = x.trimStart('0')
        val b = y.trimStart('0')
        return if (a.length != b.length) a.length - b.length else a.compareTo(b)
    }
}
