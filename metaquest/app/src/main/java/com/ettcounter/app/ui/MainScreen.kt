package com.ettcounter.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.app.BuildConfig
import com.ettcounter.common.R
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.ui.AboutAppDialog
import com.ettcounter.common.ui.COLLAPSED_LIST_LIMIT
import com.ettcounter.common.ui.CalendarLegend
import com.ettcounter.common.ui.ConnectionHelpDialog
import com.ettcounter.common.ui.ConnectionStatusBanner
import com.ettcounter.common.ui.ConnectionStatusPill
import com.ettcounter.common.ui.DayActivitySelection
import com.ettcounter.common.ui.DayInPeriodCardRow
import com.ettcounter.common.ui.FreePracticeCardRow
import com.ettcounter.common.ui.FreePracticeDetailView
import com.ettcounter.common.ui.HeroZoneSummaryRow
import com.ettcounter.common.ui.HistoryUiState
import com.ettcounter.common.ui.MainTab
import com.ettcounter.common.ui.MainViewModel
import com.ettcounter.common.ui.MatchCardRow
import com.ettcounter.common.ui.MatchDetailView
import com.ettcounter.common.ui.MatchPov
import com.ettcounter.common.ui.MatchShotWinRatesCard
import com.ettcounter.common.ui.PeriodSummaryRow
import com.ettcounter.common.ui.SectionCard
import com.ettcounter.common.ui.SettingsInfoSection
import com.ettcounter.common.ui.ShotProfileContent
import com.ettcounter.common.ui.SyncPullToRefreshBox
import com.ettcounter.common.ui.TodayUiState
import com.ettcounter.common.ui.WinRateDetailTab
import com.ettcounter.common.ui.WinRateHelpDialog
import com.ettcounter.common.ui.components.LocalInlineModalOverlay
import com.ettcounter.common.ui.components.MonthCalendarChart
import com.ettcounter.common.ui.components.PeriodStackedBarChart
import com.ettcounter.common.ui.components.QuestButtonVariant
import com.ettcounter.common.ui.components.QuestIconButton
import com.ettcounter.common.ui.components.QuestModalDialog
import com.ettcounter.common.ui.components.QuestPillButton
import com.ettcounter.common.ui.components.QuestSegmentedControl
import com.ettcounter.common.ui.rememberPreviewableScrollState
import com.ettcounter.common.ui.theme.EttColors
import com.ettcounter.common.util.TimeBucketFormatter

// Root Compose screen coordinating the Quest top bar, diagnostics banners, tabs, and spatial modals.
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val todayState by viewModel.todayState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val history by viewModel.historyState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val diagnosticsDismissed by viewModel.diagnosticsDismissed.collectAsStateWithLifecycle()

    MainScreenContent(
        connectionState = connectionState,
        todayState = todayState,
        selectedTab = selectedTab,
        history = history,
        isSyncing = isSyncing,
        diagnosticsDismissed = diagnosticsDismissed,
        onSelectTab = viewModel::selectTab,
        onSyncNow = viewModel::syncNow,
        onDismissDiagnostics = viewModel::dismissDiagnosticsPanel,
        onSelectTodayActivity = viewModel::selectTodayActivity,
        onSelectGranularity = viewModel::selectGranularity,
        onPrevPeriod = viewModel::selectPreviousPeriod,
        onNextPeriod = viewModel::selectNextPeriod,
        onSelectPeriodKey = viewModel::selectPeriodByKey,
        onSelectHistoryActivity = viewModel::selectActivity,
        onClearAllHistory = viewModel::clearAllHistory
    )
}

