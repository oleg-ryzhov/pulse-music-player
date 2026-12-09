package com.example.pulse_music_player.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.pulse_music_player.ui.PlaceholderScreen

enum class PulseTab(val label: String, val glyph: String) {
    Library("Library", "♪"),
    Playlists("Playlists", "☰"),
    Events("Events", "◷"),
    Settings("Settings", "⚙")
}

@Composable
fun PulseNavHost(
    selected: PulseTab,
    modifier: Modifier = Modifier
) {
    when (selected) {
        PulseTab.Library -> PlaceholderScreen("Library", "Tracks arrive in S06.", modifier)
        PulseTab.Playlists -> PlaceholderScreen("Playlists", "Playlists arrive in S10.", modifier)
        PulseTab.Events -> PlaceholderScreen("Events", "Events arrive in S17.", modifier)
        PulseTab.Settings -> PlaceholderScreen("Settings", "Settings arrive later.", modifier)
    }
}