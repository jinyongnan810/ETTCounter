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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ettcounter.app.BuildConfig
import com.ettcounter.common.CommonEttCounterApplication
import com.ettcounter.common.R
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.sync.QuestDiscoveryState
import com.ettcounter.common.ui.AboutAppDialog
import com.ettcounter.common.ui.AppUpdateDialogHost
import com.ettcounter.common.ui.AppUpdateUiState
import com.ettcounter.common.ui.appUpdateSettingsStatusText
import com.ettcounter.common.ui.COLLAPSED_LIST_LIMIT
import com.ettcounter.common.ui.CalendarLegend
import com.ettcounter.common.ui.CollectionContent
import com.ettcounter.common.ui.CollectionUiState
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
import com.ettcounter.common.ui.PeriodSummaryCardContent
import com.ettcounter.common.ui.PeriodSummaryRow
import com.ettcounter.common.ui.SectionCard
import com.ettcounter.common.ui.SettingsInfoSection
import com.ettcounter.common.ui.ShotProfileContent
import com.ettcounter.common.ui.SyncPullToRefreshBox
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
import com.ettcounter.common.ui.components.LocalInlineModalOverlay
import com.ettcounter.common.ui.rememberPreviewableScrollState
import com.ettcounter.common.ui.theme.EttColors
import com.ettcounter.common.util.TimeBucketFormatter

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
    val collectionState by viewModel.collectionState.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val questDiscoveryState by viewModel.questDiscoveryState.collectAsStateWithLifecycle()
    val resolvedEndpointDisplay by viewModel.resolvedEndpointDisplay.collectAsStateWithLifecycle()
    val diagnosticsDismissed by viewModel.diagnosticsDismissed.collectAsStateWithLifecycle()
    val ipSetupDismissed by viewModel.ipSetupDismissed.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val app = LocalContext.current.applicationContext as CommonEttCounterApplication

    AndroidMainScreenContent(
        connectionState = connectionState,
        todayState = todayState,
        selectedTab = selectedTab,
        history = history,
        collectionState = collectionState,
        isSyncing = isSyncing,
        questDiscoveryState = questDiscoveryState,
        resolvedEndpointDisplay = resolvedEndpointDisplay,
        diagnosticsDismissed = diagnosticsDismissed,
        ipSetupDismissed = ipSetupDismissed,
        appUpdateState = appUpdateState,
        onSelectTab = viewModel::selectTab,
        onSyncNow = viewModel::syncNow,
        onScanForQuest = viewModel::scanForQuest,
        onDismissDiagnostics = viewModel::dismissDiagnosticsPanel,
        onDismissIpSetup = viewModel::dismissIpSetupPanel,
        onSelectTodayActivity = viewModel::selectTodayActivity,
        onSelectGranularity = viewModel::selectGranularity,
        onPrevPeriod = viewModel::selectPreviousPeriod,
        onNextPeriod = viewModel::selectNextPeriod,
        onSelectPeriodKey = viewModel::selectPeriodByKey,
        onSelectHistoryActivity = viewModel::selectActivity,
        onSelectCollectionActivity = viewModel::selectCollectionActivity,
        onToggleMatchCollection = viewModel::toggleMatchCollection,
        onRemoveFromCollection = { matchId -> viewModel.setMatchCollection(matchId, false) },
        onClearAllHistory = viewModel::clearAllHistory,
        onCheckForUpdates = viewModel::checkForUpdatesNow
    )

    AppUpdateDialogHost(
        state = appUpdateState,
        currentVersionName = BuildConfig.VERSION_NAME,
        apkUpdateManager = app.apkUpdateManager,
        onStartDownload = viewModel::startAppUpdateDownload,
        onCancelDownload = viewModel::cancelAppUpdateDownload,
        onRetryLaunchInstaller = viewModel::retryLaunchInstaller,
        onMarkInstallerLaunched = viewModel::markInstallerLaunched,
        onInstallLaunchFailed = viewModel::onInstallLaunchFailed,
        onRefreshInstallPermission = viewModel::refreshInstallPermissionOnResume,
        onSkipUpdate = viewModel::skipCurrentAppUpdate,
        onDismiss = viewModel::dismissAppUpdateDialog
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
    collectionState: CollectionUiState = CollectionUiState(),
    questDiscoveryState: QuestDiscoveryState = QuestDiscoveryState.Idle,
    resolvedEndpointDisplay: String? = null,
    diagnosticsDismissed: Boolean = false,
    ipSetupDismissed: Boolean = false,
    appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    initialShowSettings: Boolean = false,
    initialConfirmClear: Boolean = false,
    initialShowWinRateHelp: Boolean = false,
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    modalScrollFraction: Float = 0f,
    onSelectTab: (MainTab) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onScanForQuest: ((() -> Unit)?) -> Unit = {},
    onDismissDiagnostics: () -> Unit = {},
    onDismissIpSetup: () -> Unit = {},
    onSelectTodayActivity: (DayActivitySelection?) -> Unit = {},
    onSelectGranularity: (PeriodGranularity) -> Unit = {},
    onPrevPeriod: () -> Unit = {},
    onNextPeriod: () -> Unit = {},
    onSelectPeriodKey: (String) -> Unit = {},
    onSelectHistoryActivity: (DayActivitySelection?) -> Unit = {},
    onSelectCollectionActivity: (DayActivitySelection?) -> Unit = {},
    onToggleMatchCollection: (String) -> Unit = {},
    onRemoveFromCollection: (String) -> Unit = {},
    onClearAllHistory: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {}
) {
    var showSettings by remember(initialShowSettings) { mutableStateOf(initialShowSettings) }
    var showWinRateHelp by remember(initialShowWinRateHelp) { mutableStateOf(initialShowWinRateHelp) }
    var showConnectionHelp by remember { mutableStateOf(false) }
    var showAboutApp by remember { mutableStateOf(false) }

    LaunchedEffect(appUpdateState) {
        if (appUpdateState is AppUpdateUiState.Available) {
            showSettings = false
        }
    }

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
        val activeActivity = when (selectedTab) {
            MainTab.TODAY -> todayState.selectedActivity
            MainTab.HISTORY -> history.selectedActivity
            MainTab.COLLECTION -> collectionState.selectedActivity
        }
        val underlyingScrollFraction = if (activeActivity == null) scrollFraction else 0f

        val statusBanner: @Composable () -> Unit = {
            ConnectionStatusBanner(
                connectionState = connectionState,
                onRetry = onSyncNow,
                isSyncing = isSyncing,
                remoteEndpointDisplay = resolvedEndpointDisplay,
                discoveryState = questDiscoveryState,
                onScanForQuest = { onScanForQuest(null) },
                diagnosticsDismissed = diagnosticsDismissed,
                onDismissDiagnostics = onDismissDiagnostics,
                ipSetupDismissed = ipSetupDismissed,
                onDismissIpSetup = onDismissIpSetup
            )
        }

        val screenBody: @Composable (Modifier) -> Unit = { contentModifier ->
            SyncPullToRefreshBox(
                isRefreshing = isSyncing,
                onRefresh = onSyncNow,
                modifier = contentModifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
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
                                statusBanner = statusBanner,
                                scrollFraction = underlyingScrollFraction,
                                onSelectActivity = onSelectTodayActivity
                            )
                            MainTab.HISTORY -> AndroidHistoryContent(
                                history = history,
                                layoutTier = layoutTier,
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
                            MainTab.COLLECTION -> CollectionContent(
                                matches = collectionState.matches,
                                statusBanner = statusBanner,
                                scrollFraction = underlyingScrollFraction,
                                onSelectMatch = { onSelectCollectionActivity(DayActivitySelection.Match(it)) },
                                onRemoveFromCollection = onRemoveFromCollection
                            )
                        }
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
                val (freePractice, match, winRates) = when (sourceTab) {
                    MainTab.TODAY -> Triple(
                        todayState.freePractice,
                        todayState.selectedMatchSummary,
                        todayState.selectedMatchWinRates
                    )
                    MainTab.HISTORY -> Triple(
                        history.freePracticeForSelectedDay,
                        history.selectedMatchSummary,
                        history.selectedMatchWinRates
                    )
                    MainTab.COLLECTION -> Triple(
                        null,
                        collectionState.selectedMatchSummary,
                        collectionState.selectedMatchWinRates
                    )
                }
                val clearSelection = {
                    when (sourceTab) {
                        MainTab.TODAY -> onSelectTodayActivity(null)
                        MainTab.HISTORY -> onSelectHistoryActivity(null)
                        MainTab.COLLECTION -> onSelectCollectionActivity(null)
                    }
                }
                ActivityDetailHost(
                    selected = selected,
                    freePractice = freePractice,
                    match = match,
                    winRates = winRates,
                    statusBanner = statusBanner,
                    isSyncing = isSyncing,
                    onSyncNow = onSyncNow,
                    initialWinRateTab = initialWinRateTab,
                    initialMatchPov = initialMatchPov,
                    scrollFraction = scrollFraction,
                    showBackButton = true,
                    onBack = clearSelection,
                    onShowWinRateHelp = { showWinRateHelp = true },
                    onToggleCollection = (selected as? DayActivitySelection.Match)?.let { sel ->
                        { onToggleMatchCollection(sel.matchId) }
                    }
                )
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
            AndroidSettingsDialog(
                resolvedEndpointDisplay = resolvedEndpointDisplay,
                discoveryState = questDiscoveryState,
                versionName = BuildConfig.VERSION_NAME,
                appUpdateState = appUpdateState,
                initialConfirmClear = initialConfirmClear,
                onDismiss = { showSettings = false },
                onOpenConnectionHelp = { showConnectionHelp = true },
                onOpenAbout = { showAboutApp = true },
                onCheckForUpdates = onCheckForUpdates,
                onScanForQuest = { onScanForQuest { showSettings = false } },
                onClearAll = {
                    onClearAllHistory()
                    showSettings = false
                }
            )
        }

        if (showConnectionHelp) {
            ConnectionHelpDialog(
                isRemoteQuest = true,
                remoteEndpoint = resolvedEndpointDisplay,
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

@Composable
private fun AndroidTopBar(
    connectionState: ServerConnectionState,
    endpointDisplay: String?,
    isCompact: Boolean,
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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

            QuestIconButton(
                icon = Icons.Default.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                onClick = onOpenSettings,
                size = if (isCompact) 38.dp else 40.dp
            )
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
                    MainTab.COLLECTION -> Icons.Default.Star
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
                MainTab.COLLECTION -> Icons.Default.Star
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
    statusBanner: @Composable () -> Unit,
    scrollFraction: Float,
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
        val ballMachine = ts?.ballMachineCount ?: 0
        val matchesCount = ts?.matchCount ?: 0
        val wins = ts?.matchWins ?: today.matches.count { !it.isInvalid && it.isWinner == true }
        val losses = ts?.matchLosses ?: today.matches.count { !it.isInvalid && it.isWinner == false }

        HeroZoneSummaryRow(
            totalRally = totalRally,
            serves = serves,
            forehand = forehand,
            middle = middle,
            backhand = backhand,
            matchesCount = matchesCount,
            wins = wins,
            losses = losses,
            ballMachine = ballMachine
        )

        val shotProfileCard: @Composable (Modifier) -> Unit = { cardMod ->
            SectionCard(
                title = stringResource(R.string.section_today_breakdown),
                modifier = cardMod
            ) {
                if (ts == null || (totalRally == 0 && serves == 0 && ballMachine == 0)) {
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
    statusBanner: @Composable () -> Unit,
    initialWinRateTab: WinRateDetailTab,
    scrollFraction: Float,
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
        val activePeriodKey = history.selectedPeriodKey ?: history.selectedPeriodStats?.periodKey
        val weekRangeSubtitle = if (history.granularity == PeriodGranularity.WEEK && activePeriodKey != null) {
            TimeBucketFormatter.formatIsoWeekDateRange(activePeriodKey)
        } else null
        val periodStepper: @Composable () -> Unit = {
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
                    PeriodSummaryCardContent(stats)
                }
            }
        }

        val isCompact = layoutTier == WindowLayoutTier.COMPACT
        val chartCard: @Composable (Modifier) -> Unit = { cardMod ->
            SectionCard(
                title = stringResource(
                    when (history.granularity) {
                        PeriodGranularity.DAY -> R.string.chart_title_day
                        PeriodGranularity.WEEK -> R.string.chart_title_week
                        PeriodGranularity.MONTH -> R.string.chart_title_month
                        PeriodGranularity.YEAR -> R.string.chart_title_year
                    }
                ),
                trailing = if (history.granularity == PeriodGranularity.DAY && !isCompact) {
                    { CalendarLegend() }
                } else null,
                modifier = cardMod
            ) {
                if (history.granularity == PeriodGranularity.DAY) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isCompact) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                CalendarLegend()
                            }
                        }
                        MonthCalendarChart(
                            items = history.chartBreakdown,
                            selectedKey = activePeriodKey,
                            onSelectPeriod = onSelectPeriodKey
                        )
                    }
                } else {
                    PeriodStackedBarChart(
                        granularity = history.granularity,
                        items = history.chartBreakdown,
                        selectedKey = activePeriodKey,
                        onSelectPeriod = onSelectPeriodKey
                    )
                }
            }
        }

        if (layoutTier != WindowLayoutTier.EXPANDED) {
            chartCard(Modifier.fillMaxWidth())
            periodSummaryCard(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                chartCard(Modifier.weight(1.1f))
                periodSummaryCard(Modifier.weight(1f))
            }
        }

        MatchShotWinRatesCard(
            winRates = history.matchShotWinRates,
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
                            PeriodGranularity.YEAR -> R.string.period_list_title_year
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
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    initialWinRateTab: WinRateDetailTab,
    initialMatchPov: MatchPov,
    scrollFraction: Float,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onShowWinRateHelp: () -> Unit,
    onToggleCollection: (() -> Unit)? = null
) {
    when (selected) {
        is DayActivitySelection.FreePractice -> FreePracticeDetailView(
            localDate = selected.localDate,
            freePractice = freePractice,
            statusBanner = statusBanner,
            isSyncing = isSyncing,
            onSyncNow = onSyncNow,
            initialTab = initialWinRateTab,
            scrollFraction = scrollFraction,
            showBackButton = showBackButton,
            onBack = onBack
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
            showBackButton = showBackButton,
            onBack = onBack,
            onShowWinRateHelp = onShowWinRateHelp,
            onToggleCollection = onToggleCollection
        )
    }
}

