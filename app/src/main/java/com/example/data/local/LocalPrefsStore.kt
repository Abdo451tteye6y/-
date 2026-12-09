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
private const val SYNC_PREFS_NAME = "rafiq_sync_prefs"
private const val KEY_SYNC_NIGHT = "night_reading_mode"
private const val KEY_SYNC_FONT_SCALE = "reading_font_scale"

class LocalPrefsStore(context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.rafiqDataStore
    private val syncPrefs = appContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)

    private object Keys {
        val NIGHT_READING = booleanPreferencesKey("night_reading_mode")
        val FONT_SCALE = doublePreferencesKey("reading_font_scale")
    }

    fun getNightReadingSync(): Boolean =
        syncPrefs.getBoolean(KEY_SYNC_NIGHT, true)

    fun getFontScaleSync(): Float =
        syncPrefs.getFloat(KEY_SYNC_FONT_SCALE, 1.0f).coerceIn(0.8f, 1.6f)

    fun syncNightReadingImmediate(enabled: Boolean) {
        if (syncPrefs.getBoolean(KEY_SYNC_NIGHT, true) != enabled || !syncPrefs.contains(KEY_SYNC_NIGHT)) {
            syncPrefs.edit().putBoolean(KEY_SYNC_NIGHT, enabled).apply()
        }
    }

    fun syncFontScaleImmediate(scale: Double) {
        val clamped = scale.coerceIn(0.8, 1.6).toFloat()
        if (syncPrefs.getFloat(KEY_SYNC_FONT_SCALE, 1.0f) != clamped || !syncPrefs.contains(KEY_SYNC_FONT_SCALE)) {
            syncPrefs.edit().putFloat(KEY_SYNC_FONT_SCALE, clamped).apply()
        }
    }

    val nightReadingFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        val value = prefs[Keys.NIGHT_READING] ?: getNightReadingSync()
        syncNightReadingImmediate(value)
        value
    }

    val fontScaleFlow: Flow<Double> = dataStore.data.map { prefs ->
        val value = prefs[Keys.FONT_SCALE] ?: getFontScaleSync().toDouble()
        syncFontScaleImmediate(value)
        value
    }

    suspend fun setNightReading(enabled: Boolean) {
        syncPrefs.edit().putBoolean(KEY_SYNC_NIGHT, enabled).commit()
        dataStore.edit { it[Keys.NIGHT_READING] = enabled }
    }

    suspend fun setFontScale(scale: Double) {
        val clamped = scale.coerceIn(0.8, 1.6)
        syncPrefs.edit().putFloat(KEY_SYNC_FONT_SCALE, clamped.toFloat()).commit()
        dataStore.edit { it[Keys.FONT_SCALE] = clamped }
    }
}
