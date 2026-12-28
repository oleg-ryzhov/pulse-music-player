package com.example.pulse_music_player.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The two arrows that both repeat icons share. */
private const val REPEAT =
    "M7,7 H17 V10 L21,6 L17,2 V5 H5 V11 H7 Z M17,17 H7 V14 L3,18 L7,22 V19 H19 V13 H17 Z"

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
    val Folder = icon("Folder", "M10,4 H4 C2.9,4 2,4.9 2,6 V18 C2,19.1 2.9,20 4,20 H20 C21.1,20 22,19.1 22,18 V8 C22,6.9 21.1,6 20,6 H12 Z")
    val Forward = icon("Forward", "M10,6 L8.59,7.41 L13.17,12 L8.59,16.59 L10,18 L16,12 Z")
    val Back = icon("Back", "M20,11 H7.83 L13.42,5.41 L12,4 L4,12 L12,20 L13.41,18.59 L7.83,13 H20 Z")
    val DropDown = icon("DropDown", "M7,10 L12,15 L17,10 Z")
    val More = icon("More", "M12,8 C13.1,8 14,7.1 14,6 C14,4.9 13.1,4 12,4 C10.9,4 10,4.9 10,6 C10,7.1 10.9,8 12,8 Z M12,10 C10.9,10 10,10.9 10,12 C10,13.1 10.9,14 12,14 C13.1,14 14,13.1 14,12 C14,10.9 13.1,10 12,10 Z M12,16 C10.9,16 10,16.9 10,18 C10,19.1 10.9,20 12,20 C13.1,20 14,19.1 14,18 C14,16.9 13.1,16 12,16 Z")
    val Search = icon("Search", "M15.5,14 H14.71 L14.43,13.73 C15.41,12.59 16,11.11 16,9.5 C16,5.91 13.09,3 9.5,3 C5.91,3 3,5.91 3,9.5 C3,13.09 5.91,16 9.5,16 C11.11,16 12.59,15.41 13.73,14.43 L14,14.71 V15.5 L19,20.49 L20.49,19 Z M9.5,14 C7.01,14 5,11.99 5,9.5 C5,7.01 7.01,5 9.5,5 C11.99,5 14,7.01 14,9.5 C14,11.99 11.99,14 9.5,14 Z")
    val Close = icon("Close", "M19,6.41 L17.59,5 L12,10.59 L6.41,5 L5,6.41 L10.59,12 L5,17.59 L6.41,19 L12,13.41 L17.59,19 L19,17.59 L13.41,12 Z")
    val Check = icon("Check", "M9,16.17 L4.83,12 L3.41,13.41 L9,19 L21,7 L19.59,5.59 Z")
    val Add = icon("Add", "M19,13 H13 V19 H11 V13 H5 V11 H11 V5 H13 V11 H19 Z")
    val Drag = icon("Drag", "M4,9 V11 H20 V9 Z M4,13 V15 H20 V13 Z")
    val Shuffle = icon("Shuffle", "M10.59,9.17 L5.41,4 L4,5.41 L9.17,10.58 Z M14.5,4 L16.54,6.04 L4,18.59 L5.41,20 L17.96,7.46 L20,9.5 V4 Z M14.83,13.41 L13.42,14.82 L16.55,17.95 L14.5,20 H20 V14.5 L17.96,16.54 Z")
    val Repeat = icon("Repeat", REPEAT)
    val RepeatOne = icon("RepeatOne", "$REPEAT M13,15 V9 H12 L10,10 V11 H11.5 V15 Z")
    val Queue = icon("Queue", "M15,6 H3 V8 H15 Z M15,10 H3 V12 H15 Z M3,16 H11 V14 H3 Z M17,6 V14.18 C16.69,14.07 16.35,14 16,14 C14.34,14 13,15.34 13,17 C13,18.66 14.34,20 16,20 C17.66,20 19,18.66 19,17 V8 H22 V6 Z")
    val Heart = icon("Heart", "M12,21.35 L10.55,20.03 C5.4,15.36 2,12.28 2,8.5 C2,5.42 4.42,3 7.5,3 C9.24,3 10.91,3.81 12,5.09 C13.09,3.81 14.76,3 16.5,3 C19.58,3 22,5.42 22,8.5 C22,12.28 18.6,15.36 13.45,20.04 Z")
    val HeartOutline = icon("HeartOutline", "M16.5,3 C14.76,3 13.09,3.81 12,5.09 C10.91,3.81 9.24,3 7.5,3 C4.42,3 2,5.42 2,8.5 C2,12.28 5.4,15.36 10.55,20.04 L12,21.35 L13.45,20.03 C18.6,15.36 22,12.28 22,8.5 C22,5.42 19.58,3 16.5,3 Z M12.1,18.55 L12,18.65 L11.9,18.55 C7.14,14.24 4,11.39 4,8.5 C4,6.5 5.5,5 7.5,5 C9.04,5 10.54,5.99 11.07,7.36 H12.94 C13.46,5.99 14.96,5 16.5,5 C18.5,5 20,6.5 20,8.5 C20,11.39 16.86,14.24 12.1,18.55 Z")
    val Sleep = icon("Sleep", "M12.34,2.02 C6.59,1.82 2,6.42 2,12 C2,17.52 6.48,22 12,22 C15.71,22 18.93,19.98 20.66,16.98 C13.15,16.73 8.57,8.55 12.34,2.02 Z")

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
