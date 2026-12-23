package com.example.pulse_music_player.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import com.example.pulse_music_player.PulseApp
import com.example.pulse_music_player.ui.nav.PulseNavHost
import com.example.pulse_music_player.ui.nav.PulseTab
import com.example.pulse_music_player.ui.nowplaying.MiniPlayer
import com.example.pulse_music_player.ui.nowplaying.NowPlayingScreen

@Composable
fun MainScaffold() {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    val tabs = PulseTab.entries
    val context = LocalContext.current
    val player = (context.applicationContext as PulseApp).container.playerController
    val playerState by player.state.collectAsState()
    val focus = LocalFocusManager.current

    // Reconnect so the mini-player shows what is already playing.
    LaunchedEffect(Unit) { player.connect() }

    // Android 13+ hides the playback notification until this is allowed. Ask once,
    // the first time music plays, so the prompt makes sense to the user.
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playerState.isPlaying) {
        if (playerState.isPlaying && !askedForNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Now Playing is drawn on top, so the tabs keep their scroll and search.
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                Column {
                    MiniPlayer(
                        state = playerState,
                        onOpen = {
                            focus.clearFocus()
                            showNowPlaying = true
                        },
                        onPlayPause = { player.togglePlayPause() },
                        onNext = { player.next() },
                        onPrevious = { player.previous() }
                    )
                    NavigationBar {
                        tabs.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = index == selectedIndex,
                                onClick = { selectedIndex = index },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            PulseNavHost(
                selected = tabs[selectedIndex],
                modifier = Modifier.padding(innerPadding)
            )
        }

        if (showNowPlaying) {
            NowPlayingScreen(player, playerState, onClose = { showNowPlaying = false })
        }
    }
}
