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
import com.ettcounter.common.sync.QuestEndpointFormatter
import com.ettcounter.common.util.TimeBucketFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    HISTORY(R.string.tab_history)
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

// Combined UI state backing the History & Stats tab.
data class HistoryUiState(
    // Active time aggregation granularity (Day, Week, Month, or All-Time).
    val granularity: PeriodGranularity = PeriodGranularity.DAY,
    // Ordered list of aggregated period rows for the selected granularity.
    val periodStatsList: List<PeriodCountStats> = emptyList(),
    // Index of the currently inspected period within periodStatsList.
    val selectedPeriodIndex: Int = 0,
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

// AndroidViewModel exposing sync status, today/historical stats streams, and user actions.
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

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
    // Whether the user has permanently dismissed the connection-failed diagnostics panel.
    val diagnosticsDismissed: StateFlow<Boolean> = app.diagnosticsDismissed

    // Today's local date key (yyyy-MM-dd), refreshed on sync to handle midnight rollovers.
    private val _todayDateKey = MutableStateFlow(TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate)
    // Mutable state backing the currently drilled-down activity on the Today tab.
    private val _todaySelectedActivity = MutableStateFlow<DayActivitySelection?>(null)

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

    // Mutable state backing the active navigation tab.
    private val _selectedTab = MutableStateFlow(MainTab.TODAY)
    // Currently selected top-level tab observed by MainScreen.
    val selectedTab: StateFlow<MainTab> = _selectedTab

    // Mutable state backing the active history granularity filter.
    private val _granularity = MutableStateFlow(PeriodGranularity.DAY)
    // Mutable state backing the selected period index in the history list.
    private val _selectedPeriodIndex = MutableStateFlow(0)
    // Mutable state backing the currently drilled-down day activity (free practice or match).
    private val _selectedActivity = MutableStateFlow<DayActivitySelection?>(null)
    // Mutable state tracking whether a log sync operation is currently running.
    private val _isSyncing = MutableStateFlow(false)
    // Indicates whether a foreground or manual log sync is in progress.
    val isSyncing: StateFlow<Boolean> = _isSyncing

    // Stream of daily stats rows from Room.
    private val dailyStatsFlow = dao.observeDailyStats()
    // Stream of ISO-weekly stats rows from Room.
    private val weeklyStatsFlow = dao.observeWeeklyStats()
    // Stream of monthly stats rows from Room.
    private val monthlyStatsFlow = dao.observeMonthlyStats()
    // Stream of all-time aggregate stats from Room.
    private val allTimeStatsFlow = dao.observeAllTimeStats()

    // Maps the selected granularity to the corresponding Room stats list flow.
    private val periodStatsListFlow: Flow<List<PeriodCountStats>> = _granularity.flatMapLatest { g ->
        when (g) {
            PeriodGranularity.DAY -> dailyStatsFlow
            PeriodGranularity.WEEK -> weeklyStatsFlow
            PeriodGranularity.MONTH -> monthlyStatsFlow
            PeriodGranularity.ALL_TIME -> allTimeStatsFlow.map { all ->
                if (all.totalRallyShots > 0 || all.serveCount > 0 || all.matchCount > 0) {
                    listOf(all)
                } else {
                    emptyList()
                }
            }
        }
    }

    // Derives the active granularity and periodKey pair for querying breakdowns and activity lists.
    private val selectedPeriodKeyFlow: Flow<Pair<PeriodGranularity, String?>> = combine(
        _granularity,
        periodStatsListFlow,
        _selectedPeriodIndex
    ) { gran, list, idx ->
        val safeIdx = idx.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        gran to list.getOrNull(safeIdx)?.periodKey
    }

    // Streams the daily, weekly, or monthly comparison bars displayed in the history chart.
    private val chartBreakdownFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, _) ->
        when (gran) {
            PeriodGranularity.DAY -> dailyStatsFlow.map { it.reversed() }
            PeriodGranularity.WEEK -> weeklyStatsFlow.map { it.reversed() }
            PeriodGranularity.MONTH -> monthlyStatsFlow.map { it.reversed() }
            PeriodGranularity.ALL_TIME -> monthlyStatsFlow.map { it.reversed() }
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

    // Streams active days within the selected Week, Month, or All-Time period (newest first).
    private val daysInPeriodFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        when (gran) {
            PeriodGranularity.DAY -> flowOf(emptyList())
            PeriodGranularity.WEEK -> if (key != null) dao.observeDailyBreakdownInWeek(key).map { it.reversed() } else flowOf(emptyList())
            PeriodGranularity.MONTH -> if (key != null) dao.observeDailyBreakdownInMonth(key).map { it.reversed() } else flowOf(emptyList())
            PeriodGranularity.ALL_TIME -> dailyStatsFlow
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
        val selectedPeriodIndex: Int,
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

    private val periodHeaderStateFlow: Flow<PeriodHeaderState> = combine(
        _granularity,
        periodStatsListFlow,
        _selectedPeriodIndex,
        chartBreakdownFlow,
        matchShotWinRatesFlow
    ) { gran, list, rawIdx, chartData, matchWinRates ->
        PeriodHeaderState(gran, list, rawIdx, chartData, matchWinRates)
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
        val safeIdx = header.selectedPeriodIndex.coerceIn(0, (header.periodStatsList.size - 1).coerceAtLeast(0))
        val selectedStats = header.periodStatsList.getOrNull(safeIdx)
        val selectedMatch = (dayState.selectedActivity as? DayActivitySelection.Match)?.let { sel ->
            dayState.matches.firstOrNull { it.matchId == sel.matchId }
        }
        HistoryUiState(
            granularity = header.granularity,
            periodStatsList = header.periodStatsList,
            selectedPeriodIndex = safeIdx,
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
        _selectedPeriodIndex.value = 0
        _selectedActivity.value = null
    }

    // Steps backward to an older period in the history list.
    fun selectPreviousPeriod() {
        val listSize = historyState.value.periodStatsList.size
        if (_selectedPeriodIndex.value + 1 < listSize) {
            _selectedPeriodIndex.value += 1
            _selectedActivity.value = null
        }
    }

    // Steps forward to a newer period in the history list.
    fun selectNextPeriod() {
        if (_selectedPeriodIndex.value > 0) {
            _selectedPeriodIndex.value -= 1
            _selectedActivity.value = null
        }
    }

    // Selects a period by key or drills into Day/Month view when tapping a breakdown bar or day row.
    fun selectPeriodByKey(periodKey: String) {
        val idx = historyState.value.periodStatsList.indexOfFirst { it.periodKey == periodKey }
        if (idx >= 0) {
            _selectedPeriodIndex.value = idx
            _selectedActivity.value = null
        } else if (periodKey.length == 10) {
            _granularity.value = PeriodGranularity.DAY
            _selectedPeriodIndex.value = 0
            _selectedActivity.value = null
            viewModelScope.launch {
                val daily = dailyStatsFlow.first()
                val dayIdx = daily.indexOfFirst { it.periodKey == periodKey }
                if (dayIdx >= 0) _selectedPeriodIndex.value = dayIdx
            }
        } else if (periodKey.length == 7 && _granularity.value == PeriodGranularity.ALL_TIME) {
            _granularity.value = PeriodGranularity.MONTH
            _selectedPeriodIndex.value = 0
            _selectedActivity.value = null
            viewModelScope.launch {
                val monthly = monthlyStatsFlow.first()
                val monthIdx = monthly.indexOfFirst { it.periodKey == periodKey }
                if (monthIdx >= 0) _selectedPeriodIndex.value = monthIdx
            }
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

    // Triggers a foreground sync once initial persisted endpoint configuration has loaded.
    fun onForeground() {
        viewModelScope.launch {
            val loadedHost = app.awaitInitialEndpointLoaded()
            if (requiresRemoteQuestHost &&
                QuestEndpointFormatter.parse(loadedHost) !is QuestEndpointFormatter.EndpointParseResult.Valid
            ) {
                app.updateConnectionState(ServerConnectionState.HostNotConfigured)
                return@launch
            }
            syncNow()
        }
    }

    // Permanently hides the connection diagnostics panel after the user closes it.
    fun dismissDiagnosticsPanel() {
        viewModelScope.launch(Dispatchers.IO) {
            app.dismissDiagnosticsPanel()
        }
    }

    // Validates and persists a user-entered Quest IP/host, resetting volatile parser caches and syncing.
    fun saveQuestHost(rawInput: String): Boolean {
        return when (val parsed = QuestEndpointFormatter.parse(rawInput)) {
            QuestEndpointFormatter.EndpointParseResult.Invalid -> false
            QuestEndpointFormatter.EndpointParseResult.Empty -> {
                viewModelScope.launch(Dispatchers.IO) {
                    app.persistQuestHost("")
                    app.syncManager.onEndpointChanged()
                    app.updateConnectionState(ServerConnectionState.HostNotConfigured)
                }
                true
            }
            is QuestEndpointFormatter.EndpointParseResult.Valid -> {
                viewModelScope.launch(Dispatchers.IO) {
                    app.persistQuestHost(parsed.cleanedInput)
                    app.syncManager.onEndpointChanged()
                    runSyncInternal()
                }
                true
            }
        }
    }

    // Runs an on-demand or foreground-triggered HTTP log sync and updates the connection state.
    fun syncNow() {
        _todayDateKey.value = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate
        if (_isSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            runSyncInternal()
        }
    }

    private suspend fun runSyncInternal() {
        _todayDateKey.value = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate
        if (_isSyncing.value) return
        _isSyncing.value = true
        try {
            val result = app.syncManager.syncOnce()
            app.updateConnectionState(result.connectionState)
        } finally {
            _isSyncing.value = false
        }
    }

    // Clears all persisted database records, sync parser caches, and connection state.
    fun clearAllHistory() {
        _todaySelectedActivity.value = null
        _selectedActivity.value = null
        viewModelScope.launch(Dispatchers.IO) {
            app.database.dao().clearAllData()
            app.syncManager.resetRuntimeState()
            val resetState = if (requiresRemoteQuestHost && app.resolveActiveBaseUrl() == null) {
                ServerConnectionState.HostNotConfigured
            } else {
                ServerConnectionState.Idle
            }
            app.updateConnectionState(resetState)
        }
    }
}
