package com.example.pulse_music_player.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.pulse_music_player.MainActivity
import com.example.pulse_music_player.PulseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the player. Media3 provides the notification, the lock-screen controls and the
 * foreground state, and keeps playing after the app is swiped away. The queue is saved
 * as it changes and restored (paused) when the service starts with an empty player.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    // Main thread, because the player must be used from the thread that built it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null
    private lateinit var queueStore: QueueStore
    private var autoVolume: AutoVolume? = null

    override fun onCreate() {
        super.onCreate()
        queueStore = QueueStore(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Some files have no table of positions. An event starts songs further in, so the player
        // has to be able to work the place out from the size of the file.
        val formats = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, formats))
            // Handles audio focus: pauses for a call and resumes when it ends.
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
            .setWakeMode(C.WAKE_MODE_LOCAL) // Keep playing local files with the screen off.
            .build()

        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_POSITION_DISCONTINUITY, // Seeks, also while paused.
                        Player.EVENT_IS_PLAYING_CHANGED
                    )
                ) {
                    saveQueue(player)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // While playing, save the position every 10 seconds.
                saveJob?.cancel()
                saveJob = if (isPlaying) {
                    scope.launch {
                        while (true) {
                            delay(10_000)
                            saveQueue(player)
                        }
                    }
                } else {
                    null
                }
            }
        })

        // Tapping the notification opens the app without stacking a second screen.
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .build()

        autoVolume = AutoVolume(this, player, scope).also { it.start() }
        restoreQueue(player)
    }

    private fun saveQueue(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) return
        val ids = ArrayList<Long>(count)
        for (i in 0 until count) {
            ids += player.getMediaItemAt(i).mediaId.toLongOrNull() ?: return
        }
        val saved = SavedQueue(ids, player.currentMediaItemIndex, player.currentPosition)
        queueStore.saveAsync(saved)
    }

    /** Puts the last queue back, paused. Does nothing if something is already queued. */
    private fun restoreQueue(player: Player) {
        scope.launch {
            val saved = queueStore.load() ?: return@launch
            val container = (application as PulseApp).container
            val byId = withContext(Dispatchers.IO) { container.trackDao.getAll() }
                .associateBy { it.mediaStoreId }
            val plan = planRestore(saved, byId.keys) ?: return@launch

            // The user may have started something while the database was loading.
            if (player.mediaItemCount > 0) return@launch
            player.setMediaItems(
                plan.ids.map { byId.getValue(it).toMediaItem() },
                plan.index,
                plan.positionMs
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        mediaSession?.player?.let { saveQueue(it) }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        autoVolume?.release()
        autoVolume = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
