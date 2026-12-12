package com.ettcounter.common.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ettcounter.common.CommonEttCounterApplication
import com.ettcounter.common.R
import com.ettcounter.common.data.db.FreePracticeSummaryRow
import com.ettcounter.common.data.db.MatchShotWinRateSummary
import com.ettcounter.common.data.db.MatchSummaryRow
import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.sync.QuestDiscoveryResult
import com.ettcounter.common.sync.QuestDiscoveryState
import com.ettcounter.common.sync.QuestEndpointFormatter
import com.ettcounter.common.update.AppUpdateCheckResult
import com.ettcounter.common.update.AppUpdateRelease
import com.ettcounter.common.update.VersionComparator
import com.ettcounter.common.util.TimeBucketFormatter
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

// Top-level navigation tabs displayed in the app header.
enum class MainTab(
    // String resource ID for the tab chip label.
    @StringRes val labelRes: Int
) {
    // Today's cumulative shot summary, practice, and matches view.
    TODAY(R.string.tab_today),
    // Historical period breakdown, charts, daily practice, and match drill-down view.
    HISTORY(R.string.tab_history),
    // Simple list of user-starred matches saved to the collection.
    COLLECTION(R.string.tab_collection)
}

// Combined UI state backing the Today tab.
data class TodayUiState(
    // Today's local calendar date key (yyyy-MM-dd).
    val localDate: String = "",
    // Today's cumulative rally, serve, and match totals, or null while loading.
    val stats: PeriodCountStats? = null,
    // Grouped free-hit practice stats for today.
    val freePractice: FreePracticeSummaryRow? = null,
    // Multiplayer matches played today.
    val matches: List<MatchSummaryRow> = emptyList(),
    // Currently opened today activity (free practice or match), or null when viewing the dashboard.
    val selectedActivity: DayActivitySelection? = null,
    // Summary row for the currently opened today match, if any.
    val selectedMatchSummary: MatchSummaryRow? = null,
    // Shot winrates for the currently opened today match.
    val selectedMatchWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY
)

// Drill-down target inside a selected day (either grouped free-hit practice or a single match).
sealed interface DayActivitySelection {
    // Grouped free-hit practice shots for the specified calendar date.
    data class FreePractice(val localDate: String) : DayActivitySelection
    // Individual multiplayer match identified by matchId.
    data class Match(val matchId: String) : DayActivitySelection
}

// UI state machine for the in-app GitHub Release APK updater.
sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val versionName: String) : AppUpdateUiState
    data class CheckFailed(val message: String) : AppUpdateUiState
    data class Available(val release: AppUpdateRelease) : AppUpdateUiState
    data class Downloading(
        val release: AppUpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long?
    ) : AppUpdateUiState
    data class NeedsInstallPermission(
        val release: AppUpdateRelease,
        val apkFile: File
    ) : AppUpdateUiState
    data class ReadyToInstall(
        val release: AppUpdateRelease,
        val apkFile: File,
        val launchAttempted: Boolean = false
    ) : AppUpdateUiState
    data class Error(
        val release: AppUpdateRelease,
        val message: String
    ) : AppUpdateUiState
}

// Combined UI state backing the History & Stats tab.
data class HistoryUiState(
    // Active time aggregation granularity (Day, Week, Month, or Year).
    val granularity: PeriodGranularity = PeriodGranularity.DAY,
    // Ordered list of aggregated period rows for the selected granularity.
    val periodStatsList: List<PeriodCountStats> = emptyList(),
    // Index of the currently inspected period within periodStatsList (or -1 if zero-data calendar period).
    val selectedPeriodIndex: Int = 0,
    // Active period bucket key (date, ISO week, month, or year) even when that bucket has zero shots.
    val selectedPeriodKey: String? = null,
    // Whether stepping backward to an older period is available.
    val canGoPreviousPeriod: Boolean = false,
    // Whether stepping forward to a newer period is available.
    val canGoNextPeriod: Boolean = false,
    // Aggregated stats for the currently selected period, or null if empty.
    val selectedPeriodStats: PeriodCountStats? = null,
    // Sub-period or historical stats rendered in the stacked bar chart.
    val chartBreakdown: List<PeriodCountStats> = emptyList(),
    // Grouped free-hit practice stats for the selected day (when granularity == DAY).
    val freePracticeForSelectedDay: FreePracticeSummaryRow? = null,
    // Multiplayer matches belonging to the selected day (when granularity == DAY).
    val matchesForSelectedDay: List<MatchSummaryRow> = emptyList(),
    // Active days belonging to the selected Week, Month, or All-Time period.
    val daysInSelectedPeriod: List<PeriodCountStats> = emptyList(),
    // Currently opened day activity (free practice or match), or null when viewing the list.
    val selectedActivity: DayActivitySelection? = null,
    // Summary row for the currently opened match, if any.
    val selectedMatchSummary: MatchSummaryRow? = null,
    // Shot winrates for the currently opened match.
    val selectedMatchWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY,
    // Match shot winrates (excluding free practice) for the currently selected period.
    val matchShotWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY
)

// Combined UI state backing the Collection tab.
data class CollectionUiState(
    // Starred matches ordered newest-first by match start time.
    val matches: List<MatchSummaryRow> = emptyList(),
    // Currently opened match in the Collection tab, or null when viewing the list.
    val selectedActivity: DayActivitySelection? = null,
    // Summary row for the currently opened collection match, if any.
    val selectedMatchSummary: MatchSummaryRow? = null,
    // Shot winrates for the currently opened collection match.
    val selectedMatchWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY
)

