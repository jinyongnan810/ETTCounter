package com.ettcounter.common.data.db

import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.SpinType
import com.ettcounter.common.model.StrokeTier
import com.ettcounter.common.model.Wing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Unit tests verifying MatchShotWinRateSummary (local & opponent POV) and SessionDistributionSummary aggregations.
class StatsModelsTest {

    @Test
    fun `aggregates match shot winrates across serve, receive, serve type, wing, spin, and stroke tier`() {
        val stats = SessionStatsEmbedded(
            totalRallyShots = 34,
            serveCount = 10,
            forehandCount = 20,
            backhandCount = 10,
            middleCount = 4,
            topspinCount = 24,
            chopCount = 0,
            flatCount = 10,
            pendulumBackspinCount = 6,
            straightTopspinServeCount = 4,
            serveHeavyCount = 6,
            serveLightCount = 4,
            heavyLoopCount = 20,
            lightTopspinCount = 4,
            flatBlockCount = 10,
            totalRallies = 18,
            within3Count = 9,
            within5Count = 12,
            sixToNineCount = 3,
            tenPlusCount = 3
        )
        val pointWins = PointWinStatsEmbedded(
            serveTotalPoints = 8,
            serveWonPoints = 6,
            serveUnreturnedCount = 2,
            serveFaultCount = 1,
            receiveTotalPoints = 10,
            receiveWonPoints = 4,
            receiveErrorCount = 3,
            receiveOpponentFaultCount = 2,
            within3Won = 6,
            within5Won = 7,
            sixToNineWon = 2,
            tenPlusWon = 1
        )
        val shotWins = ShotCategoryWinStatsEmbedded(
            serveDecidedShots = 8,
            serveWonShots = 6,
            rallyDecidedShots = 32,
            rallyWonShots = 18,
            fhDecidedShots = 20,
            fhWonShots = 15,
            midDecidedShots = 4,
            midWonShots = 1,
            bhDecidedShots = 8,
            bhWonShots = 2,
            topspinDecidedShots = 24,
            topspinWonShots = 16,
            chopDecidedShots = 0,
            chopWonShots = 0,
            flatDecidedShots = 8,
            flatWonShots = 2,
            pendulumBackspinDecidedShots = 4,
            pendulumBackspinWonShots = 3,
            straightTopspinServeDecidedShots = 4,
            straightTopspinServeWonShots = 3,
            serveHeavyDecidedShots = 4,
            serveHeavyWonShots = 3,
            serveLightDecidedShots = 4,
            serveLightWonShots = 3,
            heavyLoopDecidedShots = 20,
            heavyLoopWonShots = 15,
            lightTopspinDecidedShots = 4,
            lightTopspinWonShots = 1,
            flatBlockDecidedShots = 8,
            flatBlockWonShots = 2
        )

        val summary = MatchShotWinRateSummary.fromAggregates(stats, pointWins, shotWins)

        // Overall shot winrate vs overall point winrate (6 + 4 = 10 won of 8 + 10 = 18 decided => 55.56%)
        assertEquals(44, summary.totalMatchShots)
        assertEquals(40, summary.totalDecidedShots)
        assertEquals(24, summary.totalWonShots)
        assertEquals(60f, summary.overall.winRatePct, 0.01f)
        assertEquals(18, summary.pointOverall.decidedShots)
        assertEquals(10, summary.pointOverall.wonShots)
        assertEquals(55.56f, summary.pointOverall.winRatePct, 0.02f)

        // Serve, Receive & Rally
        assertEquals(75f, summary.serve.winRatePct, 0.01f)
        assertEquals(10, summary.receive.decidedShots)
        assertEquals(4, summary.receive.wonShots)
        assertEquals(40f, summary.receive.winRatePct, 0.01f)
        assertEquals(32, summary.rally.decidedShots)
        assertEquals(18, summary.rally.wonShots)
        assertEquals(56.25f, summary.rally.winRatePct, 0.01f)

        // Unreturned Serves, Faults & Rally Length
        assertEquals(25f, summary.serveUnreturned.winRatePct, 0.01f)
        assertEquals(1, summary.serveFault.wonShots)
        assertEquals(8, summary.serveFault.decidedShots)
        assertEquals(12.5f, summary.serveFault.winRatePct, 0.01f)
        assertEquals(30f, summary.receiveError.winRatePct, 0.01f)
        assertEquals(2, summary.receiveOpponentFault.wonShots)
        assertEquals(10, summary.receiveOpponentFault.decidedShots)
        assertEquals(20f, summary.receiveOpponentFault.winRatePct, 0.01f)
        assertEquals(66.67f, summary.within3Shots.winRatePct, 0.02f)
        assertEquals(58.33f, summary.within5Shots.winRatePct, 0.02f)
        assertEquals(66.67f, summary.sixToNineShots.winRatePct, 0.02f)
        assertEquals(33.33f, summary.tenPlusShots.winRatePct, 0.02f)

        // By Serve Type & Serve Spin Tier
        assertEquals(75f, summary.byServeType.getValue(ServeType.PENDULUM_BACKSPIN).winRatePct, 0.01f)
        assertEquals(75f, summary.byServeType.getValue(ServeType.TOPSPIN).winRatePct, 0.01f)
        assertEquals(0, summary.byServeType.getValue(ServeType.FLAT).decidedShots)
        assertEquals(75f, summary.byServeSpinTier.getValue(ServeSpinTier.HEAVY).winRatePct, 0.01f)
        assertEquals(75f, summary.byServeSpinTier.getValue(ServeSpinTier.LIGHT).winRatePct, 0.01f)
        assertEquals(0, summary.byServeSpinTier.getValue(ServeSpinTier.FLAT).decidedShots)

        // Wing, Spin, StrokeTier
        assertEquals(75f, summary.byWing.getValue(Wing.FOREHAND).winRatePct, 0.01f)
        assertEquals(25f, summary.byWing.getValue(Wing.BACKHAND).winRatePct, 0.01f)
        assertEquals(25f, summary.byWing.getValue(Wing.MIDDLE).winRatePct, 0.01f)
        assertEquals(24, summary.bySpin.getValue(SpinType.TOPSPIN).decidedShots)
        assertEquals(16, summary.bySpin.getValue(SpinType.TOPSPIN).wonShots)
        assertEquals(25f, summary.bySpin.getValue(SpinType.FLAT).winRatePct, 0.01f)
        assertEquals(75f, summary.byStrokeTier.getValue(StrokeTier.HEAVY_LOOP).winRatePct, 0.01f)
        assertEquals(25f, summary.byStrokeTier.getValue(StrokeTier.LIGHT_TOPSPIN).winRatePct, 0.01f)
        assertEquals(25f, summary.byStrokeTier.getValue(StrokeTier.FLAT_BLOCK).winRatePct, 0.01f)
        assertEquals(0f, summary.byStrokeTier.getValue(StrokeTier.FAST_DRIVE).winRatePct, 0.01f)

        // Opponent POV zero-sum point complements
        val oppStats = SessionStatsEmbedded(totalRallyShots = 20, serveCount = 10, backhandCount = 20, flatCount = 20, flatBlockCount = 20)
        val oppShotWins = ShotCategoryWinStatsEmbedded(
            serveDecidedShots = 10,
            serveWonShots = 6,
            rallyDecidedShots = 20,
            rallyWonShots = 9,
            bhDecidedShots = 20,
            bhWonShots = 9,
            flatDecidedShots = 20,
            flatWonShots = 9,
            flatBlockDecidedShots = 20,
            flatBlockWonShots = 9
        )
        val oppSummary = MatchShotWinRateSummary.fromOpponentAggregates(stats, pointWins, oppStats, oppShotWins)
        assertEquals(60f, oppSummary.serve.winRatePct, 0.01f)
        assertEquals(8, oppSummary.receive.decidedShots)
        assertEquals(2, oppSummary.receive.wonShots)
        assertEquals(25f, oppSummary.receive.winRatePct, 0.01f)
        // Opponent unreturned serves = local receive errors (3 / 10 = 30%), opponent serve faults = local receiveOpponentFaultCount (2 / 10 = 20%)
        assertEquals(30f, oppSummary.serveUnreturned.winRatePct, 0.01f)
        assertEquals(2, oppSummary.serveFault.wonShots)
        assertEquals(10, oppSummary.serveFault.decidedShots)
        assertEquals(20f, oppSummary.serveFault.winRatePct, 0.01f)
        assertEquals(25f, oppSummary.receiveError.winRatePct, 0.01f)
        assertEquals(1, oppSummary.receiveOpponentFault.wonShots)
        assertEquals(8, oppSummary.receiveOpponentFault.decidedShots)
        assertEquals(12.5f, oppSummary.receiveOpponentFault.winRatePct, 0.01f)
        // Rally length complement: 9 - 6 = 3 won within 3 shots (33.33%)
        assertEquals(33.33f, oppSummary.within3Shots.winRatePct, 0.02f)
        assertEquals(45f, oppSummary.byWing.getValue(Wing.BACKHAND).winRatePct, 0.01f)
    }

