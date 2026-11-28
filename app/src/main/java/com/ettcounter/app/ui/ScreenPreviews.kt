package com.ettcounter.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.MatchPointSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateRow
import com.ettcounter.app.data.db.MatchShotWinRateSummary
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.prefs.UserPreferences
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServeType
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Wing
import com.ettcounter.app.ui.theme.EttCounterTheme

@Preview(name = "EN", widthDp = 960, heightDp = 600, showBackground = true)
@Preview(name = "JP", locale = "ja", widthDp = 960, heightDp = 600, showBackground = true)
annotation class PreviewEnJp

// Rich dummy data powering Compose @Preview panels and automated EN/JP Quest screenshot captures.
internal object PreviewSampleData {

    const val SELECTED_DATE = "2026-11-28"

    val defaultPrefs = UserPreferences(
        handPreference = HandPreference.RIGHT,
        deadzoneMeters = 0.05f
    )

    val syncedState = ServerConnectionState.Synced(
        activeFileName = "ALL-2026-11-28.log",
        tableSide = TableSide.SIDE_A,
        detectedHand = DominantHand.RIGHT
    )

    val unreachableState = ServerConnectionState.Unreachable(
        reason = "Connection refused"
    )

    val todayStats = PeriodCountStats(
        periodKey = SELECTED_DATE,
        totalRallyShots = 516,
        forehandCount = 253,
        backhandCount = 211,
        middleCount = 52,
        serveCount = 64,
        topspinCount = 312,
        chopCount = 118,
        flatCount = 86,
        matchCount = 3,
        activeDaysCount = 1,
        avgSpeedMps = 8.9f,
        maxSpeedMps = 16.4f,
        maxTopRevPerSec = 112.5f,
        maxBackRevPerSec = 54.0f,
        maxSideRevPerSec = 41.2f
    )

    val todayFreePractice = FreePracticeSummaryRow(
        localDate = SELECTED_DATE,
        totalRallyShots = 180,
        forehandCount = 92,
        backhandCount = 70,
        middleCount = 18,
        serveCount = 22,
        topspinCount = 118,
        chopCount = 34,
        flatCount = 28,
        avgSpeedMps = 8.4f,
        maxSpeedMps = 15.2f,
        maxTopRevPerSec = 104.0f,
        maxBackRevPerSec = 48.5f,
        maxSideRevPerSec = 36.4f
    )

    // Fixed timestamps around 2026-11-28 16:50-17:50 UTC+9.
    private const val BASE_TIME_MS = 1_795_852_200_000L

    val todayMatches = listOf(
        MatchSummaryRow(
            matchId = "match-01",
            localDate = SELECTED_DATE,
            opponentName = "Player_Alpha",
            opponentElo = "2185",
            isRanked = true,
            isWinner = true,
            roundScoresJson = null,
            startedAtMs = BASE_TIME_MS + 3_000_000L,
            endedAtMs = BASE_TIME_MS + 3_720_000L,
            totalRallyShots = 128,
            forehandCount = 64,
            backhandCount = 50,
            middleCount = 14,
            serveCount = 16,
            topspinCount = 78,
            chopCount = 28,
            flatCount = 22,
            avgSpeedMps = 9.4f,
            maxSpeedMps = 16.4f,
            maxTopRevPerSec = 112.5f,
            maxBackRevPerSec = 54.0f,
            maxSideRevPerSec = 41.2f
        ),
        MatchSummaryRow(
            matchId = "match-02",
            localDate = SELECTED_DATE,
            opponentName = "SpinMaster_42",
            opponentElo = "2240",
            isRanked = true,
            isWinner = false,
            roundScoresJson = null,
            startedAtMs = BASE_TIME_MS + 1_500_000L,
            endedAtMs = BASE_TIME_MS + 2_280_000L,
            totalRallyShots = 114,
            forehandCount = 51,
            backhandCount = 52,
            middleCount = 11,
            serveCount = 14,
            topspinCount = 62,
            chopCount = 34,
            flatCount = 18,
            avgSpeedMps = 9.1f,
            maxSpeedMps = 15.8f,
            maxTopRevPerSec = 108.0f,
            maxBackRevPerSec = 51.0f,
            maxSideRevPerSec = 39.0f
        ),
        MatchSummaryRow(
            matchId = "match-03",
            localDate = SELECTED_DATE,
            opponentName = "PongRunner_99",
            opponentElo = null,
            isRanked = false,
            isWinner = true,
            roundScoresJson = null,
            startedAtMs = BASE_TIME_MS,
            endedAtMs = BASE_TIME_MS + 660_000L,
            totalRallyShots = 94,
            forehandCount = 46,
            backhandCount = 39,
            middleCount = 9,
            serveCount = 12,
            topspinCount = 54,
            chopCount = 22,
            flatCount = 18,
            avgSpeedMps = 8.6f,
            maxSpeedMps = 14.9f,
            maxTopRevPerSec = 98.5f,
            maxBackRevPerSec = 45.2f,
            maxSideRevPerSec = 33.8f
        )
    )

