package com.example.pulse_music_player.ui.library

/** A song and where its file is, such as "Internal storage/Music/Rock" and "Dream On.mp3". */
data class FiledSong<T>(val folder: String, val fileName: String, val song: T)

/** A folder inside the open one. [songs] also has the songs of the folders inside it. */
data class SubFolder<T>(val name: String, val path: String, val songs: List<T>)

/** What the open folder shows: first its folders, then its own songs, both by name. */
data class FolderContent<T>(val folders: List<SubFolder<T>>, val songs: List<T>) {
    /** Every song in this folder and below it, in the order of the screen. */
    val all: List<T> get() = folders.flatMap { it.songs } + songs
}

/** The phone's own name for its built-in storage. */
private const val BUILT_IN = "external_primary"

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
            storage != null || old == null -> (storage ?: BUILT_IN) to folder.orEmpty()
            else -> old.groupValues[1].ifEmpty { BUILT_IN } to old.groupValues[2]
        }
    }
    val cards = split.map { it.first }.filter { it != BUILT_IN }.distinct()
    return split.map { (storage, folder) ->
        val root = when {
            storage == BUILT_IN -> "Internal storage"
            cards.size == 1 -> "SD card"
            // Two cards or USB sticks must not be shown as one.
            else -> "SD card $storage"
        }
        val inside = folder.trim('/')
        if (inside.isEmpty()) root else "$root/$inside"
    }
}

/** Where the folder view starts: inside the only storage, or "" for a list of storages. */
fun <T> topFolder(files: List<FiledSong<T>>): String =
    files.map { it.folder.substringBefore('/') }.distinct().singleOrNull().orEmpty()

/** [wanted], or the closest folder above it that still has songs. */
fun <T> existingFolder(files: List<FiledSong<T>>, wanted: String): String {
    val top = topFolder(files)
    var path = wanted
    while (path.isNotEmpty() && path != top) {
        if (files.any { it.folder == path || it.folder.startsWith("$path/") }) return path
        path = path.substringBeforeLast('/', "")
    }
    return top
}

/** The folders and songs directly inside [path]. "" is the list of storages. */
fun <T> folderContent(files: List<FiledSong<T>>, path: String): FolderContent<T> {
    val prefix = if (path.isEmpty()) "" else "$path/"
    val folders = files.filter { it.folder.startsWith(prefix) && it.folder != path }
        .groupBy { it.folder.removePrefix(prefix).substringBefore('/') }
        .map { (name, inside) ->
            val below = folderContent(inside, prefix + name)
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
