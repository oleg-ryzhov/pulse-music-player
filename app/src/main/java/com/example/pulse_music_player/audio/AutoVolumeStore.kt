package com.example.pulse_music_player.audio

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.autoVolumeDataStore by preferencesDataStore(name = "auto_volume")

private val ENABLED = booleanPreferencesKey("enabled")

private fun loudnessKey(trackId: String) = floatPreferencesKey("loudness_$trackId")

/**
 * The on/off switch, and the measured loudness of each song so it is measured once.
 * Kept out of the database, so no schema change is needed.
 */
class AutoVolumeStore(context: Context) {
    private val store = context.applicationContext.autoVolumeDataStore

    private val data = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    /** Off until the user turns it on. */
    val enabled: Flow<Boolean> = data.map { it[ENABLED] ?: false }.distinctUntilChanged()

    suspend fun setEnabled(value: Boolean) {
        try {
            store.edit { it[ENABLED] = value }
        } catch (e: IOException) {
            // The switch stays where it was.
        }
    }

    suspend fun loudness(trackId: String): Double? =
        data.first()[loudnessKey(trackId)]?.toDouble()

    suspend fun saveLoudness(trackId: String, loudnessDb: Double) {
        try {
            store.edit { it[loudnessKey(trackId)] = loudnessDb.toFloat() }
        } catch (e: IOException) {
            // It gets measured again next time.
        }
    }
}
