package com.example.pulse_music_player.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Pulse at night: ink blue with a warm gold for whatever plays or can be pressed. */
internal val NightColors = darkColorScheme(
    primary = Color(0xFFFFC56B),
    onPrimary = Color(0xFF402B00),
    primaryContainer = Color(0xFF5A3F08),
    onPrimaryContainer = Color(0xFFFFE3B5),
    inversePrimary = Color(0xFF7A5300),
    secondary = Color(0xFFC3BFF0),
    onSecondary = Color(0xFF2B2955),
    secondaryContainer = Color(0xFF34325F),
    onSecondaryContainer = Color(0xFFE4E0FF),
    tertiary = Color(0xFFF2A7B5),
    onTertiary = Color(0xFF4B1524),
    tertiaryContainer = Color(0xFF652C3B),
    onTertiaryContainer = Color(0xFFFFD9E0),
    background = Color(0xFF0F0F1E),
    onBackground = Color(0xFFE7E4F2),
    surface = Color(0xFF0F0F1E),
    onSurface = Color(0xFFE7E4F2),
    surfaceVariant = Color(0xFF2A2A44),
    onSurfaceVariant = Color(0xFFB9B6CF),
    surfaceTint = Color(0xFFFFC56B),
    inverseSurface = Color(0xFFE7E4F2),
    inverseOnSurface = Color(0xFF2C2B3F),
    outline = Color(0xFF8A87A3),
    outlineVariant = Color(0xFF3A3957),
    surfaceDim = Color(0xFF0F0F1E),
    surfaceBright = Color(0xFF35354F),
    surfaceContainerLowest = Color(0xFF0A0A16),
    surfaceContainerLow = Color(0xFF161628),
    surfaceContainer = Color(0xFF1B1B30),
    surfaceContainerHigh = Color(0xFF25253D),
    surfaceContainerHighest = Color(0xFF30304A)
)

/** Pulse by day: the same two colours the other way round, because gold on white is unreadable. */
internal val DayColors = lightColorScheme(
    primary = Color(0xFF4B45A8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3DFFF),
    onPrimaryContainer = Color(0xFF140A63),
    inversePrimary = Color(0xFFC5C0FF),
    secondary = Color(0xFF7A5300),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE2B0),
    onSecondaryContainer = Color(0xFF3D2A00),
    tertiary = Color(0xFF95405A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E0),
    onTertiaryContainer = Color(0xFF3E0018),
    background = Color(0xFFFBFAFF),
    onBackground = Color(0xFF1B1A2B),
    surface = Color(0xFFFBFAFF),
    onSurface = Color(0xFF1B1A2B),
    surfaceVariant = Color(0xFFE6E3F2),
    onSurfaceVariant = Color(0xFF4A475E),
    surfaceTint = Color(0xFF4B45A8),
    inverseSurface = Color(0xFF302F42),
    inverseOnSurface = Color(0xFFF2EFFC),
    outline = Color(0xFF7A778F),
    outlineVariant = Color(0xFFCAC7DA),
    surfaceDim = Color(0xFFDCD9E8),
    surfaceBright = Color(0xFFFBFAFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F3FC),
    surfaceContainer = Color(0xFFEFEDF8),
    surfaceContainerHigh = Color(0xFFE9E7F3),
    surfaceContainerHighest = Color(0xFFE3E1EE)
)
