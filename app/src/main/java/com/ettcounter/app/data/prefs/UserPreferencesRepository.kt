package com.ettcounter.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ettcounter.app.model.HandPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Extension property providing the application's Preferences DataStore instance.
private val Context.dataStore by preferencesDataStore(name = "ettcounter_prefs")

// Immutable snapshot of user-configurable shot classification preferences.
data class UserPreferences(
    // Preferred hand setting used when classifying forehand vs backhand shots.
    val handPreference: HandPreference = HandPreference.AUTO,
    // Half-width of the center deadzone in meters for classifying middle shots.
    val deadzoneMeters: Float = 0.05f
)

// Repository wrapping Jetpack DataStore reads and writes for UserPreferences.
class UserPreferencesRepository(private val context: Context) {

    // DataStore preference keys for persisted user settings.
    private object Keys {
        // Key storing the ordinal of HandPreference.
        val HAND_PREF = intPreferencesKey("hand_preference")
        // Key storing the center deadzone width in meters.
        val DEADZONE_METERS = floatPreferencesKey("deadzone_meters")
    }

    // Stream emitting updated UserPreferences whenever stored values change.
    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            handPreference = HandPreference.entries.getOrElse(prefs[Keys.HAND_PREF] ?: 0) {
                HandPreference.AUTO
            },
            deadzoneMeters = prefs[Keys.DEADZONE_METERS] ?: 0.05f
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
}
