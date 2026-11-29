package com.ettcounter.common.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.questSettingsDataStore by preferencesDataStore(name = "ettcounter_settings")

// Persists the user-configured Meta Quest host/IP input using Jetpack DataStore Preferences.
class QuestEndpointStore(private val context: Context) {

    private val questHostKey = stringPreferencesKey("quest_host_input")

    // Emits the stored raw Quest IP/host input, or empty string when not configured.
    val rawHostFlow: Flow<String> = context.questSettingsDataStore.data.map { prefs ->
        prefs[questHostKey].orEmpty()
    }

    // Saves or clears the stored Quest IP/host input.
    suspend fun setRawHost(value: String) {
        context.questSettingsDataStore.edit { prefs ->
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(questHostKey)
            } else {
                prefs[questHostKey] = trimmed
            }
        }
    }
}
