package com.ettcounter.app.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ettcounter.app.EttCounterApplication
import com.ettcounter.app.R
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateSummary
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.util.TimeBucketFormatter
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

    // Typed reference to EttCounterApplication for accessing shared singletons.
    private val app = application as EttCounterApplication
    // Room DAO for observing persisted stats, matches, and recent shots.
    private val dao = app.database.dao()
    // Repository for updating persisted user preferences.
    private val prefsRepo = app.preferencesRepository

    // Current HTTP log sync connection status.
    val connectionState: StateFlow<ServerConnectionState> = app.connectionState
    // Current user preferences state flow.
    val preferences: StateFlow<UserPreferences> = app.preferencesState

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
        dao.observeFreePracticeSummaryForDate(dateKey)
    }

    // Live stream of today's multiplayer matches.
    private val todayMatchesFlow: Flow<List<MatchSummaryRow>> = _todayDateKey.flatMapLatest { dateKey ->
        dao.observeMatchSummariesForDate(dateKey)
    }

    // Streams shot winrates for the currently drilled-down match on the Today tab.
    private val todaySelectedMatchWinRatesFlow: Flow<MatchShotWinRateSummary> = _todaySelectedActivity.flatMapLatest { activity ->
        if (activity is DayActivitySelection.Match) {
            combine(
                dao.observeMatchShotWinRatesForMatch(activity.matchId),
                dao.observeMatchPointSummaryForMatch(activity.matchId)
            ) { shotRows, pointSummary ->
                MatchShotWinRateSummary.fromRows(shotRows, pointSummary)
            }
        } else {
            flowOf(MatchShotWinRateSummary.EMPTY)
        }
    }

    // Combined StateFlow supplying all data needed by the Today tab.
    val todayState: StateFlow<TodayUiState> = combine(
        combine(_todayDateKey, todayStatsFlow, todayFreePracticeFlow) { dateKey, stats, freePractice ->
            Triple(dateKey, stats, freePractice)
        },
        combine(todayMatchesFlow, _todaySelectedActivity, todaySelectedMatchWinRatesFlow) { matches, selectedActivity, winRates ->
            Triple(matches, selectedActivity, winRates)
        }
    ) { (dateKey, stats, freePractice), (matches, selectedActivity, winRates) ->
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
            selectedMatchWinRates = winRates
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

    // Streams the daily or monthly breakdown bars displayed in the history chart.
    private val chartBreakdownFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        when (gran) {
            PeriodGranularity.DAY -> dailyStatsFlow.map { it.reversed() }
            PeriodGranularity.WEEK -> if (key != null) dao.observeDailyBreakdownInWeek(key) else flowOf(emptyList())
            PeriodGranularity.MONTH -> if (key != null) dao.observeDailyBreakdownInMonth(key) else flowOf(emptyList())
            PeriodGranularity.ALL_TIME -> monthlyStatsFlow.map { it.reversed() }
        }
    }

    // Streams grouped free-hit practice stats for the selected day when in DAY granularity.
    private val freePracticeFlow: Flow<FreePracticeSummaryRow?> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (gran == PeriodGranularity.DAY && key != null) {
            dao.observeFreePracticeSummaryForDate(key)
        } else {
            flowOf(null)
        }
    }

    // Streams matches for the selected day when in DAY granularity.
    private val matchesForDayFlow: Flow<List<MatchSummaryRow>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (gran == PeriodGranularity.DAY && key != null) {
            dao.observeMatchSummariesForDate(key)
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

    // Streams shot winrates for the currently drilled-down match, if a match is selected.
    private val selectedMatchWinRatesFlow: Flow<MatchShotWinRateSummary> = _selectedActivity.flatMapLatest { activity ->
        if (activity is DayActivitySelection.Match) {
            combine(
                dao.observeMatchShotWinRatesForMatch(activity.matchId),
                dao.observeMatchPointSummaryForMatch(activity.matchId)
            ) { shotRows, pointSummary ->
                MatchShotWinRateSummary.fromRows(shotRows, pointSummary)
            }
        } else {
            flowOf(MatchShotWinRateSummary.EMPTY)
        }
    }

    // Streams match-only shot winrate metrics (free practice excluded) for the selected period.
    private val matchShotWinRatesFlow: Flow<MatchShotWinRateSummary> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        if (key == null) {
            flowOf(MatchShotWinRateSummary.EMPTY)
        } else {
            combine(
                dao.observeMatchShotWinRates(gran.name, key),
                dao.observeMatchPointSummary(gran.name, key)
            ) { shotRows, pointSummary ->
                MatchShotWinRateSummary.fromRows(shotRows, pointSummary)
            }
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
        val selectedActivity: DayActivitySelection?,
        val selectedMatchWinRates: MatchShotWinRateSummary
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
        _selectedActivity,
        selectedMatchWinRatesFlow
    ) { fp, matches, days, activity, matchWinRates ->
        DayActivityState(fp, matches, days, activity, matchWinRates)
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
            selectedMatchWinRates = dayState.selectedMatchWinRates,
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
            // Tapping a day bar or day row inside Week/Month/All-Time jumps into Day view for that date.
            _granularity.value = PeriodGranularity.DAY
            _selectedPeriodIndex.value = 0
            _selectedActivity.value = null
            viewModelScope.launch {
                val daily = dailyStatsFlow.first()
                val dayIdx = daily.indexOfFirst { it.periodKey == periodKey }
                if (dayIdx >= 0) _selectedPeriodIndex.value = dayIdx
            }
        } else if (periodKey.length == 7 && _granularity.value == PeriodGranularity.ALL_TIME) {
            // Tapping a month bar inside All-Time jumps into Month view for that month.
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

    // Runs an on-demand or foreground-triggered HTTP log sync and updates the connection state.
    fun syncNow() {
        _todayDateKey.value = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate
        if (_isSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isSyncing.value = true
            try {
                val result = app.syncManager.syncOnce()
                app.updateConnectionState(result.connectionState)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    // Clears all persisted database records, sync parser caches, and connection state.
    fun clearAllHistory() {
        _todaySelectedActivity.value = null
        _selectedActivity.value = null
        viewModelScope.launch(Dispatchers.IO) {
            app.database.dao().clearAllData()
            app.syncManager.resetRuntimeState()
            app.updateConnectionState(ServerConnectionState.Idle)
        }
    }

    // Updates the stored dominant hand preference.
    fun setHandPreference(pref: HandPreference) {
        viewModelScope.launch { prefsRepo.setHandPreference(pref) }
    }

    // Updates the stored center deadzone width in meters.
    fun setDeadzoneMeters(meters: Float) {
        viewModelScope.launch { prefsRepo.setDeadzoneMeters(meters) }
    }
}
