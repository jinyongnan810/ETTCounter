package com.ettcounter.app

import android.app.Application
import com.ettcounter.app.data.db.EttCounterDatabase
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.data.prefs.UserPreferencesRepository
import com.ettcounter.app.service.MonitoringController
import com.ettcounter.app.sync.HttpLogSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class EttCounterApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: EttCounterDatabase by lazy { EttCounterDatabase.getInstance(this) }
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }

    val preferencesState: StateFlow<UserPreferences> by lazy {
        preferencesRepository.preferencesFlow.stateIn(
            scope = appScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferences()
        )
    }

    val syncManager: HttpLogSyncManager by lazy {
        HttpLogSyncManager(
            dao = database.dao(),
            handPreference = { preferencesState.value.handPreference },
            deadzoneMeters = { preferencesState.value.deadzoneMeters },
            onProgressState = { state ->
                MonitoringController.updateSnapshot { it.copy(connectionState = state) }
            }
        )
    }

    fun currentPreferences(): UserPreferences = preferencesState.value
}
