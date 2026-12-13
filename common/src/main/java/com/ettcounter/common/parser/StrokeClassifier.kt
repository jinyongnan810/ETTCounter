package com.ettcounter.common.parser

import com.ettcounter.common.model.DominantHand
import com.ettcounter.common.model.GameState
import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.SpinType
import com.ettcounter.common.model.StrokeTier
import com.ettcounter.common.model.TableSide
import com.ettcounter.common.model.Vec3
import com.ettcounter.common.model.Wing
import kotlin.math.abs
import kotlin.math.hypot

// Output of classifying a single valid paddle-to-ball contact.
data class ClassifiedShot(
    // Wing from which the shot was struck (forehand, backhand, or middle).
    val wing: Wing,
    // Whether the shot occurred during a serve.
    val isServe: Boolean,
    // Whether the shot was a return against a ball machine feed.
    val isBallMachine: Boolean = false,
    // Spin-based serve category when isServe is true, or null for rally shots.
    val serveType: ServeType?,
    // Per-axis serve spin intensity tier when isServe is true, or null for rally shots.
    val serveSpinTier: ServeSpinTier?,
    // Primary spin category (topspin, chop, or flat).
    val spinType: SpinType,
    // Fine-grained stroke classification combining spin and speed.
    val strokeTier: StrokeTier,
    // Post-contact ball speed in meters per second.
    val speedMps: Float,
    // Signed topspin/backspin rate in revolutions per second.
    val topRevPerSec: Float,
    // Signed sidespin rate in revolutions per second (+ = Pendulum, - = Reverse Pendulum).
    val sideRevPerSec: Float,
    // Total ball spin magnitude in revolutions per second.
    val totalRevPerSec: Float,
    // World-space contact coordinates of the ball.
    val contactPos: Vec3
)

// Stateless classifier converting raw ball physics vectors into table tennis shot metadata.
object StrokeClassifier {
    // Fixed half-width in meters (±10 cm around center X) mapped to Wing.MIDDLE.
    const val DEFAULT_DEADZONE_METERS = 0.10f
    // Minimum contact height in meters to filter out floor bounces/spawns while allowing low scoops below table height (0.76m).
    private const val MIN_CONTACT_Y = 0.20f
    // Maximum lateral table-space X distance in meters (~1.74m outside 0.7625m sidelines) to allow wide saves/lobs while filtering adjacent tables.
    private const val MAX_TABLE_ABS_X = 2.50f
    // Maximum depth table-space Z distance in meters (~3.63m behind 1.37m end lines) to allow deep lobs and far-distance chops.
    private const val MAX_TABLE_ABS_Z = 5.00f
    // Minimum ball speed in meters per second required to count as a stroke.
    private const val MIN_SPEED_MPS = 1.0f
    // Minimum forward Z velocity toward the opponent side required to filter rebounds.
    private const val MIN_FORWARD_VZ = 0.5f
    // Topspin threshold in rev/s (1,800 RPM) separating flat hits from topspin strokes.
    private const val LIGHT_TOPSPIN_REV_PER_SEC = 30.0f
    // Heavy loop topspin threshold in rev/s (6,000 RPM).
    private const val HEAVY_LOOP_REV_PER_SEC = 100.0f
    // Backspin threshold in rev/s (-900 RPM) separating flat hits from pushes/chops.
    private const val LIGHT_CHOP_REV_PER_SEC = -15.0f
    // Heavy chop backspin threshold in rev/s (-2,400 RPM).
    private const val HEAVY_CHOP_REV_PER_SEC = -40.0f
    // Post-contact ball speed threshold in m/s (~43 km/h) for fast drives and smashes.
    private const val FAST_DRIVE_SPEED_MPS = 12.0f

