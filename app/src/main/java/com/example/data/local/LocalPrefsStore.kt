package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.rafiqDataStore: DataStore<Preferences> by preferencesDataStore(name = "rafiq_prefs")

class LocalPrefsStore(context: Context) {
    private val dataStore = context.applicationContext.rafiqDataStore

    private object Keys {
        val NIGHT_READING = booleanPreferencesKey("night_reading_mode")
        val FONT_SCALE = doublePreferencesKey("reading_font_scale")
    }

    val nightReadingFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.NIGHT_READING] ?: true
    }

    val fontScaleFlow: Flow<Double> = dataStore.data.map { prefs ->
        prefs[Keys.FONT_SCALE] ?: 1.0
    }

    suspend fun setNightReading(enabled: Boolean) {
        dataStore.edit { it[Keys.NIGHT_READING] = enabled }
    }

    suspend fun setFontScale(scale: Double) {
        dataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.8, 1.6) }
    }
}
