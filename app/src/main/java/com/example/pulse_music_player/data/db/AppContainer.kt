package com.example.pulse_music_player

import android.content.Context
import com.example.pulse_music_player.data.db.PulseDatabase

/** Hand-written dependency holder (no Hilt). Repositories get added here in later sessions. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: PulseDatabase by lazy { PulseDatabase.build(appContext) }

    val trackDao get() = database.trackDao()
    val tagDao get() = database.tagDao()
    val playlistDao get() = database.playlistDao()
    val eventDao get() = database.eventDao()
}