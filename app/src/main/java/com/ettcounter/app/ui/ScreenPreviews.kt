package com.ettcounter.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateSummary
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.PointWinStatsEmbedded
import com.ettcounter.app.data.db.SessionStatsEmbedded
import com.ettcounter.app.data.db.ShotCategoryWinStatsEmbedded
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.PeriodGranularity
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.ui.theme.EttCounterTheme

@Preview(name = "EN", widthDp = 960, heightDp = 600, showBackground = true)
@Preview(name = "JP", locale = "ja", widthDp = 960, heightDp = 600, showBackground = true)
annotation class PreviewEnJp

// Rich dummy data powering Compose @Preview panels and automated EN/JP Quest screenshot captures.
internal object PreviewSampleData {

    const val SELECTED_DATE = "2026-11-28"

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

    private val freePracticeSessionStats = SessionStatsEmbedded(
        totalRallyShots = 180,
        serveCount = 22,
        forehandCount = 92,
        middleCount = 18,
        backhandCount = 70,
        topspinCount = 118,
        chopCount = 34,
        flatCount = 28,
        sumRallySpeedMps = 180 * 8.4,
        maxSpeedMps = 15.2f,
        maxTopRevPerSec = 104.0f,
        maxBackRevPerSec = 48.5f,
        maxSideRevPerSec = 36.4f,
        pendulumTopspinCount = 4,
        pendulumSidespinCount = 3,
        pendulumBackspinCount = 6,
        revPendulumTopspinCount = 2,
        revPendulumSidespinCount = 2,
        revPendulumBackspinCount = 2,
        straightTopspinServeCount = 1,
        straightBackspinServeCount = 1,
        flatServeCount = 1,
        serveHeavyCount = 9,
        serveLightCount = 11,
        serveFlatTierCount = 2,
        heavyLoopCount = 38,
        lightTopspinCount = 62,
        fastDriveCount = 24,
        flatBlockCount = 22,
        pushLightChopCount = 25,
        heavyChopCount = 9,
        totalRallies = 32,
        within3Count = 12,
        within5Count = 20,
        fiveToNineCount = 8,
        tenPlusCount = 4
    )

    val todayFreePractice = FreePracticeSummaryRow(
        localDate = SELECTED_DATE,
        stats = freePracticeSessionStats
    )

    private val sampleMatchSessionStats = SessionStatsEmbedded(
        totalRallyShots = 128,
        serveCount = 20,
        forehandCount = 64,
        middleCount = 14,
        backhandCount = 50,
        topspinCount = 78,
        chopCount = 28,
        flatCount = 22,
        sumRallySpeedMps = 128 * 9.4,
        maxSpeedMps = 16.4f,
        maxTopRevPerSec = 112.5f,
        maxBackRevPerSec = 54.0f,
        maxSideRevPerSec = 41.2f,
        pendulumTopspinCount = 3,
        pendulumSidespinCount = 2,
        pendulumBackspinCount = 5,
        revPendulumTopspinCount = 2,
        revPendulumSidespinCount = 2,
        revPendulumBackspinCount = 2,
        straightTopspinServeCount = 1,
        straightBackspinServeCount = 2,
        flatServeCount = 1,
        serveHeavyCount = 9,
        serveLightCount = 9,
        serveFlatTierCount = 2,
        heavyLoopCount = 30,
        lightTopspinCount = 44,
        fastDriveCount = 18,
        flatBlockCount = 14,
        pushLightChopCount = 16,
        heavyChopCount = 6,
        totalRallies = 38,
        within3Count = 16,
        within5Count = 25,
        fiveToNineCount = 10,
        tenPlusCount = 3
    )

    private val sampleMatchPointWins = PointWinStatsEmbedded(
        serveTotalPoints = 20,
        serveWonPoints = 13,
        serveAceCount = 3,
        receiveTotalPoints = 18,
        receiveWonPoints = 9,
        receiveAceCount = 2,
        within3Won = 10,
        within5Won = 15,
        fiveToNineWon = 6,
        tenPlusWon = 1
    )

