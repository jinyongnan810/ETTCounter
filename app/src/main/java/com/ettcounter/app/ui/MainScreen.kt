package com.ettcounter.app.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.ettcounter.app.data.db.CategoryShareStat
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateSummary
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.SessionDistributionSummary
import com.ettcounter.app.data.db.ShotTypeWinRate
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServeSpinTier
import com.ettcounter.app.model.ServeType
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.Wing
import com.ettcounter.app.ui.components.MiniZoneBar
import com.ettcounter.app.ui.components.MonthCalendarChart
import com.ettcounter.app.ui.components.PeriodStackedBarChart
import com.ettcounter.app.ui.components.QuestButtonVariant
import com.ettcounter.app.ui.components.QuestIconButton
import com.ettcounter.app.ui.components.QuestModalDialog
import com.ettcounter.app.ui.components.QuestPillButton
import com.ettcounter.app.ui.components.QuestSegmentedControl
import com.ettcounter.app.ui.components.RatioSegment
import com.ettcounter.app.ui.components.SetupDiagnosticsCard
import com.ettcounter.app.ui.components.StackedRatioBar
import com.ettcounter.app.ui.components.StatTooltipBox
import com.ettcounter.app.ui.theme.EttColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val COLLAPSED_LIST_LIMIT = 8

// Category tabs shown inside the expanded win-rate and practice breakdown panels.
internal enum class WinRateDetailTab(@StringRes val labelRes: Int) {
    ZONE_SPIN(R.string.winrate_tab_zone_spin),
    SERVE_TYPES(R.string.winrate_tab_serve),
    STROKE_TIERS(R.string.winrate_tab_tier),
    RALLY_LENGTH(R.string.winrate_tab_length)
}

// Point-of-view selector inside MatchDetailView.
internal enum class MatchPov {
    YOU,
    OPPONENT
}

@Composable
private fun rememberPreviewableScrollState(scrollFraction: Float): ScrollState {
    val initialOffset = when {
        scrollFraction <= 0f -> 0
        scrollFraction >= 1f -> 10_000
        else -> (scrollFraction * 900f).roundToInt()
    }
    val state = rememberScrollState(initialOffset)
    LaunchedEffect(scrollFraction, state.maxValue) {
        if (scrollFraction <= 0f) {
            if (state.value != 0) state.scrollTo(0)
        } else if (state.maxValue in 1 until Int.MAX_VALUE) {
            state.scrollTo((state.maxValue * scrollFraction.coerceIn(0f, 1f)).roundToInt())
        }
    }
    return state
}

