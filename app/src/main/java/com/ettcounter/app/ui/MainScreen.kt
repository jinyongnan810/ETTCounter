package com.ettcounter.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.app.R
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateSummary
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.ShotTypeWinRate
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServeType
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.Wing
import com.ettcounter.app.ui.components.MonthCalendarChart
import com.ettcounter.app.ui.components.PeriodStackedBarChart
import com.ettcounter.app.ui.components.RatioSegment
import com.ettcounter.app.ui.components.SetupDiagnosticsCard
import com.ettcounter.app.ui.components.StackedRatioBar
import com.ettcounter.app.ui.components.StatTooltipBox
import com.ettcounter.app.ui.theme.EttColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Root Compose screen coordinating the top bar, diagnostics banners, tabs, and settings dialog.
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val todayState by viewModel.todayState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val history by viewModel.historyState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = EttColors.Background,
        topBar = {
            TopHeaderBar(
                connectionState = connectionState,
                selectedTab = selectedTab,
                isSyncing = isSyncing,
                onSelectTab = viewModel::selectTab,
                onSyncNow = viewModel::syncNow,
                onOpenSettings = { showSettings = true }
            )
        }
    ) { innerPadding ->
        val statusBanner: @Composable () -> Unit = {
            ConnectionStatusBanner(
                connectionState = connectionState,
                onRetry = viewModel::syncNow
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainTab.TODAY -> TodayContent(
                    today = todayState,
                    statusBanner = statusBanner,
                    onSelectActivity = viewModel::selectTodayActivity
                )
                MainTab.HISTORY -> HistoryAndStatsContent(
                    history = history,
                    statusBanner = statusBanner,
                    onSelectGranularity = viewModel::selectGranularity,
                    onPrevPeriod = viewModel::selectPreviousPeriod,
                    onNextPeriod = viewModel::selectNextPeriod,
                    onSelectPeriodKey = viewModel::selectPeriodByKey,
                    onSelectActivity = viewModel::selectActivity
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            prefs = prefs,
            onDismiss = { showSettings = false },
            onSetHand = viewModel::setHandPreference,
            onSetDeadzone = viewModel::setDeadzoneMeters,
            onClearAll = {
                viewModel.clearAllHistory()
                showSettings = false
            }
        )
    }
}

// Renders setup diagnostics or sync progress banner at the top of scrollable tab content.
@Composable
private fun ConnectionStatusBanner(
    connectionState: ServerConnectionState,
    onRetry: () -> Unit
) {
    when (connectionState) {
        is ServerConnectionState.Unreachable,
        is ServerConnectionState.NoLogsFound -> {
            SetupDiagnosticsCard(
                connectionState = connectionState,
                onRetry = onRetry
            )
        }
        is ServerConnectionState.Syncing -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(EttColors.Middle.copy(alpha = 0.14f))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        R.string.banner_syncing,
                        connectionState.fileIndex,
                        connectionState.totalFiles,
                        connectionState.currentFile
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = EttColors.Middle,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        else -> Unit
    }
}

// Renders the header bar with app title, connection status pill, tab chips, and sync/settings buttons.
@Composable
private fun TopHeaderBar(
    connectionState: ServerConnectionState,
    selectedTab: MainTab,
    isSyncing: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(EttColors.Surface)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .widthIn(min = maxWidth)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = EttColors.TextPrimary
                )
                ConnectionStatusPill(connectionState)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MainTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                            label = { Text(stringResource(tab.labelRes), fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EttColors.Middle.copy(alpha = 0.2f),
                                selectedLabelColor = EttColors.Middle
                            )
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EttColors.Forehand,
                        contentColor = Color(0xFF052E16)
                    )
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isSyncing) R.string.action_syncing else R.string.action_sync),
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = EttColors.TextPrimary
                    )
                }
            }
        }
    }
}

// Renders a compact status pill indicating the current ETT log server sync state.
@Composable
private fun ConnectionStatusPill(state: ServerConnectionState) {
    val (label, dotColor) = when (state) {
        is ServerConnectionState.Synced ->
            stringResource(R.string.status_synced) to EttColors.Forehand
        is ServerConnectionState.Syncing ->
            stringResource(R.string.status_sync_progress, state.fileIndex, state.totalFiles) to EttColors.Middle
        is ServerConnectionState.NoLogsFound ->
            stringResource(R.string.status_port_empty) to EttColors.Warning
        is ServerConnectionState.Unreachable ->
            stringResource(R.string.status_port_offline) to EttColors.Error
        ServerConnectionState.Idle ->
            stringResource(R.string.status_idle) to EttColors.TextSecondary
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(EttColors.SurfaceVariant)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = EttColors.TextPrimary)
    }
}