// Android Settings modal allowing the user to manually re-scan Wi-Fi for Meta Quest or reset local history.
@Composable
private fun AndroidSettingsDialog(
    resolvedEndpointDisplay: String?,
    discoveryState: QuestDiscoveryState,
    versionName: String,
    appUpdateState: AppUpdateUiState,
    initialConfirmClear: Boolean = false,
    onDismiss: () -> Unit,
    onOpenConnectionHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onScanForQuest: () -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClear by remember(initialConfirmClear) { mutableStateOf(initialConfirmClear) }
    val isScanning = discoveryState is QuestDiscoveryState.Scanning
    val endpointLabel = if (resolvedEndpointDisplay != null) {
        stringResource(R.string.settings_quest_target_label, resolvedEndpointDisplay)
    } else {
        stringResource(R.string.settings_quest_target_none)
    }
    val scanFeedback: Pair<String, androidx.compose.ui.graphics.Color>? = when (discoveryState) {
        QuestDiscoveryState.Scanning -> stringResource(R.string.banner_scanning_quest) to EttColors.Middle
        QuestDiscoveryState.NotFound -> stringResource(R.string.discovery_not_found) to EttColors.Error
        QuestDiscoveryState.NoWifiNetwork -> stringResource(R.string.discovery_no_wifi) to EttColors.Error
        is QuestDiscoveryState.Found -> stringResource(R.string.settings_quest_found_status, discoveryState.endpointDisplay) to EttColors.Forehand
        QuestDiscoveryState.Idle -> null
    }
    val scanButtonLabel = when {
        isScanning -> stringResource(R.string.action_scanning_quest)
        resolvedEndpointDisplay != null -> stringResource(R.string.action_rescan_wifi)
        else -> stringResource(R.string.action_find_quest)
    }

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
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Meta Quest Wi-Fi discovery card (replaces manual IP text input).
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
                    text = stringResource(R.string.settings_quest_connection_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.settings_quest_connection_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
                Text(
                    text = endpointLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (resolvedEndpointDisplay != null) EttColors.Middle else EttColors.TextSecondary
                )
                if (scanFeedback != null) {
                    Text(
                        text = scanFeedback.first,
                        style = MaterialTheme.typography.bodySmall,
                        color = scanFeedback.second
                    )
                }
                QuestPillButton(
                    text = scanButtonLabel,
                    onClick = onScanForQuest,
                    enabled = !isScanning,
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

            SettingsInfoSection(
                versionName = versionName,
                onOpenAbout = onOpenAbout,
                updateStatusText = appUpdateSettingsStatusText(appUpdateState),
                isCheckingForUpdate = appUpdateState is AppUpdateUiState.Checking,
                hasAvailableUpdate = appUpdateState is AppUpdateUiState.Available,
                onCheckForUpdates = onCheckForUpdates
            )
        }
    }
}
