package com.ettcounter.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.common.R
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.sync.QuestEndpointFormatter
import com.ettcounter.common.ui.COLLAPSED_LIST_LIMIT
import com.ettcounter.common.ui.CalendarLegend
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
import com.ettcounter.common.ui.ShotProfileContent
import com.ettcounter.common.ui.TodayUiState
import com.ettcounter.common.ui.WinRateDetailTab
import com.ettcounter.common.ui.WinRateHelpDialog
import com.ettcounter.common.ui.components.MonthCalendarChart
import com.ettcounter.common.ui.components.PeriodStackedBarChart
import com.ettcounter.common.ui.components.QuestButtonVariant
import com.ettcounter.common.ui.components.QuestIconButton
import com.ettcounter.common.ui.components.QuestModalDialog
import com.ettcounter.common.ui.components.QuestPillButton
import com.ettcounter.common.ui.components.QuestSegmentedControl
import com.ettcounter.common.ui.rememberPreviewableScrollState
import com.ettcounter.common.ui.theme.EttColors

// Adaptive Material 3 window size tiers covering smartphones, foldables, and tablets.
private enum class WindowLayoutTier {
    COMPACT,
    MEDIUM,
    EXPANDED
}

// Root Android Compose screen wired to MainViewModel.
@Composable
fun AndroidMainScreen(viewModel: MainViewModel) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val todayState by viewModel.todayState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val history by viewModel.historyState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val questHostInput by viewModel.questHostInput.collectAsStateWithLifecycle()
    val resolvedEndpointDisplay by viewModel.resolvedEndpointDisplay.collectAsStateWithLifecycle()

    AndroidMainScreenContent(
        connectionState = connectionState,
        todayState = todayState,
        selectedTab = selectedTab,
        history = history,
        isSyncing = isSyncing,
        questHostInput = questHostInput,
        resolvedEndpointDisplay = resolvedEndpointDisplay,
        onSelectTab = viewModel::selectTab,
        onSyncNow = viewModel::syncNow,
        onSaveQuestHost = viewModel::saveQuestHost,
        onSelectTodayActivity = viewModel::selectTodayActivity,
        onSelectGranularity = viewModel::selectGranularity,
        onPrevPeriod = viewModel::selectPreviousPeriod,
        onNextPeriod = viewModel::selectNextPeriod,
        onSelectPeriodKey = viewModel::selectPeriodByKey,
        onSelectHistoryActivity = viewModel::selectActivity,
        onClearAllHistory = viewModel::clearAllHistory
    )
}

