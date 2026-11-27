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

enum class MainTab(@StringRes val labelRes: Int) {
    LIVE_TODAY(R.string.tab_live_today),
    HISTORY(R.string.tab_history)
}

data class HistoryUiState(
    val granularity: PeriodGranularity = PeriodGranularity.DAY,
    val periodStatsList: List<PeriodCountStats> = emptyList(),
    val selectedPeriodIndex: Int = 0,
    val selectedPeriodStats: PeriodCountStats? = null,
    val chartBreakdown: List<PeriodCountStats> = emptyList(),
    val filteredSessions: List<SessionSummaryRow> = emptyList(),
    val selectedSession: SessionSummaryRow? = null,
    val matchesInSelectedSession: List<MatchSummaryRow> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as EttCounterApplication
    private val dao = app.database.dao()
    private val prefsRepo = app.preferencesRepository
    private var feedbackEngine: FeedbackEngine? = null

    val liveSnapshot: StateFlow<LiveSessionSnapshot> = MonitoringController.liveSnapshot
    val preferences: StateFlow<UserPreferences> = app.preferencesState

    private val todayDateKey: String = TimeBucketFormatter.fromLocalDate(LocalDate.now()).localDate

    val todayStats: StateFlow<PeriodCountStats?> = dao.observeStatsForDate(todayDateKey)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val recentShots: StateFlow<List<ShotEventEntity>> = dao.observeRecentShots(10)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedTab = MutableStateFlow(MainTab.LIVE_TODAY)
    val selectedTab: StateFlow<MainTab> = _selectedTab

    private val _granularity = MutableStateFlow(PeriodGranularity.DAY)
    private val _selectedPeriodIndex = MutableStateFlow(0)
    private val _selectedSessionId = MutableStateFlow<String?>(null)
    private val _isManualSyncing = MutableStateFlow(false)
    val isManualSyncing: StateFlow<Boolean> = _isManualSyncing

    private val dailyStatsFlow = dao.observeDailyStats()
    private val weeklyStatsFlow = dao.observeWeeklyStats()
    private val monthlyStatsFlow = dao.observeMonthlyStats()
    private val allTimeStatsFlow = dao.observeAllTimeStats()
    private val allSessionsFlow = dao.observeAllSessionSummaries()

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

    private val selectedPeriodKeyFlow: Flow<Pair<PeriodGranularity, String?>> = combine(
        _granularity,
        periodStatsListFlow,
        _selectedPeriodIndex
    ) { gran, list, idx ->
        val safeIdx = idx.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        gran to list.getOrNull(safeIdx)?.periodKey
    }

    private val chartBreakdownFlow: Flow<List<PeriodCountStats>> = selectedPeriodKeyFlow.flatMapLatest { (gran, key) ->
        when (gran) {
            PeriodGranularity.DAY -> dailyStatsFlow
            PeriodGranularity.WEEK -> if (key != null) dao.observeDailyBreakdownInWeek(key) else flowOf(emptyList())
            PeriodGranularity.MONTH -> if (key != null) dao.observeDailyBreakdownInMonth(key) else flowOf(emptyList())
            PeriodGranularity.ALL_TIME -> monthlyStatsFlow
        }
    }

    private val matchesInSessionFlow: Flow<List<MatchSummaryRow>> = _selectedSessionId.flatMapLatest { sid ->
        if (sid != null) dao.observeMatchSummariesForSession(sid) else flowOf(emptyList())
    }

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

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun selectGranularity(granularity: PeriodGranularity) {
        _granularity.value = granularity
        _selectedPeriodIndex.value = 0
        _selectedSessionId.value = null
    }

    fun selectPreviousPeriod() {
        val listSize = historyState.value.periodStatsList.size
        if (_selectedPeriodIndex.value + 1 < listSize) {
            _selectedPeriodIndex.value += 1
            _selectedSessionId.value = null
        }
    }

    fun selectNextPeriod() {
        if (_selectedPeriodIndex.value > 0) {
            _selectedPeriodIndex.value -= 1
            _selectedSessionId.value = null
        }
    }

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

    fun selectSession(sessionId: String?) {
        _selectedSessionId.value = sessionId
    }

    fun toggleMonitoring(context: Context) {
        if (liveSnapshot.value.isMonitoring) {
            MonitoringController.stopMonitoring(context)
        } else {
            MonitoringController.startMonitoring(context)
        }
    }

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

    fun resetLiveCounter() {
        MonitoringController.resetLiveSession()
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            app.database.dao().clearAllData()
            app.syncManager.resetRuntimeState()
            MonitoringController.resetLiveSession()
        }
    }

    fun setHandPreference(pref: HandPreference) {
        viewModelScope.launch { prefsRepo.setHandPreference(pref) }
    }

    fun setDeadzoneMeters(meters: Float) {
        viewModelScope.launch { prefsRepo.setDeadzoneMeters(meters) }
    }

    fun setCountServesSeparately(separate: Boolean) {
        viewModelScope.launch { prefsRepo.setCountServesSeparately(separate) }
    }

    fun setTtsMilestoneInterval(interval: Int) {
        viewModelScope.launch { prefsRepo.setTtsMilestoneInterval(interval) }
    }

    fun setPlayShotChimes(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPlayShotChimes(enabled) }
    }

    fun testAudioFeedback(context: Context) {
        if (feedbackEngine == null) {
            feedbackEngine = FeedbackEngine(context.applicationContext)
        }
        feedbackEngine?.playTestAnnouncement()
    }

    override fun onCleared() {
        feedbackEngine?.release()
        super.onCleared()
    }
}