// Root Compose screen coordinating the Quest top bar, diagnostics banners, tabs, and spatial modals.
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val todayState by viewModel.todayState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val history by viewModel.historyState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()

    MainScreenContent(
        connectionState = connectionState,
        todayState = todayState,
        selectedTab = selectedTab,
        history = history,
        isSyncing = isSyncing,
        onSelectTab = viewModel::selectTab,
        onSyncNow = viewModel::syncNow,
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
    initialShowSettings: Boolean = false,
    initialConfirmClear: Boolean = false,
    initialShowWinRateHelp: Boolean = false,
    initialHistoryWinRatesExpanded: Boolean = false,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    modalScrollFraction: Float = 0f,
    onSelectTab: (MainTab) -> Unit = {},
    onSyncNow: () -> Unit = {},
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

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = EttColors.Background,
            topBar = {
                TopHeaderBar(
                    connectionState = connectionState,
                    selectedTab = selectedTab,
                    isSyncing = isSyncing,
                    onSelectTab = onSelectTab,
                    onSyncNow = onSyncNow,
                    onOpenSettings = { showSettings = true }
                )
            }
        ) { innerPadding ->
            val statusBanner: @Composable () -> Unit = {
                ConnectionStatusBanner(
                    connectionState = connectionState,
                    onRetry = onSyncNow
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
                        initialWinRateTab = initialWinRateTab,
                        initialMatchPov = initialMatchPov,
                        scrollFraction = scrollFraction,
                        onSelectActivity = onSelectTodayActivity,
                        onShowWinRateHelp = { showWinRateHelp = true }
                    )
                    MainTab.HISTORY -> HistoryAndStatsContent(
                        history = history,
                        statusBanner = statusBanner,
                        initialWinRatesExpanded = initialHistoryWinRatesExpanded,
                        initialWinRateTab = initialWinRateTab,
                        initialMatchPov = initialMatchPov,
                        scrollFraction = scrollFraction,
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

        if (showSettings) {
            SettingsDialog(
                initialConfirmClear = initialConfirmClear,
                onDismiss = { showSettings = false },
                onClearAll = {
                    onClearAllHistory()
                    showSettings = false
                }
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(EttColors.Middle.copy(alpha = 0.14f))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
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

// Renders a 3-zone Quest header bar with branding/status, segmented tab switcher, and sync/settings controls.
@Composable
private fun TopHeaderBar(
    connectionState: ServerConnectionState,
    selectedTab: MainTab,
    isSyncing: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onSyncNow: () -> Unit,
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = EttColors.TextPrimary
                    )
                    ConnectionStatusPill(connectionState)
                }

                QuestSegmentedControl(
                    options = MainTab.entries,
                    selected = selectedTab,
                    onSelect = onSelectTab,
                    label = { stringResource(it.labelRes) }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuestPillButton(
                        text = stringResource(if (isSyncing) R.string.action_syncing else R.string.action_sync),
                        icon = Icons.Default.Sync,
                        onClick = onSyncNow,
                        enabled = !isSyncing,
                        variant = QuestButtonVariant.Primary
                    )
                    QuestIconButton(
                        icon = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        onClick = onOpenSettings,
                        size = 40.dp
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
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
            .clip(CircleShape)
            .background(EttColors.SurfaceVariant)
            .border(1.dp, EttColors.Border, CircleShape)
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = EttColors.TextPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Displays Today's 2-pane VR dashboard with 4 hero zone cards, shot profile tiles, and practice/matches.
@Composable
private fun TodayContent(
    today: TodayUiState,
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    when (val selected = today.selectedActivity) {
        is DayActivitySelection.FreePractice -> {
            FreePracticeDetailView(
                localDate = selected.localDate,
                freePractice = today.freePractice,
                statusBanner = statusBanner,
                initialTab = initialWinRateTab,
                scrollFraction = scrollFraction,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        is DayActivitySelection.Match -> {
            MatchDetailView(
                match = today.selectedMatchSummary,
                winRates = today.selectedMatchWinRates,
                statusBanner = statusBanner,
                initialWinRateTab = initialWinRateTab,
                initialMatchPov = initialMatchPov,
                scrollFraction = scrollFraction,
                onBack = { onSelectActivity(null) },
                onShowWinRateHelp = onShowWinRateHelp
            )
            return
        }
        null -> Unit
    }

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
            stringResource(R.string.subtitle_serves_matches_record, serves, matchesCount, wins, losses)
        } else {
            stringResource(R.string.subtitle_serves_matches, serves, matchesCount)
        }

        // 4 Hero Zone Cards (Total Rally, FH Side, Middle, BH Side)
        HeroZoneSummaryRow(
            totalRally = totalRally,
            forehand = forehand,
            middle = middle,
            backhand = backhand,
            totalSubtitle = totalSubtitle
        )

        // Lower 2-Pane Split: Left = Shot Profile (Zone/Spin/Speed/Spin), Right = Practice & Matches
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

// Displays 4 glanceable hero cards: Total Rally, FH Side, Middle, and BH Side.
@Composable
private fun HeroZoneSummaryRow(
    totalRally: Int,
    forehand: Int,
    middle: Int,
    backhand: Int,
    totalSubtitle: String
) {
    val denom = totalRally.coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HeroCounterCard(
            title = stringResource(R.string.card_total_rally_title),
            count = totalRally,
            subtitle = totalSubtitle,
            accent = EttColors.TextPrimary,
            tooltip = stringResource(R.string.tooltip_rally),
            progress = null,
            modifier = Modifier.weight(1.2f)
        )
        HeroCounterCard(
            title = stringResource(R.string.card_forehand_title),
            count = forehand,
            pct = if (totalRally > 0) forehand * 100f / denom else 0f,
            accent = EttColors.Forehand,
            tooltip = stringResource(Wing.FOREHAND.tooltipRes),
            progress = if (totalRally > 0) forehand.toFloat() / denom else 0f,
            modifier = Modifier.weight(1f)
        )
        HeroCounterCard(
            title = stringResource(R.string.card_middle_title),
            count = middle,
            pct = if (totalRally > 0) middle * 100f / denom else 0f,
            accent = EttColors.Middle,
            tooltip = stringResource(Wing.MIDDLE.tooltipRes),
            progress = if (totalRally > 0) middle.toFloat() / denom else 0f,
            modifier = Modifier.weight(1f)
        )
        HeroCounterCard(
            title = stringResource(R.string.card_backhand_title),
            count = backhand,
            pct = if (totalRally > 0) backhand * 100f / denom else 0f,
            accent = EttColors.Backhand,
            tooltip = stringResource(Wing.BACKHAND.tooltipRes),
            progress = if (totalRally > 0) backhand.toFloat() / denom else 0f,
            modifier = Modifier.weight(1f)
        )
    }
}

// Renders Contact Zone bar, Spin bar, and compact Speed & Peak Spin tiles.
@Composable
private fun ShotProfileContent(
    forehandCount: Int,
    middleCount: Int,
    backhandCount: Int,
    topspinCount: Int,
    chopCount: Int,
    flatCount: Int,
    avgSpeedMps: Float,
    maxSpeedMps: Float,
    maxTopRevPerSec: Float,
    maxBackRevPerSec: Float,
    maxSideRevPerSec: Float,
    showContactZoneBar: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showContactZoneBar) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.section_contact_zone),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextSecondary
                )
                StackedRatioBar(
                    segments = listOf(
                        RatioSegment(stringResource(R.string.wing_fh_short), forehandCount, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_mid_short), middleCount, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_bh_short), backhandCount, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                    )
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.section_spin_profile),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.spin_topspin), topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_chop_push), chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_flat), flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                )
            )
        }

        SpeedSpinMetricsRow(
            avgSpeedMps = avgSpeedMps,
            maxSpeedMps = maxSpeedMps,
            maxTopRevPerSec = maxTopRevPerSec,
            maxBackRevPerSec = maxBackRevPerSec,
            maxSideRevPerSec = maxSideRevPerSec
        )
    }
}