    val matchWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.fromRows(
        rows = listOf(
            // Serves across all 6 ServeType categories
            MatchShotWinRateRow(true, ServeType.SIDE_BACKSPIN.name, Wing.MIDDLE.name, SpinType.CHOP.name, StrokeTier.PUSH_LIGHT_CHOP.name, 16, 16, 11),
            MatchShotWinRateRow(true, ServeType.SIDE_TOPSPIN.name, Wing.FOREHAND.name, SpinType.TOPSPIN.name, StrokeTier.LIGHT_TOPSPIN.name, 10, 10, 6),
            MatchShotWinRateRow(true, ServeType.BACKSPIN.name, Wing.BACKHAND.name, SpinType.CHOP.name, StrokeTier.PUSH_LIGHT_CHOP.name, 8, 8, 5),
            MatchShotWinRateRow(true, ServeType.SIDESPIN.name, Wing.FOREHAND.name, SpinType.FLAT.name, StrokeTier.FLAT_BLOCK.name, 5, 5, 3),
            MatchShotWinRateRow(true, ServeType.TOPSPIN.name, Wing.FOREHAND.name, SpinType.TOPSPIN.name, StrokeTier.LIGHT_TOPSPIN.name, 4, 4, 2),
            MatchShotWinRateRow(true, ServeType.FLAT.name, Wing.MIDDLE.name, SpinType.FLAT.name, StrokeTier.FLAT_BLOCK.name, 3, 3, 1),
            // Rally shots across Wings, Spins, and StrokeTiers
            MatchShotWinRateRow(false, null, Wing.FOREHAND.name, SpinType.TOPSPIN.name, StrokeTier.HEAVY_LOOP.name, 68, 64, 41),
            MatchShotWinRateRow(false, null, Wing.FOREHAND.name, SpinType.TOPSPIN.name, StrokeTier.LIGHT_TOPSPIN.name, 42, 40, 22),
            MatchShotWinRateRow(false, null, Wing.FOREHAND.name, SpinType.FLAT.name, StrokeTier.FAST_DRIVE.name, 31, 30, 19),
            MatchShotWinRateRow(false, null, Wing.FOREHAND.name, SpinType.CHOP.name, StrokeTier.PUSH_LIGHT_CHOP.name, 20, 19, 8),
            MatchShotWinRateRow(false, null, Wing.MIDDLE.name, SpinType.FLAT.name, StrokeTier.FLAT_BLOCK.name, 22, 21, 10),
            MatchShotWinRateRow(false, null, Wing.MIDDLE.name, SpinType.TOPSPIN.name, StrokeTier.LIGHT_TOPSPIN.name, 12, 12, 5),
            MatchShotWinRateRow(false, null, Wing.BACKHAND.name, SpinType.TOPSPIN.name, StrokeTier.LIGHT_TOPSPIN.name, 54, 52, 28),
            MatchShotWinRateRow(false, null, Wing.BACKHAND.name, SpinType.CHOP.name, StrokeTier.PUSH_LIGHT_CHOP.name, 46, 44, 18),
            MatchShotWinRateRow(false, null, Wing.BACKHAND.name, SpinType.CHOP.name, StrokeTier.HEAVY_CHOP.name, 16, 15, 7),
            MatchShotWinRateRow(false, null, Wing.BACKHAND.name, SpinType.FLAT.name, StrokeTier.FLAT_BLOCK.name, 25, 24, 11)
        ),
        pointSummary = MatchPointSummaryRow(
            serveTotalPoints = 46,
            serveWonPoints = 28,
            serveAceCount = 7,
            receiveTotalPoints = 44,
            receiveWonPoints = 21,
            receiveAceCount = 4,
            within3Total = 38,
            within3Won = 22,
            within5Total = 62,
            within5Won = 34,
            fiveToNineTotal = 32,
            fiveToNineWon = 17,
            tenPlusTotal = 14,
            tenPlusWon = 6
        )
    )

