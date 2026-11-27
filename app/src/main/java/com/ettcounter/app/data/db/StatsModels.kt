package com.ettcounter.app.data.db

data class PeriodCountStats(
    val periodKey: String,
    val totalRallyShots: Int,
    val forehandCount: Int,
    val backhandCount: Int,
    val middleCount: Int,
    val serveCount: Int,
    val topspinCount: Int,
    val chopCount: Int,
    val flatCount: Int,
    val sessionCount: Int,
    val matchCount: Int,
    val activeDaysCount: Int,
    val avgSpeedMps: Float,
    val maxSpeedMps: Float,
    val avgTotalRevPerSec: Float,
    val maxTotalRevPerSec: Float
) {
    val forehandPct: Float
        get() = if (totalRallyShots > 0) forehandCount * 100f / totalRallyShots else 0f

    val backhandPct: Float
        get() = if (totalRallyShots > 0) backhandCount * 100f / totalRallyShots else 0f

    val middlePct: Float
        get() = if (totalRallyShots > 0) middleCount * 100f / totalRallyShots else 0f
}

data class SessionSummaryRow(
    val sessionId: String,
    val fileName: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val localDate: String,
    val localWeek: String,
    val localMonth: String,
    val localPlayerName: String?,
    val dominantHand: String,
    val bestRallyStreak: Int,
    val totalRallyShots: Int,
    val forehandCount: Int,
    val backhandCount: Int,
    val middleCount: Int,
    val serveCount: Int,
    val topspinCount: Int,
    val chopCount: Int,
    val flatCount: Int,
    val matchCount: Int,
    val avgSpeedMps: Float,
    val maxSpeedMps: Float,
    val maxTotalRevPerSec: Float
)

data class MatchSummaryRow(
    val matchId: String,
    val sessionId: String,
    val opponentName: String,
    val opponentElo: String?,
    val isRanked: Boolean,
    val isWinner: Boolean?,
    val roundScoresJson: String?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val totalRallyShots: Int,
    val forehandCount: Int,
    val backhandCount: Int,
    val middleCount: Int,
    val serveCount: Int,
    val topspinCount: Int,
    val chopCount: Int,
    val flatCount: Int,
    val avgSpeedMps: Float,
    val maxSpeedMps: Float,
    val maxTotalRevPerSec: Float
)