// Displays historical period selectors, compact heatmap/bar charts, glanceable win rates, and session lists.
@Composable
private fun HistoryAndStatsContent(
    history: HistoryUiState,
    statusBanner: @Composable () -> Unit,
    initialWinRatesExpanded: Boolean = false,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    onSelectGranularity: (PeriodGranularity) -> Unit,
    onPrevPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onSelectPeriodKey: (String) -> Unit,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    when (val selected = history.selectedActivity) {
        is DayActivitySelection.FreePractice -> {
            FreePracticeDetailView(
                localDate = selected.localDate,
                freePractice = history.freePracticeForSelectedDay,
                statusBanner = statusBanner,
                initialTab = initialWinRateTab,
                scrollFraction = scrollFraction,
                onBack = { onSelectActivity(null) }
            )
            return
        }
        is DayActivitySelection.Match -> {
            MatchDetailView(
                match = history.selectedMatchSummary,
                winRates = history.selectedMatchWinRates,
                statusBanner = statusBanner,
                initialWinRateTab = initialWinRateTab,
                initialMatchPov = initialMatchPov,
                scrollFraction = scrollFraction,
                onBack = { onSelectActivity(null) },
                onShowWinRateHelp = onShowWinRateHelp
            )
            return
        }
        null -> Unit
    }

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

        // Granularity Segmented Control & Period Stepper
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
                    enabled = history.selectedPeriodIndex + 1 < history.periodStatsList.size,
                    size = 34.dp
                )
                Text(
                    text = history.selectedPeriodStats?.periodKey ?: stringResource(R.string.label_no_data),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                QuestIconButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_next_period),
                    onClick = onNextPeriod,
                    enabled = history.selectedPeriodIndex > 0,
                    size = 34.dp
                )
            }
        }

        // Top Split: Selected Period Summary + Compact Heatmap / Bar Chart
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(
                title = stringResource(R.string.section_period_summary, stringResource(history.granularity.labelRes)),
                trailing = if (history.selectedPeriodStats != null && history.granularity != PeriodGranularity.DAY) {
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
                                    history.selectedPeriodStats.activeDaysCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    }
                } else null,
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                text = stringResource(R.string.period_summary_rally_headline, stats.totalRallyShots),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = EttColors.TextPrimary
                            )
                            Text(
                                text = stringResource(
                                    R.string.period_summary_badges,
                                    stats.serveCount,
                                    stats.matchCount,
                                    stats.maxSpeedMps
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
                modifier = Modifier.weight(1.1f)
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

        // Glance-First Match Shot Win Rates (Progressive Disclosure)
        MatchShotWinRatesCard(
            winRates = history.matchShotWinRates,
            initiallyExpanded = initialWinRatesExpanded,
            initialTab = initialWinRateTab,
            onShowHelp = onShowWinRateHelp
        )

        // Bottom Content: Full-width Practice & Matches in DAY mode; Period + Active Days split otherwise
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
                            PeriodGranularity.ALL_TIME -> R.string.period_list_title_all_time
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
                            val isSel = p.periodKey == history.selectedPeriodStats?.periodKey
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

// Displays glanceable match win-rate KPIs with an expandable categorized detail panel.
@Composable
private fun MatchShotWinRatesCard(
    winRates: MatchShotWinRateSummary,
    initiallyExpanded: Boolean = false,
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    onShowHelp: () -> Unit = {}
) {
    var isExpanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    val hasData = winRates.totalMatchShots > 0 || winRates.receive.totalShots > 0
    val hasDecidedData = winRates.totalDecidedShots > 0 || winRates.receive.decidedShots > 0

    SectionCard(
        title = stringResource(R.string.section_match_winrates),
        modifier = Modifier.fillMaxWidth(),
        titleAccessory = {
            QuestIconButton(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = stringResource(R.string.cd_winrate_help),
                onClick = onShowHelp,
                size = 28.dp,
                tint = EttColors.TextSecondary
            )
        },
        trailing = if (hasDecidedData) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val overallColor = winRateColor(winRates.overall)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(overallColor.copy(alpha = 0.14f))
                            .border(1.dp, overallColor.copy(alpha = 0.45f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.match_winrate_overall_badge, winRates.overall.winRatePct),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = overallColor
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(EttColors.SurfaceVariant)
                            .border(1.dp, EttColors.Border, CircleShape)
                            .clickable { isExpanded = !isExpanded }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isExpanded) R.string.action_hide_details else R.string.action_show_details
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = EttColors.Middle
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = EttColors.Middle,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else null
    ) {
        when {
            !hasData -> {
                Text(
                    text = stringResource(R.string.empty_match_winrates),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            !hasDecidedData -> {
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
                    // 4 Glanceable KPI Tiles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WinRateKpiTile(
                            label = stringResource(R.string.winrate_kpi_serve),
                            stats = winRates.serve,
                            subtitle = if (winRates.serveAce.decidedShots > 0) {
                                stringResource(R.string.winrate_kpi_serve_sub, winRates.serveAce.winRatePct)
                            } else null,
                            tooltip = stringResource(R.string.tooltip_serve),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        WinRateKpiTile(
                            label = stringResource(R.string.winrate_kpi_receive),
                            stats = winRates.receive,
                            subtitle = null,
                            tooltip = stringResource(R.string.tooltip_receive),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        WinRateKpiTile(
                            label = stringResource(R.string.winrate_kpi_short_rally),
                            stats = winRates.within3Shots,
                            subtitle = null,
                            tooltip = stringResource(R.string.tooltip_within_3),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ZoneWinRateKpiTile(
                            fh = winRates.byWing.getValue(Wing.FOREHAND),
                            mid = winRates.byWing.getValue(Wing.MIDDLE),
                            bh = winRates.byWing.getValue(Wing.BACKHAND),
                            modifier = Modifier.weight(1.25f).fillMaxHeight()
                        )
                    }

                    // Expandable Detailed Breakdown with Segmented Category Switcher
                    AnimatedVisibility(visible = isExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(EttColors.Background.copy(alpha = 0.55f))
                                .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            QuestSegmentedControl(
                                options = WinRateDetailTab.entries,
                                selected = selectedTab,
                                onSelect = { selectedTab = it },
                                label = { stringResource(it.labelRes) }
                            )

                            when (selectedTab) {
                                WinRateDetailTab.ZONE_SPIN -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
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
                                        Box(modifier = Modifier.weight(1f)) {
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
                                }
                                WinRateDetailTab.SERVE_TYPES -> {
                                    @Composable
                                    fun serveItem(serveType: ServeType): WinRateItem = WinRateItem(
                                        label = stringResource(serveType.labelRes),
                                        accent = serveTypeAccentColor(serveType),
                                        stats = winRates.byServeType.getValue(serveType),
                                        tooltip = stringResource(serveType.tooltipRes)
                                    )

                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = stringResource(R.string.winrate_group_serve_type),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EttColors.TextSecondary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_pendulum),
                                                    rows = listOf(
                                                        serveItem(ServeType.PENDULUM_TOPSPIN),
                                                        serveItem(ServeType.PENDULUM_SIDESPIN),
                                                        serveItem(ServeType.PENDULUM_BACKSPIN)
                                                    )
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_rev_pendulum),
                                                    rows = listOf(
                                                        serveItem(ServeType.REV_PENDULUM_TOPSPIN),
                                                        serveItem(ServeType.REV_PENDULUM_SIDESPIN),
                                                        serveItem(ServeType.REV_PENDULUM_BACKSPIN)
                                                    )
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_straight),
                                                    rows = listOf(
                                                        serveItem(ServeType.TOPSPIN),
                                                        serveItem(ServeType.BACKSPIN),
                                                        serveItem(ServeType.FLAT)
                                                    )
                                                )
                                            }
                                        }

                                        HorizontalDivider(thickness = 1.dp, color = EttColors.Border)

                                        Text(
                                            text = stringResource(R.string.winrate_group_serve_tier),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EttColors.TextSecondary
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            ServeSpinTier.entries.forEach { tier ->
                                                Box(modifier = Modifier.weight(1f)) {
                                                    WinRateRow(
                                                        item = WinRateItem(
                                                            label = stringResource(tier.labelRes),
                                                            accent = serveSpinTierAccentColor(tier),
                                                            stats = winRates.byServeSpinTier.getValue(tier),
                                                            tooltip = stringResource(tier.tooltipRes)
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                WinRateDetailTab.STROKE_TIERS -> {
                                    val allTierItems = StrokeTier.entries.map { tier ->
                                        WinRateItem(
                                            label = stringResource(tier.labelRes),
                                            accent = strokeTierAccentColor(tier),
                                            stats = winRates.byStrokeTier.getValue(tier),
                                            tooltip = stringResource(tier.tooltipRes)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_tier),
                                                rows = allTierItems.take(3)
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            WinRateGroup(
                                                title = "",
                                                rows = allTierItems.drop(3)
                                            )
                                        }
                                    }
                                }
                                WinRateDetailTab.RALLY_LENGTH -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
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
                                                    ),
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
                                                    )
                                                )
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_rally_length),
                                                rows = listOf(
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
                }
            }
        }
    }
}

// Glanceable KPI tile showing win percentage, ratio, and optional secondary highlight.
@Composable
private fun WinRateKpiTile(
    label: String,
    stats: ShotTypeWinRate,
    subtitle: String?,
    tooltip: String,
    modifier: Modifier = Modifier
) {
    val color = winRateColor(stats)
    StatTooltipBox(
        title = label,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = EttColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (stats.decidedShots > 0) "${stats.winRatePct.roundToInt()}%" else "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (stats.decidedShots > 0) color else EttColors.TextSecondary
                )
                Text(
                    text = stringResource(R.string.winrate_kpi_ratio, stats.wonShots, stats.decidedShots),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.Forehand,
                    maxLines = 1
                )
            }
        }
    }
}