// Stateless root UI shell shared between live ViewModel execution and @Preview / screenshot rendering.
@Composable
internal fun MainScreenContent(
    connectionState: ServerConnectionState,
    todayState: TodayUiState,
    selectedTab: MainTab,
    history: HistoryUiState,
    isSyncing: Boolean,
    diagnosticsDismissed: Boolean = false,
    initialShowSettings: Boolean = false,
    initialConfirmClear: Boolean = false,
    initialShowWinRateHelp: Boolean = false,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    modalScrollFraction: Float = 0f,
    onSelectTab: (MainTab) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onDismissDiagnostics: () -> Unit = {},
    onSelectTodayActivity: (DayActivitySelection?) -> Unit = {},
    onSelectGranularity: (PeriodGranularity) -> Unit = {},
    onPrevPeriod: () -> Unit = {},
    onNextPeriod: () -> Unit = {},
    onSelectPeriodKey: (String) -> Unit = {},
    onSelectHistoryActivity: (DayActivitySelection?) -> Unit = {},
    onClearAllHistory: () -> Unit = {}
) {
    var showSettings by remember(initialShowSettings) { mutableStateOf(initialShowSettings) }
    var showWinRateHelp by remember(initialShowWinRateHelp) { mutableStateOf(initialShowWinRateHelp) }
    var showConnectionHelp by remember { mutableStateOf(false) }
    var showAboutApp by remember { mutableStateOf(false) }
    val activeActivity = if (selectedTab == MainTab.TODAY) todayState.selectedActivity else history.selectedActivity
    val underlyingScrollFraction = if (activeActivity == null) scrollFraction else 0f

    Box(modifier = Modifier.fillMaxSize()) {
        val statusBanner: @Composable () -> Unit = {
            ConnectionStatusBanner(
                connectionState = connectionState,
                onRetry = onSyncNow,
                diagnosticsDismissed = diagnosticsDismissed,
                onDismissDiagnostics = onDismissDiagnostics
            )
        }

        Scaffold(
            containerColor = EttColors.Background,
            topBar = {
                TopHeaderBar(
                    connectionState = connectionState,
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                    onOpenSettings = { showSettings = true }
                )
            }
        ) { innerPadding ->
            SyncPullToRefreshBox(
                isRefreshing = isSyncing,
                onRefresh = onSyncNow,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    MainTab.TODAY -> TodayContent(
                        today = todayState,
                        statusBanner = statusBanner,
                        scrollFraction = underlyingScrollFraction,
                        onSelectActivity = onSelectTodayActivity
                    )
                    MainTab.HISTORY -> HistoryAndStatsContent(
                        history = history,
                        statusBanner = statusBanner,
                        initialWinRateTab = initialWinRateTab,
                        scrollFraction = underlyingScrollFraction,
                        onSelectGranularity = onSelectGranularity,
                        onPrevPeriod = onPrevPeriod,
                        onNextPeriod = onNextPeriod,
                        onSelectPeriodKey = onSelectPeriodKey,
                        onSelectActivity = onSelectHistoryActivity,
                        onShowWinRateHelp = { showWinRateHelp = true }
                    )
                }
            }
        }

        var lastActiveActivity by remember { mutableStateOf(activeActivity) }
        var lastActivityTab by remember { mutableStateOf(selectedTab) }
        if (activeActivity != null) {
            lastActiveActivity = activeActivity
            lastActivityTab = selectedTab
        }
        val renderDetailOverlay: @Composable (DayActivitySelection, MainTab) -> Unit = { selected, sourceTab ->
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = EttColors.Background
            ) {
                val freePractice = if (sourceTab == MainTab.TODAY) todayState.freePractice else history.freePracticeForSelectedDay
                val match = if (sourceTab == MainTab.TODAY) todayState.selectedMatchSummary else history.selectedMatchSummary
                val winRates = if (sourceTab == MainTab.TODAY) todayState.selectedMatchWinRates else history.selectedMatchWinRates
                val clearSelection = {
                    if (sourceTab == MainTab.TODAY) onSelectTodayActivity(null) else onSelectHistoryActivity(null)
                }
                when (selected) {
                    is DayActivitySelection.FreePractice -> FreePracticeDetailView(
                        localDate = selected.localDate,
                        freePractice = freePractice,
                        statusBanner = statusBanner,
                        isSyncing = isSyncing,
                        onSyncNow = onSyncNow,
                        initialTab = initialWinRateTab,
                        scrollFraction = scrollFraction,
                        onBack = clearSelection
                    )
                    is DayActivitySelection.Match -> MatchDetailView(
                        match = match,
                        winRates = winRates,
                        statusBanner = statusBanner,
                        isSyncing = isSyncing,
                        onSyncNow = onSyncNow,
                        initialWinRateTab = initialWinRateTab,
                        initialMatchPov = initialMatchPov,
                        scrollFraction = scrollFraction,
                        onBack = clearSelection,
                        onShowWinRateHelp = { showWinRateHelp = true }
                    )
                }
            }
        }
        if (LocalInspectionMode.current || LocalInlineModalOverlay.current) {
            if (activeActivity != null) {
                renderDetailOverlay(activeActivity, selectedTab)
            }
        } else {
            AnimatedVisibility(
                visible = activeActivity != null,
                enter = slideInHorizontally { it / 3 } + fadeIn(),
                exit = slideOutHorizontally { it / 3 } + fadeOut()
            ) {
                lastActiveActivity?.let { renderDetailOverlay(it, lastActivityTab) }
            }
        }

        if (showSettings) {
            SettingsDialog(
                versionName = BuildConfig.VERSION_NAME,
                initialConfirmClear = initialConfirmClear,
                onDismiss = { showSettings = false },
                onOpenConnectionHelp = { showConnectionHelp = true },
                onOpenAbout = { showAboutApp = true },
                onClearAll = {
                    onClearAllHistory()
                    showSettings = false
                }
            )
        }

        if (showConnectionHelp) {
            ConnectionHelpDialog(
                isRemoteQuest = false,
                remoteEndpoint = null,
                onDismiss = { showConnectionHelp = false }
            )
        }

        if (showAboutApp) {
            AboutAppDialog(
                versionName = BuildConfig.VERSION_NAME,
                onDismiss = { showAboutApp = false }
            )
        }

        if (showWinRateHelp) {
            WinRateHelpDialog(
                scrollFraction = modalScrollFraction,
                onDismiss = { showWinRateHelp = false }
            )
        }
    }
}

