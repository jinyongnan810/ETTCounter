package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.GameState
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.StrokeTier
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Vec3
import com.ettcounter.app.model.Wing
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
            vel = Vec3(-1.0f, 1.5f, 7.0f),
            rRateDegPerSec = Vec3(12000f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(fh)
        assertEquals(Wing.FOREHAND, fh!!.wing)
        assertEquals(SpinType.TOPSPIN, fh.spinType)
        assertEquals(StrokeTier.HEAVY_LOOP, fh.strokeTier)
        assertEquals(12000f / 360f, fh.topRevPerSec, 0.01f)
        assertFalse(fh.isServe)

        val bh = StrokeClassifier.classify(
            pos = Vec3(-0.35f, 0.95f, -1.5f),
            vel = Vec3(1.0f, 1.5f, 7.0f),
            rRateDegPerSec = Vec3(-10000f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(bh)
        assertEquals(Wing.BACKHAND, bh!!.wing)
        assertEquals(SpinType.CHOP, bh.spinType)
    }

    // Verifies Side B orientation inverts lateral X and spin X signs relative to Side A.
    @Test
    fun `right handed SideB flips lateral and spin signs`() {
        val fhOnSideB = StrokeClassifier.classify(
            pos = Vec3(-0.40f, 0.95f, 1.5f),
            vel = Vec3(1.2f, 1.8f, -8.0f),
            rRateDegPerSec = Vec3(-12000f, 0f, 0f), // negative X rRate on SideB is topspin
            tableSide = TableSide.SIDE_B,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_SERVICE_HIT
        )
        assertNotNull(fhOnSideB)
        assertEquals(Wing.FOREHAND, fhOnSideB!!.wing)
        assertEquals(SpinType.TOPSPIN, fhOnSideB.spinType)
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

    // Verifies zero deadzone disables middle shots and out-of-bounds contacts are rejected.
    @Test
    fun `deadzone 0 makes center shots binary and rejects floor or side-table outliers`() {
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
            vel = Vec3(-0.5f, 3.2f, 4.5f),
            rRateDegPerSec = Vec3(6000f, 0f, 0f),
            tableSide = TableSide.SIDE_A,
            dominantHand = DominantHand.RIGHT,
            gameState = GameState.POST_HIT
        )
        assertNotNull(lowScoop)
        assertEquals(Wing.FOREHAND, lowScoop!!.wing)
        assertEquals(SpinType.TOPSPIN, lowScoop.spinType)

        val deepWideLob = StrokeClassifier.classify(
            pos = Vec3(-1.85f, 0.85f, 3.60f),
            vel = Vec3(1.2f, 5.8f, -4.2f),
            rRateDegPerSec = Vec3(3000f, 0f, 0f), // positive X rRate on SideB is backspin/chop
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
}
