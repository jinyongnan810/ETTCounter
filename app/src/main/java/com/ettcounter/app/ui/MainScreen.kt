package com.ettcounter.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.SessionSummaryRow
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.LiveSessionSnapshot
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.Wing
import com.ettcounter.app.ui.components.PeriodStackedBarChart
import com.ettcounter.app.ui.components.SetupDiagnosticsCard
import com.ettcounter.app.ui.components.StackedRatioBar
import com.ettcounter.app.ui.theme.EttColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (live.connectionState is ServerConnectionState.Unreachable ||
                live.connectionState is ServerConnectionState.NoLogsFound
            ) {
                SetupDiagnosticsCard(
                    connectionState = live.connectionState,
                    onRetry = viewModel::syncAndBackfillNow
                )
            } else if (live.connectionState is ServerConnectionState.Backfilling) {
                val bf = live.connectionState as ServerConnectionState.Backfilling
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
                        text = "Backfilling missed ETT logs (${bf.fileIndex}/${bf.totalFiles}): ${bf.currentFile}",
                        style = MaterialTheme.typography.labelLarge,
                        color = EttColors.Middle,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            when (selectedTab) {
                MainTab.LIVE_TODAY -> LiveTodayContent(
                    live = live,
                    todayStats = todayStats,
                    recentShots = recentShots,
                    onResetLive = viewModel::resetLiveCounter
                )
                MainTab.HISTORY -> HistoryAndStatsContent(
                    history = history,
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
            onSetShotChimes = viewModel::setPlayShotChimes,
            onTestAudio = { viewModel.testAudioFeedback(context) },
            onClearAll = {
                viewModel.clearAllHistory()
                showSettings = false
            }
        )
    }
}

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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(EttColors.Surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "ETTCounter",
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
                        label = { Text(tab.label, fontWeight = FontWeight.SemiBold) },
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
                Text(if (isSyncing) "Syncing..." else "Backfill")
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
                    text = if (live.isMonitoring) "Stop" else "Start",
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = EttColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun ConnectionStatusPill(state: ServerConnectionState) {
    val (label, dotColor) = when (state) {
        is ServerConnectionState.Tailing -> "Live · ${state.tableSide.name.replace("SIDE_", "Side ")}" to EttColors.Forehand
        is ServerConnectionState.Backfilling -> "Backfill ${state.fileIndex}/${state.totalFiles}" to EttColors.Middle
        is ServerConnectionState.NoLogsFound -> "8090 Empty" to EttColors.Warning
        is ServerConnectionState.Unreachable -> "8090 Offline" to EttColors.Error
        ServerConnectionState.Idle -> "Paused" to EttColors.TextSecondary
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

@Composable
private fun LiveTodayContent(
    live: LiveSessionSnapshot,
    todayStats: PeriodCountStats?,
    recentShots: List<ShotEventEntity>,
    onResetLive: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Hero Live Counters Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val total = live.totalRallyShots.coerceAtLeast(1)
            HeroCounterCard(
                title = "FOREHAND (FH-SIDE)",
                count = live.forehandCount,
                subtitle = "${"%.0f".format(if (live.totalRallyShots > 0) live.forehandCount * 100f / total else 0f)}% of session",
                accent = EttColors.Forehand,
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = "BACKHAND (BH-SIDE)",
                count = live.backhandCount,
                subtitle = "${"%.0f".format(if (live.totalRallyShots > 0) live.backhandCount * 100f / total else 0f)}% of session",
                accent = EttColors.Backhand,
                modifier = Modifier.weight(1f)
            )
            HeroCounterCard(
                title = "TOTAL RALLY SHOTS",
                count = live.totalRallyShots,
                subtitle = "Serves: ${live.serveCount} · Streak: ${live.currentRallyStreak} (Best ${live.bestRallyStreak})",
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
                title = "Live Session Breakdown",
                trailing = {
                    TextButton(onClick = onResetLive) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset")
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                StackedRatioBar(
                    segments = listOf(
                        Triple("FH", live.forehandCount, EttColors.Forehand),
                        Triple("Middle", live.middleCount, EttColors.Middle),
                        Triple("BH", live.backhandCount, EttColors.Backhand)
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                StackedRatioBar(
                    segments = listOf(
                        Triple("Topspin", live.topspinCount, EttColors.Topspin),
                        Triple("Chop/Push", live.chopCount, EttColors.Chop),
                        Triple("Flat", live.flatCount, EttColors.Flat)
                    )
                )
                if (live.currentOpponent != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Active Match: vs ${live.currentOpponent} ${live.currentOpponentElo?.let { "($it ELO)" } ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.Middle,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            SectionCard(
                title = "Today's Stored Totals (All Sessions)",
                modifier = Modifier.weight(1f)
            ) {
                val ts = todayStats
                if (ts == null || (ts.totalRallyShots == 0 && ts.serveCount == 0)) {
                    Text(
                        text = "No shots recorded today yet. Start ETT or click Backfill.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                } else {
                    Text(
                        text = "Total: ${ts.totalRallyShots} rally · ${ts.serveCount} serves · ${ts.sessionCount} sessions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    StackedRatioBar(
                        segments = listOf(
                            Triple("FH", ts.forehandCount, EttColors.Forehand),
                            Triple("Mid", ts.middleCount, EttColors.Middle),
                            Triple("BH", ts.backhandCount, EttColors.Backhand)
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Avg/Peak Speed: ${"%.1f".format(ts.avgSpeedMps)} / ${"%.1f".format(ts.maxSpeedMps)} m/s · Max Spin: ${"%.1f".format(ts.maxTotalRevPerSec)} rev/s",
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
        }

        // Recent Shots Feed (fits remaining fixed panel height without scrolling)
        SectionCard(
            title = "Recent Stored Shots",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (recentShots.isEmpty()) {
                Text(
                    text = "Waiting for shots...",
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    recentShots.take(3).forEach { shot ->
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
                            Text(
                                text = "${if (shot.isServe) "SERVE · " else ""}${shot.wing} · ${shot.spinType}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = wingColor
                            )
                            Text(
                                text = "${"%.1f".format(shot.speedMps)} m/s · ${"%.1f".format(shot.topRevPerSec)} top rev/s",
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

@Composable
private fun HistoryAndStatsContent(
    history: HistoryUiState,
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
            onBack = { onSelectSession(null) }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Granularity & Period Stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PeriodGranularity.entries.forEach { gran ->
                    FilterChip(
                        selected = history.granularity == gran,
                        onClick = { onSelectGranularity(gran) },
                        label = { Text(gran.label, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevPeriod,
                    enabled = history.selectedPeriodIndex + 1 < history.periodStatsList.size
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Period")
                }
                Text(
                    text = history.selectedPeriodStats?.periodKey ?: "No Data",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(
                    onClick = onNextPeriod,
                    enabled = history.selectedPeriodIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Period")
                }
            }
        }

        // Selected Period Summary + Interactive Chart
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(
                title = "${history.granularity.label} Summary",
                modifier = Modifier.weight(1f)
            ) {
                val stats = history.selectedPeriodStats
                if (stats == null) {
                    Text("No recorded data yet.", style = MaterialTheme.typography.bodySmall, color = EttColors.TextSecondary)
                } else {
                    Text(
                        text = "${stats.totalRallyShots} Rally Shots · ${stats.serveCount} Serves",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = EttColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    StackedRatioBar(
                        segments = listOf(
                            Triple("FH", stats.forehandCount, EttColors.Forehand),
                            Triple("Mid", stats.middleCount, EttColors.Middle),
                            Triple("BH", stats.backhandCount, EttColors.Backhand)
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    StackedRatioBar(
                        segments = listOf(
                            Triple("Top", stats.topspinCount, EttColors.Topspin),
                            Triple("Chop", stats.chopCount, EttColors.Chop),
                            Triple("Flat", stats.flatCount, EttColors.Flat)
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Days: ${stats.activeDaysCount} · Sessions: ${stats.sessionCount} · Matches: ${stats.matchCount} · Peak ${"%.1f".format(stats.maxSpeedMps)} m/s",
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
            }

            SectionCard(
                title = when (history.granularity) {
                    PeriodGranularity.DAY -> "Daily FH / BH Volume (Tap to Select)"
                    PeriodGranularity.WEEK -> "Days in Selected Week (FH / BH)"
                    PeriodGranularity.MONTH -> "Days in Selected Month (FH / BH)"
                    PeriodGranularity.ALL_TIME -> "Monthly FH / BH Trend"
                },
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
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(
                title = "All ${history.granularity.label}s (${history.periodStatsList.size})",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            ) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    text = "${p.sessionCount} sess · ${p.matchCount} matches · ${p.serveCount} srv",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EttColors.TextSecondary
                                )
                            }
                            Text(
                                text = "${p.totalRallyShots}  (FH ${p.forehandCount} / BH ${p.backhandCount})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = EttColors.TextPrimary
                            )
                        }
                    }
                }
            }

            SectionCard(
                title = "Sessions in Period (${history.filteredSessions.size})",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            ) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(history.filteredSessions, key = { it.sessionId }) { session ->
                        SessionCardRow(session = session, onClick = { onSelectSession(session.sessionId) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionCardRow(session: SessionSummaryRow, onClick: () -> Unit) {
    val fmt = remember { SimpleDateFormat("MMM d HH:mm", Locale.US) }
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
                text = "Matches: ${session.matchCount} · Best Streak: ${session.bestRallyStreak} · Top ${session.topspinCount} / Chop ${session.chopCount}",
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Text(
            text = "${session.totalRallyShots} (${session.forehandCount}/${session.backhandCount})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
    }
}

@Composable
private fun SessionDrillDownView(
    session: SessionSummaryRow,
    matches: List<MatchSummaryRow>,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = EttColors.TextPrimary)
            }
            Text(
                text = "Session: ${session.fileName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
        }

        SectionCard(title = "Session Breakdown (${session.totalRallyShots} Rally · ${session.serveCount} Serves)") {
            StackedRatioBar(
                segments = listOf(
                    Triple("FH", session.forehandCount, EttColors.Forehand),
                    Triple("Mid", session.middleCount, EttColors.Middle),
                    Triple("BH", session.backhandCount, EttColors.Backhand)
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            StackedRatioBar(
                segments = listOf(
                    Triple("Topspin", session.topspinCount, EttColors.Topspin),
                    Triple("Chop", session.chopCount, EttColors.Chop),
                    Triple("Flat", session.flatCount, EttColors.Flat)
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Hand: ${session.dominantHand} · Avg/Peak Speed: ${"%.1f".format(session.avgSpeedMps)} / ${"%.1f".format(session.maxSpeedMps)} m/s · Max Spin: ${"%.1f".format(session.maxTotalRevPerSec)} rev/s",
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }

        SectionCard(title = "Matches in Session (${matches.size})", modifier = Modifier.weight(1f)) {
            if (matches.isEmpty()) {
                Text(
                    text = "Free-hit / practice session (no formal matches).",
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(matches, key = { it.matchId }) { m ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(EttColors.SurfaceVariant)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val resultTag = when (m.isWinner) {
                                true -> "WIN"
                                false -> "LOSS"
                                null -> "INCOMPLETE"
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "vs ${m.opponentName} ${m.opponentElo?.let { "($it ELO)" } ?: ""}",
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
                                text = "Rally: ${m.totalRallyShots} (FH ${m.forehandCount} / BH ${m.backhandCount}) · Serves: ${m.serveCount} · Topspin ${m.topspinCount} / Chop ${m.chopCount}",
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

@Composable
private fun SettingsDialog(
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onSetHand: (HandPreference) -> Unit,
    onSetDeadzone: (Float) -> Unit,
    onSetCountServesSeparately: (Boolean) -> Unit,
    onSetTtsInterval: (Int) -> Unit,
    onSetShotChimes: (Boolean) -> Unit,
    onTestAudio: () -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EttColors.Surface,
        title = { Text("ETTCounter Settings", color = EttColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Dominant Hand", style = MaterialTheme.typography.labelLarge, color = EttColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HandPreference.entries.forEach { pref ->
                        FilterChip(
                            selected = prefs.handPreference == pref,
                            onClick = { onSetHand(pref) },
                            label = { Text(pref.name) }
                        )
                    }
                }

                Text("Center Deadzone (FH/BH Split)", style = MaterialTheme.typography.labelLarge, color = EttColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = prefs.deadzoneMeters <= 0.001f,
                        onClick = { onSetDeadzone(0f) },
                        label = { Text("Binary (0 cm)") }
                    )
                    FilterChip(
                        selected = prefs.deadzoneMeters > 0.001f,
                        onClick = { onSetDeadzone(0.05f) },
                        label = { Text("3-Way (±5 cm Middle)") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Count Serves Separately", color = EttColors.TextPrimary)
                    Switch(
                        checked = prefs.countServesSeparately,
                        onCheckedChange = onSetCountServesSeparately
                    )
                }

                Text("TTS Milestone Announcement", style = MaterialTheme.typography.labelLarge, color = EttColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Off", 10 to "10", 25 to "25", 50 to "50", 100 to "100").forEach { (interval, lbl) ->
                        FilterChip(
                            selected = prefs.ttsMilestoneInterval == interval,
                            onClick = { onSetTtsInterval(interval) },
                            label = { Text(lbl) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Per-Shot Audio Chimes", color = EttColors.TextPrimary)
                    Switch(
                        checked = prefs.playShotChimes,
                        onCheckedChange = onSetShotChimes
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTestAudio) {
                        Text("Test Audio")
                    }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EttColors.Error)
                    ) {
                        Text("Clear History")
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
                        Text("Delete all stored shots?", color = EttColors.Error, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onClearAll) {
                            Text("Confirm Delete", color = EttColors.Error, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = EttColors.Middle, fontWeight = FontWeight.Bold)
            }
        }
    )
}