// Glanceable KPI tile summarizing rally win rates across FH Side, Middle, and BH Side contact zones.
@Composable
private fun ZoneWinRateKpiTile(
    fh: ShotTypeWinRate,
    mid: ShotTypeWinRate,
    bh: ShotTypeWinRate,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.winrate_kpi_zones),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = EttColors.TextSecondary,
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZoneMiniStat(
                label = stringResource(R.string.wing_fh_short),
                stats = fh,
                accent = EttColors.Forehand,
                modifier = Modifier.weight(1f)
            )
            ZoneMiniStat(
                label = stringResource(R.string.wing_mid_short),
                stats = mid,
                accent = EttColors.Middle,
                modifier = Modifier.weight(1f)
            )
            ZoneMiniStat(
                label = stringResource(R.string.wing_bh_short),
                stats = bh,
                accent = EttColors.Backhand,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// Single contact-zone mini metric inside ZoneWinRateKpiTile.
@Composable
private fun ZoneMiniStat(
    label: String,
    stats: ShotTypeWinRate,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (stats.decidedShots > 0) "${stats.winRatePct.roundToInt()}%" else "—",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = if (stats.decidedShots > 0) winRateColor(stats) else EttColors.TextSecondary
        )
    }
}

// Spatial Quest modal explaining how match shot win-rate percentages are calculated.
@Composable
private fun WinRateHelpDialog(
    scrollFraction: Float = 0f,
    onDismiss: () -> Unit
) {
    QuestModalDialog(
        title = stringResource(R.string.winrate_help_title),
        onDismiss = onDismiss,
        maxWidth = 580.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberPreviewableScrollState(scrollFraction)),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
    }
}

// Renders a single titled explanation block inside WinRateHelpDialog.
@Composable
private fun WinRateHelpSection(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
        rows.forEach { item ->
            WinRateRow(item = item)
        }
    }
}

// Renders a single shot-type winrate row with tap-to-explain tooltip, bold %, muted ratio, and progress bar.
@Composable
private fun WinRateRow(item: WinRateItem) {
    val stats = item.stats
    val barColor = if (stats.decidedShots > 0) {
        item.overrideBarColor ?: winRateColor(stats)
    } else {
        EttColors.TextSecondary
    }
    MetricBarRow(
        label = item.label,
        accent = item.accent,
        primaryText = if (stats.decidedShots > 0) "${stats.winRatePct.roundToInt()}%" else "—",
        secondaryText = "(${stats.wonShots}/${stats.decidedShots})",
        fraction = if (stats.decidedShots > 0 && stats.wonShots > 0) (stats.winRatePct / 100f).coerceIn(0f, 1f) else 0f,
        primaryColor = if (stats.decidedShots > 0) barColor else EttColors.TextSecondary,
        barColor = barColor,
        tooltip = item.tooltip
    )
}