// AndroidViewModel exposing sync status, today/historical stats streams, and user actions.
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel @JvmOverloads constructor(
    application: Application,
    private val autoSyncIntervalMs: Long = AUTO_SYNC_INTERVAL_MS
) : AndroidViewModel(application) {

    // Typed reference to CommonEttCounterApplication for accessing shared singletons.
    private val app = application as CommonEttCounterApplication
    // Room DAO for observing pre-aggregated stats, free-practice days, and matches.
    private val dao = app.database.dao()

    // Whether this build requires a user-supplied remote Meta Quest IP address.
    val requiresRemoteQuestHost: Boolean = app.requiresRemoteQuestHost
    // Raw saved Meta Quest host/IP string (empty if unconfigured).
    val questHostInput: StateFlow<String> = app.questHostInput
    // Formatted host:port display string derived from questHostInput, or null if unconfigured.
    val resolvedEndpointDisplay: StateFlow<String?> = app.questHostInput
        .map { app.resolveEndpointDisplay(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, app.resolveEndpointDisplay())

    // Current HTTP log sync connection status.
    val connectionState: StateFlow<ServerConnectionState> = app.connectionState
    // Current manual LAN Quest discovery status for Android onboarding and Settings.
    val questDiscoveryState: StateFlow<QuestDiscoveryState> = app.questDiscoveryState
    // Whether the user has permanently dismissed the connection-failed diagnostics panel.
    val diagnosticsDismissed: StateFlow<Boolean> = app.diagnosticsDismissed

    // Whether the user has permanently dismissed the Quest IP setup onboarding panel.
    val ipSetupDismissed: StateFlow<Boolean> = app.ipSetupDismissed

    // Whether periodic 15-second foreground auto-sync is enabled (MetaQuest only).
    val autoSyncEnabled: StateFlow<Boolean> = app.autoSyncEnabled

    // Today's local date key (yyyy-MM-dd), refreshed on sync to handle midnight rollovers.
    private val _todayDateKey = MutableStateFlow(TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate)
    // Mutable state backing the currently drilled-down activity on the Today tab.
    private val _todaySelectedActivity = MutableStateFlow<DayActivitySelection?>(null)
    // Mutable state backing the currently drilled-down match on the Collection tab.
    private val _collectionSelectedActivity = MutableStateFlow<DayActivitySelection?>(null)

    // Live stream of today's persisted rally, serve, and match totals.
    private val todayStatsFlow: Flow<PeriodCountStats?> = _todayDateKey.flatMapLatest { dateKey ->
        dao.observeStatsForDate(dateKey)
    }

    // Live stream of today's grouped free-hit practice summary.
    private val todayFreePracticeFlow: Flow<FreePracticeSummaryRow?> = _todayDateKey.flatMapLatest { dateKey ->
        dao.observeFreePracticeDay(dateKey).map { entity ->
            FreePracticeSummaryRow.fromEntity(dateKey, entity)
        }
    }

    // Live stream of today's multiplayer matches.
    private val todayMatchesFlow: Flow<List<MatchSummaryRow>> = _todayDateKey.flatMapLatest { dateKey ->
        dao.observeMatchesForDate(dateKey).map { list ->
            list.map(MatchSummaryRow::fromEntity)
        }
    }

    // Combined StateFlow supplying all data needed by the Today tab.
    val todayState: StateFlow<TodayUiState> = combine(
        _todayDateKey,
        todayStatsFlow,
        todayFreePracticeFlow,
        todayMatchesFlow,
        _todaySelectedActivity
    ) { dateKey, stats, freePractice, matches, selectedActivity ->
        val selectedMatch = (selectedActivity as? DayActivitySelection.Match)?.let { sel ->
            matches.firstOrNull { it.matchId == sel.matchId }
        }
        TodayUiState(
            localDate = dateKey,
            stats = stats,
            freePractice = freePractice,
            matches = matches,
            selectedActivity = selectedActivity,
            selectedMatchSummary = selectedMatch,
            selectedMatchWinRates = selectedMatch?.localWinRates ?: MatchShotWinRateSummary.EMPTY
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodayUiState())

    // Live stream of starred matches ordered newest-first by match start time.
    private val collectedMatchesFlow: Flow<List<MatchSummaryRow>> = dao.observeCollectedMatches().map { list ->
        list.map(MatchSummaryRow::fromEntity)
    }

    // Live stream of the currently opened Collection match so unmarking inside detail keeps it visible.
    private val selectedCollectionMatchFlow: Flow<MatchSummaryRow?> = _collectionSelectedActivity.flatMapLatest { sel ->
        val matchId = (sel as? DayActivitySelection.Match)?.matchId
        if (matchId != null) {
            dao.observeMatch(matchId).map { it?.let(MatchSummaryRow::fromEntity) }
        } else {
            flowOf(null)
        }
    }

    // Combined StateFlow supplying all data needed by the Collection tab.
    val collectionState: StateFlow<CollectionUiState> = combine(
        collectedMatchesFlow,
        _collectionSelectedActivity,
        selectedCollectionMatchFlow
    ) { matches, selectedActivity, selectedMatch ->
        CollectionUiState(
            matches = matches,
            selectedActivity = selectedActivity,
            selectedMatchSummary = selectedMatch,
            selectedMatchWinRates = selectedMatch?.localWinRates ?: MatchShotWinRateSummary.EMPTY
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CollectionUiState())

    // Mutable state backing the active navigation tab.
    private val _selectedTab = MutableStateFlow(MainTab.TODAY)
    // Currently selected top-level tab observed by MainScreen.
    val selectedTab: StateFlow<MainTab> = _selectedTab

    // Mutable state backing the active history granularity filter.
    private val _granularity = MutableStateFlow(PeriodGranularity.DAY)
    // Mutable state backing the selected period key in the history view (null defaults to today in Day mode or newest otherwise).
    private val _selectedPeriodKey = MutableStateFlow<String?>(null)
    // Mutable state backing the currently drilled-down day activity (free practice or match).
    private val _selectedActivity = MutableStateFlow<DayActivitySelection?>(null)
    // Mutable state tracking whether a log sync operation is currently running.
    private val _isSyncing = MutableStateFlow(false)
    // Indicates whether a foreground or manual log sync is in progress.
    val isSyncing: StateFlow<Boolean> = _isSyncing

    // Current in-app update status and modal dialog state.
    private val _appUpdateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState

    // Lock serializing active sync/maintenance job transitions and sync generation tracking.
    private val syncLock = Any()
    private var activeSyncJob: Job? = null
    private var activeSyncIsQuiet: Boolean = false
    private var activePipelineJob: Job? = null
    private var foregroundWaitJob: Job? = null
    private var autoSyncLoopJob: Job? = null
    private var activeScanJob: Job? = null
    private var syncGeneration: Long = 0L
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var hasAttemptedAutoUpdateCheckThisSession: Boolean = false

    // Stream of daily stats rows from Room.
    private val dailyStatsFlow = dao.observeDailyStats()
    // Stream of ISO-weekly stats rows from Room.
    private val weeklyStatsFlow = dao.observeWeeklyStats()
    // Stream of monthly stats rows from Room.
    private val monthlyStatsFlow = dao.observeMonthlyStats()
    // Stream of calendar-year stats rows from Room.
    private val yearlyStatsFlow = dao.observeYearlyStats()

    // Maps the selected granularity to the corresponding Room stats list flow.
    private val periodStatsListFlow: Flow<List<PeriodCountStats>> = _granularity.flatMapLatest { g ->
        when (g) {
            PeriodGranularity.DAY -> dailyStatsFlow
            PeriodGranularity.WEEK -> weeklyStatsFlow
            PeriodGranularity.MONTH -> monthlyStatsFlow
            PeriodGranularity.YEAR -> yearlyStatsFlow
        }
    }

    // Derives the active granularity and periodKey pair for querying breakdowns and activity lists.
    private val selectedPeriodKeyFlow: Flow<Pair<PeriodGranularity, String?>> = combine(
        _granularity,
        periodStatsListFlow,
        _selectedPeriodKey,
        _todayDateKey
    ) { gran, list, requestedKey, todayKey ->
        gran to HistoryPeriodSelector.resolveActivePeriodKey(gran, list, requestedKey, todayKey)
    }

    // Streams the daily, weekly, monthly, or yearly comparison bars displayed in the history chart.
    private val chartBreakdownFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, _) ->
        when (gran) {
            PeriodGranularity.DAY -> dailyStatsFlow.map { it.reversed() }
            PeriodGranularity.WEEK -> weeklyStatsFlow.map { it.reversed() }
            PeriodGranularity.MONTH -> monthlyStatsFlow.map { it.reversed() }
            PeriodGranularity.YEAR -> yearlyStatsFlow.map { it.reversed() }
        }
    }

    // Streams grouped free-hit practice stats for the selected day when in DAY granularity.
    private val freePracticeFlow: Flow<FreePracticeSummaryRow?> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (gran == PeriodGranularity.DAY && key != null) {
            dao.observeFreePracticeDay(key).map { entity ->
                FreePracticeSummaryRow.fromEntity(key, entity)
            }
        } else {
            flowOf(null)
        }
    }

    // Streams matches for the selected day when in DAY granularity.
    private val matchesForDayFlow: Flow<List<MatchSummaryRow>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (gran == PeriodGranularity.DAY && key != null) {
            dao.observeMatchesForDate(key).map { list ->
                list.map(MatchSummaryRow::fromEntity)
            }
        } else {
            flowOf(emptyList())
        }
    }

    // Streams active days within the selected Week, Month, or Year period (newest first).
    private val daysInPeriodFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        when (gran) {
            PeriodGranularity.DAY -> flowOf(emptyList())
            PeriodGranularity.WEEK -> if (key != null) dao.observeDailyBreakdownInWeek(key).map { it.reversed() } else flowOf(emptyList())
            PeriodGranularity.MONTH -> if (key != null) dao.observeDailyBreakdownInMonth(key).map { it.reversed() } else flowOf(emptyList())
            PeriodGranularity.YEAR -> if (key != null) dao.observeDailyBreakdownInYear(key).map { it.reversed() } else flowOf(emptyList())
        }
    }

    // Streams match-only shot winrate metrics (free practice excluded) for the selected period.
    private val matchShotWinRatesFlow: Flow<MatchShotWinRateSummary> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (key == null) {
            flowOf(MatchShotWinRateSummary.EMPTY)
        } else {
            dao.observeMatchPeriodWinRates(gran.name, key).map { it.toSummary() }
        }
    }

    // Internal typed bundle for period-level selection and chart state.
    private data class PeriodHeaderState(
        val granularity: PeriodGranularity,
        val periodStatsList: List<PeriodCountStats>,
        val requestedPeriodKey: String?,
        val todayKey: String,
        val chartBreakdown: List<PeriodCountStats>,
        val matchShotWinRates: MatchShotWinRateSummary
    )

    // Internal typed bundle for day activity lists and drill-down state.
    private data class DayActivityState(
        val freePractice: FreePracticeSummaryRow?,
        val matches: List<MatchSummaryRow>,
        val daysInPeriod: List<PeriodCountStats>,
        val selectedActivity: DayActivitySelection?
    )

    private val periodSelectionFlow = combine(_selectedPeriodKey, _todayDateKey, ::Pair)

    private val periodHeaderStateFlow: Flow<PeriodHeaderState> = combine(
        _granularity,
        periodStatsListFlow,
        periodSelectionFlow,
        chartBreakdownFlow,
        matchShotWinRatesFlow
    ) { gran, list, (requestedKey, todayKey), chartData, matchWinRates ->
        PeriodHeaderState(gran, list, requestedKey, todayKey, chartData, matchWinRates)
    }

    private val dayActivityStateFlow: Flow<DayActivityState> = combine(
        freePracticeFlow,
        matchesForDayFlow,
        daysInPeriodFlow,
        _selectedActivity
    ) { fp, matches, days, activity ->
        DayActivityState(fp, matches, days, activity)
    }

    // Combined StateFlow supplying all data needed by the History & Stats tab.
    val historyState: StateFlow<HistoryUiState> = combine(
        periodHeaderStateFlow,
        dayActivityStateFlow
    ) { header, dayState ->
        val activeKey = HistoryPeriodSelector.resolveActivePeriodKey(
            granularity = header.granularity,
            list = header.periodStatsList,
            requestedKey = header.requestedPeriodKey,
            todayKey = header.todayKey
        )
        val matchedIdx = if (activeKey != null) {
            header.periodStatsList.indexOfFirst { it.periodKey == activeKey }
        } else {
            -1
        }
        val selectedStats = if (matchedIdx >= 0) header.periodStatsList[matchedIdx] else null
        val (canPrev, canNext) = HistoryPeriodSelector.computeStepBounds(
            granularity = header.granularity,
            list = header.periodStatsList,
            activeKey = activeKey,
            todayKey = header.todayKey
        )
        val selectedMatch = (dayState.selectedActivity as? DayActivitySelection.Match)?.let { sel ->
            dayState.matches.firstOrNull { it.matchId == sel.matchId }
        }
        HistoryUiState(
            granularity = header.granularity,
            periodStatsList = header.periodStatsList,
            selectedPeriodIndex = matchedIdx.coerceAtLeast(0),
            selectedPeriodKey = activeKey,
            canGoPreviousPeriod = canPrev,
            canGoNextPeriod = canNext,
            selectedPeriodStats = selectedStats,
            chartBreakdown = header.chartBreakdown,
            freePracticeForSelectedDay = dayState.freePractice,
            matchesForSelectedDay = dayState.matches,
            daysInSelectedPeriod = dayState.daysInPeriod,
            selectedActivity = dayState.selectedActivity,
            selectedMatchSummary = selectedMatch,
            selectedMatchWinRates = selectedMatch?.localWinRates ?: MatchShotWinRateSummary.EMPTY,
            matchShotWinRates = header.matchShotWinRates
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    // Switches the active top-level UI tab.
    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    // Changes the history granularity and resets period and activity selections.
    fun selectGranularity(granularity: PeriodGranularity) {
        _granularity.value = granularity
        _selectedPeriodKey.value = null
        _selectedActivity.value = null
    }

    // Steps backward to an older period in the history view.
    fun selectPreviousPeriod() {
        val state = historyState.value
        if (!state.canGoPreviousPeriod) return
        val targetKey = HistoryPeriodSelector.stepPreviousPeriodKey(
            granularity = state.granularity,
            list = state.periodStatsList,
            activeKey = state.selectedPeriodKey
        )
        if (targetKey != null) {
            _selectedPeriodKey.value = targetKey
            _selectedActivity.value = null
        }
    }

    // Steps forward to a newer period in the history view.
    fun selectNextPeriod() {
        val state = historyState.value
        if (!state.canGoNextPeriod) return
        val targetKey = HistoryPeriodSelector.stepNextPeriodKey(
            granularity = state.granularity,
            list = state.periodStatsList,
            activeKey = state.selectedPeriodKey,
            todayKey = _todayDateKey.value
        )
        if (targetKey != null) {
            _selectedPeriodKey.value = targetKey
            _selectedActivity.value = null
        }
    }

    // Selects a period by key or drills into Day view when tapping an active day row.
    fun selectPeriodByKey(periodKey: String) {
        if (periodKey.length == 10 && _granularity.value != PeriodGranularity.DAY) {
            _granularity.value = PeriodGranularity.DAY
            _selectedPeriodKey.value = periodKey
            _selectedActivity.value = null
        } else {
            _selectedPeriodKey.value = periodKey
            _selectedActivity.value = null
        }
    }

    // Opens a today activity drill-down (free practice or match), or clears it when null is passed.
    fun selectTodayActivity(activity: DayActivitySelection?) {
        _todaySelectedActivity.value = activity
    }

    // Opens a day activity drill-down (free practice or match), or clears it when null is passed.
    fun selectActivity(activity: DayActivitySelection?) {
        _selectedActivity.value = activity
    }

    // Opens a Collection match drill-down, or clears it when null is passed.
    fun selectCollectionActivity(activity: DayActivitySelection?) {
        _collectionSelectedActivity.value = activity
    }

    // Toggles whether a match is marked in the user's Collection.
    fun toggleMatchCollection(matchId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.getMatch(matchId) ?: return@launch
            dao.updateMatchCollection(matchId = matchId, isCollected = !existing.isCollected)
        }
    }

    // Sets an explicit Collection membership state for a match (idempotent for swipe-to-remove).
    fun setMatchCollection(matchId: String, isCollected: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateMatchCollection(matchId = matchId, isCollected = isCollected)
        }
    }

    // Triggers a foreground sync, starts MetaQuest auto-sync loop if enabled, and runs throttled update checks.
    fun onForeground() {
        refreshInstallPermissionOnResume()
        checkForAppUpdate(manual = false)
        foregroundWaitJob?.cancel()
        foregroundWaitJob = viewModelScope.launch {
            app.awaitInitialEndpointLoaded()
            val currentHost = app.questHostInput.value
            if (requiresRemoteQuestHost &&
                QuestEndpointFormatter.parse(currentHost) !is QuestEndpointFormatter.EndpointParseResult.Valid
            ) {
                synchronized(syncLock) {
                    if (activeSyncJob?.isActive != true) {
                        app.updateConnectionState(ServerConnectionState.HostNotConfigured)
                    }
                }
                return@launch
            }
            syncNow()
            if (!requiresRemoteQuestHost) {
                startAutoSyncLoop()
            }
        }
    }

    // Cancels any in-flight sync, manual scan, and auto-sync timer when leaving the foreground.
    fun onBackground() {
        foregroundWaitJob?.cancel()
        foregroundWaitJob = null
        autoSyncLoopJob?.cancel()
        autoSyncLoopJob = null
        activeScanJob?.cancel()
        activeScanJob = null
        if (app.questDiscoveryState.value is QuestDiscoveryState.Scanning) {
            app.updateQuestDiscoveryState(QuestDiscoveryState.Idle)
        }
        val runningSync: Job?
        synchronized(syncLock) {
            runningSync = activeSyncJob
            if (runningSync == null) return
            syncGeneration++
            activeSyncJob = null
            activeSyncIsQuiet = false
            _isSyncing.value = false
        }
        runningSync?.cancel()
    }

    // Persists whether periodic 15-second foreground auto-sync is enabled and cancels any in-flight quiet sync when disabled.
    fun setAutoSyncEnabled(enabled: Boolean) {
        if (requiresRemoteQuestHost) return
        app.updateAutoSyncEnabled(enabled)
        if (!enabled) {
            val quietSyncToCancel: Job?
            synchronized(syncLock) {
                if (activeSyncJob != null && activeSyncIsQuiet) {
                    quietSyncToCancel = activeSyncJob
                    syncGeneration++
                    activeSyncJob = null
                    activeSyncIsQuiet = false
                    _isSyncing.value = false
                } else {
                    quietSyncToCancel = null
                }
            }
            quietSyncToCancel?.cancel()
        }
        viewModelScope.launch(Dispatchers.IO) {
            app.persistAutoSyncEnabled()
        }
    }

    // Starts a foreground-scoped loop that quietly syncs every 15 seconds when MetaQuest auto-sync is enabled.
    private fun startAutoSyncLoop() {
        if (requiresRemoteQuestHost) return
        autoSyncLoopJob?.cancel()
        autoSyncLoopJob = viewModelScope.launch {
            app.autoSyncEnabled.collectLatest { enabled ->
                if (!enabled) return@collectLatest
                while (isActive) {
                    delay(autoSyncIntervalMs)
                    syncQuietly()
                }
            }
        }
    }

    // Permanently hides the connection diagnostics panel after the user closes it.
    fun dismissDiagnosticsPanel() {
        viewModelScope.launch(Dispatchers.IO) {
            app.dismissDiagnosticsPanel()
        }
    }

    // Permanently hides the Quest IP setup onboarding panel after the user closes it.
    fun dismissIpSetupPanel() {
        viewModelScope.launch(Dispatchers.IO) {
            app.dismissIpSetupPanel()
        }
    }

    // Manually scans the local Wi-Fi subnet on port 8090 for Meta Quest, persisting the first match.
    fun scanForQuest(onFound: (() -> Unit)? = null) {
        if (!requiresRemoteQuestHost) return
        if (activeScanJob?.isActive == true) return

        // Step 1: Cancel any active sync so scan + sync never race over endpoints, then show Scanning state.
        val toCancelSync: Job?
        synchronized(syncLock) {
            toCancelSync = activeSyncJob
            activeSyncJob = null
            activeSyncIsQuiet = false
            syncGeneration++
            _isSyncing.value = false
        }
        toCancelSync?.cancel()
        app.updateQuestDiscoveryState(QuestDiscoveryState.Scanning)

        // Step 2: Run the bounded LAN probe on IO and persist + sync if an ETT FileShareManager responds.
        lateinit var scanJob: Job
        scanJob = viewModelScope.launch {
            try {
                val initialHost = app.awaitInitialEndpointLoaded()
                val priorityHost = app.questHostInput.value.ifBlank { initialHost }
                val result = withContext(Dispatchers.IO) {
                    app.questLanScanner.discoverQuest(priorityHost = priorityHost)
                }
                when (result) {
                    is QuestDiscoveryResult.Found -> {
                        val parsed = QuestEndpointFormatter.parse(result.hostIp)
                        if (parsed is QuestEndpointFormatter.EndpointParseResult.Valid) {
                            app.updateQuestDiscoveryState(QuestDiscoveryState.Found(parsed.displayHostPort))
                            launchSyncPipeline(
                                cancelExisting = true,
                                beforeSync = {
                                    app.persistQuestHost(parsed.cleanedInput)
                                    app.clearDiagnosticsAndSetupDismissals()
                                    app.syncManager.onEndpointChanged()
                                }
                            )
                            onFound?.invoke()
                        } else {
                            app.updateQuestDiscoveryState(QuestDiscoveryState.NotFound)
                        }
                    }
                    QuestDiscoveryResult.NotFound -> {
                        app.updateQuestDiscoveryState(QuestDiscoveryState.NotFound)
                    }
                    QuestDiscoveryResult.NoWifiNetwork -> {
                        app.updateQuestDiscoveryState(QuestDiscoveryState.NoWifiNetwork)
                    }
                }
            } catch (ce: CancellationException) {
                if (app.questDiscoveryState.value is QuestDiscoveryState.Scanning) {
                    app.updateQuestDiscoveryState(QuestDiscoveryState.Idle)
                }
                throw ce
            } finally {
                if (activeScanJob === scanJob) {
                    activeScanJob = null
                }
            }
        }
        activeScanJob = scanJob
    }

    // Validates and persists a user-entered Quest IP/host, resetting volatile parser caches and syncing.
    fun saveQuestHost(rawInput: String): Boolean {
        return when (val parsed = QuestEndpointFormatter.parse(rawInput)) {
            QuestEndpointFormatter.EndpointParseResult.Invalid -> false
            QuestEndpointFormatter.EndpointParseResult.Empty -> {
                val previousJob: Job?
                val toCancel: Job?
                val generation: Long
                synchronized(syncLock) {
                    previousJob = activePipelineJob
                    toCancel = activeSyncJob
                    activeSyncJob = null
                    activeSyncIsQuiet = false
                    generation = ++syncGeneration
                    _isSyncing.value = false
                }
                toCancel?.cancel()

                lateinit var job: Job
                job = viewModelScope.launch(start = CoroutineStart.LAZY) {
                    withContext(NonCancellable) {
                        previousJob?.join()
                        withContext(Dispatchers.IO) {
                            app.persistQuestHost("")
                            app.syncManager.onEndpointChanged()
                        }
                    }
                    synchronized(syncLock) {
                        if (syncGeneration == generation) {
                            app.updateConnectionState(ServerConnectionState.HostNotConfigured)
                        }
                        if (activePipelineJob === job) {
                            activePipelineJob = null
                        }
                    }
                }
                synchronized(syncLock) {
                    activePipelineJob = job
                }
                job.start()
                true
            }
            is QuestEndpointFormatter.EndpointParseResult.Valid -> {
                launchSyncPipeline(
                    cancelExisting = true,
                    beforeSync = {
                        app.persistQuestHost(parsed.cleanedInput)
                        app.syncManager.onEndpointChanged()
                    }
                )
                true
            }
        }
    }

    // Runs an on-demand or foreground-triggered HTTP log sync and updates the connection state.
    fun syncNow() {
        launchSyncPipeline(cancelExisting = false, quiet = false)
    }

    // Runs a periodic auto-sync quietly without flashing the syncing banner or shifting layout.
    private fun syncQuietly() {
        launchSyncPipeline(cancelExisting = false, quiet = true)
    }

    private fun launchSyncPipeline(
        cancelExisting: Boolean,
        quiet: Boolean = false,
        beforeSync: (suspend () -> Unit)? = null
    ) {
        _todayDateKey.value = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate
        val previousJob: Job?
        val toCancel: Job?
        val generation: Long
        lateinit var job: Job
        synchronized(syncLock) {
            val existing = activeSyncJob
            if (!cancelExisting && existing != null && !existing.isCompleted) {
                if (!quiet && activeSyncIsQuiet) {
                    activeSyncIsQuiet = false
                    _isSyncing.value = true
                }
                return
            }
            previousJob = activePipelineJob
            toCancel = if (cancelExisting) activeSyncJob else null
            generation = ++syncGeneration
            activeSyncIsQuiet = quiet
            _isSyncing.value = !quiet
            job = viewModelScope.launch(start = CoroutineStart.LAZY) {
                try {
                    withContext(NonCancellable) {
                        previousJob?.join()
                        if (beforeSync != null) {
                            withContext(Dispatchers.IO) {
                                beforeSync()
                            }
                        }
                    }
                    if (!isActive || syncGeneration != generation) return@launch
                    val result = withContext(Dispatchers.IO) {
                        app.syncManager.syncOnce(emitProgress = !quiet)
                    }
                    synchronized(syncLock) {
                        if (syncGeneration == generation) {
                            app.updateConnectionState(result.connectionState)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    synchronized(syncLock) {
                        if (syncGeneration == generation) {
                            _isSyncing.value = false
                            activeSyncIsQuiet = false
                            if (activeSyncJob === job) {
                                activeSyncJob = null
                            }
                        }
                        if (activePipelineJob === job) {
                            activePipelineJob = null
                        }
                    }
                }
            }
            activeSyncJob = job
            activePipelineJob = job
        }
        toCancel?.cancel()
        job.start()
    }

    // Clears all persisted database records, sync parser caches, and connection state.
    fun clearAllHistory() {
        _todaySelectedActivity.value = null
        _selectedPeriodKey.value = null
        _selectedActivity.value = null
        _collectionSelectedActivity.value = null
        activeScanJob?.cancel()
        activeScanJob = null
        if (app.questDiscoveryState.value is QuestDiscoveryState.Scanning) {
            app.updateQuestDiscoveryState(QuestDiscoveryState.Idle)
        }
        val previousJob: Job?
        val toCancel: Job?
        val generation: Long
        synchronized(syncLock) {
            previousJob = activePipelineJob
            toCancel = activeSyncJob
            activeSyncJob = null
            activeSyncIsQuiet = false
            generation = ++syncGeneration
            _isSyncing.value = false
        }
        toCancel?.cancel()

        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            withContext(NonCancellable) {
                previousJob?.join()
                withContext(Dispatchers.IO) {
                    app.database.dao().clearAllData()
                    app.syncManager.resetRuntimeState()
                }
            }
            synchronized(syncLock) {
                if (syncGeneration == generation) {
                    val resetState = if (requiresRemoteQuestHost && app.resolveActiveBaseUrl() == null) {
                        ServerConnectionState.HostNotConfigured
                    } else {
                        ServerConnectionState.Idle
                    }
                    app.updateConnectionState(resetState)
                }
                if (activePipelineJob === job) {
                    activePipelineJob = null
                }
            }
        }
        synchronized(syncLock) {
            activePipelineJob = job
        }
        job.start()
    }

    // Manually triggers a GitHub Release version check from Settings, bypassing the foreground throttle and skipped tag.
    fun checkForUpdatesNow() {
        checkForAppUpdate(manual = true)
    }

    // Starts downloading the APK for the currently available (or errored) release.
    fun startAppUpdateDownload() {
        val release = when (val current = _appUpdateState.value) {
            is AppUpdateUiState.Available -> current.release
            is AppUpdateUiState.Error -> current.release
            else -> return
        }
        if (updateDownloadJob?.isActive == true) return
        _appUpdateState.value = AppUpdateUiState.Downloading(release, 0L, release.sizeBytes)
        updateDownloadJob = viewModelScope.launch {
            try {
                val apkFile = withContext(Dispatchers.IO) {
                    app.apkUpdateManager.downloadApk(release) { downloaded, total ->
                        _appUpdateState.value = AppUpdateUiState.Downloading(release, downloaded, total)
                    }
                }
                if (app.apkUpdateManager.canRequestPackageInstalls()) {
                    _appUpdateState.value = AppUpdateUiState.ReadyToInstall(release, apkFile, launchAttempted = false)
                } else {
                    _appUpdateState.value = AppUpdateUiState.NeedsInstallPermission(release, apkFile)
                }
            } catch (ce: CancellationException) {
                if (_appUpdateState.value is AppUpdateUiState.Downloading) {
                    _appUpdateState.value = AppUpdateUiState.Available(release)
                }
                throw ce
            } catch (e: Exception) {
                _appUpdateState.value = AppUpdateUiState.Error(
                    release = release,
                    message = e.message ?: "Download failed"
                )
            }
        }
    }

    // Cancels an active APK download and deletes any temporary partial file.
    fun cancelAppUpdateDownload() {
        val current = _appUpdateState.value
        val release = (current as? AppUpdateUiState.Downloading)?.release
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        viewModelScope.launch(Dispatchers.IO) {
            app.apkUpdateManager.cleanupDownloadedApks()
        }
        _appUpdateState.value = if (release != null) {
            AppUpdateUiState.Available(release)
        } else {
            AppUpdateUiState.Idle
        }
    }

    // Marks that the system installer Intent has been launched for ReadyToInstall so LaunchedEffect won't re-fire.
    fun markInstallerLaunched() {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.ReadyToInstall && !current.launchAttempted) {
            _appUpdateState.value = current.copy(launchAttempted = true)
        }
    }

    // Resets launchAttempted so the user can re-open the system installer from ReadyToInstall.
    fun retryLaunchInstaller() {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.ReadyToInstall) {
            if (current.apkFile.exists()) {
                _appUpdateState.value = current.copy(launchAttempted = false)
            } else {
                _appUpdateState.value = AppUpdateUiState.Available(current.release)
            }
        }
    }

    // Handles Activity launch failures (for example on restricted Quest OS builds) and cleans up cached APK.
    fun onInstallLaunchFailed(release: AppUpdateRelease, message: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.apkUpdateManager.cleanupDownloadedApks()
        }
        _appUpdateState.value = AppUpdateUiState.Error(release, message)
    }

    // Checks whether "Install unknown apps" permission was granted after returning from Settings.
    fun refreshInstallPermissionOnResume() {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.NeedsInstallPermission && app.apkUpdateManager.canRequestPackageInstalls()) {
            if (current.apkFile.exists()) {
                _appUpdateState.value = AppUpdateUiState.ReadyToInstall(
                    release = current.release,
                    apkFile = current.apkFile,
                    launchAttempted = false
                )
            } else {
                _appUpdateState.value = AppUpdateUiState.Available(current.release)
            }
        }
    }

    // Persists the release version as skipped, deletes any cached APK, and closes the update dialog.
    fun skipCurrentAppUpdate() {
        val release = extractRelease(_appUpdateState.value)
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _appUpdateState.value = AppUpdateUiState.Idle
        viewModelScope.launch(Dispatchers.IO) {
            app.apkUpdateManager.cleanupDownloadedApks()
            if (release != null) {
                app.endpointStore.setSkippedUpdateVersion(release.versionName)
            }
        }
    }

    // Dismisses the update dialog (or status banner) and cleans up any cached APK file.
    fun dismissAppUpdateDialog() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _appUpdateState.value = AppUpdateUiState.Idle
        viewModelScope.launch(Dispatchers.IO) {
            app.apkUpdateManager.cleanupDownloadedApks()
        }
    }

    private fun checkForAppUpdate(manual: Boolean) {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.Downloading ||
            current is AppUpdateUiState.NeedsInstallPermission ||
            current is AppUpdateUiState.ReadyToInstall
        ) {
            return
        }
        if (!manual) {
            if (hasAttemptedAutoUpdateCheckThisSession || current is AppUpdateUiState.Available) return
        }
        if (updateCheckJob?.isActive == true) return

        updateCheckJob = viewModelScope.launch {
            if (!manual) {
                val lastCheckMillis = withContext(Dispatchers.IO) {
                    app.endpointStore.lastUpdateCheckMillisFlow.first()
                }
                val now = System.currentTimeMillis()
                if (now - lastCheckMillis < UPDATE_CHECK_INTERVAL_MS) {
                    hasAttemptedAutoUpdateCheckThisSession = true
                    return@launch
                }
            } else {
                _appUpdateState.value = AppUpdateUiState.Checking
            }

            val result = withContext(Dispatchers.IO) {
                app.appUpdateChecker.fetchLatestRelease(app.appPlatform)
            }
            when (result) {
                is AppUpdateCheckResult.Success -> {
                    hasAttemptedAutoUpdateCheckThisSession = true
                    val release = result.release
                    val (currentName, currentCode) = withContext(Dispatchers.IO) {
                        app.endpointStore.setLastUpdateCheckMillis(System.currentTimeMillis())
                        app.apkUpdateManager.getInstalledVersion()
                    }
                    if (VersionComparator.isNewerRelease(currentName, currentCode, release)) {
                        val skipped = withContext(Dispatchers.IO) {
                            app.endpointStore.skippedUpdateVersionFlow.first()
                        }
                        if (manual || skipped != release.versionName) {
                            _appUpdateState.value = AppUpdateUiState.Available(release)
                        }
                    } else if (manual) {
                        _appUpdateState.value = AppUpdateUiState.UpToDate(currentName)
                    }
                }
                is AppUpdateCheckResult.Failure -> {
                    if (manual) {
                        _appUpdateState.value = AppUpdateUiState.CheckFailed(result.message)
                    }
                }
            }
        }
    }

    private fun extractRelease(state: AppUpdateUiState): AppUpdateRelease? = when (state) {
        is AppUpdateUiState.Available -> state.release
        is AppUpdateUiState.Downloading -> state.release
        is AppUpdateUiState.NeedsInstallPermission -> state.release
        is AppUpdateUiState.ReadyToInstall -> state.release
        is AppUpdateUiState.Error -> state.release
        else -> null
    }

    companion object {
        private const val UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        // Foreground auto-sync polling interval on MetaQuest (15 seconds).
        internal const val AUTO_SYNC_INTERVAL_MS = 15_000L
    }
}

