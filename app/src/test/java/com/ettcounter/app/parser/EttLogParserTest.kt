package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Wing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

// Unit tests verifying ETT log line parsing, deduplication, and watermark resume behavior.
class EttLogParserTest {

    // Verifies MyCollision pairs with postCollisionState and deduplicates the matching MPMatch hit.
    @Test
    fun `pairs MyCollision with postCollisionState and deduplicates MPMatch Sending ball hit`() {
        val logLines = listOf(
            """[11/24/2026 19:20:40]Beginning of log "ALL" Full filename: ALL-11.24.2026.7.20.40.PM.log -- application version -- 0.436.37 """,
            """  "paddleHand":"Right",""",
            """[11/24/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideB)""",
            """[11/24/2026 19:25:21][280438,32403][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/24/2026 19:25:21][280615,32424][Physics-BallCollisions]Dynamic Collision...""",
            """[11/24/2026 19:25:21][280615,32424][Physics-BallCollisions]..preCollisionState:{pos:(-0.8396055,0.9112058,1.8262457),vel:(-1.364188,-0.3590122,5.466241),rRate:(17931.99,3645.21,4867.38),Rot:(0,0,0,1),Time:(0.6)}""",
            """[11/24/2026 19:25:21][280615,32424][Physics-BallCollisions]..postCollisionState:{pos:(-0.8396055,0.9112058,1.8262457),vel:(1.8681908,2.3308201,-14.100782),rRate:(-32816.105,-13664.49,-5895.488),Rot:(0,0,0,1),Time:(0)}""",
            """[11/24/2026 19:25:21][280615,32424][GameLogic]6-7 : MyCollision: """,
            """	 gameTime:280.615356445313""",
            """	 position:(-0.839605510234833,0.91120582818985,1.82624566555023)""",
            """	 velocity:(-1.36418807506561,-0.359012216329575,5.46624088287354)""",
            """	 rotationRate:(17931.9921875,3645.21044921875,4867.3779296875)""",
            """	 relativeSender:SideA""",
            """	 pongGameCollisionType:HitB""",
            """[11/24/2026 19:25:21][280615,32424][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/24/2026 19:25:21][280615,32424][MPMatch]Sending ball hit to opponent: p:(-0.839605510234833,0.91120582818985,1.82624566555023)  v:(1.86819076538086,2.33082008361816,-14.1007823944092)  r:(-32816.10546875,-13664.490234375,-5895.48828125)""",
            """[11/24/2026 19:25:22][281000,32470][GameLogic]Local Response:SenderLoss_DidNotHitFarSide"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.24.2026.7.20.40.PM.log",
            sessionId = "ALL-11.24.2026.7.20.40.PM.log",
            fileStartTimeMs = 1_795_515_640_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(DominantHand.RIGHT, out.detectedHand)
        assertEquals(TableSide.SIDE_B, out.tableSide)
        assertEquals("0.436.37", out.appVersion)
        // Must emit ONLY 1 shot (deduplicated)
        assertEquals(1, out.newShots.size)
        val shot = out.newShots.first()
        assertEquals(Wing.FOREHAND.name, shot.wing)
        assertEquals(SpinType.TOPSPIN.name, shot.spinType)
        assertTrue(shot.speedMps > 14.0f)
        assertEquals("SenderLoss_DidNotHitFarSide", shot.pointOutcome)
        assertEquals(0, out.currentRallyStreak)
        assertEquals(1, out.bestRallyStreak)
    }

    // Verifies offline AI hits without MPMatch lines are still counted via MyCollision blocks.
    @Test
    fun `single player AI hit without MPMatch is counted via MyCollision`() {
        val logLines = listOf(
            """[11/24/2026 19:21:13][32455,2700][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/24/2026 19:21:14][34152,2900][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/24/2026 19:21:15][34836,2982][Physics-BallCollisions]..postCollisionState:{pos:(0.4001,1.1312,-2.0315),vel:(-1.1628,-0.9555,5.4228),rRate:(-7666.98,717.09,-2078.16),Rot:(0,0,0,1),Time:(0)}""",
            """[11/24/2026 19:21:15][34836,2982][GameLogic]0-0 : MyCollision:""",
            """	 position:(0.4001,1.1312,-2.0315)""",
            """	 pongGameCollisionType:HitA""",
            """[11/24/2026 19:21:15][34836,2982][GameLogic]setting current state from PostToss to PostServiceHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.24.2026.7.20.40.PM.log",
            sessionId = "ALL-11.24.2026.7.20.40.PM.log",
            fileStartTimeMs = 1_795_515_640_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(1, out.newShots.size)
        assertEquals(Wing.FOREHAND.name, out.newShots.first().wing)
        assertEquals(SpinType.CHOP.name, out.newShots.first().spinType)
    }

    // Verifies events at or before the resume watermark are skipped when re-parsing lines.
    @Test
    fun `watermark skips already processed hits when re-reading lines`() {
        val tsMs = EttLogParser.parseLogTimestamp("11/21/2026 22:37:22", ZoneOffset.UTC)!!
        val parser = EttLogParser(
            fileName = "ALL-11.21.2026.10.37.13.PM.log",
            sessionId = "ALL-11.21.2026.10.37.13.PM.log",
            fileStartTimeMs = tsMs,
            watermarkWallTimeMs = tsMs,
            watermarkElapsedMs = 1019682L,
            watermarkFrame = 118624L,
            zoneId = ZoneOffset.UTC
        )

        // Same elapsed/frame as watermark -> skipped
        parser.processLine("[11/21/2026 22:37:22][1019682,118624][MPMatch]Sending ball hit to opponent: p:(0.12,0.90,-1.18)  v:(-0.24,2.62,4.02)  r:(-9124.6,-3130.2,-4510.6)")
        // Newer frame -> emitted
        parser.processLine("[11/21/2026 22:37:23][1020682,118724][MPMatch]Sending ball hit to opponent: p:(-0.42,0.90,-1.18)  v:(0.24,2.62,5.02)  r:(9124.6,0,0)")

        val out = parser.drainOutput()
        assertEquals(1, out.newShots.size)
        assertEquals(Wing.BACKHAND.name, out.newShots.first().wing)
    }
}