    private val sampleMatchShotWins = ShotCategoryWinStatsEmbedded(
        serveDecidedShots = 20,
        serveWonShots = 13,
        rallyDecidedShots = 124,
        rallyWonShots = 72,
        fhDecidedShots = 62,
        fhWonShots = 40,
        midDecidedShots = 14,
        midWonShots = 7,
        bhDecidedShots = 48,
        bhWonShots = 25,
        topspinDecidedShots = 76,
        topspinWonShots = 46,
        chopDecidedShots = 27,
        chopWonShots = 13,
        flatDecidedShots = 21,
        flatWonShots = 13,
        pendulumTopspinDecidedShots = 3,
        pendulumTopspinWonShots = 2,
        pendulumSidespinDecidedShots = 2,
        pendulumSidespinWonShots = 1,
        pendulumBackspinDecidedShots = 5,
        pendulumBackspinWonShots = 4,
        revPendulumTopspinDecidedShots = 2,
        revPendulumTopspinWonShots = 1,
        revPendulumSidespinDecidedShots = 2,
        revPendulumSidespinWonShots = 1,
        revPendulumBackspinDecidedShots = 2,
        revPendulumBackspinWonShots = 2,
        straightTopspinServeDecidedShots = 1,
        straightTopspinServeWonShots = 0,
        straightBackspinServeDecidedShots = 2,
        straightBackspinServeWonShots = 1,
        flatServeDecidedShots = 1,
        flatServeWonShots = 1,
        serveHeavyDecidedShots = 9,
        serveHeavyWonShots = 7,
        serveLightDecidedShots = 9,
        serveLightWonShots = 5,
        serveFlatTierDecidedShots = 2,
        serveFlatTierWonShots = 1,
        heavyLoopDecidedShots = 29,
        heavyLoopWonShots = 20,
        lightTopspinDecidedShots = 43,
        lightTopspinWonShots = 24,
        fastDriveDecidedShots = 18,
        fastDriveWonShots = 11,
        flatBlockDecidedShots = 13,
        flatBlockWonShots = 6,
        pushLightChopDecidedShots = 15,
        pushLightChopWonShots = 8,
        heavyChopDecidedShots = 6,
        heavyChopWonShots = 3
    )

    private val sampleOpponentStats = SessionStatsEmbedded(
        totalRallyShots = 116,
        serveCount = 18,
        forehandCount = 46,
        middleCount = 16,
        backhandCount = 54,
        topspinCount = 62,
        chopCount = 30,
        flatCount = 24,
        sumRallySpeedMps = 116 * 8.8,
        maxSpeedMps = 15.6f,
        maxTopRevPerSec = 98.0f,
        maxBackRevPerSec = 48.0f,
        maxSideRevPerSec = 39.5f,
        pendulumTopspinCount = 2,
        pendulumSidespinCount = 3,
        pendulumBackspinCount = 5,
        revPendulumTopspinCount = 1,
        revPendulumSidespinCount = 2,
        revPendulumBackspinCount = 3,
        straightTopspinServeCount = 0,
        straightBackspinServeCount = 1,
        flatServeCount = 1,
        serveHeavyCount = 7,
        serveLightCount = 9,
        serveFlatTierCount = 2,
        heavyLoopCount = 20,
        lightTopspinCount = 38,
        fastDriveCount = 14,
        flatBlockCount = 18,
        pushLightChopCount = 20,
        heavyChopCount = 6,
        totalRallies = 38,
        within3Count = 16,
        within5Count = 25,
        fiveToNineCount = 10,
        tenPlusCount = 3
    )