    @Test
    fun `serve summary includes whiffed serve points in serve and serveFault denominator`() {
        val stats = SessionStatsEmbedded(serveCount = 2)
        val pointWins = PointWinStatsEmbedded(
            serveTotalPoints = 3,
            serveWonPoints = 1,
            serveFaultCount = 2
        )
        val shotWins = ShotCategoryWinStatsEmbedded(
            serveDecidedShots = 2,
            serveWonShots = 1
        )

        val summary = MatchShotWinRateSummary.fromAggregates(stats, pointWins, shotWins)
        assertEquals(3, summary.serve.decidedShots)
        assertEquals(1, summary.serve.wonShots)
        assertEquals(3, summary.serveFault.decidedShots)
        assertEquals(2, summary.serveFault.wonShots)
    }

    @Test
    fun `empty aggregates produce zeroed summary and distribution`() {
        val summary = MatchShotWinRateSummary.fromAggregates(
            SessionStatsEmbedded(),
            PointWinStatsEmbedded(),
            ShotCategoryWinStatsEmbedded()
        )
        assertEquals(0, summary.totalMatchShots)
        assertEquals(0, summary.totalDecidedShots)
        assertEquals(0f, summary.overall.winRatePct, 0.01f)

        val dist = SessionDistributionSummary.fromStats(
            SessionStatsEmbedded(
                totalRallyShots = 10,
                serveCount = 4,
                forehandCount = 6,
                backhandCount = 4,
                totalRallies = 10,
                within3Count = 3,
                within5Count = 5,
                sixToNineCount = 4,
                tenPlusCount = 1
            )
        )
        assertEquals(60f, dist.byWing.getValue(Wing.FOREHAND).sharePct, 0.01f)
        assertEquals(30f, dist.within3Rallies.sharePct, 0.01f)
        assertEquals(2, dist.fourToFiveRallies.count)
        assertEquals(20f, dist.fourToFiveRallies.sharePct, 0.01f)
        assertEquals(40f, dist.sixToNineRallies.sharePct, 0.01f)
        assertEquals(10f, dist.tenPlusRallies.sharePct, 0.01f)
    }

