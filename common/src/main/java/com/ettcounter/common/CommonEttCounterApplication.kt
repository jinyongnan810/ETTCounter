package com.ettcounter.common

import android.app.Application
import com.ettcounter.common.data.db.EttCounterDatabase
import com.ettcounter.common.data.prefs.QuestEndpointStore
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.sync.HttpLogSyncManager
import com.ettcounter.common.sync.QuestDiscoveryState
import com.ettcounter.common.sync.QuestEndpointFormatter
import com.ettcounter.common.sync.QuestLanScanner
import com.ettcounter.common.update.ApkUpdateManager
import com.ettcounter.common.update.AppPlatform
import com.ettcounter.common.update.AppUpdateChecker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Shared Application base initializing Room, DataStore endpoint config, and HTTP log sync dependencies.
open class CommonEttCounterApplication(
    // True for standalone Android phone/tablet app (requires Quest IP), false for on-headset Meta Quest app.
    val requiresRemoteQuestHost: Boolean = false
) : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialEndpointReady = CompletableDeferred<String>()
    private val autoSyncPersistMutex = Mutex()
    @Volatile
    private var autoSyncToggledLocally: Boolean = false

    // Backing state flow tracking the latest HTTP log sync status.
    private val _connectionState = MutableStateFlow<ServerConnectionState>(ServerConnectionState.Idle)
    // Observable sync status displayed in the UI header and status banner.
    val connectionState: StateFlow<ServerConnectionState> = _connectionState.asStateFlow()

    // Backing state flow tracking the latest manual LAN Quest discovery scan.
    private val _questDiscoveryState = MutableStateFlow<QuestDiscoveryState>(QuestDiscoveryState.Idle)
    // Observable manual Quest discovery state displayed in setup cards and Settings.
    val questDiscoveryState: StateFlow<QuestDiscoveryState> = _questDiscoveryState.asStateFlow()

    // Persisted raw Quest IP/host input (used when requiresRemoteQuestHost is true).
    private val _questHostInput = MutableStateFlow("")
    val questHostInput: StateFlow<String> = _questHostInput.asStateFlow()

    // Persisted flag tracking whether the connection diagnostics banner was dismissed by the user.
    private val _diagnosticsDismissed = MutableStateFlow(false)
    val diagnosticsDismissed: StateFlow<Boolean> = _diagnosticsDismissed.asStateFlow()

    // Persisted flag tracking whether the Quest IP setup banner was dismissed by the user.
    private val _ipSetupDismissed = MutableStateFlow(false)
    val ipSetupDismissed: StateFlow<Boolean> = _ipSetupDismissed.asStateFlow()

    // Persisted flag tracking whether MetaQuest 15-second foreground auto-sync is enabled.
    private val _autoSyncEnabled = MutableStateFlow(false)
    val autoSyncEnabled: StateFlow<Boolean> = _autoSyncEnabled.asStateFlow()

    // Platform distribution target used to resolve the matching GitHub Release APK asset.
    val appPlatform: AppPlatform = if (requiresRemoteQuestHost) AppPlatform.ANDROID else AppPlatform.METAQUEST

    // DataStore wrapper persisting the remote Meta Quest host IP.
    val endpointStore: QuestEndpointStore by lazy { QuestEndpointStore(this) }

    // GitHub Releases update checker (reads latest.json with /releases/latest redirect fallback).
    val appUpdateChecker: AppUpdateChecker by lazy { AppUpdateChecker() }

    // Downloads release APKs into cacheDir/updates, invokes the package installer, and cleans up cached APKs.
    val apkUpdateManager: ApkUpdateManager by lazy { ApkUpdateManager(this) }

    // Singleton Room database instance for persisted shots, matches, and sessions.
    val database: EttCounterDatabase by lazy { EttCounterDatabase.getInstance(this) }

    // Manual Wi-Fi LAN scanner probing port 8090 for an active ETT FileShareManager server.
    open val questLanScanner: QuestLanScanner by lazy { QuestLanScanner() }

    // Coordinator that fetches and ingests ETT log files from the configured HTTP server.
    val syncManager: HttpLogSyncManager by lazy {
        HttpLogSyncManager(
            dao = database.dao(),
            baseUrlProvider = ::resolveActiveBaseUrl,
            onProgressState = { state -> _connectionState.value = state }
        )
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Ensure any leftover update APK from an earlier install or cancelled flow is cleaned up at startup.
            ApkUpdateManager.cleanupDownloadedApks(this@CommonEttCounterApplication)
            _diagnosticsDismissed.value = endpointStore.diagnosticsDismissedFlow.first()
            _ipSetupDismissed.value = endpointStore.ipSetupDismissedFlow.first()
            if (requiresRemoteQuestHost) {
                val initial = endpointStore.rawHostFlow.first()
                _questHostInput.value = initial
                if (_connectionState.value is ServerConnectionState.Idle &&
                    QuestEndpointFormatter.parse(initial) !is QuestEndpointFormatter.EndpointParseResult.Valid
                ) {
                    _connectionState.value = ServerConnectionState.HostNotConfigured
                }
                initialEndpointReady.complete(initial)
            } else {
                val persistedAutoSync = endpointStore.autoSyncEnabledFlow.first()
                autoSyncPersistMutex.withLock {
                    if (!autoSyncToggledLocally) {
                        _autoSyncEnabled.value = persistedAutoSync
                    }
                }
                initialEndpointReady.complete("127.0.0.1")
            }
        }
    }

    // Resolves the HTTP base URL for sync requests, or null when a remote Quest IP is required but unconfigured.
    open fun resolveActiveBaseUrl(): String? {
        if (!requiresRemoteQuestHost) {
            return HttpLogSyncManager.DEFAULT_BASE_URL
        }
        val parsed = QuestEndpointFormatter.parse(_questHostInput.value)
        return (parsed as? QuestEndpointFormatter.EndpointParseResult.Valid)?.baseUrl
    }

    // Resolves the user-facing host:port label for diagnostics and status chips, if configured.
    fun resolveEndpointDisplay(rawInput: String = _questHostInput.value): String? {
        if (!requiresRemoteQuestHost) {
            return "127.0.0.1:${QuestEndpointFormatter.DEFAULT_ETT_PORT}"
        }
        val parsed = QuestEndpointFormatter.parse(rawInput)
        return (parsed as? QuestEndpointFormatter.EndpointParseResult.Valid)?.displayHostPort
    }

    // Waits for initial DataStore endpoint load so foreground sync doesn't flash stale errors.
    suspend fun awaitInitialEndpointLoaded(): String = initialEndpointReady.await()

    // Updates the in-memory and persisted remote Quest host input immediately.
    suspend fun persistQuestHost(cleanedInput: String) {
        _questHostInput.value = cleanedInput
        endpointStore.setRawHost(cleanedInput)
    }

    // Updates the shared connection state after a sync cycle or history reset.
    fun updateConnectionState(state: ServerConnectionState) {
        _connectionState.value = state
    }

    // Updates the shared manual LAN discovery state for setup and Settings UI.
    fun updateQuestDiscoveryState(state: QuestDiscoveryState) {
        _questDiscoveryState.value = state
    }

    // Marks the connection diagnostics panel as permanently dismissed by the user.
    suspend fun dismissDiagnosticsPanel() {
        _diagnosticsDismissed.value = true
        endpointStore.setDiagnosticsDismissed(true)
    }

    // Marks the Quest IP setup panel as permanently dismissed by the user.
    suspend fun dismissIpSetupPanel() {
        _ipSetupDismissed.value = true
        endpointStore.setIpSetupDismissed(true)
    }

    // Resets banner dismissals after a manual scan discovers a Quest endpoint.
    suspend fun clearDiagnosticsAndSetupDismissals() {
        _diagnosticsDismissed.value = false
        _ipSetupDismissed.value = false
        endpointStore.setDiagnosticsDismissed(false)
        endpointStore.setIpSetupDismissed(false)
    }

    // Updates the in-memory MetaQuest 15-second foreground auto-sync flag synchronously.
    fun updateAutoSyncEnabled(enabled: Boolean) {
        if (requiresRemoteQuestHost) return
        autoSyncToggledLocally = true
        _autoSyncEnabled.value = enabled
    }

    // Serializes persisting the latest auto-sync preference to DataStore so rapid toggles never reorder.
    suspend fun persistAutoSyncEnabled() {
        if (requiresRemoteQuestHost) return
        autoSyncPersistMutex.withLock {
            endpointStore.setAutoSyncEnabled(_autoSyncEnabled.value)
        }
    }

    // Updates and persists whether periodic 15-second foreground auto-sync is enabled (MetaQuest only).
    suspend fun setAutoSyncEnabled(enabled: Boolean) {
        if (requiresRemoteQuestHost) return
        updateAutoSyncEnabled(enabled)
        persistAutoSyncEnabled()
    }
}
