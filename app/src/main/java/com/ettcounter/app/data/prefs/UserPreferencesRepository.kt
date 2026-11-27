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

// Extension property providing the application's Preferences DataStore instance.
private val Context.dataStore by preferencesDataStore(name = "ettcounter_prefs")

// Immutable snapshot of user-configurable shot counting and audio preferences.
data class UserPreferences(
    // Preferred hand setting used when classifying forehand vs backhand shots.
    val handPreference: HandPreference = HandPreference.AUTO,
    // Half-width of the center deadzone in meters for classifying middle shots.
    val deadzoneMeters: Float = 0.05f,
    // Whether serves are counted separately instead of adding to rally wing totals.
    val countServesSeparately: Boolean = true,
    // Number of rally shots between spoken TTS milestone announcements (0 disables).
    val ttsMilestoneInterval: Int = 25,
    // Whether to play a short tone chime on each detected live shot.
    val playShotChimes: Boolean = false
)

// Repository wrapping Jetpack DataStore reads and writes for UserPreferences.
class UserPreferencesRepository(private val context: Context) {

    // DataStore preference keys for persisted user settings.
    private object Keys {
        // Key storing the ordinal of HandPreference.
        val HAND_PREF = intPreferencesKey("hand_preference")
        // Key storing the center deadzone width in meters.
        val DEADZONE_METERS = floatPreferencesKey("deadzone_meters")
        // Key storing whether serves are excluded from rally counts.
        val COUNT_SERVES_SEPARATELY = booleanPreferencesKey("count_serves_separately")
        // Key storing the shot interval for TTS milestone announcements.
        val TTS_MILESTONE_INTERVAL = intPreferencesKey("tts_milestone_interval")
        // Key storing whether per-shot audio chimes are enabled.
        val PLAY_SHOT_CHIMES = booleanPreferencesKey("play_shot_chimes")
    }

    // Stream emitting updated UserPreferences whenever stored values change.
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

    // Persists the selected dominant hand preference.
    suspend fun setHandPreference(pref: HandPreference) {
        context.dataStore.edit { it[Keys.HAND_PREF] = pref.ordinal }
    }

    // Persists the center deadzone threshold in meters.
    suspend fun setDeadzoneMeters(meters: Float) {
        context.dataStore.edit { it[Keys.DEADZONE_METERS] = meters }
    }

    // Persists whether serves should be tracked separately from rally wing counts.
    suspend fun setCountServesSeparately(separate: Boolean) {
        context.dataStore.edit { it[Keys.COUNT_SERVES_SEPARATELY] = separate }
    }

    // Persists the shot count interval for spoken TTS milestone announcements.
    suspend fun setTtsMilestoneInterval(interval: Int) {
        context.dataStore.edit { it[Keys.TTS_MILESTONE_INTERVAL] = interval }
    }

    // Persists whether live shot chime tones are enabled.
    suspend fun setPlayShotChimes(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAY_SHOT_CHIMES] = enabled }
    }
}