// Shared bar row displaying a category dot, label, bold percentage, count ratio, progress bar, and tap tooltip.
@Composable
private fun MetricBarRow(
    label: String,
    accent: Color,
    primaryText: String,
    secondaryText: String,
    fraction: Float,
    primaryColor: Color,
    barColor: Color,
    tooltip: String
) {
    StatTooltipBox(
        title = label,
        description = tooltip
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor
                    )
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(EttColors.SurfaceVariant)
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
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
    ServeType.PENDULUM_TOPSPIN,
    ServeType.REV_PENDULUM_TOPSPIN,
    ServeType.TOPSPIN -> EttColors.Topspin
    ServeType.PENDULUM_SIDESPIN,
    ServeType.REV_PENDULUM_SIDESPIN -> EttColors.Middle
    ServeType.PENDULUM_BACKSPIN,
    ServeType.REV_PENDULUM_BACKSPIN,
    ServeType.BACKSPIN -> EttColors.Chop
    ServeType.FLAT -> EttColors.Flat
}

// Returns the theme accent color for a ServeSpinTier category.
private fun serveSpinTierAccentColor(tier: ServeSpinTier): Color = when (tier) {
    ServeSpinTier.HEAVY -> EttColors.Warning
    ServeSpinTier.LIGHT -> EttColors.Middle
    ServeSpinTier.FLAT -> EttColors.Flat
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

// Renders a scannable period row inside Week/Month/All-Time selector lists.
@Composable
private fun PeriodSummaryRow(
    period: PeriodCountStats,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) EttColors.Middle.copy(alpha = 0.16f) else EttColors.SurfaceVariant)
            .border(
                width = 1.dp,
                color = if (isSelected) EttColors.Middle.copy(alpha = 0.5f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = period.periodKey,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = stringResource(R.string.period_row_subtitle, period.matchCount, period.serveCount),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = period.forehandCount,
                middle = period.middleCount,
                backhand = period.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, period.totalRallyShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
        }
    }
}

