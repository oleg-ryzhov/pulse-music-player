package com.example.pulse_music_player.data.mix

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.pulse_music_player.MainActivity
import com.example.pulse_music_player.PulseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val CHANNEL = "mix"

/** Media3 uses 1001 for the player's own notification. */
private const val NOTIFICATION = 2001
private const val CANCEL = "cancel"

/** Longer than any mix takes, so that a mistake can't empty the battery. */
private const val LONGEST_MS = 3 * 3_600_000L

/**
 * Keeps the phone working on a mix while the screen is off, and shows the progress. The work
 * itself is done by [EventMixer]; this ends when that does.
 *
 * Its type is media playback, because it prepares the music Pulse plays and that needs no
 * permission beyond those Pulse already has.
 */
class MixService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var awake: PowerManager.WakeLock? = null
    private val mixer get() = (application as PulseApp).container.eventMixer

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) mixer.cancel()
        // Android demands this in the first seconds, even when there is nothing left to do.
        ServiceCompat.startForeground(
            this, NOTIFICATION, notification(mixer.state.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pulse:mix")
                .apply { acquire(LONGEST_MS) }
            scope.launch {
                mixer.state.collect { state ->
                    if (state is EventMixState.Working) {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION, notification(state))
                    } else {
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(state: EventMixState): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Making a mix", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, MixService::class.java).setAction(CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val percent = ((state as? EventMixState.Working)?.share ?: 0f).times(100).toInt()
        val checking = (state as? EventMixState.Working)?.checking == true
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (checking) "Checking the songs" else "Making the final mix")
            .setContentText("$percent%")
            .setProgress(100, percent, false)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        awake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        /** Without the service the mix is still made, as long as Pulse stays open. */
        fun start(context: Context, report: (Throwable) -> Unit) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, MixService::class.java))
            } catch (e: IllegalStateException) {
                report(e)
            }
        }
    }
}