// Renders a 3-zone Quest header bar with branding/status, segmented tab switcher, and settings control.
@Composable
private fun TopHeaderBar(
    connectionState: ServerConnectionState,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EttColors.Surface)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = EttColors.TextPrimary
                    )
                    ConnectionStatusPill(
                        state = connectionState,
                        onClick = onOpenSettings
                    )
                }

                QuestSegmentedControl(
                    options = MainTab.entries,
                    selected = selectedTab,
                    onSelect = onSelectTab,
                    label = { stringResource(it.labelRes) }
                )

                QuestIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    onClick = onOpenSettings,
                    size = 40.dp
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
    }
}

// Displays Today's 2-pane VR dashboard with 4 hero zone cards, shot profile tiles, and practice/matches.
@Composable
private fun TodayContent(
    today: TodayUiState,
    statusBanner: @Composable () -> Unit,
    scrollFraction: Float = 0f,
    onSelectActivity: (DayActivitySelection?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberPreviewableScrollState(scrollFraction))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusBanner()

        val ts = today.stats
        val forehand = ts?.forehandCount ?: 0
        val middle = ts?.middleCount ?: 0
        val backhand = ts?.backhandCount ?: 0
        val totalRally = ts?.totalRallyShots ?: 0
        val serves = ts?.serveCount ?: 0
        val matchesCount = ts?.matchCount ?: 0
        val wins = today.matches.count { it.isWinner == true }
        val losses = today.matches.count { it.isWinner == false }

        val totalSubtitle = if (wins + losses > 0) {
            stringResource(R.string.subtitle_serves_rallies_matches_record, serves, totalRally, matchesCount, wins, losses)
        } else {
            stringResource(R.string.subtitle_serves_rallies_matches, serves, totalRally, matchesCount)
        }

        HeroZoneSummaryRow(
            totalRally = totalRally,
            serves = serves,
            forehand = forehand,
            middle = middle,
            backhand = backhand,
            totalSubtitle = totalSubtitle
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(
                title = stringResource(R.string.section_today_breakdown),
                modifier = Modifier.weight(1f)
            ) {
                if (ts == null || (totalRally == 0 && serves == 0)) {
                    Text(
                        text = stringResource(R.string.empty_today_shots),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    ShotProfileContent(
                        forehandCount = forehand,
                        middleCount = middle,
                        backhandCount = backhand,
                        topspinCount = ts.topspinCount,
                        chopCount = ts.chopCount,
                        flatCount = ts.flatCount,
                        avgSpeedMps = ts.avgSpeedMps,
                        maxSpeedMps = ts.maxSpeedMps,
                        maxTopRevPerSec = ts.maxTopRevPerSec,
                        maxBackRevPerSec = ts.maxBackRevPerSec,
                        maxSideRevPerSec = ts.maxSideRevPerSec
                    )
                }
            }

            SectionCard(
                title = stringResource(R.string.section_day_activity),
                modifier = Modifier.weight(1.15f)
            ) {
                val fp = today.freePractice
                val todayMatches = today.matches
                if ((fp == null || !fp.hasShots) && todayMatches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.empty_today_activity),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (fp != null && fp.hasShots) {
                            FreePracticeCardRow(
                                practice = fp,
                                onClick = { onSelectActivity(DayActivitySelection.FreePractice(fp.localDate)) }
                            )
                        }
                        todayMatches.forEach { match ->
                            MatchCardRow(
                                match = match,
                                onClick = { onSelectActivity(DayActivitySelection.Match(match.matchId)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// Displays historical period selectors, compact heatmap/bar charts, glanceable win rates, and session lists.
@Composable
private fun HistoryAndStatsContent(
    history: HistoryUiState,
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    scrollFraction: Float = 0f,
    onSelectGranularity: (PeriodGranularity) -> Unit,
    onPrevPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onSelectPeriodKey: (String) -> Unit,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    var showAllPeriods by remember(history.granularity) { mutableStateOf(false) }
    var showAllActiveDays by remember(history.granularity, history.selectedPeriodStats?.periodKey) {
        mutableStateOf(false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberPreviewableScrollState(scrollFraction))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusBanner()

        val activePeriodKey = history.selectedPeriodKey ?: history.selectedPeriodStats?.periodKey
        val weekRangeSubtitle = if (history.granularity == PeriodGranularity.WEEK && activePeriodKey != null) {
            TimeBucketFormatter.formatIsoWeekDateRange(activePeriodKey)
        } else null

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuestSegmentedControl(
                options = PeriodGranularity.entries,
                selected = history.granularity,
                onSelect = onSelectGranularity,
                label = { stringResource(it.labelRes) }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuestIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.cd_previous_period),
                    onClick = onPrevPeriod,
                    enabled = history.canGoPreviousPeriod,
                    size = 34.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = activePeriodKey ?: stringResource(R.string.label_no_data),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary
                    )
                    if (weekRangeSubtitle != null) {
                        Text(
                            text = weekRangeSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = EttColors.TextSecondary
                        )
                    }
                }
                QuestIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_next_period),
                    onClick = onNextPeriod,
                    enabled = history.canGoNextPeriod,
                    size = 34.dp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(
                title = stringResource(
                    when (history.granularity) {
                        PeriodGranularity.DAY -> R.string.chart_title_day
                        PeriodGranularity.WEEK -> R.string.chart_title_week
                        PeriodGranularity.MONTH -> R.string.chart_title_month
                        PeriodGranularity.YEAR -> R.string.chart_title_year
                    }
                ),
                trailing = if (history.granularity == PeriodGranularity.DAY) {
                    { CalendarLegend() }
                } else null,
                modifier = Modifier.weight(1.1f)
            ) {
                if (history.granularity == PeriodGranularity.DAY) {
                    MonthCalendarChart(
                        items = history.chartBreakdown,
                        selectedKey = activePeriodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                } else {
                    PeriodStackedBarChart(
                        granularity = history.granularity,
                        items = history.chartBreakdown,
                        selectedKey = activePeriodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                }
            }

            val selectedStats = history.selectedPeriodStats
            SectionCard(
                title = stringResource(R.string.section_period_summary, stringResource(history.granularity.labelRes)),
                trailing = if (selectedStats != null && history.granularity != PeriodGranularity.DAY) {
                    {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(EttColors.SurfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.period_summary_days_badge,
                                    selectedStats.activeDaysCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    }
                } else null,
                modifier = Modifier.weight(1f)
            ) {
                val stats = selectedStats
                if (stats == null) {
                    Text(
                        stringResource(R.string.empty_recorded_data),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.period_summary_total_headline,
                                    stats.serveCount + stats.totalRallyShots
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = EttColors.TextPrimary
                            )
                            Text(
                                text = stringResource(
                                    R.string.period_summary_badges,
                                    stats.serveCount,
                                    stats.totalRallyShots,
                                    stats.matchCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = EttColors.TextSecondary
                            )
                        }
                        ShotProfileContent(
                            forehandCount = stats.forehandCount,
                            middleCount = stats.middleCount,
                            backhandCount = stats.backhandCount,
                            topspinCount = stats.topspinCount,
                            chopCount = stats.chopCount,
                            flatCount = stats.flatCount,
                            avgSpeedMps = stats.avgSpeedMps,
                            maxSpeedMps = stats.maxSpeedMps,
                            maxTopRevPerSec = stats.maxTopRevPerSec,
                            maxBackRevPerSec = stats.maxBackRevPerSec,
                            maxSideRevPerSec = stats.maxSideRevPerSec
                        )
                    }
                }
            }
        }

        MatchShotWinRatesCard(
            winRates = history.matchShotWinRates,
            initialTab = initialWinRateTab,
            onShowHelp = onShowWinRateHelp
        )

        if (history.granularity == PeriodGranularity.DAY) {
            SectionCard(
                title = stringResource(R.string.section_day_activity),
                modifier = Modifier.fillMaxWidth()
            ) {
                val fp = history.freePracticeForSelectedDay
                val matches = history.matchesForSelectedDay
                if ((fp == null || !fp.hasShots) && matches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.empty_day_activity),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (fp != null && fp.hasShots) {
                            FreePracticeCardRow(
                                practice = fp,
                                onClick = { onSelectActivity(DayActivitySelection.FreePractice(fp.localDate)) }
                            )
                        }
                        matches.forEach { match ->
                            MatchCardRow(
                                match = match,
                                onClick = { onSelectActivity(DayActivitySelection.Match(match.matchId)) }
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionCard(
                    title = stringResource(
                        when (history.granularity) {
                            PeriodGranularity.DAY -> R.string.period_list_title_day
                            PeriodGranularity.WEEK -> R.string.period_list_title_week
                            PeriodGranularity.MONTH -> R.string.period_list_title_month
                            PeriodGranularity.YEAR -> R.string.period_list_title_year
                        },
                        history.periodStatsList.size
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    val visiblePeriods = if (showAllPeriods) {
                        history.periodStatsList
                    } else {
                        history.periodStatsList.take(COLLAPSED_LIST_LIMIT)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visiblePeriods.forEach { p ->
                            val isSel = p.periodKey == activePeriodKey
                            PeriodSummaryRow(
                                period = p,
                                isSelected = isSel,
                                onClick = { onSelectPeriodKey(p.periodKey) }
                            )
                        }
                        if (history.periodStatsList.size > COLLAPSED_LIST_LIMIT) {
                            QuestPillButton(
                                text = if (showAllPeriods) {
                                    stringResource(R.string.action_show_less)
                                } else {
                                    stringResource(R.string.action_show_all_items, history.periodStatsList.size)
                                },
                                onClick = { showAllPeriods = !showAllPeriods },
                                variant = QuestButtonVariant.Secondary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                SectionCard(
                    title = stringResource(R.string.section_days_in_period, history.daysInSelectedPeriod.size),
                    modifier = Modifier.weight(1f)
                ) {
                    val visibleDays = if (showAllActiveDays) {
                        history.daysInSelectedPeriod
                    } else {
                        history.daysInSelectedPeriod.take(COLLAPSED_LIST_LIMIT)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visibleDays.forEach { day ->
                            DayInPeriodCardRow(
                                day = day,
                                onClick = { onSelectPeriodKey(day.periodKey) }
                            )
                        }
                        if (history.daysInSelectedPeriod.size > COLLAPSED_LIST_LIMIT) {
                            QuestPillButton(
                                text = if (showAllActiveDays) {
                                    stringResource(R.string.action_show_less)
                                } else {
                                    stringResource(R.string.action_show_all_items, history.daysInSelectedPeriod.size)
                                },
                                onClick = { showAllActiveDays = !showAllActiveDays },
                                variant = QuestButtonVariant.Secondary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

// Spatial Meta Quest settings modal with pill-button confirmation for clearing recorded data.
@Composable
private fun SettingsDialog(
    versionName: String,
    initialConfirmClear: Boolean = false,
    onDismiss: () -> Unit,
    onOpenConnectionHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClear by remember(initialConfirmClear) { mutableStateOf(initialConfirmClear) }

    QuestModalDialog(
        title = stringResource(R.string.settings_title),
        onDismiss = onDismiss,
        maxWidth = 560.dp,
        titleAccessory = {
            QuestIconButton(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = stringResource(R.string.cd_connection_help),
                onClick = onOpenConnectionHelp,
                size = 30.dp,
                tint = EttColors.TextSecondary
            )
        }
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(EttColors.Surface)
                    .border(1.dp, EttColors.Border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.settings_data_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.TextPrimary
                        )
                        Text(
                            text = stringResource(
                                if (confirmClear) R.string.confirm_clear_history else R.string.settings_data_desc
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (confirmClear) EttColors.Error else EttColors.TextSecondary
                        )
                    }
                    if (!confirmClear) {
                        QuestPillButton(
                            text = stringResource(R.string.action_clear_history),
                            onClick = { confirmClear = true },
                            variant = QuestButtonVariant.DestructiveTonal
                        )
                    }
                }

                AnimatedVisibility(visible = confirmClear) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuestPillButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { confirmClear = false },
                            variant = QuestButtonVariant.Secondary,
                            modifier = Modifier.weight(1f)
                        )
                        QuestPillButton(
                            text = stringResource(R.string.action_confirm_delete),
                            onClick = onClearAll,
                            variant = QuestButtonVariant.DestructiveSolid,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            SettingsInfoSection(
                versionName = versionName,
                onOpenAbout = onOpenAbout
            )
        }
    }
}
