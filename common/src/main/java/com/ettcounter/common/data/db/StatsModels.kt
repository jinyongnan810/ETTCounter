package com.ettcounter.common.data.db

import androidx.room.Embedded
import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.SpinType
import com.ettcounter.common.model.StrokeTier
import com.ettcounter.common.model.Wing
import kotlin.math.floor
import kotlin.math.roundToInt

// Distributes rounded integer percentages across mutually exclusive counts so non-empty shares always sum to 100.
fun computeNormalizedPercentages(counts: List<Int>): List<Int> {
    if (counts.isEmpty()) return emptyList()
    val total = counts.sum()
    if (total <= 0) return List(counts.size) { 0 }

    val exactPcts = counts.map { it.coerceAtLeast(0) * 100.0 / total }
    val floors = exactPcts.map { floor(it).toInt() }.toMutableList()
    var remainder = 100 - floors.sum()
    if (remainder > 0) {
        val rankedIndices = counts.indices
            .filter { counts[it] > 0 }
            .sortedWith(
                compareByDescending<Int> { exactPcts[it] - floors[it] }
                    .thenByDescending { counts[it] }
                    .thenBy { it }
            )
        var cursor = 0
        while (remainder > 0 && rankedIndices.isNotEmpty()) {
            val idx = rankedIndices[cursor % rankedIndices.size]
            floors[idx] += 1
            remainder -= 1
            cursor += 1
        }
    }
    return floors
}

// Formats a rate percentage, showing "<1%" for small non-zero ratios instead of a misleading "0%".
fun formatRatePctText(numerator: Int, denominator: Int, pct: Float): String {
    if (denominator <= 0) return "—"
    if (numerator <= 0) return "0%"
    if (pct < 0.5f) return "<1%"
    return "${pct.roundToInt()}%"
}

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
    // Peak topspin rate in revolutions per second (across serves and rally shots).
    val maxTopRevPerSec: Float,
    // Peak backspin magnitude in revolutions per second (across serves and rally shots).
    val maxBackRevPerSec: Float,
    // Peak horizontal (sidespin) magnitude in revolutions per second (across serves and rally shots).
    val maxSideRevPerSec: Float,
    // Number of completed matches won by the local player in this period.
    val matchWins: Int = 0,
    // Number of completed matches lost by the local player in this period.
    val matchLosses: Int = 0,
    // Total returns against a ball machine recorded in this period.
    val ballMachineCount: Int = 0
) {
    // Combined total of serves, rally shots, and ball machine returns recorded in this period.
    val totalShots: Int
        get() = serveCount + totalRallyShots + ballMachineCount

    // Combined total of non-serve strokes (rally shots + ball machine returns).
    val nonServeShotCount: Int
        get() = totalRallyShots + ballMachineCount

    // Percentage of non-serve shots struck on the forehand wing.
    val forehandPct: Float
        get() = if (nonServeShotCount > 0) forehandCount * 100f / nonServeShotCount else 0f

    // Percentage of non-serve shots struck on the backhand wing.
    val backhandPct: Float
        get() = if (nonServeShotCount > 0) backhandCount * 100f / nonServeShotCount else 0f

    // Percentage of non-serve shots struck in the middle deadzone.
    val middlePct: Float
        get() = if (nonServeShotCount > 0) middleCount * 100f / nonServeShotCount else 0f
}

// Share percentage and numerator/denominator counts for a single category (e.g., Free Practice breakdown).
data class CategoryShareStat(
    // Number of shots or rallies in this category.
    val count: Int,
    // Total shots or rallies in the parent group.
    val total: Int
) {
    // Share percentage in [0, 100], or 0f when total is zero.
    val sharePct: Float
        get() = if (total > 0) count * 100f / total else 0f
}

