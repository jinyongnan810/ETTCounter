package com.ettcounter.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ettcounter.app.model.HandPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ettcounter_prefs")

data class UserPreferences(
    val handPreference: HandPreference = HandPreference.AUTO,
    val deadzoneMeters: Float = 0.05f,
    val countServesSeparately: Boolean = true,
    val ttsMilestoneInterval: Int = 25,
    val playShotChimes: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val HAND_PREF = intPreferencesKey("hand_preference")
        val DEADZONE_METERS = floatPreferencesKey("deadzone_meters")
        val COUNT_SERVES_SEPARATELY = booleanPreferencesKey("count_serves_separately")
        val TTS_MILESTONE_INTERVAL = intPreferencesKey("tts_milestone_interval")
        val PLAY_SHOT_CHIMES = booleanPreferencesKey("play_shot_chimes")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            handPreference = HandPreference.entries.getOrElse(prefs[Keys.HAND_PREF] ?: 0) {
                HandPreference.AUTO
            },
            deadzoneMeters = prefs[Keys.DEADZONE_METERS] ?: 0.05f,
            countServesSeparately = prefs[Keys.COUNT_SERVES_SEPARATELY] ?: true,
            ttsMilestoneInterval = prefs[Keys.TTS_MILESTONE_INTERVAL] ?: 25,
            playShotChimes = prefs[Keys.PLAY_SHOT_CHIMES] ?: false
        )
    }

    suspend fun setHandPreference(pref: HandPreference) {
        context.dataStore.edit { it[Keys.HAND_PREF] = pref.ordinal }
    }

    suspend fun setDeadzoneMeters(meters: Float) {
        context.dataStore.edit { it[Keys.DEADZONE_METERS] = meters }
    }

    suspend fun setCountServesSeparately(separate: Boolean) {
        context.dataStore.edit { it[Keys.COUNT_SERVES_SEPARATELY] = separate }
    }

    suspend fun setTtsMilestoneInterval(interval: Int) {
        context.dataStore.edit { it[Keys.TTS_MILESTONE_INTERVAL] = interval }
    }

    suspend fun setPlayShotChimes(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAY_SHOT_CHIMES] = enabled }
    }
}
