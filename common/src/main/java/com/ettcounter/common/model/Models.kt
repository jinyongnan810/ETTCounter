package com.ettcounter.common.model

import androidx.annotation.StringRes
import com.ettcounter.common.R

// Detected playing hand of the local user.
enum class DominantHand {
    // Right-handed player.
    RIGHT,
    // Left-handed player.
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
enum class Wing(
    // Localized tooltip description explaining how this wing is classified.
    @StringRes val tooltipRes: Int
) {
    // Shot struck on the player's forehand side.
    FOREHAND(R.string.tooltip_wing_forehand),
    // Shot struck on the player's backhand side.
    BACKHAND(R.string.tooltip_wing_backhand),
    // Shot struck within the center deadzone between wings.
    MIDDLE(R.string.tooltip_wing_middle)
}

// Primary spin direction imparted on the ball.
enum class SpinType(
    // Localized tooltip description explaining the spin threshold for this category.
    @StringRes val tooltipRes: Int
) {
    // Forward topspin rotation above the spin threshold.
    TOPSPIN(R.string.tooltip_spin_topspin),
    // Backspin/chop rotation below the negative spin threshold.
    CHOP(R.string.tooltip_spin_chop),
    // Minimal topspin or backspin rotation.
    FLAT(R.string.tooltip_spin_flat)
}

// Serve spin classification combining vertical topspin/backspin and Pendulum vs. Reverse Pendulum sidespin axes.
enum class ServeType(
    // Localized display label for the serve category.
    @StringRes val labelRes: Int,
    // Localized tooltip description explaining the spin thresholds for this serve type.
    @StringRes val tooltipRes: Int
) {
    // Pendulum-direction sidespin combined with forward topspin.
    PENDULUM_TOPSPIN(R.string.serve_type_pendulum_topspin, R.string.tooltip_serve_type_pendulum_topspin),
    // Pure or dominant Pendulum-direction sidespin with minimal vertical spin.
    PENDULUM_SIDESPIN(R.string.serve_type_pendulum_sidespin, R.string.tooltip_serve_type_pendulum_sidespin),
    // Pendulum-direction sidespin combined with backspin.
    PENDULUM_BACKSPIN(R.string.serve_type_pendulum_backspin, R.string.tooltip_serve_type_pendulum_backspin),
    // Reverse-Pendulum-direction sidespin combined with forward topspin.
    REV_PENDULUM_TOPSPIN(R.string.serve_type_rev_pendulum_topspin, R.string.tooltip_serve_type_rev_pendulum_topspin),
    // Pure or dominant Reverse-Pendulum-direction sidespin with minimal vertical spin.
    REV_PENDULUM_SIDESPIN(R.string.serve_type_rev_pendulum_sidespin, R.string.tooltip_serve_type_rev_pendulum_sidespin),
    // Reverse-Pendulum-direction sidespin combined with backspin.
    REV_PENDULUM_BACKSPIN(R.string.serve_type_rev_pendulum_backspin, R.string.tooltip_serve_type_rev_pendulum_backspin),
    // Pure or dominant forward topspin serve with minimal sidespin.
    TOPSPIN(R.string.serve_type_topspin, R.string.tooltip_serve_type_topspin),
    // Pure or dominant backspin (underspin) serve with minimal sidespin.
    BACKSPIN(R.string.serve_type_backspin, R.string.tooltip_serve_type_backspin),
    // Low-spin flat or float (no-spin) serve.
    FLAT(R.string.serve_type_flat, R.string.tooltip_serve_type_flat);

    companion object {
        // Symmetric 20 rev/s (1,200 RPM) threshold separating active serve spin from flat/float axes.
        const val SPIN_THRESHOLD_REV_PER_SEC = 20.0f
        // Per-axis 40 rev/s (2,400 RPM) threshold separating heavy serve spin from light/medium spin.
        const val HEAVY_SPIN_THRESHOLD_REV_PER_SEC = 40.0f

        // Classifies a serve from its flight-aligned topspin/backspin and handedness-normalized sidespin rates.
        fun classify(topRevPerSec: Float, sideRevPerSec: Float): ServeType {
            val isPendulum = sideRevPerSec >= SPIN_THRESHOLD_REV_PER_SEC
            val isRevPendulum = sideRevPerSec <= -SPIN_THRESHOLD_REV_PER_SEC
            val isTopspin = topRevPerSec >= SPIN_THRESHOLD_REV_PER_SEC
            val isBackspin = topRevPerSec <= -SPIN_THRESHOLD_REV_PER_SEC
            return when {
                isPendulum && isTopspin -> PENDULUM_TOPSPIN
                isPendulum && isBackspin -> PENDULUM_BACKSPIN
                isPendulum -> PENDULUM_SIDESPIN
                isRevPendulum && isTopspin -> REV_PENDULUM_TOPSPIN
                isRevPendulum && isBackspin -> REV_PENDULUM_BACKSPIN
                isRevPendulum -> REV_PENDULUM_SIDESPIN
                isTopspin -> TOPSPIN
                isBackspin -> BACKSPIN
                else -> FLAT
            }
        }
    }
}

// Serve spin intensity tier evaluated per-axis against light (20 rev/s) and heavy (40 rev/s) thresholds.
enum class ServeSpinTier(
    // Localized display label for the serve spin intensity tier.
    @StringRes val labelRes: Int,
    // Localized tooltip description explaining the spin rate cutoffs for this tier.
    @StringRes val tooltipRes: Int
) {
    // At least one spin axis (top/backspin or sidespin) reaches 40 rev/s (2,400 RPM) or more.
    HEAVY(R.string.serve_tier_heavy, R.string.tooltip_serve_tier_heavy),
    // At least one spin axis reaches 20 rev/s (1,200 RPM), with neither reaching 40 rev/s.
    LIGHT(R.string.serve_tier_light, R.string.tooltip_serve_tier_light),
    // Both vertical and lateral spin axes remain below 20 rev/s (1,200 RPM).
    FLAT(R.string.serve_tier_flat, R.string.tooltip_serve_tier_flat);

    companion object {
        // Classifies a serve's spin intensity using per-axis magnitude thresholds.
        fun classify(topRevPerSec: Float, sideRevPerSec: Float): ServeSpinTier {
            val absTop = kotlin.math.abs(topRevPerSec)
            val absSide = kotlin.math.abs(sideRevPerSec)
            return when {
                absTop >= ServeType.HEAVY_SPIN_THRESHOLD_REV_PER_SEC ||
                    absSide >= ServeType.HEAVY_SPIN_THRESHOLD_REV_PER_SEC -> HEAVY
                absTop >= ServeType.SPIN_THRESHOLD_REV_PER_SEC ||
                    absSide >= ServeType.SPIN_THRESHOLD_REV_PER_SEC -> LIGHT
                else -> FLAT
            }
        }
    }
}

// Detailed stroke classification combining spin magnitude and ball speed.
enum class StrokeTier(
    // Human-readable display label for the stroke tier.
    val label: String,
    // Localized string resource ID for the stroke tier label.
    @StringRes val labelRes: Int,
    // Localized tooltip description explaining the spin and speed thresholds for this tier.
    @StringRes val tooltipRes: Int
) {
    // High-RPM topspin loop stroke.
    HEAVY_LOOP("Loop / Heavy Topspin", R.string.tier_heavy_loop, R.string.tooltip_tier_heavy_loop),
    // Moderate-RPM topspin counter or drive.
    LIGHT_TOPSPIN("Light Topspin / Counter", R.string.tier_light_topspin, R.string.tooltip_tier_light_topspin),
    // High-speed flat drive or smash.
    FAST_DRIVE("Fast Drive / Smash", R.string.tier_fast_drive, R.string.tooltip_tier_fast_drive),
    // Low-speed flat block or drop shot.
    FLAT_BLOCK("Flat Block / Drop", R.string.tier_flat_block, R.string.tooltip_tier_flat_block),
    // Moderate backspin push or light chop.
    PUSH_LIGHT_CHOP("Push / Light Chop", R.string.tier_push_light_chop, R.string.tooltip_tier_push_light_chop),
    // High-RPM backspin heavy chop.
    HEAVY_CHOP("Heavy Chop", R.string.tier_heavy_chop, R.string.tooltip_tier_heavy_chop)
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
    // Group statistics by calendar year.
    YEAR(R.string.granularity_year)
}

// Represents the current status of log syncing from the ETT HTTP server.
sealed interface ServerConnectionState {
    // Sync has not run yet or was reset.
    data object Idle : ServerConnectionState
    // Remote Meta Quest host IP has not been configured yet (Android companion mode).
    data object HostNotConfigured : ServerConnectionState
    // HTTP server could not be reached or returned an error.
    data class Unreachable(
        // Error message or HTTP status explaining why the server is unreachable.
        val reason: String,
        // Endpoint URL attempted when the connection failed.
        val endpoint: String = ""
    ) : ServerConnectionState
    // Server responded but no ETT log files were present.
    data object NoLogsFound : ServerConnectionState
    // Syncing historical and current log files from the server.
    data class Syncing(
        // Name of the log file currently being ingested.
        val currentFile: String,
        // 1-based index of the file currently being synced in this pass.
        val fileIndex: Int,
        // Total number of files requiring sync in this pass.
        val totalFiles: Int
    ) : ServerConnectionState

    // Finished syncing available log files from the server.
    data class Synced(
        // Name of the latest log file synced from the server.
        val activeFileName: String,
        // Current table side occupied by the player.
        val tableSide: TableSide,
        // Detected dominant hand of the player, if known.
        val detectedHand: DominantHand?
    ) : ServerConnectionState
}

// Role of a participant in a doubles match relative to the local player.
enum class DoublesPlayerRole {
    // Local player viewing the log.
    LOCAL,
    // Local player's teammate.
    PARTNER,
    // Opposing team's primary (seat 1) player.
    OPPONENT_1,
    // Opposing team's secondary (seat 2) player.
    OPPONENT_2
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
