package com.example.pulse_music_player.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.pulse_music_player.ui.PlaceholderScreen
import com.example.pulse_music_player.ui.icons.PulseIcons
import com.example.pulse_music_player.ui.library.LibraryGate
import com.example.pulse_music_player.ui.settings.SettingsScreen

enum class PulseTab(val label: String, val icon: ImageVector) {
    Library("Library", PulseIcons.Library),
    Playlists("Playlists", PulseIcons.Playlists),
    Events("Events", PulseIcons.Events),
    Settings("Settings", PulseIcons.Settings)
}

@Composable
fun PulseNavHost(
    selected: PulseTab,
    modifier: Modifier = Modifier
) {
    // Keeps each tab's search, sort and scroll position while another tab is open.
    val stateHolder = rememberSaveableStateHolder()
    stateHolder.SaveableStateProvider(selected.name) {
        when (selected) {
            PulseTab.Library -> LibraryGate(modifier)
            PulseTab.Playlists ->
                PlaceholderScreen("Playlists", "Playlists arrive in S10.", modifier)
            PulseTab.Events -> PlaceholderScreen("Events", "Events arrive in S17.", modifier)
            PulseTab.Settings -> SettingsScreen(modifier)
        }
    }
}