// Displays Today's dashboard with hero counters, wing/spin breakdown bars, and practice/matches.
@Composable
private fun TodayContent(
    today: TodayUiState,
    statusBanner: @Composable () -> Unit,
    onSelectActivity: (DayActivitySelection?) -> Unit
) {
    when (val selected = today.selectedActivity) {
        is DayActivitySelection.FreePractice -> {
            FreePracticeDetailView(
                localDate = selected.localDate,
                freePractice = today.freePractice,
                statusBanner = statusBanner,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        is DayActivitySelection.Match -> {
            MatchDetailView(
                match = today.selectedMatchSummary,
                winRates = today.selectedMatchWinRates,
                statusBanner = statusBanner,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        null -> Unit
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        statusBanner()

        val ts = today.stats
        val forehand = ts?.forehandCount ?: 0
        val backhand = ts?.backhandCount ?: 0
        val middle = ts?.middleCount ?: 0
        val totalRally = ts?.totalRallyShots ?: 0
        val serves = ts?.serveCount ?: 0
        val matchesCount = ts?.matchCount ?: 0
        val denom = totalRally.coerceAtLeast(1)

        // Hero Today Counters Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HeroCounterCard(
                title = stringResource(R.string.card_forehand_title),
                count = forehand,
                subtitle = stringResource(
                    R.string.subtitle_pct_of_today,
                    if (totalRally > 0) forehand * 100f / denom else 0f
                ),
                accent = EttColors.Forehand,
                tooltip = stringResource(Wing.FOREHAND.tooltipRes),
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = stringResource(R.string.card_backhand_title),
                count = backhand,
                subtitle = stringResource(
                    R.string.subtitle_pct_of_today,
                    if (totalRally > 0) backhand * 100f / denom else 0f
                ),
                accent = EttColors.Backhand,
                tooltip = stringResource(Wing.BACKHAND.tooltipRes),
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = stringResource(R.string.card_total_rally_title),
                count = totalRally,
                subtitle = stringResource(
                    R.string.subtitle_serves_matches,
                    serves,
                    matchesCount
                ),
                accent = EttColors.Middle,
                tooltip = stringResource(R.string.tooltip_rally),
                modifier = Modifier.weight(1.1f)
            )
        }

        // Today's Wing & Spin Breakdown
        SectionCard(
            title = stringResource(R.string.section_today_breakdown),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (ts == null || (totalRally == 0 && serves == 0)) {
                Text(
                    text = stringResource(R.string.empty_today_shots),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                StackedRatioBar(
                    segments = listOf(
                        RatioSegment(stringResource(R.string.wing_fh_short), forehand, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_middle), middle, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_bh_short), backhand, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                StackedRatioBar(
                    segments = listOf(
                        RatioSegment(stringResource(R.string.spin_topspin), ts.topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                        RatioSegment(stringResource(R.string.spin_chop_push), ts.chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                        RatioSegment(stringResource(R.string.spin_flat), ts.flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                MetricsWithTooltipText(
                    text = stringResource(
                        R.string.stats_speed_spin,
                        ts.avgSpeedMps,
                        ts.maxSpeedMps,
                        ts.maxTopRevPerSec,
                        ts.maxBackRevPerSec,
                        ts.maxSideRevPerSec
                    )
                )
            }
        }

        // Today's Practice & Matches
        SectionCard(
            title = stringResource(R.string.section_day_activity),
            modifier = Modifier.fillMaxWidth()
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
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

// Displays historical period selectors, summary ratios, bar chart, period list, and daily practice/matches.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryAndStatsContent(
    history: HistoryUiState,
    statusBanner: @Composable () -> Unit,
    onSelectGranularity: (PeriodGranularity) -> Unit,
    onPrevPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onSelectPeriodKey: (String) -> Unit,
    onSelectActivity: (DayActivitySelection?) -> Unit
) {
    when (val selected = history.selectedActivity) {
        is DayActivitySelection.FreePractice -> {
            FreePracticeDetailView(
                localDate = selected.localDate,
                freePractice = history.freePracticeForSelectedDay,
                statusBanner = statusBanner,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        is DayActivitySelection.Match -> {
            MatchDetailView(
                match = history.selectedMatchSummary,
                winRates = history.selectedMatchWinRates,
                statusBanner = statusBanner,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        null -> Unit
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val listCardHeight = (maxHeight - 280.dp).coerceAtLeast(260.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            statusBanner()

            // Granularity & Period Stepper
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PeriodGranularity.entries.forEach { gran ->
                        FilterChip(
                            selected = history.granularity == gran,
                            onClick = { onSelectGranularity(gran) },
                            label = { Text(stringResource(gran.labelRes), fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPrevPeriod,
                        enabled = history.selectedPeriodIndex + 1 < history.periodStatsList.size
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.cd_previous_period)
                        )
                    }
                    Text(
                        text = history.selectedPeriodStats?.periodKey ?: stringResource(R.string.label_no_data),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    IconButton(
                        onClick = onNextPeriod,
                        enabled = history.selectedPeriodIndex > 0
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.cd_next_period)
                        )
                    }
                }
            }

            // Selected Period Summary + Interactive Chart
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionCard(
                    title = stringResource(R.string.section_period_summary, stringResource(history.granularity.labelRes)),
                    modifier = Modifier.weight(1f)
                ) {
                    val stats = history.selectedPeriodStats
                    if (stats == null) {
                        Text(
                            stringResource(R.string.empty_recorded_data),
                            style = MaterialTheme.typography.bodySmall,
                            color = EttColors.TextSecondary
                        )
                    } else {
                        Text(
                            text = stringResource(
                                R.string.period_summary_counts,
                                stats.totalRallyShots,
                                stats.serveCount
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = EttColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        StackedRatioBar(
                            segments = listOf(
                                RatioSegment(stringResource(R.string.wing_fh_short), stats.forehandCount, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                                RatioSegment(stringResource(R.string.wing_mid_short), stats.middleCount, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                                RatioSegment(stringResource(R.string.wing_bh_short), stats.backhandCount, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        StackedRatioBar(
                            segments = listOf(
                                RatioSegment(stringResource(R.string.spin_top_short), stats.topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                                RatioSegment(stringResource(R.string.spin_chop), stats.chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                                RatioSegment(stringResource(R.string.spin_flat), stats.flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricsWithTooltipText(
                            text = stringResource(
                                R.string.period_summary_details,
                                stats.activeDaysCount,
                                stats.matchCount,
                                stats.maxSpeedMps
                            )
                        )
                    }
                }

                SectionCard(
                    title = stringResource(
                        when (history.granularity) {
                            PeriodGranularity.DAY -> R.string.chart_title_day
                            PeriodGranularity.WEEK -> R.string.chart_title_week
                            PeriodGranularity.MONTH -> R.string.chart_title_month
                            PeriodGranularity.ALL_TIME -> R.string.chart_title_all_time
                        }
                    ),
                    trailing = if (history.granularity == PeriodGranularity.DAY) {
                        { CalendarLegend() }
                    } else null,
                    modifier = Modifier.weight(1.25f)
                ) {
                    if (history.granularity == PeriodGranularity.DAY) {
                        MonthCalendarChart(
                            items = history.chartBreakdown,
                            selectedKey = history.selectedPeriodStats?.periodKey,
                            onSelectPeriod = onSelectPeriodKey
                        )
                    } else {
                        PeriodStackedBarChart(
                            items = history.chartBreakdown,
                            selectedKey = history.selectedPeriodStats?.periodKey,
                            onSelectPeriod = onSelectPeriodKey
                        )
                    }
                }
            }

            // Match Shot Win Rates (Free Practice Excluded)
            MatchShotWinRatesCard(winRates = history.matchShotWinRates)

            // Bottom Split: Period List + Practice & Matches (for Day) or Active Days (for Week/Month/All-Time)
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
                            PeriodGranularity.ALL_TIME -> R.string.period_list_title_all_time
                        },
                        history.periodStatsList.size
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(listCardHeight)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(history.periodStatsList, key = { it.periodKey }) { p ->
                            val isSel = p.periodKey == history.selectedPeriodStats?.periodKey
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSel) EttColors.Middle.copy(alpha = 0.16f) else EttColors.SurfaceVariant
                                    )
                                    .clickable { onSelectPeriodKey(p.periodKey) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = p.periodKey,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = EttColors.TextPrimary
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.period_row_subtitle,
                                            p.matchCount,
                                            p.serveCount
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EttColors.TextSecondary
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.period_row_counts,
                                        p.totalRallyShots,
                                        p.forehandCount,
                                        p.backhandCount
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = EttColors.TextPrimary
                                )
                            }
                        }
                    }
                }

                if (history.granularity == PeriodGranularity.DAY) {
                    SectionCard(
                        title = stringResource(R.string.section_day_activity),
                        modifier = Modifier
                            .weight(1f)
                            .height(listCardHeight)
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
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (fp != null && fp.hasShots) {
                                    item(key = "free_practice_${fp.localDate}") {
                                        FreePracticeCardRow(
                                            practice = fp,
                                            onClick = { onSelectActivity(DayActivitySelection.FreePractice(fp.localDate)) }
                                        )
                                    }
                                }
                                items(matches, key = { it.matchId }) { match ->
                                    MatchCardRow(
                                        match = match,
                                        onClick = { onSelectActivity(DayActivitySelection.Match(match.matchId)) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    SectionCard(
                        title = stringResource(R.string.section_days_in_period, history.daysInSelectedPeriod.size),
                        modifier = Modifier
                            .weight(1f)
                            .height(listCardHeight)
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(history.daysInSelectedPeriod, key = { it.periodKey }) { day ->
                                DayInPeriodCardRow(
                                    day = day,
                                    onClick = { onSelectPeriodKey(day.periodKey) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Displays match-only shot winrates (free practice excluded) broken down by phase, wing, spin, and stroke tier.
@Composable
private fun MatchShotWinRatesCard(winRates: MatchShotWinRateSummary) {
    var showHelp by remember { mutableStateOf(false) }

    SectionCard(
        title = stringResource(R.string.section_match_winrates),
        modifier = Modifier.fillMaxWidth(),
        titleAccessory = {
            IconButton(
                onClick = { showHelp = true },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                    contentDescription = stringResource(R.string.cd_winrate_help),
                    tint = EttColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        trailing = if (winRates.totalDecidedShots > 0) {
            {
                Text(
                    text = stringResource(
                        R.string.match_winrate_overall_badge,
                        winRates.overall.winRatePct,
                        winRates.totalWonShots,
                        winRates.totalDecidedShots
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = winRateColor(winRates.overall)
                )
            }
        } else null
    ) {
        when {
            winRates.totalMatchShots == 0 && winRates.receive.totalShots == 0 -> {
                Text(
                    text = stringResource(R.string.empty_match_winrates),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            winRates.totalDecidedShots == 0 && winRates.receive.decidedShots == 0 -> {
                Text(
                    text = stringResource(R.string.empty_match_winrates_undecided, winRates.totalMatchShots),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_phase),
                                rows = listOf(
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_serve),
                                        accent = EttColors.Middle,
                                        stats = winRates.serve,
                                        tooltip = stringResource(R.string.tooltip_serve)
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_receive),
                                        accent = EttColors.Backhand,
                                        stats = winRates.receive,
                                        tooltip = stringResource(R.string.tooltip_receive)
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_rally),
                                        accent = EttColors.TextPrimary,
                                        stats = winRates.rally,
                                        tooltip = stringResource(R.string.tooltip_rally)
                                    )
                                )
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_wing),
                                rows = Wing.entries.map { wing ->
                                    WinRateItem(
                                        label = localizedWingName(wing.name),
                                        accent = wingAccentColor(wing),
                                        stats = winRates.byWing.getValue(wing),
                                        tooltip = stringResource(wing.tooltipRes)
                                    )
                                }
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_spin),
                                rows = SpinType.entries.map { spin ->
                                    WinRateItem(
                                        label = localizedSpinLabel(spin),
                                        accent = spinAccentColor(spin),
                                        stats = winRates.bySpin.getValue(spin),
                                        tooltip = stringResource(spin.tooltipRes)
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_serve_type),
                                rows = ServeType.entries.map { serveType ->
                                    WinRateItem(
                                        label = stringResource(serveType.labelRes),
                                        accent = serveTypeAccentColor(serveType),
                                        stats = winRates.byServeType.getValue(serveType),
                                        tooltip = stringResource(serveType.tooltipRes)
                                    )
                                }
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_tier),
                                rows = StrokeTier.entries.map { tier ->
                                    WinRateItem(
                                        label = stringResource(tier.labelRes),
                                        accent = strokeTierAccentColor(tier),
                                        stats = winRates.byStrokeTier.getValue(tier),
                                        tooltip = stringResource(tier.tooltipRes)
                                    )
                                }
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            WinRateGroup(
                                title = stringResource(R.string.winrate_group_rally_length),
                                rows = listOf(
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_serve_ace),
                                        accent = EttColors.Forehand,
                                        stats = winRates.serveAce,
                                        tooltip = stringResource(R.string.tooltip_serve_ace),
                                        overrideBarColor = EttColors.Forehand
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_receive_ace),
                                        accent = EttColors.Error,
                                        stats = winRates.receiveAce,
                                        tooltip = stringResource(R.string.tooltip_receive_ace),
                                        overrideBarColor = if (winRates.receiveAce.wonShots > 0) EttColors.Error else EttColors.Forehand
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_within_3),
                                        accent = EttColors.Middle,
                                        stats = winRates.within3Shots,
                                        tooltip = stringResource(R.string.tooltip_within_3)
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_within_5),
                                        accent = EttColors.Topspin,
                                        stats = winRates.within5Shots,
                                        tooltip = stringResource(R.string.tooltip_within_5)
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_5_to_9),
                                        accent = EttColors.Warning,
                                        stats = winRates.fiveToNineShots,
                                        tooltip = stringResource(R.string.tooltip_5_to_9)
                                    ),
                                    WinRateItem(
                                        label = stringResource(R.string.winrate_label_10_plus),
                                        accent = EttColors.Chop,
                                        stats = winRates.tenPlusShots,
                                        tooltip = stringResource(R.string.tooltip_10_plus)
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showHelp) {
        WinRateHelpDialog(onDismiss = { showHelp = false })
    }
}

// Modal dialog explaining how match shot winrate percentages are calculated for rally shots and serves.
@Composable
private fun WinRateHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EttColors.Surface,
        title = {
            Text(
                text = stringResource(R.string.winrate_help_title),
                color = EttColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_scope_title),
                    body = stringResource(R.string.winrate_help_scope_body)
                )
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_rally_title),
                    body = stringResource(R.string.winrate_help_rally_body)
                )
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_serve_title),
                    body = stringResource(R.string.winrate_help_serve_body)
                )
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_receive_title),
                    body = stringResource(R.string.winrate_help_receive_body)
                )
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_serve_type_title),
                    body = stringResource(R.string.winrate_help_serve_type_body)
                )
                WinRateHelpSection(
                    title = stringResource(R.string.winrate_help_rally_length_title),
                    body = stringResource(R.string.winrate_help_rally_length_body)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_done),
                    color = EttColors.Middle,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

// Renders a single titled explanation block inside WinRateHelpDialog.
@Composable
private fun WinRateHelpSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = EttColors.TextSecondary
        )
    }
}

// UI model pairing a winrate row's label, accent color, and stats with its tooltip explanation.
private data class WinRateItem(
    val label: String,
    val accent: Color,
    val stats: ShotTypeWinRate,
    val tooltip: String,
    val overrideBarColor: Color? = null
)

// Renders a titled group of shot winrate bars.
@Composable
private fun WinRateGroup(
    title: String,
    rows: List<WinRateItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.TextSecondary
        )
        rows.forEach { item ->
            WinRateRow(item = item)
        }
    }
}

// Renders a single shot type winrate row with label, fraction/percentage, progress bar, and tooltip.
@Composable
private fun WinRateRow(item: WinRateItem) {
    val stats = item.stats
    val barColor = if (stats.decidedShots > 0) {
        item.overrideBarColor ?: winRateColor(stats)
    } else {
        EttColors.TextSecondary
    }
    val valueText = if (stats.decidedShots > 0) {
        stringResource(R.string.winrate_value_pct, stats.winRatePct, stats.wonShots, stats.decidedShots)
    } else {
        stringResource(R.string.winrate_value_none)
    }

    StatTooltipBox(
        title = item.label,
        description = item.tooltip
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 1.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(item.accent)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                        contentDescription = null,
                        tint = EttColors.TextSecondary.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (stats.decidedShots > 0) barColor else EttColors.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(EttColors.SurfaceVariant)
            ) {
                if (stats.decidedShots > 0 && stats.wonShots > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((stats.winRatePct / 100f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

// Maps winrate percentage to semantic green/amber/red indicator colors.
private fun winRateColor(stats: ShotTypeWinRate): Color = when {
    stats.decidedShots == 0 -> EttColors.TextSecondary
    stats.winRatePct >= 50f -> EttColors.Forehand
    stats.winRatePct >= 40f -> EttColors.Warning
    else -> EttColors.Error
}

// Returns the theme accent color for a Wing category.
private fun wingAccentColor(wing: Wing): Color = when (wing) {
    Wing.FOREHAND -> EttColors.Forehand
    Wing.BACKHAND -> EttColors.Backhand
    Wing.MIDDLE -> EttColors.Middle
}

// Returns the theme accent color for a SpinType category.
private fun spinAccentColor(spin: SpinType): Color = when (spin) {
    SpinType.TOPSPIN -> EttColors.Topspin
    SpinType.CHOP -> EttColors.Chop
    SpinType.FLAT -> EttColors.Flat
}

// Returns the theme accent color for a StrokeTier category.
private fun strokeTierAccentColor(tier: StrokeTier): Color = when (tier) {
    StrokeTier.HEAVY_LOOP, StrokeTier.LIGHT_TOPSPIN -> EttColors.Topspin
    StrokeTier.FAST_DRIVE, StrokeTier.FLAT_BLOCK -> EttColors.Flat
    StrokeTier.PUSH_LIGHT_CHOP, StrokeTier.HEAVY_CHOP -> EttColors.Chop
}

// Returns the theme accent color for a ServeType category.
private fun serveTypeAccentColor(serveType: ServeType): Color = when (serveType) {
    ServeType.TOPSPIN, ServeType.SIDE_TOPSPIN -> EttColors.Topspin
    ServeType.SIDESPIN -> EttColors.Middle
    ServeType.SIDE_BACKSPIN, ServeType.BACKSPIN -> EttColors.Chop
    ServeType.FLAT -> EttColors.Flat
}

// Returns the localized display string for a SpinType enum.
@Composable
private fun localizedSpinLabel(spin: SpinType): String = stringResource(
    when (spin) {
        SpinType.TOPSPIN -> R.string.spin_topspin
        SpinType.CHOP -> R.string.spin_chop_push
        SpinType.FLAT -> R.string.spin_flat
    }
)

// Renders a clickable summary card row representing all free-hit practice for the selected day.
@Composable
private fun FreePracticeCardRow(practice: FreePracticeSummaryRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(EttColors.Middle.copy(alpha = 0.12f))
            .border(1.dp, EttColors.Middle.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.free_practice_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.free_practice_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.Middle
                )
            }
            Text(
                text = stringResource(
                    R.string.free_practice_row_subtitle,
                    practice.serveCount,
                    practice.topspinCount,
                    practice.chopCount,
                    practice.flatCount,
                    practice.maxSpeedMps
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Text(
            text = stringResource(
                R.string.free_practice_row_counts,
                practice.totalRallyShots,
                practice.forehandCount,
                practice.backhandCount
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
    }
}

// Renders a clickable summary card row representing one multiplayer match on the selected day.
@Composable
private fun MatchCardRow(match: MatchSummaryRow, onClick: () -> Unit) {
    val timePattern = stringResource(R.string.match_time_format)
    val locale = Locale.getDefault()
    val fmt = remember(timePattern, locale) { SimpleDateFormat(timePattern, locale) }
    val resultTag = stringResource(
        when (match.isWinner) {
            true -> R.string.match_result_win
            false -> R.string.match_result_loss
            null -> R.string.match_result_incomplete
        }
    )
    val resultColor = when (match.isWinner) {
        true -> EttColors.Forehand
        false -> EttColors.Error
        null -> EttColors.Warning
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = fmt.format(Date(match.startedAtMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = EttColors.TextSecondary
                )
                Text(
                    text = if (match.opponentElo != null) {
                        stringResource(R.string.match_vs_with_elo, match.opponentName, match.opponentElo)
                    } else {
                        stringResource(R.string.match_vs_no_elo, match.opponentName)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary
                )
                Text(
                    text = resultTag,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = resultColor
                )
            }
        }
        Text(
            text = stringResource(
                R.string.match_row_summary,
                match.totalRallyShots,
                match.forehandCount,
                match.backhandCount,
                match.serveCount,
                match.topspinCount,
                match.chopCount
            ),
            style = MaterialTheme.typography.bodySmall,
            color = EttColors.TextSecondary
        )
    }
}

// Renders a clickable day row inside Week, Month, or All-Time views to jump directly to that day.
@Composable
private fun DayInPeriodCardRow(day: PeriodCountStats, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = day.periodKey,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = stringResource(
                    R.string.period_row_subtitle,
                    day.matchCount,
                    day.serveCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Text(
            text = stringResource(
                R.string.period_row_counts,
                day.totalRallyShots,
                day.forehandCount,
                day.backhandCount
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
    }
}

// Displays detailed wing, spin, speed, and spin rate breakdowns for a day's grouped free-hit practice.
@Composable
private fun FreePracticeDetailView(
    localDate: String,
    freePractice: FreePracticeSummaryRow?,
    statusBanner: @Composable () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        statusBanner()

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = EttColors.TextPrimary
                )
            }
            Text(
                text = stringResource(R.string.free_practice_detail_header, localDate),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
        }

        if (freePractice == null || !freePractice.hasShots) {
            SectionCard(
                title = stringResource(R.string.free_practice_title),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.empty_day_activity),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            return
        }

        SectionCard(
            title = stringResource(
                R.string.activity_breakdown_title,
                freePractice.totalRallyShots,
                freePractice.serveCount
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.wing_fh_short), freePractice.forehandCount, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                    RatioSegment(stringResource(R.string.wing_mid_short), freePractice.middleCount, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                    RatioSegment(stringResource(R.string.wing_bh_short), freePractice.backhandCount, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.spin_topspin), freePractice.topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_chop), freePractice.chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_flat), freePractice.flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            MetricsWithTooltipText(
                text = stringResource(
                    R.string.activity_breakdown_speed_spin,
                    freePractice.avgSpeedMps,
                    freePractice.maxSpeedMps,
                    freePractice.maxTopRevPerSec,
                    freePractice.maxBackRevPerSec,
                    freePractice.maxSideRevPerSec
                )
            )
        }
    }
}

// Displays detailed shot breakdown and per-shot winrates for a selected multiplayer match.
@Composable
private fun MatchDetailView(
    match: MatchSummaryRow?,
    winRates: MatchShotWinRateSummary,
    statusBanner: @Composable () -> Unit,
    onBack: () -> Unit
) {
    val datePattern = stringResource(R.string.match_detail_date_format)
    val locale = Locale.getDefault()
    val fmt = remember(datePattern, locale) { SimpleDateFormat(datePattern, locale) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        statusBanner()

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = EttColors.TextPrimary
                    )
                }
                if (match != null) {
                    Column {
                        Text(
                            text = if (match.opponentElo != null) {
                                stringResource(R.string.match_vs_with_elo, match.opponentName, match.opponentElo)
                            } else {
                                stringResource(R.string.match_vs_no_elo, match.opponentName)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.TextPrimary
                        )
                        Text(
                            text = "${fmt.format(Date(match.startedAtMs))} · ${
                                stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge)
                            }",
                            style = MaterialTheme.typography.bodySmall,
                            color = EttColors.TextSecondary
                        )
                    }
                }
            }
            if (match != null) {
                val resultTag = stringResource(
                    when (match.isWinner) {
                        true -> R.string.match_result_win
                        false -> R.string.match_result_loss
                        null -> R.string.match_result_incomplete
                    }
                )
                val resultColor = when (match.isWinner) {
                    true -> EttColors.Forehand
                    false -> EttColors.Error
                    null -> EttColors.Warning
                }
                Text(
                    text = resultTag,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = resultColor
                )
            }
        }

        if (match == null) {
            SectionCard(
                title = stringResource(R.string.label_no_data),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.empty_day_activity),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            return
        }

        SectionCard(
            title = stringResource(
                R.string.activity_breakdown_title,
                match.totalRallyShots,
                match.serveCount
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.wing_fh_short), match.forehandCount, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                    RatioSegment(stringResource(R.string.wing_mid_short), match.middleCount, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                    RatioSegment(stringResource(R.string.wing_bh_short), match.backhandCount, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.spin_topspin), match.topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_chop), match.chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_flat), match.flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            MetricsWithTooltipText(
                text = stringResource(
                    R.string.activity_breakdown_speed_spin,
                    match.avgSpeedMps,
                    match.maxSpeedMps,
                    match.maxTopRevPerSec,
                    match.maxBackRevPerSec,
                    match.maxSideRevPerSec
                )
            )
        }

        MatchShotWinRatesCard(winRates = winRates)
    }
}

// Renders a speed/spin summary text line paired with an interactive explanation tooltip.
@Composable
private fun MetricsWithTooltipText(text: String) {
    StatTooltipBox(
        title = stringResource(R.string.tooltip_speed_spin_title),
        description = stringResource(R.string.tooltip_speed_spin_desc)
    ) { onToggle ->
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = null,
                tint = EttColors.TextSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

// Renders a prominent numeric counter card for forehand, backhand, or total rally shots with an interactive tooltip.
@Composable
private fun HeroCounterCard(
    title: String,
    count: Int,
    subtitle: String,
    accent: Color,
    tooltip: String,
    modifier: Modifier = Modifier
) {
    StatTooltipBox(
        title = title,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(EttColors.Surface)
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                    contentDescription = null,
                    tint = EttColors.TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = count.toString(),
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = EttColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
    }
}

// Reusable bordered dark surface card container with a header title, optional inline accessory, and trailing slot.
@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    titleAccessory: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                titleAccessory?.invoke()
            }
            trailing?.invoke()
        }
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
}

// Modal dialog allowing the user to configure classification preferences and reset data.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSetHand: (HandPreference) -> Unit,
    onSetDeadzone: (Float) -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EttColors.Surface,
        title = {
            Text(
                stringResource(R.string.settings_title),
                color = EttColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.settings_dominant_hand),
                    style = MaterialTheme.typography.labelLarge,
                    color = EttColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HandPreference.entries.forEach { pref ->
                        FilterChip(
                            selected = prefs.handPreference == pref,
                            onClick = { onSetHand(pref) },
                            label = { Text(localizedHandPreference(pref)) }
                        )
                    }
                }

                Text(
                    stringResource(R.string.settings_center_deadzone),
                    style = MaterialTheme.typography.labelLarge,
                    color = EttColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = prefs.deadzoneMeters <= 0.001f,
                        onClick = { onSetDeadzone(0f) },
                        label = { Text(stringResource(R.string.settings_deadzone_binary)) }
                    )
                    FilterChip(
                        selected = prefs.deadzoneMeters > 0.001f,
                        onClick = { onSetDeadzone(0.05f) },
                        label = { Text(stringResource(R.string.settings_deadzone_three_way)) }
                    )
                }

                OutlinedButton(
                    onClick = { confirmClear = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EttColors.Error)
                ) {
                    Text(stringResource(R.string.action_clear_history))
                }

                if (confirmClear) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(EttColors.Error.copy(alpha = 0.15f))
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.confirm_clear_history),
                            color = EttColors.Error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onClearAll) {
                            Text(
                                stringResource(R.string.action_confirm_delete),
                                color = EttColors.Error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    stringResource(R.string.action_done),
                    color = EttColors.Middle,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

// Returns the localized display string for a HandPreference option.
@Composable
private fun localizedHandPreference(pref: HandPreference): String = stringResource(
    when (pref) {
        HandPreference.AUTO -> R.string.hand_auto
        HandPreference.RIGHT -> R.string.hand_right
        HandPreference.LEFT -> R.string.hand_left
    }
)

// Compact legend explaining active vs selected day circles in the Month Calendar header.
@Composable
private fun CalendarLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(EttColors.Middle.copy(alpha = 0.25f))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.7f), CircleShape)
            )
            Text(
                text = stringResource(R.string.calendar_legend_active),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(EttColors.Middle)
                    .border(1.dp, EttColors.TextPrimary.copy(alpha = 0.85f), CircleShape)
            )
            Text(
                text = stringResource(R.string.calendar_legend_selected),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextPrimary
            )
        }
    }
}

// Returns the localized display string for a persisted Wing enum name.
@Composable
private fun localizedWingName(wingName: String): String = when (wingName) {
    Wing.FOREHAND.name -> stringResource(R.string.wing_forehand)
    Wing.BACKHAND.name -> stringResource(R.string.wing_backhand)
    Wing.MIDDLE.name -> stringResource(R.string.wing_middle)
    else -> wingName
}