// Complete non-winrate category and rally-length distribution derived from SessionStatsEmbedded.
data class SessionDistributionSummary(
    val totalRallyShots: Int,
    val serveCount: Int,
    val totalRallies: Int,
    val byWing: Map<Wing, CategoryShareStat>,
    val bySpin: Map<SpinType, CategoryShareStat>,
    val byServeType: Map<ServeType, CategoryShareStat>,
    val byServeSpinTier: Map<ServeSpinTier, CategoryShareStat>,
    val byStrokeTier: Map<StrokeTier, CategoryShareStat>,
    val within3Rallies: CategoryShareStat,
    val fourToFiveRallies: CategoryShareStat,
    val within5Rallies: CategoryShareStat,
    val sixToNineRallies: CategoryShareStat,
    val tenPlusRallies: CategoryShareStat,
    val ballMachineCount: Int = 0
) {
    companion object {
        val EMPTY = fromStats(SessionStatsEmbedded())

        // Builds a SessionDistributionSummary from a SessionStatsEmbedded struct.
        fun fromStats(stats: SessionStatsEmbedded): SessionDistributionSummary {
            val rallyTotal = stats.totalRallyShots
            val nonServeTotal = stats.nonServeShotCount
            val serveTotal = stats.serveCount
            val ballMachineTotal = stats.ballMachineCount
            val ralliesTotal = stats.totalRallies
            val fourToFiveCount = (stats.within5Count - stats.within3Count).coerceAtLeast(0)
            return SessionDistributionSummary(
                totalRallyShots = rallyTotal,
                serveCount = serveTotal,
                totalRallies = ralliesTotal,
                byWing = mapOf(
                    Wing.FOREHAND to CategoryShareStat(stats.forehandCount, nonServeTotal),
                    Wing.BACKHAND to CategoryShareStat(stats.backhandCount, nonServeTotal),
                    Wing.MIDDLE to CategoryShareStat(stats.middleCount, nonServeTotal)
                ),
                bySpin = mapOf(
                    SpinType.TOPSPIN to CategoryShareStat(stats.topspinCount, nonServeTotal),
                    SpinType.CHOP to CategoryShareStat(stats.chopCount, nonServeTotal),
                    SpinType.FLAT to CategoryShareStat(stats.flatCount, nonServeTotal)
                ),
                byServeType = mapOf(
                    ServeType.PENDULUM_TOPSPIN to CategoryShareStat(stats.pendulumTopspinCount, serveTotal),
                    ServeType.PENDULUM_SIDESPIN to CategoryShareStat(stats.pendulumSidespinCount, serveTotal),
                    ServeType.PENDULUM_BACKSPIN to CategoryShareStat(stats.pendulumBackspinCount, serveTotal),
                    ServeType.REV_PENDULUM_TOPSPIN to CategoryShareStat(stats.revPendulumTopspinCount, serveTotal),
                    ServeType.REV_PENDULUM_SIDESPIN to CategoryShareStat(stats.revPendulumSidespinCount, serveTotal),
                    ServeType.REV_PENDULUM_BACKSPIN to CategoryShareStat(stats.revPendulumBackspinCount, serveTotal),
                    ServeType.TOPSPIN to CategoryShareStat(stats.straightTopspinServeCount, serveTotal),
                    ServeType.BACKSPIN to CategoryShareStat(stats.straightBackspinServeCount, serveTotal),
                    ServeType.FLAT to CategoryShareStat(stats.flatServeCount, serveTotal)
                ),
                byServeSpinTier = mapOf(
                    ServeSpinTier.HEAVY to CategoryShareStat(stats.serveHeavyCount, serveTotal),
                    ServeSpinTier.LIGHT to CategoryShareStat(stats.serveLightCount, serveTotal),
                    ServeSpinTier.FLAT to CategoryShareStat(stats.serveFlatTierCount, serveTotal)
                ),
                byStrokeTier = mapOf(
                    StrokeTier.HEAVY_LOOP to CategoryShareStat(stats.heavyLoopCount, nonServeTotal),
                    StrokeTier.LIGHT_TOPSPIN to CategoryShareStat(stats.lightTopspinCount, nonServeTotal),
                    StrokeTier.FAST_DRIVE to CategoryShareStat(stats.fastDriveCount, nonServeTotal),
                    StrokeTier.FLAT_BLOCK to CategoryShareStat(stats.flatBlockCount, nonServeTotal),
                    StrokeTier.PUSH_LIGHT_CHOP to CategoryShareStat(stats.pushLightChopCount, nonServeTotal),
                    StrokeTier.HEAVY_CHOP to CategoryShareStat(stats.heavyChopCount, nonServeTotal)
                ),
                within3Rallies = CategoryShareStat(stats.within3Count, ralliesTotal),
                fourToFiveRallies = CategoryShareStat(fourToFiveCount, ralliesTotal),
                within5Rallies = CategoryShareStat(stats.within5Count, ralliesTotal),
                sixToNineRallies = CategoryShareStat(stats.sixToNineCount, ralliesTotal),
                tenPlusRallies = CategoryShareStat(stats.tenPlusCount, ralliesTotal),
                ballMachineCount = ballMachineTotal
            )
        }
    }
}