// Stateless adaptive Android UI shell supporting phones, foldables, tablets, and Robolectric previews.
@Composable
internal fun AndroidMainScreenContent(
    connectionState: ServerConnectionState,
    todayState: TodayUiState,
    selectedTab: MainTab,
    history: HistoryUiState,
    isSyncing: Boolean,
    questHostInput: String = "",
    resolvedEndpointDisplay: String? = null,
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
    onSaveQuestHost: (String) -> Boolean = { true },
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(EttColors.Background)
    ) {
        val layoutTier = when {
            maxWidth < 600.dp -> WindowLayoutTier.COMPACT
            maxWidth < 840.dp -> WindowLayoutTier.MEDIUM
            else -> WindowLayoutTier.EXPANDED
        }
        val useNavigationRail = layoutTier != WindowLayoutTier.COMPACT
        val useMasterDetail = maxWidth >= 900.dp

        val statusBanner: @Composable () -> Unit = {
            ConnectionStatusBanner(
                connectionState = connectionState,
                onRetry = onSyncNow,
                remoteEndpointDisplay = resolvedEndpointDisplay,
                savedHostInput = questHostInput,
                onSaveHost = onSaveQuestHost,
                onEditIp = { showSettings = true }
            )
        }

        val screenBody: @Composable (Modifier) -> Unit = { contentModifier ->
            Box(
                modifier = contentModifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1200.dp)
                ) {
                    when (selectedTab) {
                        MainTab.TODAY -> AndroidTodayContent(
                            today = todayState,
                            layoutTier = layoutTier,
                            useMasterDetail = useMasterDetail,
                            statusBanner = statusBanner,
                            initialWinRateTab = initialWinRateTab,
                            initialMatchPov = initialMatchPov,
                            scrollFraction = scrollFraction,
                            onSelectActivity = onSelectTodayActivity,
                            onShowWinRateHelp = { showWinRateHelp = true }
                        )
                        MainTab.HISTORY -> AndroidHistoryContent(
                            history = history,
                            layoutTier = layoutTier,
                            useMasterDetail = useMasterDetail,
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
        }

        if (useNavigationRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                AndroidNavigationRail(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab
                )
                VerticalDivider(thickness = 1.dp, color = EttColors.Border)
                Scaffold(
                    containerColor = EttColors.Background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        AndroidTopBar(
                            connectionState = connectionState,
                            endpointDisplay = resolvedEndpointDisplay,
                            isCompact = false,
                            isSyncing = isSyncing,
                            syncEnabled = resolvedEndpointDisplay != null,
                            onSyncNow = onSyncNow,
                            onOpenSettings = { showSettings = true }
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { innerPadding ->
                    screenBody(
                        Modifier
                            .padding(innerPadding)
                            .navigationBarsPadding()
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = EttColors.Background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    AndroidTopBar(
                        connectionState = connectionState,
                        endpointDisplay = resolvedEndpointDisplay,
                        isCompact = true,
                        isSyncing = isSyncing,
                        syncEnabled = resolvedEndpointDisplay != null,
                        onSyncNow = onSyncNow,
                        onOpenSettings = { showSettings = true }
                    )
                },
                bottomBar = {
                    AndroidBottomNavigationBar(
                        selectedTab = selectedTab,
                        onSelectTab = onSelectTab
                    )
                }
            ) { innerPadding ->
                screenBody(Modifier.padding(innerPadding))
            }
        }

        if (showSettings) {
            AndroidSettingsDialog(
                savedHostInput = questHostInput,
                initialConfirmClear = initialConfirmClear,
                onDismiss = { showSettings = false },
                onSaveHost = { raw ->
                    val ok = onSaveQuestHost(raw)
                    if (ok) showSettings = false
                    ok
                },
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

@Composable
private fun AndroidTopBar(
    connectionState: ServerConnectionState,
    endpointDisplay: String?,
    isCompact: Boolean,
    isSyncing: Boolean,
    syncEnabled: Boolean,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EttColors.Surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = EttColors.TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                ConnectionStatusPill(
                    state = connectionState,
                    endpointDisplay = endpointDisplay,
                    onClick = onOpenSettings
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isCompact) {
                    QuestIconButton(
                        icon = Icons.Default.Sync,
                        contentDescription = stringResource(if (isSyncing) R.string.action_syncing else R.string.action_sync),
                        onClick = onSyncNow,
                        enabled = syncEnabled && !isSyncing,
                        size = 38.dp,
                        tint = if (syncEnabled && !isSyncing) EttColors.Forehand else EttColors.TextSecondary
                    )
                } else {
                    QuestPillButton(
                        text = stringResource(if (isSyncing) R.string.action_syncing else R.string.action_sync),
                        icon = Icons.Default.Sync,
                        onClick = onSyncNow,
                        enabled = syncEnabled && !isSyncing,
                        variant = QuestButtonVariant.Primary
                    )
                }
                QuestIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    onClick = onOpenSettings,
                    size = if (isCompact) 38.dp else 40.dp
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
    }
}

@Composable
private fun AndroidBottomNavigationBar(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(EttColors.Surface)) {
        HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
        NavigationBar(
            containerColor = EttColors.Surface,
            contentColor = EttColors.TextPrimary,
            tonalElevation = 0.dp
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val icon = when (tab) {
                    MainTab.TODAY -> Icons.Default.Today
                    MainTab.HISTORY -> Icons.Default.BarChart
                }
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = { Icon(imageVector = icon, contentDescription = null) },
                    label = {
                        Text(
                            text = stringResource(tab.labelRes),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = EttColors.Middle,
                        selectedTextColor = EttColors.TextPrimary,
                        indicatorColor = EttColors.Middle.copy(alpha = 0.2f),
                        unselectedIconColor = EttColors.TextSecondary,
                        unselectedTextColor = EttColors.TextSecondary
                    )
                )
            }
        }
    }
}

@Composable
private fun AndroidNavigationRail(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    NavigationRail(
        containerColor = EttColors.Surface,
        contentColor = EttColors.TextPrimary,
        modifier = Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Spacer(modifier = Modifier.heightIn(min = 12.dp))
        MainTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val icon = when (tab) {
                MainTab.TODAY -> Icons.Default.Today
                MainTab.HISTORY -> Icons.Default.BarChart
            }
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = { Icon(imageVector = icon, contentDescription = null) },
                label = {
                    Text(
                        text = stringResource(tab.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = EttColors.Middle,
                    selectedTextColor = EttColors.TextPrimary,
                    indicatorColor = EttColors.Middle.copy(alpha = 0.2f),
                    unselectedIconColor = EttColors.TextSecondary,
                    unselectedTextColor = EttColors.TextSecondary
                )
            )
        }
    }
}

@Composable
private fun AndroidTodayContent(
    today: TodayUiState,
    layoutTier: WindowLayoutTier,
    useMasterDetail: Boolean,
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab,
    initialMatchPov: MatchPov,
    scrollFraction: Float,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    val selected = today.selectedActivity
    if (selected != null) {
        if (useMasterDetail) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DayActivityListCard(
                        freePractice = today.freePractice,
                        matches = today.matches,
                        emptyText = stringResource(R.string.empty_today_activity),
                        selectedActivity = selected,
                        onSelectActivity = onSelectActivity
                    )
                }
                VerticalDivider(thickness = 1.dp, color = EttColors.Border)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ActivityDetailHost(
                        selected = selected,
                        freePractice = today.freePractice,
                        match = today.selectedMatchSummary,
                        winRates = today.selectedMatchWinRates,
                        statusBanner = statusBanner,
                        initialWinRateTab = initialWinRateTab,
                        initialMatchPov = initialMatchPov,
                        scrollFraction = scrollFraction,
                        showBackButton = true,
                        onBack = { onSelectActivity(null) },
                        onShowWinRateHelp = onShowWinRateHelp
                    )
                }
            }
        } else {
            ActivityDetailHost(
                selected = selected,
                freePractice = today.freePractice,
                match = today.selectedMatchSummary,
                winRates = today.selectedMatchWinRates,
                statusBanner = statusBanner,
                initialWinRateTab = initialWinRateTab,
                initialMatchPov = initialMatchPov,
                scrollFraction = scrollFraction,
                showBackButton = true,
                onBack = { onSelectActivity(null) },
                onShowWinRateHelp = onShowWinRateHelp
            )
        }
        return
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

        HeroZoneSummaryRow(
            totalRally = totalRally,
            forehand = forehand,
            middle = middle,
            backhand = backhand,
            totalSubtitle = totalSubtitle
        )

        val shotProfileCard: @Composable (Modifier) -> Unit = { cardMod ->
            SectionCard(
                title = stringResource(R.string.section_today_breakdown),
                modifier = cardMod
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
        }

        val activityCard: @Composable (Modifier) -> Unit = { cardMod ->
            DayActivityListCard(
                freePractice = today.freePractice,
                matches = today.matches,
                emptyText = stringResource(R.string.empty_today_activity),
                selectedActivity = null,
                onSelectActivity = onSelectActivity,
                modifier = cardMod
            )
        }

        if (layoutTier != WindowLayoutTier.EXPANDED) {
            shotProfileCard(Modifier.fillMaxWidth())
            activityCard(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                shotProfileCard(Modifier.weight(1f))
                activityCard(Modifier.weight(1.15f))
            }
        }
    }
}

@Composable
private fun AndroidHistoryContent(
    history: HistoryUiState,
    layoutTier: WindowLayoutTier,
    useMasterDetail: Boolean,
    statusBanner: @Composable () -> Unit,
    initialWinRatesExpanded: Boolean,
    initialWinRateTab: WinRateDetailTab,
    initialMatchPov: MatchPov,
    scrollFraction: Float,
    onSelectGranularity: (PeriodGranularity) -> Unit,
    onPrevPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onSelectPeriodKey: (String) -> Unit,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    val selected = history.selectedActivity
    if (selected != null) {
        if (useMasterDetail && history.granularity == PeriodGranularity.DAY) {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DayActivityListCard(
                        freePractice = history.freePracticeForSelectedDay,
                        matches = history.matchesForSelectedDay,
                        emptyText = stringResource(R.string.empty_day_activity),
                        selectedActivity = selected,
                        onSelectActivity = onSelectActivity
                    )
                }
                VerticalDivider(thickness = 1.dp, color = EttColors.Border)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ActivityDetailHost(
                        selected = selected,
                        freePractice = history.freePracticeForSelectedDay,
                        match = history.selectedMatchSummary,
                        winRates = history.selectedMatchWinRates,
                        statusBanner = statusBanner,
                        initialWinRateTab = initialWinRateTab,
                        initialMatchPov = initialMatchPov,
                        scrollFraction = scrollFraction,
                        showBackButton = true,
                        onBack = { onSelectActivity(null) },
                        onShowWinRateHelp = onShowWinRateHelp
                    )
                }
            }
        } else {
            ActivityDetailHost(
                selected = selected,
                freePractice = history.freePracticeForSelectedDay,
                match = history.selectedMatchSummary,
                winRates = history.selectedMatchWinRates,
                statusBanner = statusBanner,
                initialWinRateTab = initialWinRateTab,
                initialMatchPov = initialMatchPov,
                scrollFraction = scrollFraction,
                showBackButton = true,
                onBack = { onSelectActivity(null) },
                onShowWinRateHelp = onShowWinRateHelp
            )
        }
        return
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

        val granularityControl: @Composable () -> Unit = {
            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                QuestSegmentedControl(
                    options = PeriodGranularity.entries,
                    selected = history.granularity,
                    onSelect = onSelectGranularity,
                    label = { stringResource(it.labelRes) }
                )
            }
        }
        val periodStepper: @Composable () -> Unit = {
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

        if (layoutTier == WindowLayoutTier.COMPACT) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                granularityControl()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    periodStepper()
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                granularityControl()
                periodStepper()
            }
        }

        val selectedStats = history.selectedPeriodStats
        val periodSummaryCard: @Composable (Modifier) -> Unit = { cardMod ->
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
                modifier = cardMod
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
        }

        val chartCard: @Composable (Modifier) -> Unit = { cardMod ->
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
                modifier = cardMod
            ) {
                if (history.granularity == PeriodGranularity.DAY) {
                    MonthCalendarChart(
                        items = history.chartBreakdown,
                        selectedKey = selectedStats?.periodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                } else {
                    PeriodStackedBarChart(
                        items = history.chartBreakdown,
                        selectedKey = selectedStats?.periodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                }
            }
        }

        if (layoutTier != WindowLayoutTier.EXPANDED) {
            periodSummaryCard(Modifier.fillMaxWidth())
            chartCard(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                periodSummaryCard(Modifier.weight(1f))
                chartCard(Modifier.weight(1.1f))
            }
        }

        MatchShotWinRatesCard(
            winRates = history.matchShotWinRates,
            initiallyExpanded = initialWinRatesExpanded,
            initialTab = initialWinRateTab,
            onShowHelp = onShowWinRateHelp
        )

        if (history.granularity == PeriodGranularity.DAY) {
            DayActivityListCard(
                freePractice = history.freePracticeForSelectedDay,
                matches = history.matchesForSelectedDay,
                emptyText = stringResource(R.string.empty_day_activity),
                selectedActivity = null,
                onSelectActivity = onSelectActivity,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            val allPeriodsCard: @Composable (Modifier) -> Unit = { cardMod ->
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
                    modifier = cardMod
                ) {
                    val visiblePeriods = if (showAllPeriods) {
                        history.periodStatsList
                    } else {
                        history.periodStatsList.take(COLLAPSED_LIST_LIMIT)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visiblePeriods.forEach { p ->
                            val isSel = p.periodKey == selectedStats?.periodKey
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
            }

            val activeDaysCard: @Composable (Modifier) -> Unit = { cardMod ->
                SectionCard(
                    title = stringResource(R.string.section_days_in_period, history.daysInSelectedPeriod.size),
                    modifier = cardMod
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

            if (layoutTier != WindowLayoutTier.EXPANDED) {
                allPeriodsCard(Modifier.fillMaxWidth())
                activeDaysCard(Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    allPeriodsCard(Modifier.weight(1f))
                    activeDaysCard(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DayActivityListCard(
    freePractice: com.ettcounter.common.data.db.FreePracticeSummaryRow?,
    matches: List<com.ettcounter.common.data.db.MatchSummaryRow>,
    emptyText: String,
    selectedActivity: DayActivitySelection?,
    onSelectActivity: (DayActivitySelection?) -> Unit,
    modifier: Modifier = Modifier
) {
    SectionCard(
        title = stringResource(R.string.section_day_activity),
        modifier = modifier
    ) {
        if ((freePractice == null || !freePractice.hasShots) && matches.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (freePractice != null && freePractice.hasShots) {
                    val isSel = selectedActivity is DayActivitySelection.FreePractice &&
                        selectedActivity.localDate == freePractice.localDate
                    FreePracticeCardRow(
                        practice = freePractice,
                        isSelected = isSel,
                        onClick = { onSelectActivity(DayActivitySelection.FreePractice(freePractice.localDate)) }
                    )
                }
                matches.forEach { match ->
                    val isSel = selectedActivity is DayActivitySelection.Match &&
                        selectedActivity.matchId == match.matchId
                    MatchCardRow(
                        match = match,
                        isSelected = isSel,
                        onClick = { onSelectActivity(DayActivitySelection.Match(match.matchId)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityDetailHost(
    selected: DayActivitySelection,
    freePractice: com.ettcounter.common.data.db.FreePracticeSummaryRow?,
    match: com.ettcounter.common.data.db.MatchSummaryRow?,
    winRates: com.ettcounter.common.data.db.MatchShotWinRateSummary,
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab,
    initialMatchPov: MatchPov,
    scrollFraction: Float,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onShowWinRateHelp: () -> Unit
) {
    when (selected) {
        is DayActivitySelection.FreePractice -> FreePracticeDetailView(
            localDate = selected.localDate,
            freePractice = freePractice,
            statusBanner = statusBanner,
            initialTab = initialWinRateTab,
            scrollFraction = scrollFraction,
            showBackButton = showBackButton,
            onBack = onBack
        )
        is DayActivitySelection.Match -> MatchDetailView(
            match = match,
            winRates = winRates,
            statusBanner = statusBanner,
            initialWinRateTab = initialWinRateTab,
            initialMatchPov = initialMatchPov,
            scrollFraction = scrollFraction,
            showBackButton = showBackButton,
            onBack = onBack,
            onShowWinRateHelp = onShowWinRateHelp
        )
    }
}

// Android Settings modal allowing the user to update the Meta Quest IP or reset local history.
@Composable
private fun AndroidSettingsDialog(
    savedHostInput: String,
    initialConfirmClear: Boolean = false,
    onDismiss: () -> Unit,
    onSaveHost: (String) -> Boolean,
    onClearAll: () -> Unit
) {
    var hostInput by remember(savedHostInput) { mutableStateOf(savedHostInput) }
    var hostError by remember { mutableStateOf(false) }
    var confirmClear by remember(initialConfirmClear) { mutableStateOf(initialConfirmClear) }

    val submitHost = {
        val ok = onSaveHost(hostInput)
        hostError = !ok
    }

    QuestModalDialog(
        title = stringResource(R.string.settings_title),
        onDismiss = onDismiss,
        maxWidth = 560.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Meta Quest IP configuration card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(EttColors.Surface)
                    .border(1.dp, EttColors.Border, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_quest_ip_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.settings_quest_ip_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = {
                        hostInput = it
                        if (hostError) hostError = false
                    },
                    label = { Text(stringResource(R.string.ip_input_label)) },
                    placeholder = { Text(stringResource(R.string.ip_input_placeholder)) },
                    supportingText = {
                        val parsed = QuestEndpointFormatter.parse(hostInput)
                        Text(
                            text = when {
                                hostError -> stringResource(R.string.ip_input_error)
                                parsed is QuestEndpointFormatter.EndpointParseResult.Valid ->
                                    stringResource(R.string.settings_quest_endpoint_preview, parsed.baseUrl)
                                else -> stringResource(R.string.ip_input_helper)
                            },
                            color = if (hostError) EttColors.Error else EttColors.TextSecondary
                        )
                    },
                    isError = hostError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitHost() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EttColors.Middle,
                        unfocusedBorderColor = EttColors.Border,
                        errorBorderColor = EttColors.Error,
                        focusedLabelColor = EttColors.Middle,
                        unfocusedLabelColor = EttColors.TextSecondary,
                        focusedTextColor = EttColors.TextPrimary,
                        unfocusedTextColor = EttColors.TextPrimary,
                        cursorColor = EttColors.Middle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                QuestPillButton(
                    text = stringResource(R.string.action_save_sync),
                    onClick = submitHost,
                    variant = QuestButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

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
}
