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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Unit tests verifying wing, spin, handedness, and outlier filtering in StrokeClassifier.
class StrokeClassifierTest {

    // Verifies right-handed Side A shots map positive X to forehand and negative X to backhand.
    @Test
    fun `right handed SideA classifies positive X as forehand and negative X as backhand`() {
        val fh = StrokeClassifier.classify(
            pos = Vec3(0.35f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 7.0f),
            rRateDegPerSec = Vec3(37800f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(fh)
        assertEquals(Wing.FOREHAND, fh!!.wing)
        assertEquals(SpinType.TOPSPIN, fh.spinType)
        assertEquals(StrokeTier.HEAVY_LOOP, fh.strokeTier)
        assertEquals(105.0f, fh.topRevPerSec, 0.01f)
        assertFalse(fh.isServe)

        val bh = StrokeClassifier.classify(
            pos = Vec3(-0.35f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 7.0f),
            rRateDegPerSec = Vec3(-10000f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(bh)
        assertEquals(Wing.BACKHAND, bh!!.wing)
        assertEquals(SpinType.CHOP, bh.spinType)
        assertEquals(StrokeTier.PUSH_LIGHT_CHOP, bh.strokeTier)
    }

    // Verifies Side B orientation inverts lateral X and spin X signs relative to Side A.
    @Test
    fun `right handed SideB flips lateral and spin signs`() {
        val fhOnSideB = StrokeClassifier.classify(
            pos = Vec3(-0.40f, 0.95f, 1.5f),
            vel = Vec3(0f, 1.8f, -8.0f),
            rRateDegPerSec = Vec3(-18000f, 0f, 0f), // negative X rRate on SideB is topspin (50 rev/s)
            tableSide = TableSide.SIDE_B,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_SERVICE_HIT
        )
        assertNotNull(fhOnSideB)
        assertEquals(Wing.FOREHAND, fhOnSideB!!.wing)
        assertEquals(SpinType.TOPSPIN, fhOnSideB.spinType)
        assertEquals(StrokeTier.LIGHT_TOPSPIN, fhOnSideB.strokeTier)
        assertTrue(fhOnSideB.isServe)
    }

    // Verifies left-handed players invert forehand and backhand lateral wing mapping.
    @Test
    fun `left handed player flips forehand and backhand sides`() {
        val leftFh = StrokeClassifier.classify(
            pos = Vec3(-0.40f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 6.0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.LEFT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(leftFh)
        assertEquals(Wing.FOREHAND, leftFh!!.wing)
        assertEquals(SpinType.FLAT, leftFh.spinType)
    }

    // Verifies default ±10 cm deadzone classifies middle/forehand/backhand, zero deadzone makes center binary, and out-of-bounds contacts are rejected.
    @Test
    fun `default 10cm deadzone splits middle and wings while deadzone 0 is binary and outliers are rejected`() {
        val middleDefault = StrokeClassifier.classify(
            pos = Vec3(0.08f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 6.0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertEquals(Wing.MIDDLE, middleDefault?.wing)

        val forehandDefault = StrokeClassifier.classify(
            pos = Vec3(0.12f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 6.0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertEquals(Wing.FOREHAND, forehandDefault?.wing)

        val backhandDefault = StrokeClassifier.classify(
            pos = Vec3(-0.12f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 6.0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertEquals(Wing.BACKHAND, backhandDefault?.wing)

        val binaryCenter = StrokeClassifier.classify(
            pos = Vec3(0.02f, 0.95f, -1.5f),
            vel = Vec3(0f, 1.5f, 6.0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT,
            deadzoneMeters = 0f
        )
        assertEquals(Wing.FOREHAND, binaryCenter?.wing)

        val floorSpawn = StrokeClassifier.classify(
            pos = Vec3(0.06f, 0.02f, -2.80f),
            vel = Vec3(0f, 3.5f, 0f),
            rRateDegPerSec = Vec3(0f, 0f, 0f),
            tableSide = TableSide.SIDE_B,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNull(floorSpawn)

        val sideTable = StrokeClassifier.classify(
            pos = Vec3(2.71f, 1.03f, 1.01f),
            vel = Vec3(-2.24f, 4.65f, 0.30f),
            rRateDegPerSec = Vec3(-13000f, 0f, 0f),
            tableSide = TableSide.SPECTATOR,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_SERVICE_HIT
        )
        assertNull(sideTable)
    }

    // Verifies low scoops below table height and deep/wide lobs away from the table are classified.
    @Test
    fun `allows low scoops below table height and deep or wide lobs`() {
        val lowScoop = StrokeClassifier.classify(
            pos = Vec3(0.45f, 0.35f, -1.80f),
            vel = Vec3(0f, 3.2f, 4.5f),
            rRateDegPerSec = Vec3(12600f, 0f, 0f), // 35 rev/s topspin
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(lowScoop)
        assertEquals(Wing.FOREHAND, lowScoop!!.wing)
        assertEquals(SpinType.TOPSPIN, lowScoop.spinType)

        val deepWideLob = StrokeClassifier.classify(
            pos = Vec3(-1.85f, 0.85f, 3.60f),
            vel = Vec3(0f, 5.8f, -4.2f),
            rRateDegPerSec = Vec3(9000f, 0f, 0f), // positive X rRate on SideB is -25 rev/s backspin/chop
            tableSide = TableSide.SIDE_B,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(deepWideLob)
        assertEquals(Wing.FOREHAND, deepWideLob!!.wing)
        assertEquals(SpinType.CHOP, deepWideLob.spinType)
    }

    // Verifies serve states (PostToss, PotentialStrictFaultHeight, PostServiceHit) and isServeOverride mark serves.
    @Test
    fun `detects serves in PostToss and PotentialStrictFaultHeight before PostServiceHit`() {
        val postTossServe = StrokeClassifier.classify(
            pos = Vec3(0.40f, 1.13f, -2.03f),
            vel = Vec3(-1.16f, -0.95f, 5.42f),
            rRateDegPerSec = Vec3(-7666f, 717f, -2078f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_TOSS
        )
        assertTrue(postTossServe!!.isServe)

        val strictFaultHeightServe = StrokeClassifier.classify(
            pos = Vec3(0.21f, 1.11f, -1.90f),
            vel = Vec3(-0.01f, -0.68f, 5.15f),
            rRateDegPerSec = Vec3(-6371f, -1414f, 871f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POTENTIAL_STRICT_FAULT_HEIGHT
        )
        assertTrue(strictFaultHeightServe!!.isServe)
    }

    // Verifies all six calibrated stroke tiers and flight-aligned crosscourt topspin projection.
    @Test
    fun `classifies calibrated stroke tiers and crosscourt flight-aligned topspin`() {
        val crosscourtHeavyLoop = StrokeClassifier.classify(
            pos = Vec3(0.35f, 0.95f, -1.50f),
            vel = Vec3(-5.4f, 0.5f, 10.8f),
            rRateDegPerSec = Vec3(34289f, -672f, 17032f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertTrue(crosscourtHeavyLoop.topRevPerSec >= 100f)
        assertEquals(SpinType.TOPSPIN, crosscourtHeavyLoop.spinType)
        assertEquals(StrokeTier.HEAVY_LOOP, crosscourtHeavyLoop.strokeTier)

        val fastDrive = StrokeClassifier.classify(
            pos = Vec3(0.35f, 0.95f, -1.50f),
            vel = Vec3(0f, 1.5f, 13.0f),
            rRateDegPerSec = Vec3(19800f, 0f, 0f), // +55 rev/s topspin at 13.1 m/s -> FAST_DRIVE
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertEquals(StrokeTier.FAST_DRIVE, fastDrive.strokeTier)

        val lightTopspin = StrokeClassifier.classify(
            pos = Vec3(0.35f, 0.95f, -1.50f),
            vel = Vec3(0f, 1.5f, 9.0f),
            rRateDegPerSec = Vec3(18000f, 0f, 0f), // +50 rev/s topspin at 9.1 m/s -> LIGHT_TOPSPIN
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertEquals(StrokeTier.LIGHT_TOPSPIN, lightTopspin.strokeTier)

        val flatBlock = StrokeClassifier.classify(
            pos = Vec3(-0.35f, 0.95f, -1.50f),
            vel = Vec3(0f, 1.0f, 6.5f),
            rRateDegPerSec = Vec3(3600f, 0f, 0f), // +10 rev/s at 6.6 m/s -> FLAT_BLOCK
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertEquals(SpinType.FLAT, flatBlock.spinType)
        assertEquals(StrokeTier.FLAT_BLOCK, flatBlock.strokeTier)

        val pushLightChop = StrokeClassifier.classify(
            pos = Vec3(-0.35f, 0.95f, -1.50f),
            vel = Vec3(0f, 1.0f, 5.0f),
            rRateDegPerSec = Vec3(-10800f, 0f, 0f), // -30 rev/s -> PUSH_LIGHT_CHOP
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertEquals(SpinType.CHOP, pushLightChop.spinType)
        assertEquals(StrokeTier.PUSH_LIGHT_CHOP, pushLightChop.strokeTier)

        val heavyChop = StrokeClassifier.classify(
            pos = Vec3(-0.35f, 0.95f, -1.50f),
            vel = Vec3(0f, 1.0f, 5.0f),
            rRateDegPerSec = Vec3(-16200f, 0f, 0f), // -45 rev/s -> HEAVY_CHOP
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )!!
        assertEquals(SpinType.CHOP, heavyChop.spinType)
        assertEquals(StrokeTier.HEAVY_CHOP, heavyChop.strokeTier)
        assertNull(heavyChop.serveType)
    }

    // Verifies all 9 ServeType categories, 20/40 rev/s per-axis ServeSpinTier cutoffs, and Pendulum/Rev-Pendulum sign across sides & hands.
    @Test
    fun `classifies 9 serve types, light vs heavy per-axis tiers, and pendulum signs across sides and hands`() {
        // Pendulum (+side >= 20)
        assertEquals(ServeType.PENDULUM_TOPSPIN, ServeType.classify(topRevPerSec = 20f, sideRevPerSec = 20f))
        assertEquals(ServeType.PENDULUM_SIDESPIN, ServeType.classify(topRevPerSec = 10f, sideRevPerSec = 25f))
        assertEquals(ServeType.PENDULUM_BACKSPIN, ServeType.classify(topRevPerSec = -20f, sideRevPerSec = 25f))

        // Reverse Pendulum (side <= -20)
        assertEquals(ServeType.REV_PENDULUM_TOPSPIN, ServeType.classify(topRevPerSec = 25f, sideRevPerSec = -20f))
        assertEquals(ServeType.REV_PENDULUM_SIDESPIN, ServeType.classify(topRevPerSec = -19f, sideRevPerSec = -25f))
        assertEquals(ServeType.REV_PENDULUM_BACKSPIN, ServeType.classify(topRevPerSec = -25f, sideRevPerSec = -25f))

        // Straight / Flat (|side| < 20)
        assertEquals(ServeType.TOPSPIN, ServeType.classify(topRevPerSec = 20f, sideRevPerSec = 19f))
        assertEquals(ServeType.BACKSPIN, ServeType.classify(topRevPerSec = -20f, sideRevPerSec = -19f))
        assertEquals(ServeType.FLAT, ServeType.classify(topRevPerSec = 19.9f, sideRevPerSec = -19.9f))

        // ServeSpinTier per-axis thresholds: 20 rev/s (Light) and 40 rev/s (Heavy)
        assertEquals(ServeSpinTier.FLAT, ServeSpinTier.classify(topRevPerSec = 19.9f, sideRevPerSec = -19.9f))
        assertEquals(ServeSpinTier.LIGHT, ServeSpinTier.classify(topRevPerSec = 20f, sideRevPerSec = 0f))
        assertEquals(ServeSpinTier.LIGHT, ServeSpinTier.classify(topRevPerSec = -35f, sideRevPerSec = 35f))
        assertEquals(ServeSpinTier.HEAVY, ServeSpinTier.classify(topRevPerSec = 40f, sideRevPerSec = 0f))
        assertEquals(ServeSpinTier.HEAVY, ServeSpinTier.classify(topRevPerSec = -10f, sideRevPerSec = -40f))

        // Side A Right-handed Pendulum Backspin (rRate.y > 0 -> +sideRevPerSec)
        val sideARightPendulum = StrokeClassifier.classify(
            pos = Vec3(0.40f, 1.10f, -1.90f),
            vel = Vec3(0f, -0.5f, 5.0f),
            rRateDegPerSec = Vec3(-12600f, 12600f, 0f), // -35 top, +35 side
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_SERVICE_HIT
        )!!
        assertTrue(sideARightPendulum.isServe)
        assertEquals(ServeType.PENDULUM_BACKSPIN, sideARightPendulum.serveType)
        assertEquals(ServeSpinTier.LIGHT, sideARightPendulum.serveSpinTier)

        // Side B Right-handed Pendulum Backspin keeps positive rRate.y (+12600 -> +35 side)
        val sideBRightPendulum = StrokeClassifier.classify(
            pos = Vec3(-0.40f, 1.10f, 1.90f),
            vel = Vec3(0f, -0.5f, -5.0f),
            rRateDegPerSec = Vec3(16200f, 16200f, 0f), // -45 top on Side B, +45 side
            tableSide = TableSide.SIDE_B,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_SERVICE_HIT
        )!!
        assertEquals(ServeType.PENDULUM_BACKSPIN, sideBRightPendulum.serveType)
        assertEquals(ServeSpinTier.HEAVY, sideBRightPendulum.serveSpinTier)

        // Left-handed player flips rRate.y sign for Pendulum vs Reverse Pendulum
        val sideALeftPendulum = StrokeClassifier.classify(
            pos = Vec3(-0.40f, 1.10f, -1.90f),
            vel = Vec3(0f, -0.5f, 5.0f),
            rRateDegPerSec = Vec3(-9000f, -14400f, 0f), // -25 top, +40 side for lefty
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.LEFT,
            gameState = GameState.POST_SERVICE_HIT
        )!!
        assertEquals(ServeType.PENDULUM_BACKSPIN, sideALeftPendulum.serveType)
        assertEquals(ServeSpinTier.HEAVY, sideALeftPendulum.serveSpinTier)
    }
}