// UI summary model representing a single calendar day's grouped free-hit practice.
data class FreePracticeSummaryRow(
    // Local calendar date key (yyyy-MM-dd).
    val localDate: String,
    // Pre-aggregated shot, speed, spin, category, and rally-length metrics.
    val stats: SessionStatsEmbedded = SessionStatsEmbedded()
) {
    val totalShots: Int get() = stats.totalShots
    val totalRallyShots: Int get() = stats.totalRallyShots
    val ballMachineCount: Int get() = stats.ballMachineCount
    val forehandCount: Int get() = stats.forehandCount
    val backhandCount: Int get() = stats.backhandCount
    val middleCount: Int get() = stats.middleCount
    val serveCount: Int get() = stats.serveCount
    val topspinCount: Int get() = stats.topspinCount
    val chopCount: Int get() = stats.chopCount
    val flatCount: Int get() = stats.flatCount
    val avgSpeedMps: Float get() = stats.avgSpeedMps
    val maxSpeedMps: Float get() = stats.maxSpeedMps
    val maxTopRevPerSec: Float get() = stats.maxTopRevPerSec
    val maxBackRevPerSec: Float get() = stats.maxBackRevPerSec
    val maxSideRevPerSec: Float get() = stats.maxSideRevPerSec
    val hasShots: Boolean get() = stats.hasShots
    val distribution: SessionDistributionSummary get() = SessionDistributionSummary.fromStats(stats)

    companion object {
        // Maps a Room FreePracticeDayEntity (or null) to a UI FreePracticeSummaryRow.
        fun fromEntity(localDate: String, entity: FreePracticeDayEntity?): FreePracticeSummaryRow {
            return FreePracticeSummaryRow(
                localDate = localDate,
                stats = entity?.stats ?: SessionStatsEmbedded()
            )
        }
    }
}