    private val sampleOpponentShotWins = ShotCategoryWinStatsEmbedded(
        serveDecidedShots = 18,
        serveWonShots = 9,
        rallyDecidedShots = 114,
        rallyWonShots = 48,
        fhDecidedShots = 45,
        fhWonShots = 21,
        midDecidedShots = 16,
        midWonShots = 6,
        bhDecidedShots = 53,
        bhWonShots = 21,
        topspinDecidedShots = 61,
        topspinWonShots = 28,
        chopDecidedShots = 29,
        chopWonShots = 11,
        flatDecidedShots = 24,
        flatWonShots = 9,
        pendulumTopspinDecidedShots = 2,
        pendulumTopspinWonShots = 1,
        pendulumSidespinDecidedShots = 3,
        pendulumSidespinWonShots = 2,
        pendulumBackspinDecidedShots = 5,
        pendulumBackspinWonShots = 3,
        revPendulumTopspinDecidedShots = 1,
        revPendulumTopspinWonShots = 0,
        revPendulumSidespinDecidedShots = 2,
        revPendulumSidespinWonShots = 1,
        revPendulumBackspinDecidedShots = 3,
        revPendulumBackspinWonShots = 1,
        straightBackspinServeDecidedShots = 1,
        straightBackspinServeWonShots = 1,
        flatServeDecidedShots = 1,
        flatServeWonShots = 0,
        serveHeavyDecidedShots = 7,
        serveHeavyWonShots = 4,
        serveLightDecidedShots = 9,
        serveLightWonShots = 4,
        serveFlatTierDecidedShots = 2,
        serveFlatTierWonShots = 1,
        heavyLoopDecidedShots = 20,
        heavyLoopWonShots = 10,
        lightTopspinDecidedShots = 37,
        lightTopspinWonShots = 16,
        fastDriveDecidedShots = 14,
        fastDriveWonShots = 7,
        flatBlockDecidedShots = 17,
        flatBlockWonShots = 6,
        pushLightChopDecidedShots = 20,
        pushLightChopWonShots = 7,
        heavyChopDecidedShots = 6,
        heavyChopWonShots = 2
    )

    val matchWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.fromAggregates(
        stats = SessionStatsEmbedded(
            totalRallyShots = 336,
            serveCount = 46,
            forehandCount = 161,
            middleCount = 34,
            backhandCount = 141,
            topspinCount = 178,
            chopCount = 82,
            flatCount = 76,
            pendulumTopspinCount = 5,
            pendulumSidespinCount = 6,
            pendulumBackspinCount = 10,
            revPendulumTopspinCount = 4,
            revPendulumSidespinCount = 4,
            revPendulumBackspinCount = 6,
            straightTopspinServeCount = 3,
            straightBackspinServeCount = 5,
            flatServeCount = 3,
            serveHeavyCount = 21,
            serveLightCount = 22,
            serveFlatTierCount = 3,
            heavyLoopCount = 68,
            lightTopspinCount = 108,
            fastDriveCount = 31,
            flatBlockCount = 47,
            pushLightChopCount = 66,
            heavyChopCount = 16,
            totalRallies = 90,
            within3Count = 38,
            within5Count = 62,
            fiveToNineCount = 32,
            tenPlusCount = 14
        ),
        pointWins = PointWinStatsEmbedded(
            serveTotalPoints = 46,
            serveWonPoints = 28,
            serveAceCount = 7,
            receiveTotalPoints = 44,
            receiveWonPoints = 21,
            receiveAceCount = 4,
            within3Won = 22,
            within5Won = 34,
            fiveToNineWon = 17,
            tenPlusWon = 6
        ),
        shotWins = ShotCategoryWinStatsEmbedded(
            serveDecidedShots = 46,
            serveWonShots = 28,
            rallyDecidedShots = 320,
            rallyWonShots = 183,
            fhDecidedShots = 153,
            fhWonShots = 90,
            midDecidedShots = 33,
            midWonShots = 15,
            bhDecidedShots = 134,
            bhWonShots = 78,
            topspinDecidedShots = 172,
            topspinWonShots = 106,
            chopDecidedShots = 78,
            chopWonShots = 33,
            flatDecidedShots = 70,
            flatWonShots = 44,
            pendulumTopspinDecidedShots = 5,
            pendulumTopspinWonShots = 3,
            pendulumSidespinDecidedShots = 6,
            pendulumSidespinWonShots = 4,
            pendulumBackspinDecidedShots = 10,
            pendulumBackspinWonShots = 7,
            revPendulumTopspinDecidedShots = 4,
            revPendulumTopspinWonShots = 3,
            revPendulumSidespinDecidedShots = 4,
            revPendulumSidespinWonShots = 2,
            revPendulumBackspinDecidedShots = 6,
            revPendulumBackspinWonShots = 4,
            straightTopspinServeDecidedShots = 3,
            straightTopspinServeWonShots = 1,
            straightBackspinServeDecidedShots = 5,
            straightBackspinServeWonShots = 3,
            flatServeDecidedShots = 3,
            flatServeWonShots = 1,
            serveHeavyDecidedShots = 21,
            serveHeavyWonShots = 14,
            serveLightDecidedShots = 22,
            serveLightWonShots = 13,
            serveFlatTierDecidedShots = 3,
            serveFlatTierWonShots = 1,
            heavyLoopDecidedShots = 64,
            heavyLoopWonShots = 41,
            lightTopspinDecidedShots = 104,
            lightTopspinWonShots = 55,
            fastDriveDecidedShots = 30,
            fastDriveWonShots = 19,
            flatBlockDecidedShots = 45,
            flatBlockWonShots = 21,
            pushLightChopDecidedShots = 63,
            pushLightChopWonShots = 26,
            heavyChopDecidedShots = 15,
            heavyChopWonShots = 7
        )
    )

