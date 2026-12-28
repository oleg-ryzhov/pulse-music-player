package com.example.pulse_music_player.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.ui.events.EventsScreen
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.LibraryGate
import com.example.pulse_music_player.ui.playlists.PlaylistsScreen
import com.example.pulse_music_player.ui.settings.SettingsScreen

/** The tabs at the bottom of the screen. */
enum class PulseTab(val label: String, val icon: ImageVector) {
    Library("Music", PulseIcons.Library),
    Playlists("Playlists", PulseIcons.Playlists),
    Events("Events", PulseIcons.Events),
    Settings("Settings", PulseIcons.Settings)
}

/** Shows the screen of the chosen tab, and connects the screens to the data they need. */
@Composable
fun PulseNavHost(
    selected: PulseTab,
    modifier: Modifier = Modifier
) {
    // Keeps each tab's search, sort and scroll position while another tab is open.
    val stateHolder = rememberSaveableStateHolder()
    val container = (LocalContext.current.applicationContext as PulseApp).container
    stateHolder.SaveableStateProvider(selected.name) {
        when (selected) {
            PulseTab.Library -> LibraryGate(modifier)
            PulseTab.Playlists -> PlaylistsScreen(
                container.playlistRepository,
                container.libraryRepository,
                container.tagRepository,
                container.playerController,
                container.songGraphs,
                modifier
            )
            PulseTab.Events -> EventsScreen(
                container.eventRepository,
                container.playlistRepository,
                modifier
            )
            PulseTab.Settings -> SettingsScreen(
                container.backupRepository,
                container.errorLog,
                container.testMixer,
                container.libraryRepository,
                container.playerController,
                container.songGraphs,
                container.nameReview,
                modifier
            )
        }
    }
}
