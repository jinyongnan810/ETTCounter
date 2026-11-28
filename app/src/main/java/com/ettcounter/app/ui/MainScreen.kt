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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.app.R
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.SessionSummaryRow
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.LiveSessionSnapshot
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Wing
import com.ettcounter.app.ui.components.PeriodStackedBarChart
import com.ettcounter.app.ui.components.SetupDiagnosticsCard
import com.ettcounter.app.ui.components.StackedRatioBar
import com.ettcounter.app.ui.theme.EttColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Root Compose screen coordinating the top bar, diagnostics banners, tabs, and settings dialog.
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val live by viewModel.liveSnapshot.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val todayStats by viewModel.todayStats.collectAsStateWithLifecycle()
    val recentShots by viewModel.recentShots.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val history by viewModel.historyState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isManualSyncing.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = EttColors.Background,
        topBar = {
            TopHeaderBar(
                live = live,
                selectedTab = selectedTab,
                isSyncing = isSyncing,
                onSelectTab = viewModel::selectTab,
                onToggleMonitoring = { viewModel.toggleMonitoring(context) },
                onSyncNow = viewModel::syncAndBackfillNow,
                onOpenSettings = { showSettings = true }
            )
        }
    ) { innerPadding ->
        val statusBanner: @Composable () -> Unit = {
            ConnectionStatusBanner(
                connectionState = live.connectionState,
                onRetry = viewModel::syncAndBackfillNow
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainTab.LIVE_TODAY -> LiveTodayContent(
                    live = live,
                    todayStats = todayStats,
                    recentShots = recentShots,
                    statusBanner = statusBanner,
                    onResetLive = viewModel::resetLiveCounter
                )
                MainTab.HISTORY -> HistoryAndStatsContent(
                    history = history,
                    statusBanner = statusBanner,
                    onSelectGranularity = viewModel::selectGranularity,
                    onPrevPeriod = viewModel::selectPreviousPeriod,
                    onNextPeriod = viewModel::selectNextPeriod,
                    onSelectPeriodKey = viewModel::selectPeriodByKey,
                    onSelectSession = viewModel::selectSession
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
            onSetCountServesSeparately = viewModel::setCountServesSeparately,
            onSetTtsInterval = viewModel::setTtsMilestoneInterval,
            onTestAudio = { viewModel.testAudioFeedback(context) },
            onClearAll = {
                viewModel.clearAllHistory()
                showSettings = false
            }
        )
    }
}

// Renders setup diagnostics or backfill progress banner at the top of scrollable tab content.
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
        is ServerConnectionState.Backfilling -> {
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
                        R.string.banner_backfilling,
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

// Renders the header bar with app title, connection status pill, tab chips, and action buttons.
@Composable
private fun TopHeaderBar(
    live: LiveSessionSnapshot,
    selectedTab: MainTab,
    isSyncing: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onToggleMonitoring: () -> Unit,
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
            ConnectionStatusPill(live.connectionState)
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
            OutlinedButton(onClick = onSyncNow, enabled = !isSyncing) {
                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(if (isSyncing) R.string.action_syncing else R.string.action_backfill))
            }
            Button(
                onClick = onToggleMonitoring,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (live.isMonitoring) EttColors.Error else EttColors.Forehand,
                    contentColor = if (live.isMonitoring) Color.White else Color(0xFF052E16)
                )
            ) {
                Icon(
                    imageVector = if (live.isMonitoring) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(if (live.isMonitoring) R.string.action_stop else R.string.action_start),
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

// Renders a compact status pill indicating the current ETT log server connection state.
@Composable
private fun ConnectionStatusPill(state: ServerConnectionState) {
    val (label, dotColor) = when (state) {
        is ServerConnectionState.Tailing ->
            stringResource(R.string.status_live_side, localizedTableSide(state.tableSide)) to EttColors.Forehand
        is ServerConnectionState.Backfilling ->
            stringResource(R.string.status_backfill_progress, state.fileIndex, state.totalFiles) to EttColors.Middle
        is ServerConnectionState.NoLogsFound ->
            stringResource(R.string.status_port_empty) to EttColors.Warning
        is ServerConnectionState.Unreachable ->
            stringResource(R.string.status_port_offline) to EttColors.Error
        ServerConnectionState.Idle ->
            stringResource(R.string.status_paused) to EttColors.TextSecondary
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

// Displays the Live & Today dashboard with hero counters, wing/spin bars, and recent shots.
@Composable
private fun LiveTodayContent(
    live: LiveSessionSnapshot,
    todayStats: PeriodCountStats?,
    recentShots: List<ShotEventEntity>,
    statusBanner: @Composable () -> Unit,
    onResetLive: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        statusBanner()

        // Hero Live Counters Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val total = live.totalRallyShots.coerceAtLeast(1)
            HeroCounterCard(
                title = stringResource(R.string.card_forehand_title),
                count = live.forehandCount,
                subtitle = stringResource(
                    R.string.subtitle_pct_of_session,
                    if (live.totalRallyShots > 0) live.forehandCount * 100f / total else 0f
                ),
                accent = EttColors.Forehand,
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = stringResource(R.string.card_backhand_title),
                count = live.backhandCount,
                subtitle = stringResource(
                    R.string.subtitle_pct_of_session,
                    if (live.totalRallyShots > 0) live.backhandCount * 100f / total else 0f
                ),
                accent = EttColors.Backhand,
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = stringResource(R.string.card_total_rally_title),
                count = live.totalRallyShots,
                subtitle = stringResource(
                    R.string.subtitle_serves_streak,
                    live.serveCount,
                    live.currentRallyStreak,
                    live.bestRallyStreak
                ),
                accent = EttColors.Middle,
                modifier = Modifier.weight(1.1f)
            )
        }

        // Middle Row: Live Breakdown vs Today Persistent Totals
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionCard(
                title = stringResource(R.string.section_live_breakdown),
                trailing = {
                    TextButton(onClick = onResetLive) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_reset))
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                StackedRatioBar(
                    segments = listOf(
                        Triple(stringResource(R.string.wing_fh_short), live.forehandCount, EttColors.Forehand),
                        Triple(stringResource(R.string.wing_middle), live.middleCount, EttColors.Middle),
                        Triple(stringResource(R.string.wing_bh_short), live.backhandCount, EttColors.Backhand)
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                StackedRatioBar(
                    segments = listOf(
                        Triple(stringResource(R.string.spin_topspin), live.topspinCount, EttColors.Topspin),
                        Triple(stringResource(R.string.spin_chop_push), live.chopCount, EttColors.Chop),
                        Triple(stringResource(R.string.spin_flat), live.flatCount, EttColors.Flat)
                    )
                )
                if (live.currentOpponent != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (live.currentOpponentElo != null) {
                            stringResource(R.string.active_match_with_elo, live.currentOpponent, live.currentOpponentElo)
                        } else {
                            stringResource(R.string.active_match_no_elo, live.currentOpponent)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.Middle,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            SectionCard(
                title = stringResource(R.string.section_today_totals),
                modifier = Modifier.weight(1f)
            ) {
                val ts = todayStats
                if (ts == null || (ts.totalRallyShots == 0 && ts.serveCount == 0)) {
                    Text(
                        text = stringResource(R.string.empty_today_shots),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.today_totals_summary,
                            ts.totalRallyShots,
                            ts.serveCount,
                            ts.sessionCount
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    StackedRatioBar(
                        segments = listOf(
                            Triple(stringResource(R.string.wing_fh_short), ts.forehandCount, EttColors.Forehand),
                            Triple(stringResource(R.string.wing_mid_short), ts.middleCount, EttColors.Middle),
                            Triple(stringResource(R.string.wing_bh_short), ts.backhandCount, EttColors.Backhand)
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.stats_speed_spin,
                            ts.avgSpeedMps,
                            ts.maxSpeedMps,
                            ts.maxTotalRevPerSec
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
        }

        // Recent Shots Feed
        SectionCard(
            title = stringResource(R.string.section_recent_shots),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (recentShots.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_recent_shots),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    recentShots.forEach { shot ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(EttColors.SurfaceVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val wingColor = when (shot.wing) {
                                Wing.FOREHAND.name -> EttColors.Forehand
                                Wing.BACKHAND.name -> EttColors.Backhand
                                else -> EttColors.Middle
                            }
                            val wingText = localizedWingName(shot.wing)
                            val spinText = localizedSpinName(shot.spinType)
                            Text(
                                text = if (shot.isServe) {
                                    stringResource(R.string.shot_item_label_serve, wingText, spinText)
                                } else {
                                    stringResource(R.string.shot_item_label, wingText, spinText)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = wingColor
                            )
                            Text(
                                text = stringResource(
                                    R.string.shot_item_metrics,
                                    shot.speedMps,
                                    shot.topRevPerSec
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

// Displays historical period selectors, summary ratios, bar chart, period list, and sessions.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryAndStatsContent(
    history: HistoryUiState,
    statusBanner: @Composable () -> Unit,
    onSelectGranularity: (PeriodGranularity) -> Unit,
    onPrevPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onSelectPeriodKey: (String) -> Unit,
    onSelectSession: (String?) -> Unit
) {
    if (history.selectedSession != null) {
        SessionDrillDownView(
            session = history.selectedSession,
            matches = history.matchesInSelectedSession,
            statusBanner = statusBanner,
            onBack = { onSelectSession(null) }
        )
        return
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
                                Triple(stringResource(R.string.wing_fh_short), stats.forehandCount, EttColors.Forehand),
                                Triple(stringResource(R.string.wing_mid_short), stats.middleCount, EttColors.Middle),
                                Triple(stringResource(R.string.wing_bh_short), stats.backhandCount, EttColors.Backhand)
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        StackedRatioBar(
                            segments = listOf(
                                Triple(stringResource(R.string.spin_top_short), stats.topspinCount, EttColors.Topspin),
                                Triple(stringResource(R.string.spin_chop), stats.chopCount, EttColors.Chop),
                                Triple(stringResource(R.string.spin_flat), stats.flatCount, EttColors.Flat)
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.period_summary_details,
                                stats.activeDaysCount,
                                stats.sessionCount,
                                stats.matchCount,
                                stats.maxSpeedMps
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = EttColors.TextSecondary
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
                    modifier = Modifier.weight(1.25f)
                ) {
                    PeriodStackedBarChart(
                        items = history.chartBreakdown,
                        selectedKey = history.selectedPeriodStats?.periodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                }
            }

            // Bottom Split: Every Day/Week/Month Table + Sessions in Selected Period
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
                                            p.sessionCount,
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

                SectionCard(
                    title = stringResource(R.string.section_sessions_in_period, history.filteredSessions.size),
                    modifier = Modifier
                        .weight(1f)
                        .height(listCardHeight)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(history.filteredSessions, key = { it.sessionId }) { session ->
                            SessionCardRow(session = session, onClick = { onSelectSession(session.sessionId) })
                        }
                    }
                }
            }
        }
    }
}

// Renders a clickable summary card row representing one play session in the history list.
@Composable
private fun SessionCardRow(session: SessionSummaryRow, onClick: () -> Unit) {
    val datePattern = stringResource(R.string.session_date_format)
    val locale = Locale.getDefault()
    val fmt = remember(datePattern, locale) { SimpleDateFormat(datePattern, locale) }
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fmt.format(Date(session.startedAtMs)),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = stringResource(
                    R.string.session_row_subtitle,
                    session.matchCount,
                    session.bestRallyStreak,
                    session.topspinCount,
                    session.chopCount
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Text(
            text = stringResource(
                R.string.session_row_counts,
                session.totalRallyShots,
                session.forehandCount,
                session.backhandCount
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
    }
}

// Displays detailed shot breakdowns and match results for a selected play session.
@Composable
private fun SessionDrillDownView(
    session: SessionSummaryRow,
    matches: List<MatchSummaryRow>,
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
                text = stringResource(R.string.session_header, session.fileName),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
        }

        SectionCard(
            title = stringResource(
                R.string.session_breakdown_title,
                session.totalRallyShots,
                session.serveCount
            )
        ) {
            StackedRatioBar(
                segments = listOf(
                    Triple(stringResource(R.string.wing_fh_short), session.forehandCount, EttColors.Forehand),
                    Triple(stringResource(R.string.wing_mid_short), session.middleCount, EttColors.Middle),
                    Triple(stringResource(R.string.wing_bh_short), session.backhandCount, EttColors.Backhand)
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            StackedRatioBar(
                segments = listOf(
                    Triple(stringResource(R.string.spin_topspin), session.topspinCount, EttColors.Topspin),
                    Triple(stringResource(R.string.spin_chop), session.chopCount, EttColors.Chop),
                    Triple(stringResource(R.string.spin_flat), session.flatCount, EttColors.Flat)
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.session_breakdown_details,
                    localizedDominantHand(session.dominantHand),
                    session.avgSpeedMps,
                    session.maxSpeedMps,
                    session.maxTotalRevPerSec
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }

        SectionCard(
            title = stringResource(R.string.section_matches_in_session, matches.size),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (matches.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_session_matches),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { m ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(EttColors.SurfaceVariant)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val resultTag = stringResource(
                                when (m.isWinner) {
                                    true -> R.string.match_result_win
                                    false -> R.string.match_result_loss
                                    null -> R.string.match_result_incomplete
                                }
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (m.opponentElo != null) {
                                        stringResource(R.string.match_vs_with_elo, m.opponentName, m.opponentElo)
                                    } else {
                                        stringResource(R.string.match_vs_no_elo, m.opponentName)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EttColors.TextPrimary
                                )
                                Text(
                                    text = resultTag,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (m.isWinner == true) EttColors.Forehand else EttColors.Backhand
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.match_row_summary,
                                    m.totalRallyShots,
                                    m.forehandCount,
                                    m.backhandCount,
                                    m.serveCount,
                                    m.topspinCount,
                                    m.chopCount
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

// Renders a prominent numeric counter card for forehand, backhand, or total rally shots.
@Composable
private fun HeroCounterCard(
    title: String,
    count: Int,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(EttColors.Surface)
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = accent
        )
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

// Reusable bordered dark surface card container with a header title and optional trailing slot.
@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            trailing?.invoke()
        }
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
}

// Modal dialog allowing the user to configure classification, audio feedback, and data reset.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSetHand: (HandPreference) -> Unit,
    onSetDeadzone: (Float) -> Unit,
    onSetCountServesSeparately: (Boolean) -> Unit,
    onSetTtsInterval: (Int) -> Unit,
    onTestAudio: () -> Unit,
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.settings_count_serves_separately),
                        color = EttColors.TextPrimary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = prefs.countServesSeparately,
                        onCheckedChange = onSetCountServesSeparately
                    )
                }

                Text(
                    stringResource(R.string.settings_tts_milestone),
                    style = MaterialTheme.typography.labelLarge,
                    color = EttColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 10, 25, 50, 100).forEach { interval ->
                        FilterChip(
                            selected = prefs.ttsMilestoneInterval == interval,
                            onClick = { onSetTtsInterval(interval) },
                            label = {
                                Text(
                                    if (interval == 0) {
                                        stringResource(R.string.settings_tts_off)
                                    } else {
                                        interval.toString()
                                    }
                                )
                            }
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onTestAudio) {
                        Text(stringResource(R.string.action_test_audio))
                    }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EttColors.Error)
                    ) {
                        Text(stringResource(R.string.action_clear_history))
                    }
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

// Returns the localized display string for a TableSide value.
@Composable
private fun localizedTableSide(side: TableSide): String = stringResource(
    when (side) {
        TableSide.SIDE_A -> R.string.table_side_a
        TableSide.SIDE_B -> R.string.table_side_b
        TableSide.SPECTATOR -> R.string.table_side_spectator
    }
)

// Returns the localized display string for a HandPreference option.
@Composable
private fun localizedHandPreference(pref: HandPreference): String = stringResource(
    when (pref) {
        HandPreference.AUTO -> R.string.hand_auto
        HandPreference.RIGHT -> R.string.hand_right
        HandPreference.LEFT -> R.string.hand_left
    }
)

// Returns the localized display string for a persisted DominantHand enum name.
@Composable
private fun localizedDominantHand(handName: String): String = when (handName) {
    DominantHand.RIGHT.name -> stringResource(R.string.hand_right)
    DominantHand.LEFT.name -> stringResource(R.string.hand_left)
    else -> handName
}

// Returns the localized display string for a persisted Wing enum name.
@Composable
private fun localizedWingName(wingName: String): String = when (wingName) {
    Wing.FOREHAND.name -> stringResource(R.string.wing_forehand)
    Wing.BACKHAND.name -> stringResource(R.string.wing_backhand)
    Wing.MIDDLE.name -> stringResource(R.string.wing_middle)
    else -> wingName
}

// Returns the localized display string for a persisted SpinType enum name.
@Composable
private fun localizedSpinName(spinName: String): String = when (spinName) {
    SpinType.TOPSPIN.name -> stringResource(R.string.spin_topspin)
    SpinType.CHOP.name -> stringResource(R.string.spin_chop)
    SpinType.FLAT.name -> stringResource(R.string.spin_flat)
    else -> spinName
}