// Renders a clickable summary card row representing all free-hit practice for the selected day.
@Composable
private fun FreePracticeCardRow(practice: FreePracticeSummaryRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.free_practice_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(EttColors.Middle.copy(alpha = 0.18f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.free_practice_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Middle
                    )
                }
            }
            Text(
                text = stringResource(
                    R.string.free_practice_row_compact,
                    practice.serveCount,
                    practice.maxSpeedMps
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = practice.forehandCount,
                middle = practice.middleCount,
                backhand = practice.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, practice.totalRallyShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.Middle
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Renders a scannable clickable summary card row representing one multiplayer match on the selected day.
@Composable
private fun MatchCardRow(match: MatchSummaryRow, onClick: () -> Unit) {
    val timePattern = stringResource(R.string.match_time_format)
    val locale = Locale.getDefault()
    val fmt = remember(timePattern, locale) { SimpleDateFormat(timePattern, locale) }
    val hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
    val resultTag = when (match.isWinner) {
        true -> if (hasSets) {
            stringResource(R.string.match_result_win_sets, match.localSetsWon, match.opponentSetsWon)
        } else {
            stringResource(R.string.match_result_win)
        }
        false -> if (hasSets) {
            stringResource(R.string.match_result_loss_sets, match.localSetsWon, match.opponentSetsWon)
        } else {
            stringResource(R.string.match_result_loss)
        }
        null -> stringResource(R.string.match_result_incomplete)
    }
    val resultColor = when (match.isWinner) {
        true -> EttColors.Forehand
        false -> EttColors.Error
        null -> EttColors.Warning
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(resultColor.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = resultTag,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = resultColor
                    )
                }
                if (!match.roundScores.isNullOrBlank()) {
                    Text(
                        text = match.roundScores,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = match.forehandCount,
                middle = match.middleCount,
                backhand = match.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, match.totalRallyShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Renders a clickable day row inside Week, Month, or All-Time views to jump directly to that day.
@Composable
private fun DayInPeriodCardRow(day: PeriodCountStats, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = day.periodKey,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = stringResource(R.string.period_row_subtitle, day.matchCount, day.serveCount),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = day.forehandCount,
                middle = day.middleCount,
                backhand = day.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, day.totalRallyShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.Middle
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Displays detailed zone cards, spin, speed, spin rate, and share-based breakdowns for a day's grouped free-hit practice.
@Composable
private fun FreePracticeDetailView(
    localDate: String,
    freePractice: FreePracticeSummaryRow?,
    statusBanner: @Composable () -> Unit,
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    scrollFraction: Float = 0f,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberPreviewableScrollState(scrollFraction))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusBanner()

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuestIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                onClick = onBack,
                size = 36.dp
            )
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

        HeroZoneSummaryRow(
            totalRally = freePractice.totalRallyShots,
            forehand = freePractice.forehandCount,
            middle = freePractice.middleCount,
            backhand = freePractice.backhandCount,
            totalSubtitle = stringResource(R.string.free_practice_row_compact, freePractice.serveCount, freePractice.maxSpeedMps)
        )

        SectionCard(
            title = stringResource(
                R.string.activity_breakdown_title,
                freePractice.totalRallyShots,
                freePractice.serveCount
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            ShotProfileContent(
                forehandCount = freePractice.forehandCount,
                middleCount = freePractice.middleCount,
                backhandCount = freePractice.backhandCount,
                topspinCount = freePractice.topspinCount,
                chopCount = freePractice.chopCount,
                flatCount = freePractice.flatCount,
                avgSpeedMps = freePractice.avgSpeedMps,
                maxSpeedMps = freePractice.maxSpeedMps,
                maxTopRevPerSec = freePractice.maxTopRevPerSec,
                maxBackRevPerSec = freePractice.maxBackRevPerSec,
                maxSideRevPerSec = freePractice.maxSideRevPerSec,
                showContactZoneBar = false
            )
        }

        FreePracticeBreakdownCard(
            distribution = freePractice.distribution,
            initialTab = initialTab
        )
    }
}

private data class ShareRateItem(
    val label: String,
    val accent: Color,
    val stats: CategoryShareStat,
    val tooltip: String
)

@Composable
private fun ShareRateGroup(
    title: String,
    rows: List<ShareRateItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
        rows.forEach { item ->
            val stats = item.stats
            MetricBarRow(
                label = item.label,
                accent = item.accent,
                primaryText = if (stats.total > 0) "${stats.sharePct.roundToInt()}%" else "—",
                secondaryText = "(${stats.count}/${stats.total})",
                fraction = if (stats.total > 0 && stats.count > 0) (stats.sharePct / 100f).coerceIn(0f, 1f) else 0f,
                primaryColor = if (stats.total > 0) item.accent else EttColors.TextSecondary,
                barColor = if (stats.total > 0) item.accent else EttColors.TextSecondary,
                tooltip = item.tooltip
            )
        }
    }
}

@Composable
private fun ShareKpiTile(
    label: String,
    headline: String,
    ratioText: String?,
    subtitle: String?,
    accent: Color,
    tooltip: String,
    modifier: Modifier = Modifier
) {
    StatTooltipBox(
        title = label,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = EttColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = headline,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                if (ratioText != null) {
                    Text(
                        text = ratioText,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.Middle,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ZoneShareKpiTile(
    fh: CategoryShareStat,
    mid: CategoryShareStat,
    bh: CategoryShareStat,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.practice_kpi_zones),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = EttColors.TextSecondary,
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun miniShare(label: String, stat: CategoryShareStat, accent: Color) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (stat.total > 0) "${stat.sharePct.roundToInt()}%" else "—",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (stat.total > 0) accent else EttColors.TextSecondary
                    )
                }
            }
            miniShare(stringResource(R.string.wing_fh_short), fh, EttColors.Forehand)
            miniShare(stringResource(R.string.wing_mid_short), mid, EttColors.Middle)
            miniShare(stringResource(R.string.wing_bh_short), bh, EttColors.Backhand)
        }
    }
}

// Displays glanceable Free Practice KPIs and the 4-tab share/count breakdown (Zone & Spin, Serve, Stroke, Rally).
@Composable
private fun FreePracticeBreakdownCard(
    distribution: SessionDistributionSummary,
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val totalStrokes = distribution.totalRallyShots + distribution.serveCount
    val heavyServeShare = distribution.byServeSpinTier.getValue(ServeSpinTier.HEAVY)

    SectionCard(
        title = stringResource(R.string.section_practice_breakdown),
        modifier = Modifier.fillMaxWidth(),
        trailing = {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(EttColors.Middle.copy(alpha = 0.14f))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.practice_total_strokes_badge, totalStrokes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.Middle
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShareKpiTile(
                    label = stringResource(R.string.practice_kpi_serves),
                    headline = "${distribution.serveCount}",
                    ratioText = null,
                    subtitle = if (distribution.serveCount > 0) {
                        stringResource(R.string.practice_kpi_serves_sub, heavyServeShare.sharePct)
                    } else null,
                    accent = EttColors.Middle,
                    tooltip = stringResource(R.string.tooltip_practice_serves),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ShareKpiTile(
                    label = stringResource(R.string.practice_kpi_rallies),
                    headline = if (distribution.totalRallies > 0) "${distribution.totalRallies}" else "—",
                    ratioText = null,
                    subtitle = null,
                    accent = if (distribution.totalRallies > 0) EttColors.TextPrimary else EttColors.TextSecondary,
                    tooltip = stringResource(R.string.tooltip_practice_rallies),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ShareKpiTile(
                    label = stringResource(R.string.practice_kpi_short_rally),
                    headline = if (distribution.within3Rallies.total > 0) "${distribution.within3Rallies.sharePct.roundToInt()}%" else "—",
                    ratioText = stringResource(
                        R.string.practice_kpi_rallies_unit,
                        distribution.within3Rallies.count
                    ),
                    subtitle = null,
                    accent = if (distribution.within3Rallies.total > 0) EttColors.Topspin else EttColors.TextSecondary,
                    tooltip = stringResource(R.string.tooltip_practice_within_3),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ZoneShareKpiTile(
                    fh = distribution.byWing.getValue(Wing.FOREHAND),
                    mid = distribution.byWing.getValue(Wing.MIDDLE),
                    bh = distribution.byWing.getValue(Wing.BACKHAND),
                    modifier = Modifier.weight(1.25f).fillMaxHeight()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(EttColors.Background.copy(alpha = 0.55f))
                    .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                QuestSegmentedControl(
                    options = WinRateDetailTab.entries,
                    selected = selectedTab,
                    onSelect = { selectedTab = it },
                    label = { stringResource(it.labelRes) }
                )

                when (selectedTab) {
                    WinRateDetailTab.ZONE_SPIN -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_wing),
                                    rows = Wing.entries.map { wing ->
                                        ShareRateItem(
                                            label = localizedWingName(wing.name),
                                            accent = wingAccentColor(wing),
                                            stats = distribution.byWing.getValue(wing),
                                            tooltip = stringResource(wing.tooltipRes)
                                        )
                                    }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_spin),
                                    rows = SpinType.entries.map { spin ->
                                        ShareRateItem(
                                            label = localizedSpinLabel(spin),
                                            accent = spinAccentColor(spin),
                                            stats = distribution.bySpin.getValue(spin),
                                            tooltip = stringResource(spin.tooltipRes)
                                        )
                                    }
                                )
                            }
                        }
                    }
                    WinRateDetailTab.SERVE_TYPES -> {
                        @Composable
                        fun serveItem(serveType: ServeType): ShareRateItem = ShareRateItem(
                            label = stringResource(serveType.labelRes),
                            accent = serveTypeAccentColor(serveType),
                            stats = distribution.byServeType.getValue(serveType),
                            tooltip = stringResource(serveType.tooltipRes)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.winrate_group_serve_type),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = EttColors.TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_pendulum),
                                        rows = listOf(
                                            serveItem(ServeType.PENDULUM_TOPSPIN),
                                            serveItem(ServeType.PENDULUM_SIDESPIN),
                                            serveItem(ServeType.PENDULUM_BACKSPIN)
                                        )
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_rev_pendulum),
                                        rows = listOf(
                                            serveItem(ServeType.REV_PENDULUM_TOPSPIN),
                                            serveItem(ServeType.REV_PENDULUM_SIDESPIN),
                                            serveItem(ServeType.REV_PENDULUM_BACKSPIN)
                                        )
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_straight),
                                        rows = listOf(
                                            serveItem(ServeType.TOPSPIN),
                                            serveItem(ServeType.BACKSPIN),
                                            serveItem(ServeType.FLAT)
                                        )
                                    )
                                }
                            }

                            HorizontalDivider(thickness = 1.dp, color = EttColors.Border)

                            Text(
                                text = stringResource(R.string.winrate_group_serve_tier),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = EttColors.TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                ServeSpinTier.entries.forEach { tier ->
                                    val stat = distribution.byServeSpinTier.getValue(tier)
                                    val accent = serveSpinTierAccentColor(tier)
                                    Box(modifier = Modifier.weight(1f)) {
                                        MetricBarRow(
                                            label = stringResource(tier.labelRes),
                                            accent = accent,
                                            primaryText = if (stat.total > 0) "${stat.sharePct.roundToInt()}%" else "—",
                                            secondaryText = "(${stat.count}/${stat.total})",
                                            fraction = if (stat.total > 0 && stat.count > 0) (stat.sharePct / 100f).coerceIn(0f, 1f) else 0f,
                                            primaryColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                            barColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                            tooltip = stringResource(tier.tooltipRes)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    WinRateDetailTab.STROKE_TIERS -> {
                        val allTierItems = StrokeTier.entries.map { tier ->
                            ShareRateItem(
                                label = stringResource(tier.labelRes),
                                accent = strokeTierAccentColor(tier),
                                stats = distribution.byStrokeTier.getValue(tier),
                                tooltip = stringResource(tier.tooltipRes)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_tier),
                                    rows = allTierItems.take(3)
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                ShareRateGroup(
                                    title = "",
                                    rows = allTierItems.drop(3)
                                )
                            }
                        }
                    }
                    WinRateDetailTab.RALLY_LENGTH -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                ShareRateGroup(
                                    title = stringResource(R.string.practice_group_volume),
                                    rows = listOf(
                                        ShareRateItem(
                                            label = stringResource(R.string.winrate_label_serve),
                                            accent = EttColors.Middle,
                                            stats = CategoryShareStat(distribution.serveCount, totalStrokes),
                                            tooltip = stringResource(R.string.tooltip_practice_serves)
                                        ),
                                        ShareRateItem(
                                            label = stringResource(R.string.winrate_label_rally),
                                            accent = EttColors.TextPrimary,
                                            stats = CategoryShareStat(distribution.totalRallyShots, totalStrokes),
                                            tooltip = stringResource(R.string.tooltip_rally)
                                        ),
                                        ShareRateItem(
                                            label = stringResource(R.string.practice_label_toss_rallies),
                                            accent = EttColors.Forehand,
                                            stats = CategoryShareStat(distribution.totalRallies, distribution.totalRallies),
                                            tooltip = stringResource(R.string.tooltip_practice_rallies)
                                        )
                                    )
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                if (distribution.totalRallies == 0) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = stringResource(R.string.practice_group_rally_length),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EttColors.TextSecondary
                                        )
                                        Text(
                                            text = stringResource(R.string.practice_empty_rallies),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = EttColors.TextSecondary
                                        )
                                    }
                                } else {
                                    ShareRateGroup(
                                        title = stringResource(R.string.practice_group_rally_length),
                                        rows = listOf(
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_within_3),
                                                accent = EttColors.Middle,
                                                stats = distribution.within3Rallies,
                                                tooltip = stringResource(R.string.tooltip_practice_within_3)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_within_5),
                                                accent = EttColors.Topspin,
                                                stats = distribution.within5Rallies,
                                                tooltip = stringResource(R.string.tooltip_practice_within_5)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_5_to_9),
                                                accent = EttColors.Warning,
                                                stats = distribution.fiveToNineRallies,
                                                tooltip = stringResource(R.string.tooltip_practice_5_to_9)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_10_plus),
                                                accent = EttColors.Chop,
                                                stats = distribution.tenPlusRallies,
                                                tooltip = stringResource(R.string.tooltip_practice_10_plus)
                                            )
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Displays detailed zone cards, shot breakdown, POV switcher, and expanded per-shot winrates for a selected match.
@Composable
private fun MatchDetailView(
    match: MatchSummaryRow?,
    winRates: MatchShotWinRateSummary,
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    onBack: () -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    val datePattern = stringResource(R.string.match_detail_date_format)
    val locale = Locale.getDefault()
    val fmt = remember(datePattern, locale) { SimpleDateFormat(datePattern, locale) }
    var selectedPov by remember(match?.matchId, initialMatchPov) { mutableStateOf(initialMatchPov) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberPreviewableScrollState(scrollFraction))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusBanner()

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                QuestIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    onClick = onBack,
                    size = 36.dp
                )
                if (match != null) {
                    val modeBadge = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge)
                    val scoreSuffix = match.roundScores?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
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
                            text = "${fmt.format(Date(match.startedAtMs))} · $modeBadge$scoreSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = EttColors.TextSecondary
                        )
                    }
                }
            }
            if (match != null) {
                val hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
                val resultTag = when (match.isWinner) {
                    true -> if (hasSets) {
                        stringResource(R.string.match_result_win_sets, match.localSetsWon, match.opponentSetsWon)
                    } else {
                        stringResource(R.string.match_result_win)
                    }
                    false -> if (hasSets) {
                        stringResource(R.string.match_result_loss_sets, match.localSetsWon, match.opponentSetsWon)
                    } else {
                        stringResource(R.string.match_result_loss)
                    }
                    null -> stringResource(R.string.match_result_incomplete)
                }
                val resultColor = when (match.isWinner) {
                    true -> EttColors.Forehand
                    false -> EttColors.Error
                    null -> EttColors.Warning
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(resultColor.copy(alpha = 0.16f))
                        .border(1.dp, resultColor.copy(alpha = 0.5f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = resultTag,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = resultColor
                    )
                }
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

        val handBadge = when (match.opponentHand) {
            DominantHand.RIGHT.name -> stringResource(R.string.hand_right_short)
            DominantHand.LEFT.name -> stringResource(R.string.hand_left_short)
            else -> null
        }
        QuestSegmentedControl(
            options = MatchPov.entries,
            selected = selectedPov,
            onSelect = { selectedPov = it },
            label = { pov ->
                when (pov) {
                    MatchPov.YOU -> stringResource(R.string.match_pov_you)
                    MatchPov.OPPONENT -> if (handBadge != null) {
                        stringResource(R.string.match_pov_opponent_hand, match.opponentName, handBadge)
                    } else {
                        stringResource(R.string.match_pov_opponent, match.opponentName)
                    }
                }
            }
        )

        val activeStats = if (selectedPov == MatchPov.YOU) match.stats else match.opponentStats
        val activeWinRates = if (selectedPov == MatchPov.YOU) {
            if (winRates.totalMatchShots > 0 || winRates.receive.totalShots > 0) winRates else match.localWinRates
        } else {
            match.opponentWinRates
        }

        HeroZoneSummaryRow(
            totalRally = activeStats.totalRallyShots,
            forehand = activeStats.forehandCount,
            middle = activeStats.middleCount,
            backhand = activeStats.backhandCount,
            totalSubtitle = stringResource(R.string.free_practice_row_compact, activeStats.serveCount, activeStats.maxSpeedMps)
        )

        SectionCard(
            title = stringResource(
                R.string.activity_breakdown_title,
                activeStats.totalRallyShots,
                activeStats.serveCount
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            ShotProfileContent(
                forehandCount = activeStats.forehandCount,
                middleCount = activeStats.middleCount,
                backhandCount = activeStats.backhandCount,
                topspinCount = activeStats.topspinCount,
                chopCount = activeStats.chopCount,
                flatCount = activeStats.flatCount,
                avgSpeedMps = activeStats.avgSpeedMps,
                maxSpeedMps = activeStats.maxSpeedMps,
                maxTopRevPerSec = activeStats.maxTopRevPerSec,
                maxBackRevPerSec = activeStats.maxBackRevPerSec,
                maxSideRevPerSec = activeStats.maxSideRevPerSec,
                showContactZoneBar = false
            )
        }

        MatchShotWinRatesCard(
            winRates = activeWinRates,
            initiallyExpanded = true,
            initialTab = initialWinRateTab,
            onShowHelp = onShowWinRateHelp
        )
    }
}

// Renders two compact stat tiles (Speed and Peak Spin) paired with an interactive explanation tooltip.
@Composable
private fun SpeedSpinMetricsRow(
    avgSpeedMps: Float,
    maxSpeedMps: Float,
    maxTopRevPerSec: Float,
    maxBackRevPerSec: Float,
    maxSideRevPerSec: Float
) {
    StatTooltipBox(
        title = stringResource(R.string.tooltip_speed_spin_title),
        description = stringResource(R.string.tooltip_speed_spin_desc)
    ) { onToggle ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                    .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.metric_speed_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary
                )
                Text(
                    text = stringResource(R.string.metric_speed_value, avgSpeedMps, maxSpeedMps),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                    .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.metric_spin_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.metric_spin_top, maxTopRevPerSec),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Topspin
                    )
                    Text(
                        text = stringResource(R.string.metric_spin_back, maxBackRevPerSec),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Chop
                    )
                    Text(
                        text = stringResource(R.string.metric_spin_side, maxSideRevPerSec),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Middle
                    )
                }
            }
        }
    }
}

