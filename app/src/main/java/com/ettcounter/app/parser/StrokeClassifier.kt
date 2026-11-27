package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.GameState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Vec3
import com.ettcounter.app.model.Wing
import kotlin.math.abs

// Output of classifying a single valid paddle-to-ball contact.
data class ClassifiedShot(
    // Wing from which the shot was struck (forehand, backhand, or middle).
    val wing: Wing,
    // Whether the shot occurred during a serve.
    val isServe: Boolean,
    // Primary spin category (topspin, chop, or flat).
    val spinType: SpinType,
    // Fine-grained stroke classification combining spin and speed.
    val strokeTier: StrokeTier,
    // Post-contact ball speed in meters per second.
    val speedMps: Float,
    // Signed topspin/backspin rate in revolutions per second.
    val topRevPerSec: Float,
    // Signed sidespin rate in revolutions per second.
    val sideRevPerSec: Float,
    // Total ball spin magnitude in revolutions per second.
    val totalRevPerSec: Float,
    // World-space contact coordinates of the ball.
    val contactPos: Vec3
)

// Stateless classifier converting raw ball physics vectors into table tennis shot metadata.
object StrokeClassifier {
    // Minimum contact height in meters to filter out floor bounces or dropped balls.
    private const val MIN_CONTACT_Y = 0.65f
    // Maximum lateral table-space X distance in meters for valid player shots.
    private const val MAX_TABLE_ABS_X = 1.30f
    // Maximum depth table-space Z distance in meters for valid player shots.
    private const val MAX_TABLE_ABS_Z = 2.80f
    // Minimum ball speed in meters per second required to count as a stroke.
    private const val MIN_SPEED_MPS = 1.0f
    // Minimum forward Z velocity toward the opponent side required to filter rebounds.
    private const val MIN_FORWARD_VZ = 0.5f
    // Spin threshold in rev/s (~400 RPM) separating flat shots from topspin/chop.
    private const val LIGHT_SPIN_REV_PER_SEC = 400f / 60f   // ~6.67 rev/s
    // Spin threshold in rev/s (1500 RPM) separating light spin from heavy loops/chops.
    private const val HEAVY_SPIN_REV_PER_SEC = 25.0f       // 1500 rpm / 60

    // Classifies a ball collision into wing, spin, and stroke tier, or returns null if invalid.
    fun classify(
        pos: Vec3,
        vel: Vec3,
        rRateDegPerSec: Vec3,
        tableSide: TableSide,
        dominantHand: DominantHand,
        gameState: GameState,
        deadzoneMeters: Float = 0.05f
    ): ClassifiedShot? {
        if (pos.y < MIN_CONTACT_Y) return null
        if (abs(pos.x) > MAX_TABLE_ABS_X || abs(pos.z) > MAX_TABLE_ABS_Z) return null

        val speedMps = vel.magnitude()
        if (speedMps < MIN_SPEED_MPS) return null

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

        val fwdV = if (isSideA) vel.z else -vel.z
        if (fwdV <= MIN_FORWARD_VZ) return null

        val sideSign = if (isSideA) 1f else -1f
        val handSign = if (dominantHand == DominantHand.RIGHT) 1f else -1f

        val lat = pos.x * sideSign * handSign
        val wing = when {
            lat > deadzoneMeters -> Wing.FOREHAND
            lat < -deadzoneMeters -> Wing.BACKHAND
            else -> Wing.MIDDLE
        }

        val isServe = gameState == GameState.POST_SERVICE_HIT

        val topRevPerSec = (rRateDegPerSec.x * sideSign) / 360.0f
        val sideRevPerSec = (rRateDegPerSec.y * sideSign) / 360.0f
        val totalRevPerSec = rRateDegPerSec.magnitude() / 360.0f

        val spinType = when {
            topRevPerSec >= LIGHT_SPIN_REV_PER_SEC -> SpinType.TOPSPIN
            topRevPerSec <= -LIGHT_SPIN_REV_PER_SEC -> SpinType.CHOP
            else -> SpinType.FLAT
        }

        val strokeTier = when {
            topRevPerSec >= HEAVY_SPIN_REV_PER_SEC -> StrokeTier.HEAVY_LOOP
            topRevPerSec >= LIGHT_SPIN_REV_PER_SEC -> StrokeTier.LIGHT_TOPSPIN
            topRevPerSec <= -HEAVY_SPIN_REV_PER_SEC -> StrokeTier.HEAVY_CHOP
            topRevPerSec <= -LIGHT_SPIN_REV_PER_SEC -> StrokeTier.PUSH_LIGHT_CHOP
            speedMps >= 11.0f -> StrokeTier.FAST_DRIVE
            else -> StrokeTier.FLAT_BLOCK
        }

        return ClassifiedShot(
            wing = wing,
            isServe = isServe,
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
