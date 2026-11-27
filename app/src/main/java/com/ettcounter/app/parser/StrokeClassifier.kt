package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.GameState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Vec3
import com.ettcounter.app.model.Wing
import kotlin.math.abs

data class ClassifiedShot(
    val wing: Wing,
    val isServe: Boolean,
    val spinType: SpinType,
    val strokeTier: StrokeTier,
    val speedMps: Float,
    val topRpm: Float,
    val sideRpm: Float,
    val totalRpm: Float,
    val contactPos: Vec3
)

object StrokeClassifier {
    private const val MIN_CONTACT_Y = 0.65f
    private const val MAX_TABLE_ABS_X = 1.30f
    private const val MAX_TABLE_ABS_Z = 2.80f
    private const val MIN_SPEED_MPS = 1.0f
    private const val MIN_FORWARD_VZ = 0.5f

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

        val topRpm = (rRateDegPerSec.x * sideSign) / 6.0f
        val sideRpm = (rRateDegPerSec.y * sideSign) / 6.0f
        val totalRpm = rRateDegPerSec.magnitude() / 6.0f

        val spinType = when {
            topRpm >= 400f -> SpinType.TOPSPIN
            topRpm <= -400f -> SpinType.CHOP
            else -> SpinType.FLAT
        }

        val strokeTier = when {
            topRpm >= 1500f -> StrokeTier.HEAVY_LOOP
            topRpm >= 400f -> StrokeTier.LIGHT_TOPSPIN
            topRpm <= -1500f -> StrokeTier.HEAVY_CHOP
            topRpm <= -400f -> StrokeTier.PUSH_LIGHT_CHOP
            speedMps >= 11.0f -> StrokeTier.FAST_DRIVE
            else -> StrokeTier.FLAT_BLOCK
        }

        return ClassifiedShot(
            wing = wing,
            isServe = isServe,
            spinType = spinType,
            strokeTier = strokeTier,
            speedMps = speedMps,
            topRpm = topRpm,
            sideRpm = sideRpm,
            totalRpm = totalRpm,
            contactPos = pos
        )
    }
}
