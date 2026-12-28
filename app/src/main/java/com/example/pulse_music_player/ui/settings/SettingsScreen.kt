package com.example.pulse_music_player.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.pulse_music_player.audio.AutoVolumeStore
import com.example.pulse_music_player.data.backup.BackupRepository
import com.example.pulse_music_player.data.graph.SongGraphs
import com.example.pulse_music_player.data.mix.TestMixer
import com.example.pulse_music_player.data.names.NameReview
import com.example.pulse_music_player.data.repo.LibraryRepository
import com.example.pulse_music_player.diagnostics.ErrorLog
import com.example.pulse_music_player.playback.PlayerController
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import com.example.pulse_music_player.ui.components.ScreenTitle
import com.example.pulse_music_player.ui.icons.PulseIcons

/** The Settings tab. */
@Composable
fun SettingsScreen(
    backupRepository: BackupRepository,
    errorLog: ErrorLog,
    testMixer: TestMixer,
    libraryRepository: LibraryRepository,
    playerController: PlayerController,
    songGraphs: SongGraphs,
    nameReview: NameReview,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember { AutoVolumeStore(context) }
    val enabled = remember { store.enabled }
    val autoVolume by enabled.collectAsState(initial = false)
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxSize()) {
        // Outside the scrolling part, so it lines up with the titles of the other tabs.
        ScreenTitle("Settings")
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Section("Sound") {
                ListItem(
                    modifier = Modifier.toggleable(
                        value = autoVolume,
                        role = Role.Switch,
                        onValueChange = { on -> scope.launch { store.setEnabled(on) } }
                    ),
                    headlineContent = { Text("Auto volume") },
                    supportingContent = { Text("Turns quiet songs up") },
                    trailingContent = { Switch(checked = autoVolume, onCheckedChange = null) },
                    colors = rowColors()
                )
            }

            Section("Background playback") {
                LinkRow("Battery optimization", "Set Pulse to unrestricted so music keeps playing") {
                    context.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
                HorizontalDivider()
                LinkRow("Notifications", "Needed for lock-screen controls") {
                    context.open(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
                HorizontalDivider()
                LinkRow("App settings", "Permissions, storage and battery for Pulse") {
                    context.open(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                    )
                }
            }

            RenameSongsSection(nameReview)

            SongGraphsSection(songGraphs)

            MixTestSection(testMixer, libraryRepository, playerController)

            DataSections(backupRepository, errorLog)
        }
    }
}

/** A titled card holding related rows. */
@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp)
    )
    Card(modifier = Modifier.fillMaxWidth(), content = content)
}

/** A settings row that opens something when tapped. */
@Composable
internal fun LinkRow(title: String, detail: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Icon(PulseIcons.Forward, contentDescription = null) },
        colors = rowColors()
    )
}

/** Rows take the card's background instead of their own. */
@Composable
internal fun rowColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

/** Some phones lack a settings screen. Do not crash if it is missing. */
private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Nothing to open on this phone.
    }
}
