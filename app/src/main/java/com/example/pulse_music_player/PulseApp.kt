package com.example.pulse_music_player

import android.app.Application

class PulseApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.errorLog.install()
    }
}