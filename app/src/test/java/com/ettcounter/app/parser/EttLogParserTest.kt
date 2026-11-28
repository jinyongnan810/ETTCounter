package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.SpinType
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Wing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertTrue(out.newShots.first().isServe)
        assertEquals(Wing.FOREHAND.name, out.newShots.first().wing)
        assertEquals(SpinType.CHOP.name, out.newShots.first().spinType)
    }

    // Verifies strict serve fault state (PotentialStrictFaultHeight) before MyCollision is counted as a serve.
    @Test
    fun `strict serve MyCollision in PotentialStrictFaultHeight is counted as serve`() {
        val logLines = listOf(
            """[11/28/2026 11:56:51][956604,113064][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:56:51][956604,113064][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/28/2026 11:56:52][957123,113126][Physics-BallCollisions]..postCollisionState:{pos:(0.216,1.115,-1.902),vel:(-0.014,-0.685,5.152),rRate:(-6371.09,-1414.13,871.45),Rot:(0,0,0,1),Time:(0)}""",
            """[11/28/2026 11:56:52][957123,113126][GameLogic]0-4 : MyCollision:""",
            """	 position:(0.216,1.115,-1.902)""",
            """	 pongGameCollisionType:HitA""",
            """[11/28/2026 11:56:52][957123,113126][GameLogic]setting current state from PotentialStrictFaultHeight to PostServiceHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            sessionId = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(1, out.newShots.size)
        assertTrue(out.newShots.first().isServe)
    }

    // Verifies multiplayer warmup serves using Sending ball toss + Sending ball hit are counted as serves.
    @Test
    fun `multiplayer warmup toss followed by Sending ball hit is counted as serve`() {
        val logLines = listOf(
            """[11/28/2026 11:47:30][395150,45916][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:47:30][395152,45916][MPMatch]Sending ball toss to opponent: p:(0.122,1.316,-1.564)  v:(0.304,2.090,-0.771)""",
            """[11/28/2026 11:47:30][395652,45975][MPMatch]Sending ball hit to opponent: p:(0.265,1.156,-1.926)  v:(-0.253,-0.530,4.819)  r:(11780.2,402.2,981.7)""",
            """[11/28/2026 11:47:32][397086,46147][MPMatch]Sending ball hit to opponent: p:(-0.078,1.009,-1.384)  v:(0.495,1.695,8.056)  r:(13535.1,6597.5,-2138.5)"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            sessionId = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newShots.size)
        assertTrue(out.newShots[0].isServe)
        assertFalse(out.newShots[1].isServe)
    }

    // Verifies Authenticated data[0].user and MatchCreated/MatchFinished Players userId/Team/CurrentELO resolution.
    @Test
    fun `parses nested Authenticated user and resolves opponent and winner for away and home matches`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            """[11/28/2026 11:44:37][222266,25335][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"78963129","Ranked":"False","Winner":"1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            """[11/28/2026 11:51:40][644825,75746][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963256","Ranked":"False","Winner":"-1","HomeUserId":"304879","AwayUserId":"1803101","Players":[{"Id":"157926487","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"157926488","userId":"1803101","userName":"RoddNessa_guest","CurrentELO":"2286","Team":"1"}],"Rounds":[]}]}""",
            """[11/28/2026 11:54:48][833540,98382][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"78963256","Ranked":"False","Winner":"1","HomeUserId":"304879","AwayUserId":"1803101","Players":[{"Id":"157926487","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"157926488","userId":"1803101","userName":"RoddNessa_guest","CurrentELO":"2286","Team":"1"}],"Rounds":[]}]}"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            sessionId = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals("304879", out.localPlayerId)
        assertEquals("kinn", out.localPlayerName)
        assertNull(out.currentOpponent)
        assertEquals(2, out.updatedMatches.size)

        val m1 = out.updatedMatches.first { it.matchId == "78963129" }
        assertEquals("hihoney", m1.opponentName)
        assertEquals("2319", m1.opponentElo)
        assertEquals(true, m1.isWinner)
        assertTrue(m1.endedAtMs > m1.startedAtMs)

        val m2 = out.updatedMatches.first { it.matchId == "78963256" }
        assertEquals("RoddNessa_guest", m2.opponentName)
        assertEquals("2286", m2.opponentElo)
        assertEquals(false, m2.isWinner)
        assertTrue(m2.endedAtMs > m2.startedAtMs)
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
