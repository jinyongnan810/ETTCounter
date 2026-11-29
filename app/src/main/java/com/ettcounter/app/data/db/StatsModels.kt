package com.ettcounter.app.data.db

import com.ettcounter.app.model.ServeSpinTier
import com.ettcounter.app.model.ServeType
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.Wing

// Aggregated shot, speed, and spin statistics for a single time period bucket.
data class PeriodCountStats(
    // Identifier of the aggregated period (date, week, month, or ALL).
    val periodKey: String,
    // Total non-serve rally shots in this period.
    val totalRallyShots: Int,
    // Count of forehand rally shots in this period.
    val forehandCount: Int,
    // Count of backhand rally shots in this period.
    val backhandCount: Int,
    // Count of middle-zone rally shots in this period.
    val middleCount: Int,
    // Total number of serves recorded in this period.
    val serveCount: Int,
    // Count of topspin rally shots in this period.
    val topspinCount: Int,
    // Count of chop/backspin rally shots in this period.
    val chopCount: Int,
    // Count of flat rally shots in this period.
    val flatCount: Int,
    // Number of distinct multiplayer matches in this period.
    val matchCount: Int,
    // Number of distinct calendar days with shots or matches in this period.
    val activeDaysCount: Int,
    // Mean rally shot speed in meters per second.
    val avgSpeedMps: Float,
    // Peak rally shot speed in meters per second.
    val maxSpeedMps: Float,
    // Peak rally topspin rate in revolutions per second.
    val maxTopRevPerSec: Float,
    // Peak rally backspin magnitude in revolutions per second.
    val maxBackRevPerSec: Float,
    // Peak rally horizontal (sidespin) magnitude in revolutions per second.
    val maxSideRevPerSec: Float
) {
    // Percentage of rally shots struck on the forehand wing.
    val forehandPct: Float
        get() = if (totalRallyShots > 0) forehandCount * 100f / totalRallyShots else 0f

    // Percentage of rally shots struck on the backhand wing.
    val backhandPct: Float
        get() = if (totalRallyShots > 0) backhandCount * 100f / totalRallyShots else 0f

    // Percentage of rally shots struck in the middle deadzone.
    val middlePct: Float
        get() = if (totalRallyShots > 0) middleCount * 100f / totalRallyShots else 0f
}

// Query projection aggregating all free-hit practice shots (matchId IS NULL) for a single day.
data class FreePracticeSummaryRow(
    // Local calendar date key (yyyy-MM-dd).
    val localDate: String,
    // Total non-serve rally shots during free-hit practice on this day.
    val totalRallyShots: Int,
    // Number of forehand rally shots during free-hit practice.
    val forehandCount: Int,
    // Number of backhand rally shots during free-hit practice.
    val backhandCount: Int,
    // Number of middle-zone rally shots during free-hit practice.
    val middleCount: Int,
    // Number of serves during free-hit practice.
    val serveCount: Int,
    // Number of topspin rally shots during free-hit practice.
    val topspinCount: Int,
    // Number of chop rally shots during free-hit practice.
    val chopCount: Int,
    // Number of flat rally shots during free-hit practice.
    val flatCount: Int,
    // Mean rally shot speed in meters per second.
    val avgSpeedMps: Float,
    // Peak rally shot speed in meters per second.
    val maxSpeedMps: Float,
    // Peak rally topspin rate in revolutions per second.
    val maxTopRevPerSec: Float,
    // Peak rally backspin magnitude in revolutions per second.
    val maxBackRevPerSec: Float,
    // Peak rally horizontal (sidespin) magnitude in revolutions per second.
    val maxSideRevPerSec: Float
) {
    // True when at least one rally shot or serve was recorded in free-hit practice on this day.
    val hasShots: Boolean
        get() = totalRallyShots > 0 || serveCount > 0
}

// Query projection summarizing a multiplayer match along with its shot statistics.
data class MatchSummaryRow(
    // Unique match identifier.
    val matchId: String,
    // Local calendar date bucket (yyyy-MM-dd) when the match started.
    val localDate: String,
    // Opponent username for the match.
    val opponentName: String,
    // Opponent ELO rating string, if available.
    val opponentElo: String?,
    // Whether the match was ranked.
    val isRanked: Boolean,
    // Match win/loss result for the local player, or null if unfinished.
    val isWinner: Boolean?,
    // Raw JSON string containing round-by-round scores.
    val roundScoresJson: String?,
    // Match start time in epoch milliseconds.
    val startedAtMs: Long,
    // Match end time in epoch milliseconds.
    val endedAtMs: Long,
    // Total non-serve rally shots in the match.
    val totalRallyShots: Int,
    // Number of forehand rally shots in the match.
    val forehandCount: Int,
    // Number of backhand rally shots in the match.
    val backhandCount: Int,
    // Number of middle-zone rally shots in the match.
    val middleCount: Int,
    // Number of serves in the match.
    val serveCount: Int,
    // Number of topspin rally shots in the match.
    val topspinCount: Int,
    // Number of chop rally shots in the match.
    val chopCount: Int,
    // Number of flat rally shots in the match.
    val flatCount: Int,
    // Mean rally shot speed in meters per second.
    val avgSpeedMps: Float,
    // Peak rally shot speed in meters per second.
    val maxSpeedMps: Float,
    // Peak rally topspin rate in revolutions per second.
    val maxTopRevPerSec: Float,
    // Peak rally backspin magnitude in revolutions per second.
    val maxBackRevPerSec: Float,
    // Peak rally horizontal (sidespin) magnitude in revolutions per second.
    val maxSideRevPerSec: Float
)

