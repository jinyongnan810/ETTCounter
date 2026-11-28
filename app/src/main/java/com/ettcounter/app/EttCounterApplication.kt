package com.ettcounter.app

import android.app.Application
import com.ettcounter.app.data.db.EttCounterDatabase
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.data.prefs.UserPreferencesRepository
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.sync.HttpLogSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

// Application class that initializes shared database, preferences, and log sync dependencies.
class EttCounterApplication : Application() {

    // Background IO coroutine scope tied to the application lifecycle.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Backing state flow tracking the latest HTTP log sync status.
    private val _connectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Idle)
    // Observable sync status displayed in the UI header and status banner.
    val connectionState: StateFlow<ServerConnectionState> = _connectionState.asStateFlow()

    // Singleton Room database instance for persisted shots, matches, and sessions.
    val database: EttCounterDatabase by lazy { EttCounterDatabase.getInstance(this) }
    // Repository managing DataStore-backed user settings.
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }

    // Hot StateFlow exposing the latest user preferences across the app.
    val preferencesState: StateFlow<UserPreferences> by lazy {
        preferencesRepository.preferencesFlow.stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferences()
        )
    }

    // Coordinator that fetches and ingests ETT log files from the local HTTP server.
    val syncManager: HttpLogSyncManager by lazy {
        HttpLogSyncManager(
            dao = database.dao(),
            handPreference = { preferencesState.value.handPreference },
            deadzoneMeters = { preferencesState.value.deadzoneMeters },
            onProgressState = { state -> _connectionState.value = state }
        )
    }

    // Updates the shared connection state after a sync cycle or history reset.
    fun updateConnectionState(state: ServerConnectionState) {
        _connectionState.value = state
    }
}