    @Test
    fun `computeNormalizedPercentages sums to 100 and formatRatePctText shows sub-1 percent`() {
        assertEquals(listOf(34, 33, 33), computeNormalizedPercentages(listOf(1, 1, 1)))
        assertEquals(listOf(50, 50, 0), computeNormalizedPercentages(listOf(1, 1, 0)))
        assertEquals(listOf(0, 0, 0), computeNormalizedPercentages(listOf(0, 0, 0)))
        assertEquals(listOf(99, 1, 0), computeNormalizedPercentages(listOf(994, 5, 0)))

        assertEquals("—", formatRatePctText(0, 0, 0f))
        assertEquals("0%", formatRatePctText(0, 10, 0f))
        assertEquals("<1%", formatRatePctText(1, 500, 0.2f))
        assertEquals("1%", formatRatePctText(3, 500, 0.6f))
    }

    // Verifies matches with zero completed sets are marked invalid regardless of raw isWinner state.
    @Test
    fun `zero-set matches report isInvalid true on entity and summary row`() {
        val zeroSetUnfinished = MatchEntity(
            matchId = "m-invalid-null",
            localDate = "2026-12-08",
            localWeek = "2026-W50",
            localMonth = "2026-12",
            opponentName = "Opp",
            opponentElo = null,
            isRanked = true,
            isWinner = null,
            localSetsWon = 0,
            opponentSetsWon = 0,
            startedAtMs = 1000L,
            endedAtMs = 2000L
        )
        val zeroSetFlaggedWin = zeroSetUnfinished.copy(matchId = "m-invalid-win", isWinner = true)
        val validOneSetWin = zeroSetUnfinished.copy(
            matchId = "m-valid-win",
            isWinner = true,
            localSetsWon = 1,
            opponentSetsWon = 0
        )
        val validLoss = zeroSetUnfinished.copy(
            matchId = "m-valid-loss",
            isWinner = false,
            localSetsWon = 1,
            opponentSetsWon = 2
        )

        assertTrue(zeroSetUnfinished.isInvalid)
        assertTrue(MatchSummaryRow.fromEntity(zeroSetUnfinished).isInvalid)
        assertTrue(zeroSetFlaggedWin.isInvalid)
        assertTrue(MatchSummaryRow.fromEntity(zeroSetFlaggedWin).isInvalid)

        assertFalse(validOneSetWin.isInvalid)
        assertFalse(MatchSummaryRow.fromEntity(validOneSetWin).isInvalid)
        assertFalse(validLoss.isInvalid)
        assertFalse(MatchSummaryRow.fromEntity(validLoss).isInvalid)
    }

    // Verifies ball machine returns increment ballMachineCount and totalShots while keeping rally counts separate.
    @Test
    fun `ballMachineCount contributes to totalShots, avgSpeedMps, and distribution denominators`() {
        val base = SessionStatsEmbedded(
            totalRallyShots = 2,
            serveCount = 1,
            ballMachineCount = 2,
            forehandCount = 3,
            backhandCount = 1,
            topspinCount = 4,
            sumRallySpeedMps = 40.0
        )
        assertEquals(5, base.totalShots)
        assertEquals(4, base.nonServeShotCount)
        assertEquals(10.0f, base.avgSpeedMps, 0.01f)

        val dist = SessionDistributionSummary.fromStats(base)
        assertEquals(2, dist.ballMachineCount)
        assertEquals(75f, dist.byWing.getValue(Wing.FOREHAND).sharePct, 0.01f)
        assertEquals(25f, dist.byWing.getValue(Wing.BACKHAND).sharePct, 0.01f)
        assertEquals(100f, dist.bySpin.getValue(SpinType.TOPSPIN).sharePct, 0.01f)
    }
}
