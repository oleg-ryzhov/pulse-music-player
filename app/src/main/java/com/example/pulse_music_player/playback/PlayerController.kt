package com.example.pulse_music_player.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.pulse_music_player.data.db.Track
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class QueueItem(val title: String, val artist: String?)

data class PlayerState(
    val isPlaying: Boolean = false,
    val mediaStoreId: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long = 0,
    val queue: List<QueueItem> = emptyList(),
    val queueIndex: Int = 0,
    val error: String? = null
)

/** The UI's handle on PlaybackService. Call every function from the main thread. */
class PlayerController(context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var pending: ListenableFuture<MediaController>? = null
    private val queuedActions = mutableListOf<(MediaController) -> Unit>()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            publish(player, events.contains(Player.EVENT_TIMELINE_CHANGED))
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            controller.release()
            this@PlayerController.controller = null
            pending = null
            _state.value = PlayerState()
        }
    }

    /** Safe to call repeatedly. */
    fun connect() {
        if (controller != null || pending != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token)
            .setListener(controllerListener)
            .buildAsync()
        pending = future
        future.addListener({
            pending = null
            try {
                val ready = future.get()
                controller = ready
                ready.addListener(playerListener)
                publish(ready, queueChanged = true)
                queuedActions.forEach { it(ready) }
            } catch (e: Exception) {
                _state.value = PlayerState(error = "Could not start playback: ${e.message}")
            }
            queuedActions.clear()
        }, ContextCompat.getMainExecutor(appContext))
    }

    /** Replaces the queue with these tracks and starts at startIndex. */
    fun play(tracks: List<Track>, startIndex: Int = 0) {
        if (startIndex !in tracks.indices) return
        val items = tracks.map { it.toMediaItem() }
        withController {
            it.setMediaItems(items, startIndex, C.TIME_UNSET)
            it.prepare()
            it.play()
        }
    }

    fun togglePlayPause() = withController {
        if (it.playWhenReady && it.playbackState != Player.STATE_ENDED &&
            it.playbackState != Player.STATE_IDLE
        ) {
            it.pause()
        } else {
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            if (it.playbackState == Player.STATE_ENDED) it.seekToDefaultPosition()
            it.play()
        }
    }

    fun next() = withController { it.seekToNext() }

    fun previous() = withController { it.seekToPrevious() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    /** Jumps to a position in the queue and plays it. */
    fun skipTo(index: Int) = withController {
        if (index in 0 until it.mediaItemCount) {
            it.seekToDefaultPosition(index)
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.play()
        }
    }

    /** Poll this for a seek bar. */
    fun positionMs(): Long = controller?.currentPosition ?: 0

    private fun withController(action: (MediaController) -> Unit) {
        val ready = controller
        if (ready != null) {
            action(ready)
        } else {
            queuedActions += action
            connect()
        }
    }

    private fun publish(player: Player, queueChanged: Boolean) {
        val item = player.currentMediaItem
        // Rebuilding the queue is only needed when it changes, not on every play or pause.
        val queue = if (queueChanged) {
            List(player.mediaItemCount) { index ->
                val metadata = player.getMediaItemAt(index).mediaMetadata
                QueueItem(
                    title = metadata.title?.toString() ?: "Unknown title",
                    artist = metadata.artist?.toString()
                )
            }
        } else {
            _state.value.queue
        }
        _state.value = PlayerState(
            isPlaying = player.playWhenReady &&
                    player.playbackState != Player.STATE_ENDED &&
                    player.playbackState != Player.STATE_IDLE,
            mediaStoreId = item?.mediaId?.toLongOrNull(),
            title = player.mediaMetadata.title?.toString(),
            artist = player.mediaMetadata.artist?.toString(),
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            queue = queue,
            queueIndex = player.currentMediaItemIndex,
            error = player.playerError?.errorCodeName
        )
    }

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(mediaStoreId.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .build()
            )
            .build()
}
