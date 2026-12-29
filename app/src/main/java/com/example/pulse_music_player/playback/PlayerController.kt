package com.example.pulse_music_player.playback

import android.os.Looper
import android.os.Handler
import android.widget.Toast
import android.net.Uri
import android.provider.MediaStore
import android.content.ContentUris
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.mix.EventMix
import com.example.pulse_music_player.data.mix.MIX_ID
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One song in the queue, as the screens show it. */
data class QueueItem(
    val title: String,
    val artist: String?,
    val mediaStoreId: Long? = null
)

/** What the player is doing now, for the screens. */
data class PlayerState(
    val isPlaying: Boolean = false,
    val mediaStoreId: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long = 0,
    val queue: List<QueueItem> = emptyList(),
    val queueIndex: Int = 0,
    val shuffled: Boolean = false,
    /** One of the Player.REPEAT_MODE_ values. */
    val repeatMode: Int = 0,
    val error: String? = null
) {
    /** Something is in the player: a song, or the mix of an event, which has no song id. */
    val loaded: Boolean get() = queue.isNotEmpty()
}

/** The part of a song an event plays: [lengthMs] from [startMs] on. */
class PlannedClip(val track: Track, val startMs: Long, val lengthMs: Long)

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

    /** Set while an event plays. Other music would break its timing, so it is refused. */
    var eventRunning = false

    private fun refusedForEvent(): Boolean {
        if (eventRunning) {
            Toast.makeText(
                appContext, "An event is playing. Stop it in Events first.", Toast.LENGTH_SHORT
            ).show()
        }
        return eventRunning
    }

    /** Replaces the queue with these tracks and starts at startIndex. */
    fun play(tracks: List<Track>, startIndex: Int = 0) = play(tracks, startIndex, order = null)

    /** [order] is the unshuffled order when [tracks] were shuffled. */
    private fun play(tracks: List<Track>, startIndex: Int, order: List<String>?) {
        if (startIndex !in tracks.indices || refusedForEvent()) return
        val items = tracks.map { it.toMediaItem() }
        withController {
            unshuffled = order
            it.setMediaItems(items, startIndex, C.TIME_UNSET)
            it.prepare()
            it.play()
        }
    }

    /** Plays one song from [positionMs] on. */
    fun playFrom(track: Track, positionMs: Long) {
        if (refusedForEvent()) return
        withController {
            unshuffled = null
            it.setMediaItem(track.toMediaItem(), positionMs.coerceAtLeast(0))
            it.prepare()
            it.play()
        }
    }

    /** Plays these right after the current track. Starts them when no songs are queued. */
    fun playNext(tracks: List<Track>) = insert(tracks, afterCurrent = true)

    /** Adds these to the end of the queue. Starts them when no songs are queued. */
    fun addToQueue(tracks: List<Track>) = insert(tracks, afterCurrent = false)

    private fun insert(tracks: List<Track>, afterCurrent: Boolean) {
        if (tracks.isEmpty() || refusedForEvent()) return
        val items = tracks.map { it.toMediaItem() }
        withController {
            // A whole evening is no part of a queue of songs, so a mix gives way to them.
            val mix = it.currentMediaItem?.mediaId?.startsWith(MIX_ID) == true
            if (it.mediaItemCount == 0 || mix) {
                it.setMediaItems(items, 0, C.TIME_UNSET)
                it.prepare()
                it.play()
            } else {
                val at = if (afterCurrent) it.currentMediaItemIndex + 1 else it.mediaItemCount
                it.addMediaItems(at, items)
            }
        }
    }

    /** Replaces what comes after [index], so the song playing now is not interrupted. */
    fun replaceAfter(index: Int, items: List<PlannedClip>) {
        val media = clipped(items.drop(index + 1))
        withController { it.replaceMediaItems(index + 1, it.mediaItemCount, media) }
    }

    private fun clipped(items: List<PlannedClip>): List<MediaItem> = items.map { clip ->
        val item = clip.track.toMediaItem()
        val end = clip.startMs + clip.lengthMs
        if (clip.startMs == 0L && end >= clip.track.durationMs) return@map item
        val part = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(clip.startMs)
        // Without an end the player goes on to the real one, which the library may have rounded.
        if (end < clip.track.durationMs) part.setEndPositionMs(end)
        item.buildUpon().setClippingConfiguration(part.build()).build()
    }

    /**
     * Plays only the planned part of each track, starting at [index]. Positions, also those in
     * [snapshot], then count from the start of that part.
     */
    fun playClipped(items: List<PlannedClip>, index: Int, positionMs: Long) {
        val media = clipped(items)
        withController {
            it.repeatMode = Player.REPEAT_MODE_OFF
            it.shuffleModeEnabled = false
            unshuffled = null
            it.setMediaItems(media, index, positionMs)
            it.prepare()
            it.play()
        }
    }

    /** Plays the one file with a whole event from [positionMs] on. */
    fun playMix(mix: EventMix, positionMs: Long) {
        val item = MediaItem.Builder()
            .setMediaId(mix.mediaId)
            .setUri(Uri.fromFile(mix.file))
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(mix.name).setArtist("Final mix").build()
            )
            .build()
        withController {
            it.repeatMode = Player.REPEAT_MODE_OFF
            it.shuffleModeEnabled = false
            unshuffled = null
            it.volume = 1f
            it.setMediaItem(item, positionMs)
            it.prepare()
            it.play()
        }
    }

    /** Plays a part of a mix outside of its event, to check it. */
    fun listenToMix(mix: EventMix, positionMs: Long) {
        if (!refusedForEvent()) playMix(mix, positionMs.coerceAtLeast(0))
    }

    /** Empties the player if the mix of this event is in it. Another event may be playing its own. */
    fun removeMix(eventId: Long) = withController {
        if (it.currentMediaItem?.mediaId == MIX_ID + eventId) it.clearMediaItems()
    }

    /** What the player is doing right now, or null before it is connected. */
    fun snapshot(): Snapshot? = controller?.let { player ->
        Snapshot(
            ids = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
            playing = player.isPlaying,
            paused = !player.playWhenReady
        )
    }

    class Snapshot(
        val ids: List<String>,
        val index: Int,
        val positionMs: Long,
        val playing: Boolean,
        val paused: Boolean
    )

    fun seekToSpot(index: Int, positionMs: Long) = withController { it.seekTo(index, positionMs) }

    fun setVolume(volume: Float) = withController { it.volume = volume }

    fun pause() = withController { it.pause() }

    // The queue's order from before shuffling, as media ids. Null while not shuffled.
    private var unshuffled: List<String>? = null

    /**
     * Shuffles by reordering the queue itself, so the queue screen shows the real order
     * and "Play next" still means next.
     */
    fun toggleShuffle() = withController { player ->
        if (player.mediaItemCount == 0) return@withController
        val from = player.currentMediaItemIndex + 1
        val upcoming = (from until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val before = unshuffled
        val wanted = if (before == null) {
            unshuffled = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            upcoming.shuffled()
        } else {
            unshuffled = null
            val rank = before.withIndex().associate { it.value to it.index }
            upcoming.sortedBy { rank[it.mediaId] ?: Int.MAX_VALUE }
        }
        // A controller's items carry no file address, so it is put back.
        val items = wanted.map { item ->
            val uri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, item.mediaId.toLong()
            )
            item.buildUpon().setUri(uri).build()
        }
        player.replaceMediaItems(from, player.mediaItemCount, items)
        publish(player, queueChanged = true)
    }

    fun playShuffled(tracks: List<Track>) =
        play(tracks.shuffled(), 0, order = tracks.map { it.mediaStoreId.toString() })

    /** Off, then the whole queue, then one track. */
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun moveInQueue(from: Int, to: Int) = withController {
        if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) {
            it.moveMediaItem(from, to)
        }
    }

    fun removeFromQueue(index: Int) = withController {
        if (index in 0 until it.mediaItemCount) it.removeMediaItem(index)
    }

    fun clearUpcoming() = withController {
        val from = it.currentMediaItemIndex + 1
        if (from < it.mediaItemCount) it.removeMediaItems(from, it.mediaItemCount)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val _sleepAt = MutableStateFlow<Long?>(null)

    /** The wall-clock time the sleep timer pauses the music, or null when it is off. */
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    private val sleep = Runnable {
        _sleepAt.value = null
        if (!eventRunning) pause()
    }

    /** Pauses after [minutes]. Null turns the timer off. */
    fun setSleepTimer(minutes: Int?) {
        handler.removeCallbacks(sleep)
        _sleepAt.value = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        if (minutes != null) handler.postDelayed(sleep, minutes * 60_000L)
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

    fun next() = withController {
        it.seekToNext()
        recover(it)
    }

    fun previous() = withController {
        it.seekToPrevious()
        recover(it)
    }

    /** After a playback error the player is stopped until it is prepared again. */
    private fun recover(player: Player) {
        if (player.playerError != null) player.prepare()
    }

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
                    mediaStoreId = player.getMediaItemAt(index).mediaId.toLongOrNull(),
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
            shuffled = unshuffled != null,
            repeatMode = player.repeatMode,
            error = player.playerError?.errorCodeName
        )
    }
}