    /**
     * Classifies a raw ball collision into a [ClassifiedShot] containing wing, spin, and stroke tier,
     * or returns `null` if the contact fails spatial, speed, or direction sanity filters.
     *
     * @param pos World-space contact position of the ball in meters (Y is vertical height, Z runs along table length).
     * @param vel Post-contact linear velocity of the ball in meters per second.
     * @param rRateDegPerSec Post-contact angular velocity (spin rate) of the ball in degrees per second.
     * @param tableSide Which side of the table the player occupies, or [TableSide.SPECTATOR] to infer from geometry.
     * @param dominantHand Player's playing hand used to orient forehand vs. backhand lateral coordinates.
     * @param gameState Current rally state from GameLogic used to detect serves.
     * @param deadzoneMeters Half-width in meters around center X mapped to [Wing.MIDDLE] (0 disables middle wing).
     */
    fun classify(
        pos: Vec3,
        vel: Vec3,
        rRateDegPerSec: Vec3,
        tableSide: TableSide,
        dominantHand: DominantHand,
        gameState: GameState,
        deadzoneMeters: Float = DEFAULT_DEADZONE_METERS,
        isServeOverride: Boolean = false,
        isBallMachineOverride: Boolean = false
    ): ClassifiedShot? {
        // Step 1: Height filter — discard low contacts (floor bounces, dropped balls, or spawns below table level).
        if (pos.y < MIN_CONTACT_Y) return null

        // Step 2: Table-space bounds check — discard hits outside the main table corridor (e.g., adjacent lobby tables).
        if (abs(pos.x) > MAX_TABLE_ABS_X || abs(pos.z) > MAX_TABLE_ABS_Z) return null

        // Step 3: Speed threshold — ignore slow nudges or stationary ball touches (< 1.0 m/s) that are not strokes.
        val speedMps = vel.magnitude()
        if (speedMps < MIN_SPEED_MPS) return null

        // Step 4: Table-side resolution — determine whether the striker is on Side A (negative Z) or Side B (positive Z).
        // When spectating, infer the side from which half of the table the ball is on and require velocity toward the net.
        val isSideA = when (tableSide) {
            TableSide.SIDE_A -> true
            TableSide.SIDE_B -> false
            TableSide.SPECTATOR -> {
                when {
                    pos.z < 0f && vel.z > MIN_FORWARD_VZ -> true
                    pos.z > 0f && vel.z < -MIN_FORWARD_VZ -> false
                    else -> return null
                }
            }
        }

        // Step 5: Forward velocity check — project Z velocity toward the opponent's half (+Z for Side A, -Z for Side B)
        // and reject balls not traveling forward across the net (e.g., backward deflections or edge rebounds).
        val fwdV = if (isSideA) vel.z else -vel.z
        if (fwdV <= MIN_FORWARD_VZ) return null

        // Step 6: Wing classification — map world X into the hitter's handedness-normalized lateral coordinate.
        // sideSign flips X when facing -Z from Side B; handSign flips X for left-handed players so positive lat
        // always corresponds to the player's forehand side.
        val sideSign = if (isSideA) 1f else -1f
        val handSign = if (dominantHand == DominantHand.RIGHT) 1f else -1f

        val lat = pos.x * sideSign * handSign
        val wing = when {
            lat > deadzoneMeters -> Wing.FOREHAND
            lat < -deadzoneMeters -> Wing.BACKHAND
            else -> Wing.MIDDLE
        }

        // Step 7: Serve detection — identify serves from the GameLogic phase (ETT logs MyCollision
        // while still in PostToss / PotentialStrictFaultHeight right before transitioning to PostServiceHit).
        // Ball machine returns never count as serves.
        val isServe = !isBallMachineOverride && (
            isServeOverride ||
                gameState == GameState.POST_SERVICE_HIT ||
                gameState == GameState.POST_TOSS ||
                gameState == GameState.POTENTIAL_STRICT_FAULT_HEIGHT
            )

        // Step 8: Spin conversion & flight-aligned projection — project horizontal angular velocity onto the axis
        // perpendicular to horizontal flight so crosscourt loops/chops retain full spin magnitude, and normalize
        // positive topRevPerSec as forward topspin along the ball's flight direction.
        val horizSpeed = hypot(vel.x, vel.z)
        val (hx, hz) = if (horizSpeed > 1e-4f) {
            (vel.x / horizSpeed) to (vel.z / horizSpeed)
        } else {
            0f to sideSign
        }
        val topRevPerSec = (rRateDegPerSec.x * hz - rRateDegPerSec.z * hx) / 360.0f
        // Rotating 180 deg around +Y between Side A and Side B preserves rRate.y sign for the same stroke,
        // while left-handed mirroring flips it; multiply by handSign so +sideRevPerSec is always Pendulum.
        val sideRevPerSec = (rRateDegPerSec.y * handSign) / 360.0f
        val totalRevPerSec = rRateDegPerSec.magnitude() / 360.0f

        // Step 9: Coarse spin category — bucket flight-aligned topspin/backspin into TOPSPIN, CHOP, or FLAT.
        val spinType = when {
            topRevPerSec >= LIGHT_TOPSPIN_REV_PER_SEC -> SpinType.TOPSPIN
            topRevPerSec <= LIGHT_CHOP_REV_PER_SEC -> SpinType.CHOP
            else -> SpinType.FLAT
        }

        // Step 10: Fine-grained stroke tier — separate extreme loops (>= 100 rev/s) and heavy chops (<= -40 rev/s),
        // then classify pushes (-40..-15 rev/s), high-speed drives (>= 12 m/s), light topspins, and flat blocks.
        val strokeTier = when {
            topRevPerSec >= HEAVY_LOOP_REV_PER_SEC -> StrokeTier.HEAVY_LOOP
            topRevPerSec <= HEAVY_CHOP_REV_PER_SEC -> StrokeTier.HEAVY_CHOP
            topRevPerSec <= LIGHT_CHOP_REV_PER_SEC -> StrokeTier.PUSH_LIGHT_CHOP
            speedMps >= FAST_DRIVE_SPEED_MPS -> StrokeTier.FAST_DRIVE
            topRevPerSec >= LIGHT_TOPSPIN_REV_PER_SEC -> StrokeTier.LIGHT_TOPSPIN
            else -> StrokeTier.FLAT_BLOCK
        }

        val serveType = if (isServe) ServeType.classify(topRevPerSec, sideRevPerSec) else null
        val serveSpinTier = if (isServe) ServeSpinTier.classify(topRevPerSec, sideRevPerSec) else null

        // Step 11: Assemble and return the classified shot record with all normalized physics metrics.
        return ClassifiedShot(
            wing = wing,
            isServe = isServe,
            isBallMachine = isBallMachineOverride,
            serveType = serveType,
            serveSpinTier = serveSpinTier,
            spinType = spinType,
            strokeTier = strokeTier,
            speedMps = speedMps,
            topRevPerSec = topRevPerSec,
            sideRevPerSec = sideRevPerSec,
            totalRevPerSec = totalRevPerSec,
            contactPos = pos
        )
    }
}
