package com.ettcounter.common.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.questSettingsDataStore by preferencesDataStore(name = "ettcounter_settings")

// Persists the user-configured Meta Quest host/IP input, UI dismissals, and app update preferences using DataStore.
class QuestEndpointStore(private val context: Context) {

    private val questHostKey = stringPreferencesKey("quest_host_input")
    private val diagnosticsDismissedKey = booleanPreferencesKey("diagnostics_dismissed")
    private val ipSetupDismissedKey = booleanPreferencesKey("ip_setup_dismissed")
    private val autoSyncEnabledKey = booleanPreferencesKey("auto_sync_enabled")
    private val lastUpdateCheckMillisKey = longPreferencesKey("last_update_check_millis")
    private val skippedUpdateVersionKey = stringPreferencesKey("skipped_update_version")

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

    // Emits whether periodic 15-second foreground auto-sync is enabled (default off).
    val autoSyncEnabledFlow: Flow<Boolean> = context.questSettingsDataStore.data.map { prefs ->
        prefs[autoSyncEnabledKey] ?: false
    }

    // Emits the epoch millis of the last successful GitHub Release check, or 0L if never checked.
    val lastUpdateCheckMillisFlow: Flow<Long> = context.questSettingsDataStore.data.map { prefs ->
        prefs[lastUpdateCheckMillisKey] ?: 0L
    }

    // Emits the release version skipped by the user, if any.
    val skippedUpdateVersionFlow: Flow<String?> = context.questSettingsDataStore.data.map { prefs ->
        prefs[skippedUpdateVersionKey]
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

    // Persists whether periodic 15-second foreground auto-sync is enabled.
    suspend fun setAutoSyncEnabled(enabled: Boolean) {
        context.questSettingsDataStore.edit { prefs ->
            prefs[autoSyncEnabledKey] = enabled
        }
    }

    // Persists the timestamp of the last successful release version check.
    suspend fun setLastUpdateCheckMillis(millis: Long) {
        context.questSettingsDataStore.edit { prefs ->
            prefs[lastUpdateCheckMillisKey] = millis
        }
    }

    // Saves or clears a skipped release version so auto-prompts don't reappear for that version.
    suspend fun setSkippedUpdateVersion(version: String?) {
        context.questSettingsDataStore.edit { prefs ->
            val trimmed = version?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                prefs.remove(skippedUpdateVersionKey)
            } else {
                prefs[skippedUpdateVersionKey] = trimmed
            }
        }
    }
}
