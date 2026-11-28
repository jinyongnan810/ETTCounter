package com.ettcounter.app.data.db

import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.Wing
import org.junit.Assert.assertEquals
import org.junit.Test

// Unit tests verifying MatchShotWinRateSummary aggregation across Serve, Wing, Spin, and StrokeTier.
class StatsModelsTest {

    @Test
    fun `aggregates match shot winrates across serve, wing, spin, and stroke tier`() {
        val rows = listOf(
            // Serves: 10 total, 8 decided, 6 won (75%)
            MatchShotWinRateRow(
                isServe = true,
                wing = Wing.FOREHAND.name,
                spinType = SpinType.CHOP.name,
                strokeTier = StrokeTier.PUSH_LIGHT_CHOP.name,
                totalShots = 10,
                decidedShots = 8,
                wonShots = 6
            ),
            // Rally Forehand Heavy Loop: 20 total, 20 decided, 15 won (75%)
            MatchShotWinRateRow(
                isServe = false,
                wing = Wing.FOREHAND.name,
                spinType = SpinType.TOPSPIN.name,
                strokeTier = StrokeTier.HEAVY_LOOP.name,
                totalShots = 20,
                decidedShots = 20,
                wonShots = 15
            ),
            // Rally Backhand Flat Block: 10 total, 8 decided, 2 won (25%)
            MatchShotWinRateRow(
                isServe = false,
                wing = Wing.BACKHAND.name,
                spinType = SpinType.FLAT.name,
                strokeTier = StrokeTier.FLAT_BLOCK.name,
                totalShots = 10,
                decidedShots = 8,
                wonShots = 2
            ),
            // Rally Middle Light Topspin: 4 total, 4 decided, 1 won (25%)
            MatchShotWinRateRow(
                isServe = false,
                wing = Wing.MIDDLE.name,
                spinType = SpinType.TOPSPIN.name,
                strokeTier = StrokeTier.LIGHT_TOPSPIN.name,
                totalShots = 4,
                decidedShots = 4,
                wonShots = 1
            )
        )

        val summary = MatchShotWinRateSummary.fromRows(rows)

        // Overall: 44 total, 40 decided, 24 won => 60%
        assertEquals(44, summary.totalMatchShots)
        assertEquals(40, summary.totalDecidedShots)
        assertEquals(24, summary.totalWonShots)
        assertEquals(60f, summary.overall.winRatePct, 0.01f)

        // Serve & Rally
        assertEquals(75f, summary.serve.winRatePct, 0.01f)
        assertEquals(32, summary.rally.decidedShots)
        assertEquals(18, summary.rally.wonShots)
        assertEquals(56.25f, summary.rally.winRatePct, 0.01f)

        // Wing (excludes serves!)
        assertEquals(75f, summary.byWing.getValue(Wing.FOREHAND).winRatePct, 0.01f)
        assertEquals(25f, summary.byWing.getValue(Wing.BACKHAND).winRatePct, 0.01f)
        assertEquals(25f, summary.byWing.getValue(Wing.MIDDLE).winRatePct, 0.01f)

        // Spin (excludes serves!)
        assertEquals(24, summary.bySpin.getValue(SpinType.TOPSPIN).decidedShots)
        assertEquals(16, summary.bySpin.getValue(SpinType.TOPSPIN).wonShots)
        assertEquals(0, summary.bySpin.getValue(SpinType.CHOP).decidedShots)
        assertEquals(25f, summary.bySpin.getValue(SpinType.FLAT).winRatePct, 0.01f)

        // StrokeTier (excludes serves!)
        assertEquals(75f, summary.byStrokeTier.getValue(StrokeTier.HEAVY_LOOP).winRatePct, 0.01f)
        assertEquals(25f, summary.byStrokeTier.getValue(StrokeTier.LIGHT_TOPSPIN).winRatePct, 0.01f)
        assertEquals(25f, summary.byStrokeTier.getValue(StrokeTier.FLAT_BLOCK).winRatePct, 0.01f)
        assertEquals(0f, summary.byStrokeTier.getValue(StrokeTier.FAST_DRIVE).winRatePct, 0.01f)
    }

    @Test
    fun `empty rows produce zeroed summary`() {
        val summary = MatchShotWinRateSummary.fromRows(emptyList())
        assertEquals(0, summary.totalMatchShots)
        assertEquals(0, summary.totalDecidedShots)
        assertEquals(0f, summary.overall.winRatePct, 0.01f)
    }
}
