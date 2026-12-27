package com.example.pulse_music_player.ui.settings

import com.example.pulse_music_player.data.graph.GraphProgress

/** Title and detail for the song graphs row. */
fun graphProgressText(p: GraphProgress): Pair<String, String> = when {
    p.songs == 0 -> "No songs yet" to "Pulse measures your songs after it finds them"
    p.measured < p.songs && p.working ->
        "Measuring songs: ${p.measured} of ${p.songs}" to
            "You can keep using Pulse. It also continues in the background"
    p.measured < p.songs -> "${p.measured} of ${p.songs} songs measured" to "Tap to continue now"
    p.unreadable > 0 ->
        "${p.songs - p.unreadable} of ${p.songs} songs measured" to
            "Pulse could not read ${p.unreadable}. Tap to try again"
    else -> {
        val title = if (p.songs == 1) "1 song measured" else "All ${p.songs} songs measured"
        title to "Open a song's details to see its graph"
    }
}

/** True when a tap has something to do: songs are waiting, or some could not be read. */
fun canStartGraphs(p: GraphProgress): Boolean =
    if (p.measured < p.songs) !p.working else p.unreadable > 0
