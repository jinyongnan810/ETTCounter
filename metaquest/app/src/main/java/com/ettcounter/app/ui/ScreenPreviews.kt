package com.ettcounter.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ettcounter.common.ui.MainTab
import com.ettcounter.common.ui.MatchPov
import com.ettcounter.common.ui.PreviewSampleData
import com.ettcounter.common.ui.TodayUiState
import com.ettcounter.common.ui.WinRateDetailTab
import com.ettcounter.common.ui.theme.EttCounterTheme

@Preview(name = "EN", widthDp = 960, heightDp = 600, showBackground = true)
@Preview(name = "JP", locale = "ja", widthDp = 960, heightDp = 600, showBackground = true)
annotation class PreviewEnJp

@PreviewEnJp
@Composable
fun TodayDashboardPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false
        )
    }
}

@PreviewEnJp
@Composable
fun TodaySetupDiagnosticsPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.unreachableState,
            todayState = TodayUiState(localDate = PreviewSampleData.SELECTED_DATE),
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryDayHeatmapTopPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            scrollFraction = 0f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryDaySessionsBottomPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            scrollFraction = 1f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryWeekComparisonPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyWeekUiState,
            isSyncing = false,
            scrollFraction = 0f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryMonthComparisonTopPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            scrollFraction = 0f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryWinRatesZoneSpinPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialWinRateTab = WinRateDetailTab.ZONE_SPIN,
            scrollFraction = 0.55f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryWinRatesServeTypesPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialWinRateTab = WinRateDetailTab.SERVE_TYPES,
            scrollFraction = 0.55f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryWinRatesStrokeTiersPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialWinRateTab = WinRateDetailTab.STROKE_TIERS,
            scrollFraction = 0.55f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryWinRatesRallyLengthPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialWinRateTab = WinRateDetailTab.RALLY_LENGTH,
            scrollFraction = 0.55f
        )
    }
}

@PreviewEnJp
@Composable
fun HistoryMonthListsBottomPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            scrollFraction = 1f
        )
    }
}

@PreviewEnJp
@Composable
fun MatchDetailTopPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayMatchDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            scrollFraction = 0f
        )
    }
}

@PreviewEnJp
@Composable
fun MatchDetailBottomWinRatesPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayMatchDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialWinRateTab = WinRateDetailTab.RALLY_LENGTH,
            scrollFraction = 1f
        )
    }
}

@PreviewEnJp
@Composable
fun MatchDetailOpponentPovPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayMatchDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialMatchPov = MatchPov.OPPONENT,
            scrollFraction = 0.4f
        )
    }
}

@PreviewEnJp
@Composable
fun FreePracticeDetailPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayFreePracticeDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            scrollFraction = 0.5f
        )
    }
}

@PreviewEnJp
@Composable
fun SettingsModalPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialShowSettings = true
        )
    }
}

@PreviewEnJp
@Composable
fun SettingsConfirmDeleteModalPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialShowSettings = true,
            initialConfirmClear = true
        )
    }
}

@PreviewEnJp
@Composable
fun WinRateHelpModalTopPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialShowWinRateHelp = true,
            modalScrollFraction = 0f
        )
    }
}

@PreviewEnJp
@Composable
fun WinRateHelpModalBottomPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialShowWinRateHelp = true,
            modalScrollFraction = 1f
        )
    }
}

@PreviewEnJp
@Composable
fun CollectionPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.COLLECTION,
            history = PreviewSampleData.historyDayUiState,
            collectionState = PreviewSampleData.collectionUiState,
            isSyncing = false
        )
    }
}
