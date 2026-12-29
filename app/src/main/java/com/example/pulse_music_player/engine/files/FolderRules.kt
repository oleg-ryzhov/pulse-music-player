package com.example.pulse_music_player.engine.files

import com.example.pulse_music_player.engine.names.freeFileName

/** Android's name for the built-in storage. */
const val PRIMARY_VOLUME = "external_primary"

/** The only top folder Pulse moves songs into. See [canHoldMusic]. */
const val MUSIC_FOLDER = "Music"

private const val MAX_NAME_CHARS = 100

/** Android allows 255 bytes in a name, and some letters take three or four. */
private const val MAX_NAME_BYTES = 240

private const val BAD_CHARACTERS = "/\\:*?\"<>|"

/**
 * A folder on a phone: the storage it is on, and its path there, such as "Music/Rock/".
 * The path ends with "/" and is empty for the top of the storage, as [normalFolder] makes it.
 */
data class Place(val volume: String, val path: String) {
    /** The last part of the path, such as "Rock". */
    val name: String get() = path.trimEnd('/').substringAfterLast('/')

    /** True for [other] itself and every folder below it. Phone storage ignores capitals. */
    fun isWithin(other: Place): Boolean =
        volume == other.volume && path.startsWith(other.path, ignoreCase = true)

    fun child(name: String) = Place(volume, "$path$name/")

    /** The folder this one is in. The top of a storage is its own parent. */
    val parent: Place
        get() {
            val above = path.trimEnd('/').substringBeforeLast('/', "")
            return Place(volume, normalFolder(above))
        }

    /** True when both mean the same folder on the phone. */
    fun sameAs(other: Place): Boolean =
        volume == other.volume && path.equals(other.path, ignoreCase = true)
}

/** "/Music/Rock" and "Music/Rock/" both become "Music/Rock/", and "/" becomes "". */
fun normalFolder(path: String): String {
    val inside = path.trim('/')
    return if (inside.isEmpty()) "" else "$inside/"
}

/**
 * True for Music and the folders below it. Android also lets apps put audio in Podcasts,
 * Audiobooks, Ringtones, Alarms, Notifications and Recordings, but it stops counting a file
 * there as music. The next scan would then drop the song with its tags and playlist places.
 */
fun canHoldMusic(path: String): Boolean =
    normalFolder(path).substringBefore('/').equals(MUSIC_FOLDER, ignoreCase = true)

/**
 * What is wrong with [typed] as the name of a new folder, in words for the user, or null when
 * it is fine. [used] holds the names of the folders that are there already. The folder gets
 * the trimmed name.
 */
fun folderNameProblem(typed: String, used: Collection<String>): String? {
    val name = typed.trim()
    return when {
        name.isEmpty() -> "Type a name."
        name == "." || name == ".." -> "This name is not possible."
        name.any { it in BAD_CHARACTERS || it.isISOControl() } ->
            "A name can't have any of these: / \\ : * ? \" < > |"
        // Android hides such a folder, and the music in it.
        name.startsWith('.') -> "A name can't start with a dot."
        // SD cards drop a dot at the end, so the folder would get another name.
        name.endsWith('.') -> "A name can't end with a dot."
        name.length > MAX_NAME_CHARS || name.toByteArray().size > MAX_NAME_BYTES ->
            "This name is too long."
        used.any { it.equals(name, ignoreCase = true) } -> "There is a folder with this name already."
        else -> null
    }
}

/**
 * Why the folder [from] can't become [to], or null when it can. [folders] are all folders that
 * exist now. Folders are never merged.
 */
fun folderMoveProblem(from: Place, to: Place, folders: Collection<Place>): String? = when {
    from.volume != to.volume -> "Pulse can't move folders between storages yet."
    from.path.isEmpty() -> "A whole storage can't be moved."
    to.path == from.path -> "The folder is there already."
    to.sameAs(from) -> "Changing only capital letters is not possible."
    to.isWithin(from) -> "A folder can't be moved into itself."
    !canHoldMusic(to.path) -> "Android only lets Pulse move music into the Music folder."
    // A folder exists if anything is in it, also when only a folder further down has songs.
    folders.any { it.isWithin(to) } -> "There is a folder with this name there already."
    else -> null
}

/** A song's file: where it is and what it is called. */
data class SongFile(val trackId: Long, val place: Place, val name: String?)

/** One file to move. [newName] is null when the file keeps its name. */
data class SongMove(val trackId: Long, val path: String, val newName: String?)

/** The files to move, and how many songs stay: already there, or on another storage. */
data class MovePlan(val moves: List<SongMove>, val inPlace: Int, val otherStorage: Int)

/** Plans moving [songs] into the folder [target]. [existing] are all audio files there are. */
fun planSongMoves(songs: List<SongFile>, target: Place, existing: Collection<SongFile>): MovePlan =
    plan(songs, target.volume, existing) { target.path }

/** Plans giving the folder [from] the path [toPath], with the folders inside it kept. */
fun planFolderMoves(
    songs: List<SongFile>, from: Place, toPath: String, existing: Collection<SongFile>
): MovePlan = plan(songs.filter { it.place.isWithin(from) }, from.volume, existing) {
    toPath + it.place.path.substring(from.path.length)
}

/** Chooses for every file its new folder, and a free name there. */
private fun plan(
    songs: List<SongFile>, volume: String, existing: Collection<SongFile>,
    newPath: (SongFile) -> String
): MovePlan {
    val taken = HashMap<String, HashSet<String>>()
    for (file in existing) {
        if (file.place.volume != volume || file.name == null) continue
        taken.getOrPut(file.place.path.lowercase()) { HashSet() } += file.name.lowercase()
    }
    val moves = mutableListOf<SongMove>()
    var inPlace = 0
    var otherStorage = 0
    for (song in songs) {
        if (song.place.volume != volume) {
            otherStorage++
            continue
        }
        val path = newPath(song)
        if (path.equals(song.place.path, ignoreCase = true)) {
            inPlace++
            continue
        }
        val name = song.name?.let { current ->
            val names = taken.getOrPut(path.lowercase()) { HashSet() }
            val free = freeFileName(current, names)
            names += free.lowercase()
            free.takeIf { it != current }
        }
        moves += SongMove(song.trackId, path, name)
    }
    return MovePlan(moves, inPlace, otherStorage)
}

/** How a move went. [skipped] songs stayed because they were there or on another storage. */
data class MoveResult(val moved: Int, val failed: Int, val skipped: Int)

private fun songs(count: Int) = if (count == 1) "1 song" else "$count songs"

/**
 * The short message after a move, such as "12 songs moved to Rock, 1 failed".
 * [renamed] is true when a folder got a new name rather than a new place.
 */
fun moveMessage(result: MoveResult, folderName: String, wholeFolder: Boolean, renamed: Boolean): String {
    val main = when {
        // An empty folder has no songs to count.
        wholeFolder && result == MoveResult(0, 0, 0) ->
            if (renamed) "Folder renamed to $folderName" else "Folder moved to $folderName"
        result.moved == 0 && result.failed == 0 -> return "Nothing to move: ${songs(result.skipped)} skipped"
        else -> "${songs(result.moved)} moved to $folderName"
    }
    return listOfNotNull(
        main,
        result.failed.takeIf { it > 0 }?.let { "$it failed" },
        result.skipped.takeIf { it > 0 }?.let { "$it skipped" }
    ).joinToString(", ")
}