/** Pure period-resolution and navigation helpers for [MainViewModel] history state. */
internal object HistoryPeriodSelector {
    /** Resolves the active period key, defaulting to today in DAY mode and newest recorded period otherwise. */
    fun resolveActivePeriodKey(
        granularity: PeriodGranularity,
        list: List<PeriodCountStats>,
        requestedKey: String?,
        todayKey: String
    ): String? {
        return if (granularity == PeriodGranularity.DAY) {
            if (requestedKey != null && (requestedKey == todayKey || list.any { it.periodKey == requestedKey })) {
                requestedKey
            } else {
                todayKey
            }
        } else {
            requestedKey ?: list.firstOrNull()?.periodKey ?: currentPeriodKeyFor(granularity, todayKey)
        }
    }

    /** Computes whether previous and next period navigation buttons are enabled for the active period. */
    fun computeStepBounds(
        granularity: PeriodGranularity,
        list: List<PeriodCountStats>,
        activeKey: String?,
        todayKey: String
    ): Pair<Boolean, Boolean> {
        if (activeKey == null) return false to false
        if (granularity == PeriodGranularity.DAY) {
            val canPrev = stepPreviousPeriodKey(granularity, list, activeKey) != null
            val canNext = stepNextPeriodKey(granularity, list, activeKey, todayKey) != null
            return canPrev to canNext
        }
        val minBase = when (granularity) {
            PeriodGranularity.WEEK -> "2020-W01"
            PeriodGranularity.MONTH -> "2020-01"
            PeriodGranularity.YEAR -> "2020"
            PeriodGranularity.DAY -> ""
        }
        val earliestData = list.lastOrNull()?.periodKey
        val minKey = if (earliestData != null && earliestData < minBase) earliestData else minBase
        val currentKey = currentPeriodKeyFor(granularity, todayKey)
        val latestData = list.firstOrNull()?.periodKey
        val maxKey = if (latestData != null && latestData > currentKey) latestData else currentKey
        return (activeKey > minKey) to (activeKey < maxKey)
    }