    val novemberDailyStats: List<PeriodCountStats> = listOf(
        bucketStat("2026-11-02", 160, 74, 68, 18, 18, 1, 1),
        bucketStat("2026-11-04", 290, 140, 122, 28, 34, 2, 1),
        bucketStat("2026-11-06", 440, 215, 182, 43, 52, 3, 1),
        bucketStat("2026-11-08", 125, 60, 52, 13, 14, 1, 1),
        bucketStat("2026-11-10", 365, 178, 152, 35, 40, 2, 1),
        bucketStat("2026-11-12", 540, 268, 220, 52, 66, 4, 1),
        bucketStat("2026-11-14", 220, 108, 90, 22, 26, 1, 1),
        bucketStat("2026-11-16", 480, 232, 200, 48, 56, 3, 1),
        bucketStat("2026-11-18", 310, 150, 130, 30, 36, 2, 1),
        bucketStat("2026-11-20", 185, 88, 78, 19, 20, 1, 1),
        bucketStat("2026-11-22", 590, 290, 240, 60, 72, 4, 1),
        bucketStat("2026-11-24", 275, 134, 114, 27, 32, 2, 1),
        bucketStat("2026-11-26", 410, 198, 172, 40, 48, 3, 1),
        bucketStat("2026-11-27", 340, 166, 140, 34, 38, 2, 1),
        todayStats
    )

    // Ordered newest-first for Period list, reversed for left-to-right comparison bar chart.
    val weeklyStats: List<PeriodCountStats> = listOf(
        bucketStat("2026-W48", 1541, 751, 637, 153, 182, 10, 4),
        bucketStat("2026-W47", 1365, 662, 562, 141, 160, 8, 4),
        bucketStat("2026-W46", 1120, 540, 466, 114, 132, 7, 3),
        bucketStat("2026-W45", 1290, 628, 534, 128, 152, 8, 4),
        bucketStat("2026-W44", 980, 472, 410, 98, 114, 6, 3),
        bucketStat("2026-W43", 1420, 695, 582, 143, 168, 9, 4),
        bucketStat("2026-W42", 890, 426, 376, 88, 102, 5, 3),
        bucketStat("2026-W41", 1180, 574, 488, 118, 138, 7, 4)
    )

    // Ordered newest-first for Period list, reversed for left-to-right comparison bar chart.
    val monthlyStats: List<PeriodCountStats> = listOf(
        PeriodCountStats("2026-11", 5226, 2554, 2169, 503, 614, 3140, 1188, 898, 34, 15, 8.9f, 16.4f, 112.5f, 54.0f, 41.2f),
        PeriodCountStats("2026-10", 4680, 2260, 1960, 460, 540, 2780, 1080, 820, 29, 14, 8.6f, 15.9f, 106.0f, 50.5f, 38.4f),
        PeriodCountStats("2026-09", 3840, 1850, 1610, 380, 442, 2240, 910, 690, 23, 12, 8.4f, 15.4f, 101.2f, 47.0f, 35.6f),
        PeriodCountStats("2026-08", 2950, 1420, 1240, 290, 350, 1710, 720, 520, 18, 10, 8.2f, 14.8f, 95.8f, 44.2f, 34.0f),
        PeriodCountStats("2026-07", 3420, 1660, 1420, 340, 405, 1990, 810, 620, 21, 11, 8.5f, 15.6f, 99.0f, 46.5f, 35.0f),
        PeriodCountStats("2026-06", 2680, 1290, 1120, 270, 310, 1560, 640, 480, 16, 9, 8.1f, 14.5f, 92.0f, 42.0f, 32.5f),
        PeriodCountStats("2026-05", 3190, 1540, 1330, 320, 375, 1850, 760, 580, 19, 10, 8.3f, 15.1f, 96.4f, 45.0f, 33.8f),
        PeriodCountStats("2026-04", 2410, 1150, 1020, 240, 280, 1380, 590, 440, 14, 8, 7.9f, 14.2f, 89.5f, 40.5f, 31.2f)
    )

