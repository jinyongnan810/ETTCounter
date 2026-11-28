package com.ettcounter.app.model

import androidx.annotation.StringRes
import com.ettcounter.app.R

// Detected playing hand of the local user.
enum class DominantHand {
    // Right-handed player.
    RIGHT,
    // Left-handed player.
    LEFT
}

// User preference for determining dominant hand during stroke classification.
enum class HandPreference {
    // Automatically use the hand detected from game logs.
    AUTO,
    // Force right-handed wing classification.
    RIGHT,
    // Force left-handed wing classification.
    LEFT
}

// Side of the virtual table occupied by the local player.
enum class TableSide {
    // Player positioned on Table Side A (negative Z).
    SIDE_A,
    // Player positioned on Table Side B (positive Z).
    SIDE_B,
    // Player is spectating or side is unknown.
    SPECTATOR
}

// Lateral side of the body from which a shot was struck.
enum class Wing {
    // Shot struck on the player's forehand side.
    FOREHAND,
    // Shot struck on the player's backhand side.
    BACKHAND,
    // Shot struck within the center deadzone between wings.
    MIDDLE
}

// Primary spin direction imparted on the ball.
enum class SpinType {
    // Forward topspin rotation above the spin threshold.
    TOPSPIN,
    // Backspin/chop rotation below the negative spin threshold.
    CHOP,
    // Minimal topspin or backspin rotation.
    FLAT
}

// Detailed stroke classification combining spin magnitude and ball speed.
enum class StrokeTier(
    // Human-readable display label for the stroke tier.
    val label: String
) {
    // High-RPM topspin loop stroke.
    HEAVY_LOOP("Loop / Heavy Topspin"),
    // Moderate-RPM topspin counter or drive.
    LIGHT_TOPSPIN("Light Topspin / Counter"),
    // High-speed flat drive or smash.
    FAST_DRIVE("Fast Drive / Smash"),
    // Low-speed flat block or drop shot.
    FLAT_BLOCK("Flat Block / Drop"),
    // Moderate backspin push or light chop.
    PUSH_LIGHT_CHOP("Push / Light Chop"),
    // High-RPM backspin heavy chop.
    HEAVY_CHOP("Heavy Chop")
}

// Rally state machine phases parsed from ETT GameLogic logs.
enum class GameState {
    // Initial or unrecognized game state.
    NULL_STATE,
    // Before a point begins.
    PRE_POINT,
    // Ball has been tossed for a serve.
    POST_TOSS,
    // Ball has been tossed under strict serve height checking before contact.
    POTENTIAL_STRICT_FAULT_HEIGHT,
    // Server has struck the ball on a serve.
    POST_SERVICE_HIT,
    // Served ball has bounced on the table.
    POST_SERVICE_BOUNCE,
    // Ball has been struck during a rally.
    POST_HIT,
    // Rally ball has bounced on the table.
    POST_BOUNCE
}

// Time aggregation levels available in the history view.
enum class PeriodGranularity(
    // String resource ID for the granularity label.
    @StringRes val labelRes: Int
) {
    // Group statistics by local calendar day.
    DAY(R.string.granularity_day),
    // Group statistics by ISO week.
    WEEK(R.string.granularity_week),
    // Group statistics by calendar month.
    MONTH(R.string.granularity_month),
    // Aggregate all recorded data together.
    ALL_TIME(R.string.granularity_all_time)
}

// Represents the current status of log polling from the ETT HTTP server.
sealed interface ServerConnectionState {
    // Background monitoring is paused or not started.
    data object Idle : ServerConnectionState
    // HTTP server could not be reached or returned an error.
    data class Unreachable(
        // Error message or HTTP status explaining why the server is unreachable.
        val reason: String
    ) : ServerConnectionState
    // Server responded but no ETT log files were present.
    data object NoLogsFound : ServerConnectionState
    // Catching up on historical log files before tailing the active log.
    data class Backfilling(
        // Name of the log file currently being ingested.
        val currentFile: String,
        // 1-based index of the file currently being processed.
        val fileIndex: Int,
        // Total number of log files discovered on the server.
        val totalFiles: Int
    ) : ServerConnectionState

    // Actively tailing the latest log file for live shot events.
    data class Tailing(
        // Name of the latest log file being tailed.
        val activeFileName: String,
        // Current table side occupied by the player.
        val tableSide: TableSide,
        // Detected dominant hand of the player, if known.
        val detectedHand: DominantHand?
    ) : ServerConnectionState
}

// Three-dimensional vector used for ball position, velocity, and rotation rate.
data class Vec3(
    // X-axis component.
    val x: Float,
    // Y-axis component.
    val y: Float,
    // Z-axis component.
    val z: Float
) {
    // Computes the Euclidean magnitude of the vector.
    fun magnitude(): Float = kotlin.math.sqrt(x * x + y * y + z * z)
}

// In-memory state of the active live monitoring session displayed on the Live tab.
data class LiveSessionSnapshot(
    // Whether the foreground monitoring service is currently polling.
    val isMonitoring: Boolean = false,
    // Current connection and ingestion status of the log server.
    val connectionState: ServerConnectionState = ServerConnectionState.Idle,
    // Number of forehand rally shots counted in the current live session.
    val forehandCount: Int = 0,
    // Number of backhand rally shots counted in the current live session.
    val backhandCount: Int = 0,
    // Number of middle-zone rally shots counted in the current live session.
    val middleCount: Int = 0,
    // Number of serves counted in the current live session.
    val serveCount: Int = 0,
    // Number of topspin rally shots counted in the current live session.
    val topspinCount: Int = 0,
    // Number of chop/push rally shots counted in the current live session.
    val chopCount: Int = 0,
    // Number of flat rally shots counted in the current live session.
    val flatCount: Int = 0,
    // Number of consecutive hits in the ongoing rally.
    val currentRallyStreak: Int = 0,
    // Longest rally streak achieved in the current live session.
    val bestRallyStreak: Int = 0,
    // Username of the opponent in the active match, if any.
    val currentOpponent: String? = null,
    // ELO rating string of the opponent in the active match, if known.
    val currentOpponentElo: String? = null,
    // Wing of the most recently recorded shot.
    val lastShotWing: Wing? = null,
    // Speed in meters per second of the most recently recorded shot.
    val lastShotSpeedMps: Float? = null,
    // Total spin in revolutions per second of the most recently recorded shot.
    val lastShotSpinRevPerSec: Float? = null,
    // Epoch millisecond timestamp when this snapshot was last updated.
    val lastUpdatedMs: Long = 0L
) {
    // Total rally shots across forehand, backhand, and middle wings.
    val totalRallyShots: Int get() = forehandCount + backhandCount + middleCount
}