// Raw grouped match shot counts and win totals returned by Room for winrate aggregation.
data class MatchShotWinRateRow(
    // Whether the shot was a serve (true) or a rally shot (false).
    val isServe: Boolean,
    // Spin-based ServeType enum name when isServe is true, or null for rally shots.
    val serveType: String? = null,
    // Per-axis ServeSpinTier enum name when isServe is true, or null for rally shots.
    val serveSpinTier: String? = null,
    // Classified wing name (FOREHAND, BACKHAND, or MIDDLE).
    val wing: String,
    // Classified spin type name (TOPSPIN, CHOP, or FLAT).
    val spinType: String,
    // Classified stroke tier enum name.
    val strokeTier: String,
    // Total match shots matching this grouping (excluding free practice).
    val totalShots: Int,
    // Match shots with a resolved point win/loss outcome.
    val decidedShots: Int,
    // Match shots in points won by the local player.
    val wonShots: Int
)

// Aggregated decided match point counts returned by Room for serve/receive, ace rates, and rally length buckets.
data class MatchPointSummaryRow(
    // Total decided points where the local player served.
    val serveTotalPoints: Int = 0,
    // Decided serve points won by the local player.
    val serveWonPoints: Int = 0,
    // Untouched serve aces (local serve, totalShotCount = 1, localWon = true).
    val serveAceCount: Int = 0,
    // Total decided points where the local player received the opponent's serve.
    val receiveTotalPoints: Int = 0,
    // Decided receive points won by the local player.
    val receiveWonPoints: Int = 0,
    // Untouched receive aces lost (opponent serve, totalShotCount = 1, localWon = false).
    val receiveAceCount: Int = 0,
    // Decided points ending within 3 total shots (1..3).
    val within3Total: Int = 0,
    // Points within 3 total shots won by the local player.
    val within3Won: Int = 0,
    // Decided points ending within 5 total shots (1..5).
    val within5Total: Int = 0,
    // Points within 5 total shots won by the local player.
    val within5Won: Int = 0,
    // Decided points ending in 5 to 9 total shots.
    val fiveToNineTotal: Int = 0,
    // Points of 5 to 9 total shots won by the local player.
    val fiveToNineWon: Int = 0,
    // Decided points lasting 10 or more total shots.
    val tenPlusTotal: Int = 0,
    // Points of 10 or more total shots won by the local player.
    val tenPlusWon: Int = 0
)

// Aggregated winrate metrics for a single shot category (e.g., Serve, Forehand, Topspin, Heavy Loop).
data class ShotTypeWinRate(
    // Total match shots recorded in this category.
    val totalShots: Int,
    // Match shots in this category with a decided point outcome.
    val decidedShots: Int,
    // Decided match shots in points won by the local player.
    val wonShots: Int
) {
    // Win percentage in [0, 100], or 0f when no decided shots exist.
    val winRatePct: Float
        get() = if (decidedShots > 0) wonShots * 100f / decidedShots else 0f
}