    val todayUiState = TodayUiState(
        localDate = SELECTED_DATE,
        stats = todayStats,
        freePractice = todayFreePractice,
        matches = todayMatches
    )

    val todayMatchDetailUiState = todayUiState.copy(
        selectedActivity = DayActivitySelection.Match("match-01"),
        selectedMatchSummary = todayMatches.first(),
        selectedMatchWinRates = matchWinRates
    )

    val todayFreePracticeDetailUiState = todayUiState.copy(
        selectedActivity = DayActivitySelection.FreePractice(SELECTED_DATE)
    )

    val historyDayUiState = HistoryUiState(
        granularity = PeriodGranularity.DAY,
        periodStatsList = novemberDailyStats.reversed(),
        selectedPeriodIndex = 0,
        selectedPeriodStats = todayStats,
        chartBreakdown = novemberDailyStats,
        freePracticeForSelectedDay = todayFreePractice,
        matchesForSelectedDay = todayMatches,
        daysInSelectedPeriod = emptyList(),
        matchShotWinRates = matchWinRates
    )

    val historyWeekUiState = HistoryUiState(
        granularity = PeriodGranularity.WEEK,
        periodStatsList = weeklyStats,
        selectedPeriodIndex = 0,
        selectedPeriodStats = weeklyStats.first(),
        chartBreakdown = weeklyStats.reversed(),
        daysInSelectedPeriod = novemberDailyStats.takeLast(4).reversed(),
        matchShotWinRates = matchWinRates
    )

    val historyMonthUiState = HistoryUiState(
        granularity = PeriodGranularity.MONTH,
        periodStatsList = monthlyStats,
        selectedPeriodIndex = 0,
        selectedPeriodStats = monthlyStats.first(),
        chartBreakdown = monthlyStats.reversed(),
        daysInSelectedPeriod = novemberDailyStats.reversed(),
        matchShotWinRates = matchWinRates
    )

    private fun bucketStat(
        key: String,
        total: Int,
        fh: Int,
        bh: Int,
        mid: Int,
        serves: Int,
        matches: Int,
        activeDays: Int
    ): PeriodCountStats = PeriodCountStats(
        periodKey = key,
        totalRallyShots = total,
        forehandCount = fh,
        backhandCount = bh,
        middleCount = mid,
        serveCount = serves,
        topspinCount = (total * 0.58f).toInt(),
        chopCount = (total * 0.24f).toInt(),
        flatCount = total - (total * 0.58f).toInt() - (total * 0.24f).toInt(),
        matchCount = matches,
        activeDaysCount = activeDays,
        avgSpeedMps = 8.6f,
        maxSpeedMps = 15.6f,
        maxTopRevPerSec = 102.0f,
        maxBackRevPerSec = 49.0f,
        maxSideRevPerSec = 37.5f
    )
}

@PreviewEnJp
@Composable
fun TodayDashboardPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialHistoryWinRatesExpanded = true,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialHistoryWinRatesExpanded = true,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialHistoryWinRatesExpanded = true,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialHistoryWinRatesExpanded = true,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyMonthUiState,
            isSyncing = false,
            initialHistoryWinRatesExpanded = true,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
fun FreePracticeDetailPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayFreePracticeDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false
        )
    }
}

@PreviewEnJp
@Composable
fun SettingsModalPreview() {
    EttCounterTheme {
        MainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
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
            prefs = PreviewSampleData.defaultPrefs,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            initialShowWinRateHelp = true,
            modalScrollFraction = 1f
        )
    }
}