// Renders a prominent numeric counter card for Total Rally or Contact Zones (FH Side, Middle, BH Side).
@Composable
private fun HeroCounterCard(
    title: String,
    count: Int,
    accent: Color,
    tooltip: String,
    modifier: Modifier = Modifier,
    pct: Float? = null,
    subtitle: String? = null,
    progress: Float? = null
) {
    val borderColor = if (progress != null) accent.copy(alpha = 0.42f) else EttColors.Border
    val titleColor = if (progress != null) accent else EttColors.TextSecondary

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
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = count.toString(),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = EttColors.TextPrimary,
                    maxLines = 1
                )
                if (pct != null) {
                    Text(
                        text = "${pct.roundToInt()}%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }

            if (progress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(EttColors.SurfaceVariant)
                ) {
                    if (progress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(accent)
                        )
                    }
                }
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
            .clip(RoundedCornerShape(14.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(14.dp))
            .padding(14.dp)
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
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

// Spatial Meta Quest settings modal with pill-button confirmation for clearing recorded data.
@Composable
private fun SettingsDialog(
    initialConfirmClear: Boolean = false,
    onDismiss: () -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClear by remember(initialConfirmClear) { mutableStateOf(initialConfirmClear) }

    QuestModalDialog(
        title = stringResource(R.string.settings_title),
        onDismiss = onDismiss,
        maxWidth = 560.dp
    ) {
        // Recorded Data clear row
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
    }
}

// Compact 4-tier heatmap legend + selected indicator for MonthCalendarChart header.
@Composable
private fun CalendarLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(R.string.calendar_legend_less),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextSecondary
            )
            listOf(
                EttColors.SurfaceVariant,
                EttColors.Forehand.copy(alpha = 0.20f),
                EttColors.Forehand.copy(alpha = 0.42f),
                EttColors.Forehand.copy(alpha = 0.68f)
            ).forEach { swatchColor ->
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(swatchColor)
                )
            }
            Text(
                text = stringResource(R.string.calendar_legend_more),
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
                    .size(9.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EttColors.Middle)
                    .border(1.dp, EttColors.TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(2.dp))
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