// Complete match shot winrate breakdown across Serve, Receive, Aces, Rally Length, Serve Type, Wing, Spin, and Stroke Tier.
data class MatchShotWinRateSummary(
    // Total match shots across all categories in the period.
    val totalMatchShots: Int,
    // Decided match shots across all categories in the period.
    val totalDecidedShots: Int,
    // Won match shots across all categories in the period.
    val totalWonShots: Int,
    // Winrate for serves (isServe = true).
    val serve: ShotTypeWinRate,
    // True receive-point winrate when receiving the opponent's serve (includes aces and serve faults).
    val receive: ShotTypeWinRate,
    // Winrate across all non-serve rally shots (isServe = false).
    val rally: ShotTypeWinRate,
    // Untouched serve ace rate out of decided serve points.
    val serveAce: ShotTypeWinRate,
    // Untouched opponent ace rate conceded out of decided receive points.
    val receiveAce: ShotTypeWinRate,
    // Point winrate for points ending within 3 total shots (1..3).
    val within3Shots: ShotTypeWinRate,
    // Point winrate for points ending within 5 total shots (1..5).
    val within5Shots: ShotTypeWinRate,
    // Point winrate for points ending in 5 to 9 total shots.
    val fiveToNineShots: ShotTypeWinRate,
    // Point winrate for points lasting 10 or more total shots.
    val tenPlusShots: ShotTypeWinRate,
    // Serve winrates keyed by ServeType enum.
    val byServeType: Map<ServeType, ShotTypeWinRate>,
    // Serve winrates keyed by ServeSpinTier enum.
    val byServeSpinTier: Map<ServeSpinTier, ShotTypeWinRate> = ServeSpinTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
    // Rally winrates keyed by Wing enum.
    val byWing: Map<Wing, ShotTypeWinRate>,
    // Rally winrates keyed by SpinType enum.
    val bySpin: Map<SpinType, ShotTypeWinRate>,
    // Rally winrates keyed by StrokeTier enum.
    val byStrokeTier: Map<StrokeTier, ShotTypeWinRate>
) {
    // Overall match shot winrate across serves and rally shots.
    val overall: ShotTypeWinRate
        get() = ShotTypeWinRate(totalMatchShots, totalDecidedShots, totalWonShots)

    companion object {
        val EMPTY = MatchShotWinRateSummary(
            totalMatchShots = 0,
            totalDecidedShots = 0,
            totalWonShots = 0,
            serve = ShotTypeWinRate(0, 0, 0),
            receive = ShotTypeWinRate(0, 0, 0),
            rally = ShotTypeWinRate(0, 0, 0),
            serveAce = ShotTypeWinRate(0, 0, 0),
            receiveAce = ShotTypeWinRate(0, 0, 0),
            within3Shots = ShotTypeWinRate(0, 0, 0),
            within5Shots = ShotTypeWinRate(0, 0, 0),
            fiveToNineShots = ShotTypeWinRate(0, 0, 0),
            tenPlusShots = ShotTypeWinRate(0, 0, 0),
            byServeType = ServeType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byServeSpinTier = ServeSpinTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byWing = Wing.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            bySpin = SpinType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byStrokeTier = StrokeTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) }
        )

        // Aggregates raw Room shot and point summary rows into Serve, Receive, Aces, Rally Length, ServeType, Wing, Spin, and StrokeTier winrates.
        fun fromRows(
            rows: List<MatchShotWinRateRow>,
            pointSummary: MatchPointSummaryRow? = null
        ): MatchShotWinRateSummary {
            if (rows.isEmpty() && pointSummary == null) return EMPTY
            fun List<MatchShotWinRateRow>.sumRate(): ShotTypeWinRate = ShotTypeWinRate(
                totalShots = sumOf { it.totalShots },
                decidedShots = sumOf { it.decidedShots },
                wonShots = sumOf { it.wonShots }
            )

            val serveRows = rows.filter { it.isServe }
            val rallyRows = rows.filter { !it.isServe }
            val overall = rows.sumRate()
            val p = pointSummary ?: MatchPointSummaryRow()

            return MatchShotWinRateSummary(
                totalMatchShots = overall.totalShots,
                totalDecidedShots = overall.decidedShots,
                totalWonShots = overall.wonShots,
                serve = serveRows.sumRate(),
                receive = ShotTypeWinRate(p.receiveTotalPoints, p.receiveTotalPoints, p.receiveWonPoints),
                rally = rallyRows.sumRate(),
                serveAce = ShotTypeWinRate(p.serveTotalPoints, p.serveTotalPoints, p.serveAceCount),
                receiveAce = ShotTypeWinRate(p.receiveTotalPoints, p.receiveTotalPoints, p.receiveAceCount),
                within3Shots = ShotTypeWinRate(p.within3Total, p.within3Total, p.within3Won),
                within5Shots = ShotTypeWinRate(p.within5Total, p.within5Total, p.within5Won),
                fiveToNineShots = ShotTypeWinRate(p.fiveToNineTotal, p.fiveToNineTotal, p.fiveToNineWon),
                tenPlusShots = ShotTypeWinRate(p.tenPlusTotal, p.tenPlusTotal, p.tenPlusWon),
                byServeType = ServeType.entries.associateWith { st ->
                    serveRows.filter { it.serveType == st.name }.sumRate()
                },
                byServeSpinTier = ServeSpinTier.entries.associateWith { tier ->
                    serveRows.filter { it.serveSpinTier == tier.name }.sumRate()
                },
                byWing = Wing.entries.associateWith { w ->
                    rallyRows.filter { it.wing == w.name }.sumRate()
                },
                bySpin = SpinType.entries.associateWith { s ->
                    rallyRows.filter { it.spinType == s.name }.sumRate()
                },
                byStrokeTier = StrokeTier.entries.associateWith { t ->
                    rallyRows.filter { it.strokeTier == t.name }.sumRate()
                }
            )
        }
    }
}
