package com.example.pulse_music_player.data.repo

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

private val Context.relativeGraphDataStore by preferencesDataStore(name = "relative_graphs")

private fun rangeKey(eventId: Long) = stringPreferencesKey("range_$eventId")

/**
 * Which events have a relative graph, and where it lands. Kept out of the database, so no
 * schema change is needed. The library export does not contain it.
 */
class RelativeGraphStore(context: Context) {
    private val store = context.applicationContext.relativeGraphDataStore

    /** Null when the event's graph is not relative. */
    suspend fun load(eventId: Long): EnergyRange? =
        store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()[rangeKey(eventId)]?.let(::decodeRange)

    /** Null turns the relative graph off. False when it could not be saved. */
    suspend fun save(eventId: Long, range: EnergyRange?): Boolean = try {
        store.edit {
            if (range == null) it.remove(rangeKey(eventId)) else it[rangeKey(eventId)] = encodeRange(range)
        }
        true
    } catch (e: IOException) {
        false
    }
}
