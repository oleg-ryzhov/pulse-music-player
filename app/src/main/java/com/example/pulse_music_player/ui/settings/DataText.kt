package com.example.pulse_music_player.ui.settings

import com.example.pulse_music_player.data.backup.BackupProblem
import com.example.pulse_music_player.data.backup.RestoreSummary
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The words for export and restore. Pure Kotlin, so they can be tested. */

private const val MAX_TITLES = 10

/** Has the time too, so two exports on one day can be told apart. */
fun exportFileName(time: LocalDateTime): String =
    "pulse-library-${time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT))}.json"

fun counted(count: Int, one: String): String = if (count == 1) "1 $one" else "$count ${one}s"

fun exportedText(songs: Int, playlists: Int, events: Int): String =
    "${counted(songs, "song")}, ${counted(playlists, "playlist")} and ${counted(events, "event")}.\n\n" +
        "The file was checked and can be restored.\n\n" +
        "Keep a copy somewhere other than this phone."

/**
 * What a restore will do, or with [done] what it did, one line each. Parts that are zero
 * are left out.
 */
fun summaryLines(
    summary: RestoreSummary,
    done: Boolean,
    zone: ZoneId,
    locale: Locale = Locale.getDefault()
): List<String> = buildList {
    val changes = !summary.changesNothing
    if (changes) {
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        add("Exported on ${date.format(Instant.ofEpochMilli(summary.exportedAt).atZone(zone))}.")
        if (summary.songsFound > 0) add("${counted(summary.songsFound, "song")} found.")
        val changed = summary.songsChanged
        if (changed > 0) {
            val get = if (done) "got" else if (changed == 1) "gets" else "get"
            add("${counted(changed, "song")} $get details back.")
        }
        val playlists = summary.playlistsAdded
        if (playlists.isNotEmpty()) {
            val what = if (playlists.size == 1) "Playlist" else "Playlists"
            val verb = if (done) "added" else "to add"
            add("$what $verb: ${playlists.joinToString(", ")}")
        }
        if (summary.playlistsExtended.isNotEmpty()) {
            add("${if (done) "Songs added" else "Songs to add"} to: ${summary.playlistsExtended.joinToString(", ")}")
        }
        if (summary.playlistsKept > 0) {
            add("${counted(summary.playlistsKept, "playlist")} already here.")
        }
        val events = summary.eventsAdded.size
        if (events > 0) add("${counted(events, "event")} ${if (done) "added" else "to add"}.")
        if (summary.eventsCompleted.isNotEmpty()) {
            val get = if (done) "Got" else "Will get"
            add("$get the playlist, songs or volume back: ${summary.eventsCompleted.joinToString(", ")}")
        }
        if (summary.eventsKept > 0) add("${counted(summary.eventsKept, "event")} already here.")
    }
    if (summary.playlistsSkipped.isNotEmpty()) {
        add(
            "Skipped, because none of their songs are on this phone: " +
                summary.playlistsSkipped.joinToString(", ")
        )
    }
    if (summary.playlistsIncomplete.isNotEmpty()) {
        add("Some songs are missing from: ${summary.playlistsIncomplete.joinToString(", ")}")
    }
    if (summary.eventsWithoutPlaylist.isNotEmpty()) {
        add("Without a playlist for now: ${summary.eventsWithoutPlaylist.joinToString(", ")}")
    }
    if (summary.songsMissing.isNotEmpty()) {
        add("${counted(summary.songsMissing.size, "song")} not found: ${someOf(summary.songsMissing)}")
    }
    if (summary.songsUnclear.isNotEmpty()) {
        add(
            "${counted(summary.songsUnclear.size, "song")} unclear, because more than one " +
                "song fits: ${someOf(summary.songsUnclear)}"
        )
    }
}

private fun someOf(titles: List<String>): String {
    val shown = titles.take(MAX_TITLES).joinToString(", ")
    val rest = titles.size - MAX_TITLES
    return if (rest > 0) "$shown and $rest more" else shown
}

/** What went wrong and what to do about it. */
fun problemMessage(problem: BackupProblem): String = when (problem) {
    BackupProblem.NO_MUSIC_ACCESS ->
        "Pulse cannot see your music. Open the Library tab, allow access to music, then try again."
    BackupProblem.EMPTY_LIBRARY ->
        "Your library is empty. Open the Library tab and let it scan first, then try again."
    BackupProblem.CANNOT_WRITE ->
        "The file could not be saved. Try again and save it to Downloads on this phone."
    BackupProblem.NOT_VERIFIED ->
        "The file could not be checked, so do not rely on it. Save it to Downloads on this phone instead."
    BackupProblem.CANNOT_READ ->
        "The file could not be opened. Copy it to Downloads on this phone, then try again."
    BackupProblem.NOT_A_BACKUP ->
        "This is not a Pulse library file, or it is damaged. Choose another file."
    BackupProblem.TOO_NEW ->
        "This file was made by a newer Pulse. Update Pulse first, then try again."
    BackupProblem.FAILED ->
        "Something went wrong and nothing in your library was changed. Try again."
}
