package com.ettcounter.app.ui

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ettcounter.app.EttCounterApplication
import com.ettcounter.app.R
import com.ettcounter.app.audio.FeedbackEngine
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.SessionSummaryRow
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.LiveSessionSnapshot
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.service.MonitoringController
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

// Top-level navigation tabs displayed in the app header.
enum class MainTab(
    // String resource ID for the tab chip label.
    @StringRes val labelRes: Int
) {
    // Live session monitor and today's persistent totals view.
    LIVE_TODAY(R.string.tab_live_today),
    // Historical period breakdown, charts, sessions, and match drill-down view.
    HISTORY(R.string.tab_history)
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
    // Play sessions falling inside the currently selected period.
    val filteredSessions: List<SessionSummaryRow> = emptyList(),
    // Currently opened session for match drill-down, or null when viewing the list.
    val selectedSession: SessionSummaryRow? = null,
    // Multiplayer matches belonging to selectedSession.
    val matchesInSelectedSession: List<MatchSummaryRow> = emptyList()
)

// AndroidViewModel exposing live monitoring state, historical stats streams, and user actions.
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    // Typed reference to EttCounterApplication for accessing shared singletons.
    private val app = application as EttCounterApplication
    // Room DAO for observing persisted stats, sessions, and recent shots.
    private val dao = app.database.dao()
    // Repository for updating persisted user preferences.
    private val prefsRepo = app.preferencesRepository
    // Lazily created audio feedback engine used for settings test announcements.
    private var feedbackEngine: FeedbackEngine? = null

    // Live monitoring snapshot shared from MonitoringController.
    val liveSnapshot: StateFlow<LiveSessionSnapshot> = MonitoringController.liveSnapshot
    // Current user preferences state flow.
    val preferences: StateFlow<UserPreferences> = app.preferencesState

    // Today's local date key (yyyy-MM-dd) used to query today's cumulative stats.
    private val todayDateKey: String = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate

    // Live stream of today's persisted rally and serve totals.
    val todayStats: StateFlow<PeriodCountStats?> = dao.observeStatsForDate(todayDateKey)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Live stream of the 10 most recently recorded shots.
    val recentShots: StateFlow<List<ShotEventEntity>> = dao.observeRecentShots(10)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Mutable state backing the active navigation tab.
    private val _selectedTab = MutableStateFlow(MainTab.LIVE_TODAY)
    // Currently selected top-level tab observed by MainScreen.
    val selectedTab: StateFlow<MainTab> = _selectedTab

    // Mutable state backing the active history granularity filter.
    private val _granularity = MutableStateFlow(PeriodGranularity.DAY)
    // Mutable state backing the selected period index in the history list.
    private val _selectedPeriodIndex = MutableStateFlow(0)
    // Mutable state backing the currently drilled-down session ID, if any.
    private val _selectedSessionId = MutableStateFlow<String?>(null)
    // Mutable state tracking whether a manual sync/backfill operation is currently running.
    private val _isManualSyncing = MutableStateFlow(false)
    // Indicates whether a user-triggered sync/backfill is in progress.
    val isManualSyncing: StateFlow<Boolean> = _isManualSyncing

    // Stream of daily stats rows from Room.
    private val dailyStatsFlow = dao.observeDailyStats()
    // Stream of ISO-weekly stats rows from Room.
    private val weeklyStatsFlow = dao.observeWeeklyStats()
    // Stream of monthly stats rows from Room.
    private val monthlyStatsFlow = dao.observeMonthlyStats()
    // Stream of all-time aggregate stats from Room.
    private val allTimeStatsFlow = dao.observeAllTimeStats()
    // Stream of all play session summary rows from Room.
    private val allSessionsFlow = dao.observeAllSessionSummaries()

    // Maps the selected granularity to the corresponding Room stats list flow.
    private val periodStatsListFlow: Flow<List<PeriodCountStats>> = _granularity.flatMapLatest { g ->
        when (g) {
            PeriodGranularity.DAY -> dailyStatsFlow
            PeriodGranularity.WEEK -> weeklyStatsFlow
            PeriodGranularity.MONTH -> monthlyStatsFlow
            PeriodGranularity.ALL_TIME -> allTimeStatsFlow.let { flow ->
                combine(flow, dailyStatsFlow) { all, _ ->
                    if (all.totalRallyShots > 0 || all.serveCount > 0) listOf(all) else emptyList()
                }
            }
        }
    }

    // Derives the active granularity and periodKey pair for querying chart breakdowns.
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
            PeriodGranularity.DAY -> dailyStatsFlow
            PeriodGranularity.WEEK -> if (key != null) dao.observeDailyBreakdownInWeek(key) else flowOf(emptyList())
            PeriodGranularity.MONTH -> if (key != null) dao.observeDailyBreakdownInMonth(key) else flowOf(emptyList())
            PeriodGranularity.ALL_TIME -> monthlyStatsFlow
        }
    }

    // Streams matches for the currently selected session, or an empty list if none is selected.
    private val matchesInSessionFlow: Flow<List<MatchSummaryRow>> = _selectedSessionId.flatMapLatest { sid ->
        if (sid != null) dao.observeMatchSummariesForSession(sid) else flowOf(emptyList())
    }

    // Combined StateFlow supplying all data needed by the History & Stats tab.
    val historyState: StateFlow<HistoryUiState> = combine(
        _granularity,
        periodStatsListFlow,
        _selectedPeriodIndex,
        chartBreakdownFlow,
        allSessionsFlow,
        _selectedSessionId,
        matchesInSessionFlow
    ) { values ->
        val gran = values[0] as PeriodGranularity
        @Suppress("UNCHECKED_CAST")
        val list = values[1] as List<PeriodCountStats>
        val rawIdx = values[2] as Int
        @Suppress("UNCHECKED_CAST")
        val chartData = values[3] as List<PeriodCountStats>
        @Suppress("UNCHECKED_CAST")
        val allSessions = values[4] as List<SessionSummaryRow>
        val selectedSessionId = values[5] as String?
        @Suppress("UNCHECKED_CAST")
        val matches = values[6] as List<MatchSummaryRow>

        val safeIdx = rawIdx.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        val selectedStats = list.getOrNull(safeIdx)
        val filteredSessions = when (gran) {
            PeriodGranularity.DAY -> allSessions.filter { it.localDate == selectedStats?.periodKey }
            PeriodGranularity.WEEK -> allSessions.filter { it.localWeek == selectedStats?.periodKey }
            PeriodGranularity.MONTH -> allSessions.filter { it.localMonth == selectedStats?.periodKey }
            PeriodGranularity.ALL_TIME -> allSessions
        }
        val selectedSession = selectedSessionId?.let { id -> allSessions.firstOrNull { it.sessionId == id } }

        HistoryUiState(
            granularity = gran,
            periodStatsList = list,
            selectedPeriodIndex = safeIdx,
            selectedPeriodStats = selectedStats,
            chartBreakdown = chartData,
            filteredSessions = filteredSessions,
            selectedSession = selectedSession,
            matchesInSelectedSession = matches
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    // Switches the active top-level UI tab.
    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    // Changes the history granularity and resets period and session selections.
    fun selectGranularity(granularity: PeriodGranularity) {
        _granularity.value = granularity
        _selectedPeriodIndex.value = 0
        _selectedSessionId.value = null
    }

    // Steps backward to an older period in the history list.
    fun selectPreviousPeriod() {
        val listSize = historyState.value.periodStatsList.size
        if (_selectedPeriodIndex.value + 1 < listSize) {
            _selectedPeriodIndex.value += 1
            _selectedSessionId.value = null
        }
    }

    // Steps forward to a newer period in the history list.
    fun selectNextPeriod() {
        if (_selectedPeriodIndex.value > 0) {
            _selectedPeriodIndex.value -= 1
            _selectedSessionId.value = null
        }
    }

    // Selects a period by key or drills into Day view when tapping a day bar inside Week/Month.
    fun selectPeriodByKey(periodKey: String) {
        val idx = historyState.value.periodStatsList.indexOfFirst { it.periodKey == periodKey }
        if (idx >= 0) {
            _selectedPeriodIndex.value = idx
            _selectedSessionId.value = null
        } else if (_granularity.value == PeriodGranularity.WEEK || _granularity.value == PeriodGranularity.MONTH) {
            // Tapping a day bar inside Week/Month jumps into Day view for that date
            _granularity.value = PeriodGranularity.DAY
            _selectedPeriodIndex.value = 0
            _selectedSessionId.value = null
            viewModelScope.launch {
                val daily = dailyStatsFlow.first()
                val dayIdx = daily.indexOfFirst { it.periodKey == periodKey }
                if (dayIdx >= 0) _selectedPeriodIndex.value = dayIdx
            }
        }
    }

    // Opens a session drill-down view by ID, or clears it when null is passed.
    fun selectSession(sessionId: String?) {
        _selectedSessionId.value = sessionId
    }

    // Starts or stops the background monitoring service based on current monitoring state.
    fun toggleMonitoring(context: Context) {
        if (liveSnapshot.value.isMonitoring) {
            MonitoringController.stopMonitoring(context)
        } else {
            MonitoringController.startMonitoring(context)
        }
    }

    // Runs an on-demand HTTP log sync and updates the live connection snapshot.
    fun syncAndBackfillNow() {
        if (_isManualSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isManualSyncing.value = true
            try {
                val result = app.syncManager.syncOnce()
                MonitoringController.updateSnapshot { prev ->
                    prev.copy(
                        connectionState = result.connectionState,
                        currentOpponent = result.latestOpponent ?: prev.currentOpponent,
                        currentOpponentElo = result.latestOpponentElo ?: prev.currentOpponentElo,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            } finally {
                _isManualSyncing.value = false
            }
        }
    }

    // Resets the in-memory live session shot counters.
    fun resetLiveCounter() {
        MonitoringController.resetLiveSession()
    }

    // Clears all persisted database records, sync parser caches, and live session counters.
    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.dao().clearAllData()
            app.syncManager.resetRuntimeState()
            MonitoringController.resetLiveSession()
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

    // Updates whether serves are counted separately from rally wing counts.
    fun setCountServesSeparately(separate: Boolean) {
        viewModelScope.launch { prefsRepo.setCountServesSeparately(separate) }
    }

    // Updates the shot count interval for TTS milestone callouts.
    fun setTtsMilestoneInterval(interval: Int) {
        viewModelScope.launch { prefsRepo.setTtsMilestoneInterval(interval) }
    }

    // Updates whether per-shot chime tones are enabled.
    fun setPlayShotChimes(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPlayShotChimes(enabled) }
    }

    // Plays a sample TTS announcement to verify audio feedback settings.
    fun testAudioFeedback(context: Context) {
        if (feedbackEngine == null) {
            feedbackEngine = FeedbackEngine(context.applicationContext)
        }
        feedbackEngine?.playTestAnnouncement()
    }

    // Releases the lazily initialized FeedbackEngine when the ViewModel is destroyed.
    override fun onCleared() {
        feedbackEngine?.release()
        super.onCleared()
    }
}