    /** Returns the target period key when stepping backward to an older period, or null if at the lower bound. */
    fun stepPreviousPeriodKey(
        granularity: PeriodGranularity,
        list: List<PeriodCountStats>,
        activeKey: String?
    ): String? {
        if (activeKey == null) return null
        return if (granularity == PeriodGranularity.DAY) {
            list.asSequence().map { it.periodKey }.filter { it < activeKey }.maxOrNull()
        } else {
            TimeBucketFormatter.stepPeriodKey(granularity, activeKey, -1)
        }
    }

    /** Returns the target period key when stepping forward to a newer period, or null if at the upper bound. */
    fun stepNextPeriodKey(
        granularity: PeriodGranularity,
        list: List<PeriodCountStats>,
        activeKey: String?,
        todayKey: String
    ): String? {
        if (activeKey == null) return null
        return if (granularity == PeriodGranularity.DAY) {
            val nextActive = list.asSequence().map { it.periodKey }.filter { it > activeKey }.minOrNull()
            when {
                nextActive != null && (activeKey >= todayKey || nextActive <= todayKey) -> nextActive
                activeKey < todayKey -> todayKey
                else -> null
            }
        } else {
            TimeBucketFormatter.stepPeriodKey(granularity, activeKey, +1)
        }
    }

    private fun currentPeriodKeyFor(granularity: PeriodGranularity, todayKey: String): String {
        val today = runCatching { LocalDate.parse(todayKey) }.getOrElse { LocalDate.now() }
        return TimeBucketFormatter.currentPeriodKey(granularity, today)
    }
}
