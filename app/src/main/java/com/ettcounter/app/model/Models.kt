package com.ettcounter.app.model

import androidx.annotation.StringRes
import com.ettcounter.app.R

enum class DominantHand {
    RIGHT,
    LEFT
}

enum class HandPreference {
    AUTO,
    RIGHT,
    LEFT
}

enum class TableSide {
    SIDE_A,
    SIDE_B,
    SPECTATOR
}

enum class Wing {
    FOREHAND,
    BACKHAND,
    MIDDLE
}

enum class SpinType {
    TOPSPIN,
    CHOP,
    FLAT
}

enum class StrokeTier(val label: String) {
    HEAVY_LOOP("Loop / Heavy Topspin"),
    LIGHT_TOPSPIN("Light Topspin / Counter"),
    FAST_DRIVE("Fast Drive / Smash"),
    FLAT_BLOCK("Flat Block / Drop"),
    PUSH_LIGHT_CHOP("Push / Light Chop"),
    HEAVY_CHOP("Heavy Chop")
}

enum class GameState {
    NULL_STATE,
    PRE_POINT,
    POST_TOSS,
    POST_SERVICE_HIT,
    POST_SERVICE_BOUNCE,
    POST_HIT,
    POST_BOUNCE
}

enum class PeriodGranularity(@StringRes val labelRes: Int) {
    DAY(R.string.granularity_day),
    WEEK(R.string.granularity_week),
    MONTH(R.string.granularity_month),
    ALL_TIME(R.string.granularity_all_time)
}

sealed interface ServerConnectionState {
    data object Idle : ServerConnectionState
    data class Unreachable(val reason: String) : ServerConnectionState
    data object NoLogsFound : ServerConnectionState
    data class Backfilling(
        val currentFile: String,
        val fileIndex: Int,
        val totalFiles: Int
    ) : ServerConnectionState

    data class Tailing(
        val activeFileName: String,
        val tableSide: TableSide,
        val detectedHand: DominantHand?
    ) : ServerConnectionState
}

data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float
) {
    fun magnitude(): Float = kotlin.math.sqrt(x * x + y * y + z * z)
}

data class LiveSessionSnapshot(
    val isMonitoring: Boolean = false,
    val connectionState: ServerConnectionState = ServerConnectionState.Idle,
    val forehandCount: Int = 0,
    val backhandCount: Int = 0,
    val middleCount: Int = 0,
    val serveCount: Int = 0,
    val topspinCount: Int = 0,
    val chopCount: Int = 0,
    val flatCount: Int = 0,
    val currentRallyStreak: Int = 0,
    val bestRallyStreak: Int = 0,
    val currentOpponent: String? = null,
    val currentOpponentElo: String? = null,
    val lastShotWing: Wing? = null,
    val lastShotSpeedMps: Float? = null,
    val lastShotSpinRevPerSec: Float? = null,
    val lastUpdatedMs: Long = 0L
) {
    val totalRallyShots: Int get() = forehandCount + backhandCount + middleCount
}