// UI summary model representing a multiplayer match along with local and opponent POV stats.
data class MatchSummaryRow(
    // Unique match identifier.
    val matchId: String,
    // Local calendar date bucket (yyyy-MM-dd) when the match started.
    val localDate: String,
    // Opponent username for the match.
    val opponentName: String,
    // Opponent ELO rating string, if available.
    val opponentElo: String?,
    // Opponent's detected dominant hand (RIGHT or LEFT), if known.
    val opponentHand: String?,
    // Whether the match was ranked.
    val isRanked: Boolean,
    // Match win/loss result for the local player, or null if unfinished.
    val isWinner: Boolean?,
    // Number of completed sets won by the local player.
    val localSetsWon: Int,
    // Number of completed sets won by the opponent.
    val opponentSetsWon: Int,
    // Normalized set-by-set score string in local-opponent order (e.g. "11-8, 11-9").
    val roundScores: String?,
    // Match start time in epoch milliseconds.
    val startedAtMs: Long,
    // Match end time in epoch milliseconds.
    val endedAtMs: Long,
    // Whether this match is marked in the user's collection.
    val isCollected: Boolean = false,
    // Whether this match is a doubles match (4 players).
    val isDoubles: Boolean = false,
    // Best-of set count reported by match snapshots, if known.
    val bestOf: Int? = null,
    // True when the match ended incomplete or forfeited before either side clinched.
    val isIncomplete: Boolean = false,
    // Per-player aggregated stats list for doubles matches (Local, Partner, Opponent 1, Opponent 2).
    val doublesPlayers: List<DoublesPlayerStats> = emptyList(),
    // Local player's aggregated shot & rally metrics.
    val stats: SessionStatsEmbedded = SessionStatsEmbedded(),
    // Opponent's aggregated shot & rally metrics.
    val opponentStats: SessionStatsEmbedded = SessionStatsEmbedded(),
    // Local player's match win-rate breakdown.
    val localWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY,
    // Opponent's match win-rate breakdown (with zero-sum point complements).
    val opponentWinRates: MatchShotWinRateSummary = MatchShotWinRateSummary.EMPTY
) {
    val totalShots: Int get() = stats.totalShots
    val totalRallyShots: Int get() = stats.totalRallyShots
    val ballMachineCount: Int get() = stats.ballMachineCount
    val forehandCount: Int get() = stats.forehandCount
    val backhandCount: Int get() = stats.backhandCount
    val middleCount: Int get() = stats.middleCount
    val serveCount: Int get() = stats.serveCount
    val topspinCount: Int get() = stats.topspinCount
    val chopCount: Int get() = stats.chopCount
    val flatCount: Int get() = stats.flatCount
    val avgSpeedMps: Float get() = stats.avgSpeedMps
    val maxSpeedMps: Float get() = stats.maxSpeedMps
    val maxTopRevPerSec: Float get() = stats.maxTopRevPerSec
    val maxBackRevPerSec: Float get() = stats.maxBackRevPerSec
    val maxSideRevPerSec: Float get() = stats.maxSideRevPerSec
    // True when zero sets were completed or the match ended incomplete/forfeited.
    val isInvalid: Boolean get() = isIncomplete || (localSetsWon == 0 && opponentSetsWon == 0)

    companion object {
        // Maps a persisted MatchEntity into a UI-ready MatchSummaryRow for both Local and Opponent POVs.
        fun fromEntity(entity: MatchEntity): MatchSummaryRow = MatchSummaryRow(
            matchId = entity.matchId,
            localDate = entity.localDate,
            opponentName = entity.opponentName,
            opponentElo = entity.opponentElo,
            opponentHand = entity.opponentHand,
            isRanked = entity.isRanked,
            isWinner = entity.isWinner,
            localSetsWon = entity.localSetsWon,
            opponentSetsWon = entity.opponentSetsWon,
            roundScores = entity.roundScores,
            startedAtMs = entity.startedAtMs,
            endedAtMs = entity.endedAtMs,
            isCollected = entity.isCollected,
            isDoubles = entity.isDoubles,
            bestOf = entity.bestOf,
            isIncomplete = entity.isIncomplete,
            doublesPlayers = entity.doublesPlayers,
            stats = entity.stats,
            opponentStats = entity.opponentStats,
            localWinRates = MatchShotWinRateSummary.fromAggregates(
                stats = entity.stats,
                pointWins = entity.pointWins,
                shotWins = entity.shotWins
            ),
            opponentWinRates = MatchShotWinRateSummary.fromOpponentAggregates(
                matchStats = entity.stats,
                matchPointWins = entity.pointWins,
                opponentStats = entity.opponentStats,
                opponentShotWins = entity.opponentShotWins
            )
        )
    }
}

// Room query projection summing pre-aggregated match stats and win-rate columns across a period.
data class MatchPeriodWinRateProjection(
    @Embedded val stats: SessionStatsEmbedded = SessionStatsEmbedded(),
    @Embedded val pointWins: PointWinStatsEmbedded = PointWinStatsEmbedded(),
    @Embedded val shotWins: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded()
) {
    // Converts the Room period rollup into a MatchShotWinRateSummary.
    fun toSummary(): MatchShotWinRateSummary = MatchShotWinRateSummary.fromAggregates(
        stats = stats,
        pointWins = pointWins,
        shotWins = shotWins
    )
}

// Parser-to-DAO delta payload for creating or incrementally updating a MatchEntity.
data class MatchBatchUpdate(
    val matchId: String,
    val localDate: String,
    val localWeek: String,
    val localMonth: String,
    val opponentName: String,
    val opponentElo: String? = null,
    val opponentHand: String? = null,
    val isRanked: Boolean? = null,
    val isWinner: Boolean? = null,
    val localSetsWon: Int = 0,
    val opponentSetsWon: Int = 0,
    val roundScores: String? = null,
    val hasSnapshotRoundScores: Boolean = false,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val isDoubles: Boolean = false,
    val bestOf: Int? = null,
    val isIncomplete: Boolean = false,
    val doublesPlayersDelta: List<DoublesPlayerStats> = emptyList(),
    val statsDelta: SessionStatsEmbedded = SessionStatsEmbedded(),
    val pointWinsDelta: PointWinStatsEmbedded = PointWinStatsEmbedded(),
    val shotWinsDelta: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded(),
    val opponentStatsDelta: SessionStatsEmbedded = SessionStatsEmbedded(),
    val opponentShotWinsDelta: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded()
)

