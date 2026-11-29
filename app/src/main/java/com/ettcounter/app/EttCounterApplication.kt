package com.ettcounter.app

import android.app.Application
import com.ettcounter.app.data.db.EttCounterDatabase
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.sync.HttpLogSyncManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Application class that initializes shared database and log sync dependencies.
class EttCounterApplication : Application() {

    // Backing state flow tracking the latest HTTP log sync status.
    private val _connectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Idle)
    // Observable sync status displayed in the UI header and status banner.
    val connectionState: StateFlow<ServerConnectionState> = _connectionState.asStateFlow()

    // Singleton Room database instance for persisted shots, matches, and sessions.
    val database: EttCounterDatabase by lazy { EttCounterDatabase.getInstance(this) }

    // Coordinator that fetches and ingests ETT log files from the local HTTP server.
    val syncManager: HttpLogSyncManager by lazy {
        HttpLogSyncManager(
            dao = database.dao(),
            onProgressState = { state -> _connectionState.value = state }
        )
    }

    // Updates the shared connection state after a sync cycle or history reset.
    fun updateConnectionState(state: ServerConnectionState) {
        _connectionState.value = state
    }
}
