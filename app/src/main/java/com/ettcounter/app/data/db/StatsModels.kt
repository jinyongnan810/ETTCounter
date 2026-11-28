package com.ettcounter.app.data.db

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
    // Mean rally shot spin rate in revolutions per second.
    val avgTotalRevPerSec: Float,
    // Peak rally shot spin rate in revolutions per second.
    val maxTotalRevPerSec: Float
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
    // Mean rally shot spin rate in revolutions per second.
    val avgTotalRevPerSec: Float,
    // Peak rally shot spin rate in revolutions per second.
    val maxTotalRevPerSec: Float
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
    // Mean rally shot spin rate in revolutions per second.
    val avgTotalRevPerSec: Float,
    // Peak rally shot spin rate in revolutions per second.
    val maxTotalRevPerSec: Float
)

// Raw grouped match shot counts and win totals returned by Room for winrate aggregation.
data class MatchShotWinRateRow(
    // Whether the shot was a serve (true) or a rally shot (false).
    val isServe: Boolean,
    // Spin-based ServeType enum name when isServe is true, or null for rally shots.
    val serveType: String? = null,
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

// Raw grouped decided match point counts returned by Room for serve and receive point winrates.
data class MatchPointWinRateRow(
    // True when the local player served the point; false when receiving the opponent's serve.
    val isLocalServe: Boolean,
    // Total decided points matching this serve/receive role.
    val totalPoints: Int,
    // Decided points won by the local player.
    val wonPoints: Int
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

// Complete match shot winrate breakdown across Serve, Receive, Serve Type, Wing, Spin, and Stroke Tier (free practice excluded).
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
    // Serve winrates keyed by ServeType enum.
    val byServeType: Map<ServeType, ShotTypeWinRate>,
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
            byServeType = ServeType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byWing = Wing.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            bySpin = SpinType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byStrokeTier = StrokeTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) }
        )

        // Aggregates raw Room shot and point rows into Serve, Receive, ServeType, Rally, Wing, Spin, and StrokeTier winrates.
        fun fromRows(
            rows: List<MatchShotWinRateRow>,
            pointRows: List<MatchPointWinRateRow> = emptyList()
        ): MatchShotWinRateSummary {
            if (rows.isEmpty() && pointRows.isEmpty()) return EMPTY
            fun List<MatchShotWinRateRow>.sumRate(): ShotTypeWinRate = ShotTypeWinRate(
                totalShots = sumOf { it.totalShots },
                decidedShots = sumOf { it.decidedShots },
                wonShots = sumOf { it.wonShots }
            )

            val serveRows = rows.filter { it.isServe }
            val rallyRows = rows.filter { !it.isServe }
            val overall = rows.sumRate()
            val receiveRows = pointRows.filter { !it.isLocalServe }
            val receiveTotal = receiveRows.sumOf { it.totalPoints }
            val receiveWon = receiveRows.sumOf { it.wonPoints }

            return MatchShotWinRateSummary(
                totalMatchShots = overall.totalShots,
                totalDecidedShots = overall.decidedShots,
                totalWonShots = overall.wonShots,
                serve = serveRows.sumRate(),
                receive = ShotTypeWinRate(
                    totalShots = receiveTotal,
                    decidedShots = receiveTotal,
                    wonShots = receiveWon
                ),
                rally = rallyRows.sumRate(),
                byServeType = ServeType.entries.associateWith { st ->
                    serveRows.filter { it.serveType == st.name }.sumRate()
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
