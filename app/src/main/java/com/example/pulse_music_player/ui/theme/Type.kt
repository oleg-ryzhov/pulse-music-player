package com.example.pulse_music_player.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val base = Typography()

/** Heavier titles than the default, so song and screen names stand out from the small print. */
internal val PulseTypography = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(
        fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = 0.sp
    ),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold)
)
