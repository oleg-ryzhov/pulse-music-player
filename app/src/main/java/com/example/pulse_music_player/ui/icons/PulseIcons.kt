package com.example.pulse_music_player.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own 24dp icons, because the material icon library does not resolve. */
object PulseIcons {
    val Library = icon("Library", "M12,3 V13.55 C11.41,13.21 10.73,13 10,13 C7.79,13 6,14.79 6,17 C6,19.21 7.79,21 10,21 C12.21,21 14,19.21 14,17 V7 H18 V3 Z")
    val Playlists = icon("Playlists", "M3,5 H21 V7 H3 Z M3,11 H21 V13 H3 Z M3,17 H21 V19 H3 Z")
    val Events = icon("Events", "M12,2 a10,10 0 1,0 0,20 a10,10 0 1,0 0,-20 Z M12,4 a8,8 0 1,1 0,16 a8,8 0 1,1 0,-16 Z M11,7 H13 V12.4 L16.6,14.5 L15.6,16.2 L11,13.5 Z")
    val Settings = icon("Settings", "M19.34,10.03 L21.88,10.44 L21.88,13.56 L19.34,13.97 L18.58,15.80 L20.09,17.88 L17.88,20.09 L15.80,18.58 L13.97,19.34 L13.56,21.88 L10.44,21.88 L10.03,19.34 L8.20,18.58 L6.12,20.09 L3.91,17.88 L5.42,15.80 L4.66,13.97 L2.12,13.56 L2.12,10.44 L4.66,10.03 L5.42,8.20 L3.91,6.12 L6.12,3.91 L8.20,5.42 L10.03,4.66 L10.44,2.12 L13.56,2.12 L13.97,4.66 L15.80,5.42 L17.88,3.91 L20.09,6.12 L18.58,8.20 Z M12,8.5 a3.5,3.5 0 1,0 0,7 a3.5,3.5 0 1,0 0,-7 Z")
    val Play = icon("Play", "M8,5 V19 L19,12 Z")
    val Pause = icon("Pause", "M6,5 H10 V19 H6 Z M14,5 H18 V19 H14 Z")
    val Next = icon("Next", "M6,6 L14.5,12 L6,18 Z M16,6 H18 V18 H16 Z")
    val Previous = icon("Previous", "M6,6 H8 V18 H6 Z M18,6 V18 L9.5,12 Z")
    val Down = icon("Down", "M7.4,8.6 L12,13.2 L16.6,8.6 L18,10 L12,16 L6,10 Z")

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = addPathNodes(path),
            fill = SolidColor(Color.Black) // Icon() replaces this with the theme tint.
        ).build()
}
