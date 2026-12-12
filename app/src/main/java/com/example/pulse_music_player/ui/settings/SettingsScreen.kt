package com.example.pulse_music_player.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Text("Battery", style = MaterialTheme.typography.titleMedium)
        Text(
            "Some phones stop music when the screen is off, to save battery. " +
                    "For reliable playback, and for events later, set Pulse to " +
                    "\"Unrestricted\" or \"Don't optimize\" in the phone's battery settings. " +
                    "The wording differs between phones."
        )
        Button(onClick = {
            context.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }) { Text("Open battery optimization list") }
        TextButton(onClick = {
            context.open(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                )
            )
        }) { Text("Open Pulse app settings") }

        Text("Notifications", style = MaterialTheme.typography.titleMedium)
        Text(
            "The notification holds the lock-screen controls. If it is missing, " +
                    "allow notifications for Pulse."
        )
        Button(onClick = {
            context.open(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }) { Text("Open notification settings") }
    }
}

/** Some phones lack a settings screen. Do not crash if it is missing. */
private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Nothing to open on this phone.
    }
}
