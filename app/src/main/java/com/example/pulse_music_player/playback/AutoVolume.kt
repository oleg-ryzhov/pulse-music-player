package com.example.pulse_music_player.playback

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.pulse_music_player.audio.AutoVolumeStore
import com.example.pulse_music_player.audio.SongMeter
import com.example.pulse_music_player.audio.boostMillibels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RAMP_STEPS = 15
private const val RAMP_STEP_MS = 100L

/**
 * Turns quiet songs up while they play. The current and the next song are measured
 * in the background. Used on the main thread only, like the player itself.
 */
@OptIn(UnstableApi::class)
class AutoVolume(
    context: Context,
    private val player: ExoPlayer,
    private val scope: CoroutineScope
) : Player.Listener {
    private val store = AutoVolumeStore(context)
    private val meter = SongMeter(context)

    private var enabled = false
    private var enhancer: LoudnessEnhancer? = null
    private var gain = 0
    private var job: Job? = null
    private var songs: Pair<String?, String?>? = null
    private val unreadable = mutableSetOf<String>()

    fun start() {
        player.addListener(this)
        attach(player.audioSessionId)
        scope.launch {
            store.enabled.collect {
                enabled = it
                refresh(force = true)
            }
        }
    }

    fun release() {
        player.removeListener(this)
        job?.cancel()
        enhancer?.release()
        enhancer = null
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        attach(audioSessionId)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED
            )
        ) {
            refresh(force = false)
        }
    }

    private fun refresh(force: Boolean) {
        val current = player.currentMediaItem
        val nextIndex = player.nextMediaItemIndex
        val next = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex)
        val now = current?.mediaId to next?.mediaId
        if (!force && now == songs) return
        val sameSong = now.first == songs?.first
        songs = now

        job?.cancel()
        // The mix of an event has no numeric id. Its songs are already equally loud.
        if (!enabled || current?.mediaId?.toLongOrNull() == null) {
            setGain(0)
            return
        }
        job = scope.launch {
            val cached = store.loudness(current.mediaId)
            if (cached != null) {
                setGain(boostMillibels(cached))
            } else {
                // A new song must not keep the previous song's boost.
                if (!sameSong) setGain(0)
                measure(current)?.let { rampTo(boostMillibels(it)) }
            }
            if (next != null && store.loudness(next.mediaId) == null) measure(next)
        }
    }

    private suspend fun measure(item: MediaItem): Double? {
        if (item.mediaId in unreadable) return null
        val uri = item.localConfiguration?.uri ?: return null
        val loudness = meter.loudnessDb(uri)
        if (loudness == null) {
            unreadable.add(item.mediaId)
        } else {
            store.saveLoudness(item.mediaId, loudness)
        }
        return loudness
    }

    /** A gradual change, because this one happens in the middle of a song. */
    private suspend fun rampTo(target: Int) {
        val from = gain
        for (step in 1..RAMP_STEPS) {
            setGain(from + (target - from) * step / RAMP_STEPS)
            delay(RAMP_STEP_MS)
        }
    }

    private fun attach(sessionId: Int) {
        enhancer?.release()
        enhancer = null
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        enhancer = try {
            LoudnessEnhancer(sessionId)
        } catch (e: RuntimeException) {
            null // This phone has no such effect. Songs play as they are.
        }
        setGain(gain)
    }

    private fun setGain(millibels: Int) {
        gain = millibels
        val effect = enhancer ?: return
        try {
            effect.setTargetGain(millibels)
            effect.enabled = millibels > 0
        } catch (e: RuntimeException) {
            // The effect was taken away by the system.
        }
    }
}
