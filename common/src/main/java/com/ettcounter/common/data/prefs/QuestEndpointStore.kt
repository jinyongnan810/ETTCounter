package com.ettcounter.common.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.questSettingsDataStore by preferencesDataStore(name = "ettcounter_settings")

// Persists the user-configured Meta Quest host/IP input and UI dismissal preferences using DataStore.
class QuestEndpointStore(private val context: Context) {

    private val questHostKey = stringPreferencesKey("quest_host_input")
    private val diagnosticsDismissedKey = booleanPreferencesKey("diagnostics_dismissed")
    private val ipSetupDismissedKey = booleanPreferencesKey("ip_setup_dismissed")

    // Emits the stored raw Quest IP/host input, or empty string when not configured.
    val rawHostFlow: Flow<String> = context.questSettingsDataStore.data.map { prefs ->
        prefs[questHostKey].orEmpty()
    }

    // Emits whether the user has permanently dismissed the connection-failed diagnostics panel.
    val diagnosticsDismissedFlow: Flow<Boolean> = context.questSettingsDataStore.data.map { prefs ->
        prefs[diagnosticsDismissedKey] ?: false
    }

    // Emits whether the user has permanently dismissed the Quest IP setup onboarding panel.
    val ipSetupDismissedFlow: Flow<Boolean> = context.questSettingsDataStore.data.map { prefs ->
        prefs[ipSetupDismissedKey] ?: false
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

    // Persists whether the connection diagnostics panel has been closed by the user.
    suspend fun setDiagnosticsDismissed(dismissed: Boolean) {
        context.questSettingsDataStore.edit { prefs ->
            prefs[diagnosticsDismissedKey] = dismissed
        }
    }

    // Persists whether the Quest IP setup panel has been closed by the user.
    suspend fun setIpSetupDismissed(dismissed: Boolean) {
        context.questSettingsDataStore.edit { prefs ->
            prefs[ipSetupDismissedKey] = dismissed
        }
    }
}