// Aggregated winrate metrics for a single shot category (e.g., Serve, Forehand, Topspin, Heavy Loop).
data class ShotTypeWinRate(
    // Total match shots recorded in this category.
    val totalShots: Int,
    // Match shots in this category with a decided point outcome.
    val decidedShots: Int,
    // Decided match shots in points won by the player.
    val wonShots: Int
) {
    // Win percentage in [0, 100], or 0f when no decided shots exist.
    val winRatePct: Float
        get() = if (decidedShots > 0) wonShots * 100f / decidedShots else 0f
}

// Complete match shot winrate breakdown across Serve, Receive, Rally Length, Serve Type, Wing, Spin, and Stroke Tier.
data class MatchShotWinRateSummary(
    // Total match shots across all categories in the period.
    val totalMatchShots: Int,
    // Decided match shots across all categories in the period.
    val totalDecidedShots: Int,
    // Won match shots across all categories in the period.
    val totalWonShots: Int,
    // Winrate for serves.
    val serve: ShotTypeWinRate,
    // True receive-point winrate when receiving the server's serve (includes failed receives and opponent serve faults).
    val receive: ShotTypeWinRate,
    // Winrate across all non-serve rally shots.
    val rally: ShotTypeWinRate,
    // Unreturned serve rate (untouched aces + failed opponent receives) out of decided serve points.
    val serveUnreturned: ShotTypeWinRate,
    // Serve fault/miss rate out of decided serve points.
    val serveFault: ShotTypeWinRate,
    // Failed receive rate conceded (untouched + touched-and-missed) out of decided receive points.
    val receiveError: ShotTypeWinRate,
    // Opponent serve fault/miss rate out of decided receive points.
    val receiveOpponentFault: ShotTypeWinRate,
    // Point winrate for points ending within 3 total shots (1..3).
    val within3Shots: ShotTypeWinRate,
    // Point winrate for points ending within 5 total shots (1..5).
    val within5Shots: ShotTypeWinRate,
    // Point winrate for points ending in 6 to 9 total shots.
    val sixToNineShots: ShotTypeWinRate,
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

    // Overall point winrate across all serve and receive points.
    val pointOverall: ShotTypeWinRate
        get() {
            val decidedPts = serve.decidedShots + receive.decidedShots
            val wonPts = serve.wonShots + receive.wonShots
            return if (decidedPts > 0) {
                ShotTypeWinRate(serve.totalShots + receive.totalShots, decidedPts, wonPts)
            } else {
                overall
            }
        }

    companion object {
        val EMPTY = MatchShotWinRateSummary(
            totalMatchShots = 0,
            totalDecidedShots = 0,
            totalWonShots = 0,
            serve = ShotTypeWinRate(0, 0, 0),
            receive = ShotTypeWinRate(0, 0, 0),
            rally = ShotTypeWinRate(0, 0, 0),
            serveUnreturned = ShotTypeWinRate(0, 0, 0),
            serveFault = ShotTypeWinRate(0, 0, 0),
            receiveError = ShotTypeWinRate(0, 0, 0),
            receiveOpponentFault = ShotTypeWinRate(0, 0, 0),
            within3Shots = ShotTypeWinRate(0, 0, 0),
            within5Shots = ShotTypeWinRate(0, 0, 0),
            sixToNineShots = ShotTypeWinRate(0, 0, 0),
            tenPlusShots = ShotTypeWinRate(0, 0, 0),
            byServeType = ServeType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byServeSpinTier = ServeSpinTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byWing = Wing.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            bySpin = SpinType.entries.associateWith { ShotTypeWinRate(0, 0, 0) },
            byStrokeTier = StrokeTier.entries.associateWith { ShotTypeWinRate(0, 0, 0) }
        )

        // Builds a MatchShotWinRateSummary from pre-aggregated local stats, point wins, and shot category wins.
        fun fromAggregates(
            stats: SessionStatsEmbedded,
            pointWins: PointWinStatsEmbedded,
            shotWins: ShotCategoryWinStatsEmbedded
        ): MatchShotWinRateSummary {
            val totalShots = stats.serveCount + stats.totalRallyShots
            val totalDecided = shotWins.serveDecidedShots + shotWins.rallyDecidedShots
            val totalWon = shotWins.serveWonShots + shotWins.rallyWonShots
            if (totalShots == 0 && totalDecided == 0 && pointWins.serveTotalPoints == 0 && pointWins.receiveTotalPoints == 0) {
                return EMPTY
            }
            val serveDecided = maxOf(shotWins.serveDecidedShots, pointWins.serveTotalPoints)
            val serveTotal = maxOf(stats.serveCount, serveDecided)
            val serveWon = if (pointWins.serveTotalPoints >= shotWins.serveDecidedShots && pointWins.serveTotalPoints > 0) {
                pointWins.serveWonPoints
            } else {
                shotWins.serveWonShots
            }
            return buildSummary(
                totalMatchShots = totalShots,
                totalDecidedShots = totalDecided,
                totalWonShots = totalWon,
                stats = stats,
                shotWins = shotWins,
                serve = ShotTypeWinRate(serveTotal, serveDecided, serveWon),
                receive = ShotTypeWinRate(pointWins.receiveTotalPoints, pointWins.receiveTotalPoints, pointWins.receiveWonPoints),
                serveUnreturned = ShotTypeWinRate(pointWins.serveTotalPoints, pointWins.serveTotalPoints, pointWins.serveUnreturnedCount),
                serveFault = ShotTypeWinRate(pointWins.serveTotalPoints, pointWins.serveTotalPoints, pointWins.serveFaultCount),
                receiveError = ShotTypeWinRate(pointWins.receiveTotalPoints, pointWins.receiveTotalPoints, pointWins.receiveErrorCount),
                receiveOpponentFault = ShotTypeWinRate(pointWins.receiveTotalPoints, pointWins.receiveTotalPoints, pointWins.receiveOpponentFaultCount),
                within3 = ShotTypeWinRate(stats.within3Count, stats.within3Count, pointWins.within3Won),
                within5 = ShotTypeWinRate(stats.within5Count, stats.within5Count, pointWins.within5Won),
                sixToNine = ShotTypeWinRate(stats.sixToNineCount, stats.sixToNineCount, pointWins.sixToNineWon),
                tenPlus = ShotTypeWinRate(stats.tenPlusCount, stats.tenPlusCount, pointWins.tenPlusWon)
            )
        }

        // Builds a MatchShotWinRateSummary for the opponent POV using zero-sum complements of match point stats.
        fun fromOpponentAggregates(
            matchStats: SessionStatsEmbedded,
            matchPointWins: PointWinStatsEmbedded,
            opponentStats: SessionStatsEmbedded,
            opponentShotWins: ShotCategoryWinStatsEmbedded
        ): MatchShotWinRateSummary {
            val totalShots = opponentStats.serveCount + opponentStats.totalRallyShots
            val totalDecided = opponentShotWins.serveDecidedShots + opponentShotWins.rallyDecidedShots
            val totalWon = opponentShotWins.serveWonShots + opponentShotWins.rallyWonShots
            if (totalShots == 0 && totalDecided == 0 && matchPointWins.serveTotalPoints == 0 && matchPointWins.receiveTotalPoints == 0) {
                return EMPTY
            }
            val oppServeTotal = matchPointWins.receiveTotalPoints
            val oppServeWon = (oppServeTotal - matchPointWins.receiveWonPoints).coerceAtLeast(0)
            val oppServeUnreturned = matchPointWins.receiveErrorCount
            val oppServeFault = matchPointWins.receiveOpponentFaultCount
            val oppServeDecided = maxOf(opponentShotWins.serveDecidedShots, oppServeTotal)
            val oppServeTotalShots = maxOf(opponentStats.serveCount, oppServeDecided)
            val oppServeWonShots = if (oppServeTotal >= opponentShotWins.serveDecidedShots && oppServeTotal > 0) {
                oppServeWon
            } else {
                opponentShotWins.serveWonShots
            }
            val oppReceiveTotal = matchPointWins.serveTotalPoints
            val oppReceiveWon = (oppReceiveTotal - matchPointWins.serveWonPoints).coerceAtLeast(0)
            val oppReceiveError = matchPointWins.serveUnreturnedCount
            val oppReceiveOpponentFault = matchPointWins.serveFaultCount

            return buildSummary(
                totalMatchShots = totalShots,
                totalDecidedShots = totalDecided,
                totalWonShots = totalWon,
                stats = opponentStats,
                shotWins = opponentShotWins,
                serve = ShotTypeWinRate(oppServeTotalShots, oppServeDecided, oppServeWonShots),
                receive = ShotTypeWinRate(oppReceiveTotal, oppReceiveTotal, oppReceiveWon),
                serveUnreturned = ShotTypeWinRate(oppServeTotal, oppServeTotal, oppServeUnreturned),
                serveFault = ShotTypeWinRate(oppServeTotal, oppServeTotal, oppServeFault),
                receiveError = ShotTypeWinRate(oppReceiveTotal, oppReceiveTotal, oppReceiveError),
                receiveOpponentFault = ShotTypeWinRate(oppReceiveTotal, oppReceiveTotal, oppReceiveOpponentFault),
                within3 = ShotTypeWinRate(matchStats.within3Count, matchStats.within3Count, (matchStats.within3Count - matchPointWins.within3Won).coerceAtLeast(0)),
                within5 = ShotTypeWinRate(matchStats.within5Count, matchStats.within5Count, (matchStats.within5Count - matchPointWins.within5Won).coerceAtLeast(0)),
                sixToNine = ShotTypeWinRate(matchStats.sixToNineCount, matchStats.sixToNineCount, (matchStats.sixToNineCount - matchPointWins.sixToNineWon).coerceAtLeast(0)),
                tenPlus = ShotTypeWinRate(matchStats.tenPlusCount, matchStats.tenPlusCount, (matchStats.tenPlusCount - matchPointWins.tenPlusWon).coerceAtLeast(0))
            )
        }

        private fun buildSummary(
            totalMatchShots: Int,
            totalDecidedShots: Int,
            totalWonShots: Int,
            stats: SessionStatsEmbedded,
            shotWins: ShotCategoryWinStatsEmbedded,
            serve: ShotTypeWinRate,
            receive: ShotTypeWinRate,
            serveUnreturned: ShotTypeWinRate,
            serveFault: ShotTypeWinRate,
            receiveError: ShotTypeWinRate,
            receiveOpponentFault: ShotTypeWinRate,
            within3: ShotTypeWinRate,
            within5: ShotTypeWinRate,
            sixToNine: ShotTypeWinRate,
            tenPlus: ShotTypeWinRate
        ): MatchShotWinRateSummary = MatchShotWinRateSummary(
            totalMatchShots = totalMatchShots,
            totalDecidedShots = totalDecidedShots,
            totalWonShots = totalWonShots,
            serve = serve,
            receive = receive,
            rally = ShotTypeWinRate(stats.totalRallyShots, shotWins.rallyDecidedShots, shotWins.rallyWonShots),
            serveUnreturned = serveUnreturned,
            serveFault = serveFault,
            receiveError = receiveError,
            receiveOpponentFault = receiveOpponentFault,
            within3Shots = within3,
            within5Shots = within5,
            sixToNineShots = sixToNine,
            tenPlusShots = tenPlus,
            byServeType = mapOf(
                ServeType.PENDULUM_TOPSPIN to ShotTypeWinRate(stats.pendulumTopspinCount, shotWins.pendulumTopspinDecidedShots, shotWins.pendulumTopspinWonShots),
                ServeType.PENDULUM_SIDESPIN to ShotTypeWinRate(stats.pendulumSidespinCount, shotWins.pendulumSidespinDecidedShots, shotWins.pendulumSidespinWonShots),
                ServeType.PENDULUM_BACKSPIN to ShotTypeWinRate(stats.pendulumBackspinCount, shotWins.pendulumBackspinDecidedShots, shotWins.pendulumBackspinWonShots),
                ServeType.REV_PENDULUM_TOPSPIN to ShotTypeWinRate(stats.revPendulumTopspinCount, shotWins.revPendulumTopspinDecidedShots, shotWins.revPendulumTopspinWonShots),
                ServeType.REV_PENDULUM_SIDESPIN to ShotTypeWinRate(stats.revPendulumSidespinCount, shotWins.revPendulumSidespinDecidedShots, shotWins.revPendulumSidespinWonShots),
                ServeType.REV_PENDULUM_BACKSPIN to ShotTypeWinRate(stats.revPendulumBackspinCount, shotWins.revPendulumBackspinDecidedShots, shotWins.revPendulumBackspinWonShots),
                ServeType.TOPSPIN to ShotTypeWinRate(stats.straightTopspinServeCount, shotWins.straightTopspinServeDecidedShots, shotWins.straightTopspinServeWonShots),
                ServeType.BACKSPIN to ShotTypeWinRate(stats.straightBackspinServeCount, shotWins.straightBackspinServeDecidedShots, shotWins.straightBackspinServeWonShots),
                ServeType.FLAT to ShotTypeWinRate(stats.flatServeCount, shotWins.flatServeDecidedShots, shotWins.flatServeWonShots)
            ),
            byServeSpinTier = mapOf(
                ServeSpinTier.HEAVY to ShotTypeWinRate(stats.serveHeavyCount, shotWins.serveHeavyDecidedShots, shotWins.serveHeavyWonShots),
                ServeSpinTier.LIGHT to ShotTypeWinRate(stats.serveLightCount, shotWins.serveLightDecidedShots, shotWins.serveLightWonShots),
                ServeSpinTier.FLAT to ShotTypeWinRate(stats.serveFlatTierCount, shotWins.serveFlatTierDecidedShots, shotWins.serveFlatTierWonShots)
            ),
            byWing = mapOf(
                Wing.FOREHAND to ShotTypeWinRate(stats.forehandCount, shotWins.fhDecidedShots, shotWins.fhWonShots),
                Wing.BACKHAND to ShotTypeWinRate(stats.backhandCount, shotWins.bhDecidedShots, shotWins.bhWonShots),
                Wing.MIDDLE to ShotTypeWinRate(stats.middleCount, shotWins.midDecidedShots, shotWins.midWonShots)
            ),
            bySpin = mapOf(
                SpinType.TOPSPIN to ShotTypeWinRate(stats.topspinCount, shotWins.topspinDecidedShots, shotWins.topspinWonShots),
                SpinType.CHOP to ShotTypeWinRate(stats.chopCount, shotWins.chopDecidedShots, shotWins.chopWonShots),
                SpinType.FLAT to ShotTypeWinRate(stats.flatCount, shotWins.flatDecidedShots, shotWins.flatWonShots)
            ),
            byStrokeTier = mapOf(
                StrokeTier.HEAVY_LOOP to ShotTypeWinRate(stats.heavyLoopCount, shotWins.heavyLoopDecidedShots, shotWins.heavyLoopWonShots),
                StrokeTier.LIGHT_TOPSPIN to ShotTypeWinRate(stats.lightTopspinCount, shotWins.lightTopspinDecidedShots, shotWins.lightTopspinWonShots),
                StrokeTier.FAST_DRIVE to ShotTypeWinRate(stats.fastDriveCount, shotWins.fastDriveDecidedShots, shotWins.fastDriveWonShots),
                StrokeTier.FLAT_BLOCK to ShotTypeWinRate(stats.flatBlockCount, shotWins.flatBlockDecidedShots, shotWins.flatBlockWonShots),
                StrokeTier.PUSH_LIGHT_CHOP to ShotTypeWinRate(stats.pushLightChopCount, shotWins.pushLightChopDecidedShots, shotWins.pushLightChopWonShots),
                StrokeTier.HEAVY_CHOP to ShotTypeWinRate(stats.heavyChopCount, shotWins.heavyChopDecidedShots, shotWins.heavyChopWonShots)
            )
        )
    }
}
