package com.ettcounter.app.parser

import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.ServeSpinTier
import com.ettcounter.app.model.ServeType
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
        assertEquals("2026-11-28", m1.localDate)
        assertEquals("2026-W48", m1.localWeek)
        assertEquals("2026-11", m1.localMonth)
        assertEquals("hihoney", m1.opponentName)
        assertEquals("2319", m1.opponentElo)
        assertEquals(true, m1.isWinner)
        assertTrue(m1.endedAtMs > m1.startedAtMs)

        val m2 = out.updatedMatches.first { it.matchId == "78963256" }
        assertEquals("2026-11-28", m2.localDate)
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

    // Verifies all local shots in a match rally inherit pointWon (including opponent errors/winners) while warmup stays outside matches.
    @Test
    fun `tags all local shots in a rally point with pointWon across local and opponent endings`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            // Free practice / warmup hit before MatchCreated -> matchId must be null
            """[11/28/2026 11:41:10][15000,1000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(8000,0,0)""",
            // MatchCreated starts a match
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // Point 1: Local serve -> opponent returns -> local forehand topspin -> opponent error (SenderLoss) => both local shots won!
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-4000,0,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:52][56500,5150][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:53][57500,5250][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/28/2026 11:41:53][57500,5250][MPMatch]Sending ball hit to opponent: p:(0.40,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(10000,0,0)""",
            """[11/28/2026 11:41:54][58500,5350][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.0,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:55][59500,5450][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 2: Local backhand -> opponent hits winner (SenderWin) => local shot lost!
            """[11/28/2026 11:42:00][64500,6000][GameLogic]setting current state from PrePoint to PostBounce""",
            """[11/28/2026 11:42:01][65500,6100][MPMatch]Sending ball hit to opponent: p:(-0.40,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(-8000,0,0)""",
            """[11/28/2026 11:42:02][66500,6200][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-12.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:03][67500,6300][GameLogic]Local Response:PongGameResponse_SenderWin_DoubleBounce""",
            // Point 3: Local error directly (SenderLoss) => local shot lost!
            """[11/28/2026 11:42:10][74500,7000][GameLogic]setting current state from PrePoint to PostBounce""",
            """[11/28/2026 11:42:11][75500,7100][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.0,6.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:12][76500,7200][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 4: Local direct winner (SenderWin) => local shot won!
            """[11/28/2026 11:42:20][84500,8000][GameLogic]setting current state from PrePoint to PostBounce""",
            """[11/28/2026 11:42:21][85500,8100][MPMatch]Sending ball hit to opponent: p:(0.45,0.95,-1.50)  v:(0.0,1.4,13.0)  r:(12000,0,0)""",
            """[11/28/2026 11:42:22][86500,8200][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(6, out.newShots.size)
        // Shot 0: warmup (no matchId)
        assertNull(out.newShots[0].matchId)
        // Shots 1..5: inside match 78963129
        assertTrue(out.newShots.drop(1).all { it.matchId == "78963129" })
        // Point 1: serve + forehand topspin both won
        assertTrue(out.newShots[1].isServe)
        assertEquals(true, out.newShots[1].pointWon)
        assertEquals(Wing.FOREHAND.name, out.newShots[2].wing)
        assertEquals(true, out.newShots[2].pointWon)
        // Point 2: opponent winner -> local shot lost
        assertEquals(Wing.BACKHAND.name, out.newShots[3].wing)
        assertEquals(false, out.newShots[3].pointWon)
        // Point 3: local unforced error -> local shot lost
        assertEquals(false, out.newShots[4].pointWon)
        // Point 4: local clean winner -> local shot won
        assertEquals(true, out.newShots[5].pointWon)
    }

    // Verifies mid-match parser resume preserves activeMatchId until MatchFinished and leaves subsequent free-hit shots untagged.
    @Test
    fun `mid-match resume tags shots with activeMatchId and clears match context on MatchFinished`() {
        val logLines = listOf(
            """[11/28/2026 11:43:10][120000,14000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(8000,0,0)""",
            """[11/28/2026 11:44:37][222266,25335][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"78963129","Ranked":"False","Winner":"1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            """[11/28/2026 11:45:00][245000,28000][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(-8000,0,0)"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            initialTableSide = TableSide.SIDE_A,
            initialLocalPlayerId = "304879",
            initialLocalPlayerName = "kinn",
            initialActiveMatchId = "78963129",
            initialOpponent = "hihoney",
            initialOpponentElo = "2319",
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newShots.size)
        assertEquals("78963129", out.newShots[0].matchId)
        assertNull(out.newShots[1].matchId)
        assertNull(out.activeMatchId)
        assertNull(out.currentOpponent)
        assertEquals(1, out.updatedMatches.size)
        assertEquals(true, out.updatedMatches.first().isWinner)
    }

    // Verifies true receive-point tracking across returned rallies, missed receives, untouched aces, opponent serve faults, and serveType assignment.
    @Test
    fun `tracks true serve and receive points including untouched aces and opponent serve faults`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // Point 1 (Local Serve: Pendulum Backspin, Light: -35 top, +35 side) -> Local wins
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-12600,12600,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:52][56500,5150][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            // Point 2 (Local Serve: Heavy Reverse-Pendulum Topspin, +25 top, -45 side) -> Local wins
            """[11/28/2026 11:41:55][59000,5400][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:56][59500,5450][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(9000,-16200,0)""",
            """[11/28/2026 11:41:56][59500,5450][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:57][60500,5550][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            // Point 2 (Receive: Untouched opponent ACE -> 0 local hits, localWon = false)
            """[11/28/2026 11:42:00][64000,6000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:01][64500,6050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:01][64500,6050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:01][64800,6080][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:02][65200,6120][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/28/2026 11:42:03][66000,6200][GameLogic]Local Response:PongGameResponse_SenderWin_DoubleBounce""",
            // Point 3 (Receive: Opponent serve FAULT -> 0 local hits, localWon = true)
            """[11/28/2026 11:42:10][74000,7000][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/28/2026 11:42:11][74500,7050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:11][74500,7050][GameLogic]setting current state from PotentialStrictFaultHeight to PostServiceHit""",
            """[11/28/2026 11:42:12][75200,7120][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 4 (Receive: Local returns serve and wins rally -> 1 local hit, localWon = true)
            """[11/28/2026 11:42:20][84000,8000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:21][84500,8050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:21][84500,8050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:21][84800,8080][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:22][85200,8120][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/28/2026 11:42:22][85500,8150][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.4,13.0)  r:(12000,0,0)""",
            """[11/28/2026 11:42:22][85500,8150][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/28/2026 11:42:23][86500,8250][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        // Shot 0 is Pendulum Backspin (Light); Shot 1 is Rev-Pendulum Topspin (Heavy); Shot 2 is the rally receive shot
        assertEquals(3, out.newShots.size)
        assertTrue(out.newShots[0].isServe)
        assertEquals(ServeType.PENDULUM_BACKSPIN.name, out.newShots[0].serveType)
        assertEquals(ServeSpinTier.LIGHT.name, out.newShots[0].serveSpinTier)
        assertTrue(out.newShots[1].isServe)
        assertEquals(ServeType.REV_PENDULUM_TOPSPIN.name, out.newShots[1].serveType)
        assertEquals(ServeSpinTier.HEAVY.name, out.newShots[1].serveSpinTier)
        assertFalse(out.newShots[2].isServe)
        assertNull(out.newShots[2].serveType)
        assertNull(out.newShots[2].serveSpinTier)

        // All 5 points recorded: 2 serve aces (1 shot each), 1 receive ace (1 shot), 1 opp fault (1 shot), 1 2-shot receive win
        assertEquals(5, out.newPoints.size)
        assertTrue(out.newPoints[0].isLocalServe)
        assertTrue(out.newPoints[0].localWon)
        assertEquals(1, out.newPoints[0].localHitCount)
        assertEquals(1, out.newPoints[0].totalShotCount)

        assertTrue(out.newPoints[1].isLocalServe)
        assertTrue(out.newPoints[1].localWon)
        assertEquals(1, out.newPoints[1].localHitCount)
        assertEquals(1, out.newPoints[1].totalShotCount)

        assertFalse(out.newPoints[2].isLocalServe)
        assertFalse(out.newPoints[2].localWon)
        assertEquals(0, out.newPoints[2].localHitCount)
        assertEquals(1, out.newPoints[2].totalShotCount)

        assertFalse(out.newPoints[3].isLocalServe)
        assertTrue(out.newPoints[3].localWon)
        assertEquals(0, out.newPoints[3].localHitCount)
        assertEquals(1, out.newPoints[3].totalShotCount)

        assertFalse(out.newPoints[4].isLocalServe)
        assertTrue(out.newPoints[4].localWon)
        assertEquals(1, out.newPoints[4].localHitCount)
        assertEquals(2, out.newPoints[4].totalShotCount)
    }

    // Verifies totalShotCount accurately counts both local and opponent hits across longer rallies (3rd, 5-9, 10+ shots).
    @Test
    fun `counts totalShotCount across both players in multi-shot rallies`() {
        val lines = mutableListOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // 10-shot rally starting with local serve (5 local + 5 opponent = 10 total)
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit"""
        )
        var t = 56000L
        var f = 5100L
        repeat(4) {
            lines.add("""[11/28/2026 11:41:52][$t,$f][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""")
            t += 500L; f += 50L
            lines.add("""[11/28/2026 11:41:53][$t,$f][GameLogic]setting current state from PostBounce to PostHit""")
            lines.add("""[11/28/2026 11:41:53][$t,$f][MPMatch]Sending ball hit to opponent: p:(0.40,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(10000,0,0)""")
            t += 500L; f += 50L
        }
        // Opponent 10th ball misses far side -> local wins on 10-shot rally
        lines.add("""[11/28/2026 11:41:57][$t,$f][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""")
        t += 500L; f += 50L
        lines.add("""[11/28/2026 11:41:58][$t,$f][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""")

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        lines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(1, out.newPoints.size)
        assertEquals(5, out.newPoints[0].localHitCount)
        assertEquals(10, out.newPoints[0].totalShotCount)
        assertTrue(out.newPoints[0].localWon)
    }
}