    // Fixed timestamps around 2026-11-28 16:50-17:50 UTC+9.
    private const val BASE_TIME_MS = 1_795_852_200_000L

    val todayMatches = listOf(
        MatchSummaryRow(
            matchId = "match-01",
            localDate = SELECTED_DATE,
            opponentName = "Player_Alpha",
            opponentElo = "2185",
            opponentHand = DominantHand.LEFT.name,
            isRanked = true,
            isWinner = true,
            localSetsWon = 2,
            opponentSetsWon = 0,
            roundScores = "11-8, 11-9",
            startedAtMs = BASE_TIME_MS + 3_000_000L,
            endedAtMs = BASE_TIME_MS + 3_720_000L,
            stats = sampleMatchSessionStats,
            opponentStats = sampleOpponentStats,
            localWinRates = MatchShotWinRateSummary.fromAggregates(
                stats = sampleMatchSessionStats,
                pointWins = sampleMatchPointWins,
                shotWins = sampleMatchShotWins
            ),
            opponentWinRates = MatchShotWinRateSummary.fromOpponentAggregates(
                matchStats = sampleMatchSessionStats,
                matchPointWins = sampleMatchPointWins,
                opponentStats = sampleOpponentStats,
                opponentShotWins = sampleOpponentShotWins
            )
        ),
        MatchSummaryRow(
            matchId = "match-02",
            localDate = SELECTED_DATE,
            opponentName = "SpinMaster_42",
            opponentElo = "2240",
            opponentHand = DominantHand.RIGHT.name,
            isRanked = true,
            isWinner = false,
            localSetsWon = 1,
            opponentSetsWon = 2,
            roundScores = "11-9, 7-11, 8-11",
            startedAtMs = BASE_TIME_MS + 1_500_000L,
            endedAtMs = BASE_TIME_MS + 2_280_000L,
            stats = sampleMatchSessionStats.copy(
                totalRallyShots = 114,
                forehandCount = 51,
                backhandCount = 52,
                middleCount = 11,
                serveCount = 14,
                topspinCount = 62,
                chopCount = 34,
                flatCount = 18,
                sumRallySpeedMps = 114 * 9.1,
                maxSpeedMps = 15.8f
            )
        ),
        MatchSummaryRow(
            matchId = "match-03",
            localDate = SELECTED_DATE,
            opponentName = "PongRunner_99",
            opponentElo = null,
            opponentHand = DominantHand.RIGHT.name,
            isRanked = false,
            isWinner = true,
            localSetsWon = 2,
            opponentSetsWon = 0,
            roundScores = "11-6, 11-7",
            startedAtMs = BASE_TIME_MS,
            endedAtMs = BASE_TIME_MS + 660_000L,
            stats = sampleMatchSessionStats.copy(
                totalRallyShots = 94,
                forehandCount = 46,
                backhandCount = 39,
                middleCount = 9,
                serveCount = 12,
                topspinCount = 54,
                chopCount = 22,
                flatCount = 18,
                sumRallySpeedMps = 94 * 8.6,
                maxSpeedMps = 14.9f
            )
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
        selectedMatchWinRates = todayMatches.first().localWinRates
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
