package com.example.pulse_music_player.ui.library

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.playback.PlayerController
import com.example.pulse_music_player.ui.components.PlayBar
import com.example.pulse_music_player.ui.components.SongRow
import com.example.pulse_music_player.ui.components.songCount
import com.example.pulse_music_player.ui.swipeActions

/**
 * What every song list of the Music tab shares: what plays, which songs are ticked, and what
 * happens when a song is pressed. [selected] is null while no songs are being chosen.
 */
class SongList(
    val player: PlayerController,
    val playingId: Long?,
    val selected: Set<Long>?,
    val menuFor: (Track) -> List<MenuAction>,
    val onAddToPlaylist: (List<Track>) -> Unit,
    /** Ticks or unticks a song. The first one starts choosing. */
    val onToggle: (Track) -> Unit,
    val selectionBar: @Composable (shown: List<Track>) -> Unit,
    /** The back button has something else to close first, so an open folder or album stays. */
    val backTaken: Boolean
)

/** Above a list: Play and Shuffle for [songs], or the actions for the ticked songs. */
@Composable
internal fun SongListHeader(
    list: SongList,
    songs: List<Track>,
    note: String = songCount(songs.size),
    trailing: @Composable RowScope.() -> Unit = {}
) {
    if (list.selected != null) {
        list.selectionBar(songs)
    } else {
        PlayBar(
            note = note,
            enabled = songs.isNotEmpty(),
            onPlay = { list.player.play(songs, 0) },
            onShuffle = { list.player.playShuffled(songs) },
            trailing = trailing
        )
    }
}

/**
 * The song at [index] of [songs]. A tap plays the list from here, a long press starts
 * choosing songs, and a swipe to the right plays the song next.
 */
@Composable
internal fun ListedSong(
    list: SongList,
    songs: List<Track>,
    index: Int,
    compact: Boolean = false,
    detail: String? = null
) {
    val track = songs[index]
    val choosing = list.selected != null
    val haptics = LocalHapticFeedback.current
    SongRow(
        track = track,
        onClick = { if (choosing) list.onToggle(track) else list.player.play(songs, index) },
        modifier = Modifier.swipeActions(
            track.id,
            onRight = if (choosing) null else {
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    list.player.playNext(listOf(track))
                }
            }
        ),
        current = track.mediaStoreId == list.playingId,
        selected = list.selected?.contains(track.id),
        compact = compact,
        detail = detail,
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            list.onToggle(track)
        },
        trailing = { if (!choosing) TrackMenu(list.menuFor(track)) }
    )
}
