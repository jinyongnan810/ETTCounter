package com.ettcounter.common.parser

import com.ettcounter.common.data.db.DoublesPlayerStatsCodec
import com.ettcounter.common.model.DominantHand
import com.ettcounter.common.model.DoublesPlayerRole
import com.ettcounter.common.model.TableSide
import org.junit.Assume.assumeTrue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

// Unit tests verifying ETT log line parsing, deduplication, scores, opponent POV, free-practice rallies, and watermark resumes.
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
        assertEquals(1, out.newlyIngestedShotCount)
        assertEquals(1, out.freePracticeDeltas.size)
        val fp = out.freePracticeDeltas.first().stats
        assertEquals(1, fp.totalRallyShots)
        assertEquals(1, fp.forehandCount)
        assertEquals(1, fp.topspinCount)
        assertTrue(fp.maxSpeedMps > 14.0f)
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

        assertEquals(1, out.newlyIngestedShotCount)
        val fp = out.freePracticeDeltas.first().stats
        assertEquals(1, fp.serveCount)
        assertEquals(0, fp.totalRallyShots)
        assertEquals(1, fp.straightBackspinServeCount)
        assertEquals(1, fp.serveLightCount)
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

        assertEquals(1, out.newlyIngestedShotCount)
        assertEquals(1, out.freePracticeDeltas.first().stats.serveCount)
    }

    // Verifies multiplayer warmup serves using Sending ball toss + Sending ball hit are counted as serves.
    @Test
    fun `multiplayer warmup toss followed by Sending ball hit is counted as serve`() {
        val logLines = listOf(
            """[11/28/2026 11:47:30][395150,45916][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:47:30][395152,45916][MPMatch]Sending ball toss to opponent: p:(0.122,1.316,-1.564)  v:(0.304,2.090,-0.771)""",
            """[11/28/2026 11:47:30][395652,45975][MPMatch]Sending ball hit to opponent: p:(0.265,1.156,-1.926)  v:(-0.253,-0.530,4.819)  r:(11780.2,402.2,981.7)""",
            """[11/28/2026 11:47:32][397086,46147][MPMatch]Sending ball hit to opponent: p:(-0.078,1.009,-1.384)  v:(0.495,1.695,8.056)  r:(13535.1,6597.5,-2138.5)""",
            """[11/28/2026 11:47:35][Info]Closed file at 11/28/2026 11:47:35"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newlyIngestedShotCount)
        val fp = out.freePracticeDeltas.first().stats
        assertEquals(1, fp.serveCount)
        assertEquals(1, fp.totalRallyShots)
        assertEquals(1, fp.totalRallies)
        assertEquals(1, fp.within3Count)
    }

    // Verifies Authenticated data[0].user, opponent hand, Snapshot RoundScores, and MatchCreated/MatchFinished resolution.
    @Test
    fun `parses Authenticated user, opponent hand, and Snapshot RoundScores for matches`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:36][41483,3681][Trackables-Info]OnEnable Trackable Prefab:Quest3TouchLeftModel(hihoney)""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            """Snapshot reads: {"PlayerIds":[1649434,304879],"PlayerNames":["hihoney","kinn"],"RoundScores":[[8,11],[9,11]],"MatchId":"78963129","MatchWinner":"304879"}""",
            """[11/28/2026 11:44:37][222266,25335][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"78963129","Ranked":"False","Winner":"1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[{"Id":"1","RoundNumber":"0","HomeScore":"8","AwayScore":"11"},{"Id":"2","RoundNumber":"0","HomeScore":"9","AwayScore":"10"}]}]}""",
            """[11/28/2026 11:51:35][640067,75193][Trackables-Info]OnEnable Trackable Prefab:Quest3TouchRightModel(RoddNessa_guest)""",
            """[11/28/2026 11:51:40][644825,75746][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963256","Ranked":"False","Winner":"-1","HomeUserId":"304879","AwayUserId":"1803101","Players":[{"Id":"157926487","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"157926488","userId":"1803101","userName":"RoddNessa_guest","CurrentELO":"2286","Team":"1"}],"Rounds":[]}]}""",
            """    FullSnapshot reads {"PlayerIds":[304879,1803101],"PlayerNames":["kinn","RoddNessa_guest"],"RoundScores":[[7,11],[5,11]],"MatchId":"78963256","MatchWinner":"1803101"}""",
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
        assertEquals(2, out.matchUpdates.size)

        val m1 = out.matchUpdates.first { it.matchId == "78963129" }
        assertEquals("2026-11-28", m1.localDate)
        assertEquals("hihoney", m1.opponentName)
        assertEquals("2319", m1.opponentElo)
        assertEquals(DominantHand.RIGHT.name, m1.opponentHand)
        assertEquals(true, m1.isWinner)
        assertEquals(2, m1.localSetsWon)
        assertEquals(0, m1.opponentSetsWon)
        assertEquals("11-8, 11-9", m1.roundScores)
        assertTrue(m1.endedAtMs > m1.startedAtMs)

        val m2 = out.matchUpdates.first { it.matchId == "78963256" }
        assertEquals("2026-11-28", m2.localDate)
        assertEquals("RoddNessa_guest", m2.opponentName)
        assertEquals("2286", m2.opponentElo)
        assertEquals(DominantHand.LEFT.name, m2.opponentHand)
        assertEquals(false, m2.isWinner)
        assertEquals(0, m2.localSetsWon)
        assertEquals(2, m2.opponentSetsWon)
        assertEquals("7-11, 5-11", m2.roundScores)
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
        assertEquals(1, out.newlyIngestedShotCount)
        assertEquals(1, out.freePracticeDeltas.first().stats.backhandCount)
    }

    // Verifies all local and opponent shots in a match rally inherit win/loss while warmup stays in free_practice_days.
    @Test
    fun `aggregates local and opponent match shot wins while keeping warmup in free practice`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            // Free practice / warmup hit before MatchCreated -> freePracticeDeltas
            """[11/28/2026 11:41:10][15000,1000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(8000,0,0)""",
            // Opponent left-handed controller prefab
            """[11/28/2026 11:41:36][41483,3681][Trackables-Info]OnEnable Trackable Prefab:Quest3TouchRightModel(hihoney)""",
            // MatchCreated starts a match
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // Point 1: Local serve -> opponent returns -> local forehand topspin -> opponent returns -> opponent error => both local shots won!
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-4000,0,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:52][56500,5150][MPMatch]Received ball hit from opponent: p:(0.40,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:53][57500,5250][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/28/2026 11:41:53][57500,5250][MPMatch]Sending ball hit to opponent: p:(0.40,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(10000,0,0)""",
            """[11/28/2026 11:41:54][58500,5350][MPMatch]Received ball hit from opponent: p:(0.40,1.0,1.5)  v:(0.0,1.0,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:55][59500,5450][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 2: Local backhand -> opponent hits winner => local shot lost, opponent shot won!
            """[11/28/2026 11:42:00][64500,6000][GameLogic]setting current state from PrePoint to PostBounce""",
            """[11/28/2026 11:42:01][65500,6100][MPMatch]Sending ball hit to opponent: p:(-0.40,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(-8000,0,0)""",
            """[11/28/2026 11:42:02][66500,6200][MPMatch]Received ball hit from opponent: p:(0.40,1.0,1.5)  v:(0.0,1.2,-12.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:03][67500,6300][GameLogic]Local Response:PongGameResponse_SenderWin_DoubleBounce""",
            // Point 3: Local error directly => local shot lost
            """[11/28/2026 11:42:10][74500,7000][GameLogic]setting current state from PrePoint to PostBounce""",
            """[11/28/2026 11:42:11][75500,7100][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.0,6.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:12][76500,7200][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 4: Local direct winner => local shot won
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

        // 1 warmup shot in freePracticeDeltas, 5 local shots in matchUpdates
        assertEquals(6, out.newlyIngestedShotCount)
        assertEquals(1, out.freePracticeDeltas.single().stats.totalRallyShots)

        val m = out.matchUpdates.single()
        assertEquals(1, m.statsDelta.serveCount)
        assertEquals(4, m.statsDelta.totalRallyShots)
        assertEquals(1, m.shotWinsDelta.serveDecidedShots)
        assertEquals(1, m.shotWinsDelta.serveWonShots)
        assertEquals(4, m.shotWinsDelta.rallyDecidedShots)
        assertEquals(2, m.shotWinsDelta.rallyWonShots)
        assertEquals(2, m.shotWinsDelta.fhDecidedShots)
        assertEquals(2, m.shotWinsDelta.fhWonShots)
        assertEquals(2, m.shotWinsDelta.bhDecidedShots)
        assertEquals(0, m.shotWinsDelta.bhWonShots)

        // Opponent is LEFT-handed on SIDE_B; pos.x = +0.40 -> sideSign = -1, handSign = -1 => lat = +0.40 -> FOREHAND!
        assertEquals(DominantHand.LEFT.name, m.opponentHand)
        assertEquals(3, m.opponentStatsDelta.totalRallyShots)
        assertEquals(3, m.opponentStatsDelta.forehandCount)
        assertEquals(3, m.opponentShotWinsDelta.rallyDecidedShots)
        assertEquals(1, m.opponentShotWinsDelta.rallyWonShots)
    }

    // Verifies mid-match parser resume preserves activeMatchId until MatchFinished and routes trailing shots to free practice.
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
            initialOpponentHand = DominantHand.RIGHT,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newlyIngestedShotCount)
        assertEquals(1, out.freePracticeDeltas.single().stats.totalRallyShots)
        val match = out.matchUpdates.single()
        assertEquals("78963129", match.matchId)
        assertEquals(1, match.statsDelta.totalRallyShots)
        assertEquals(true, match.isWinner)
        assertNull(out.activeMatchId)
        assertNull(out.currentOpponent)
    }

    // Verifies true serve/receive tracking across returned rallies, touched-and-failed receives, untouched serves, opponent serve faults, and serveType assignment.
    @Test
    fun `tracks true serve and receive points including unreturned serves, failed receives, and opponent serve faults`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // Point 1 (Local Serve: Pendulum Backspin, Light: -35 top, +35 side) -> Local wins untouched (1 shot)
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-12600,12600,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:52][56500,5150][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            // Point 2 (Local Serve: Heavy Reverse-Pendulum Topspin, +25 top, -45 side) -> Opponent touches and fails to return (2 shots)
            """[11/28/2026 11:41:55][59000,5400][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:56][59500,5450][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(9000,-16200,0)""",
            """[11/28/2026 11:41:56][59500,5450][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:56][59800,5480][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:41:57][60200,5520][MPMatch]Received ball hit from opponent: p:(0.10,0.95,1.50)  v:(0.0,-0.3,-8.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:57][60200,5520][GameLogic]setting current state from PostServiceBounce to PostHit""",
            """[11/28/2026 11:41:58][61000,5600][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 3 (Receive: Untouched opponent serve -> 0 local hits, localWon = false)
            """[11/28/2026 11:42:00][64000,6000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:01][64500,6050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:01][64500,6050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:01][64800,6080][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:02][65200,6120][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/28/2026 11:42:03][66000,6200][GameLogic]Local Response:PongGameResponse_SenderWin_DoubleBounce""",
            // Point 4 (Receive: Local touches opponent serve and mis-hits downward/out -> 1 local hit, localWon = false)
            """[11/28/2026 11:42:05][69000,6500][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:06][69500,6550][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:06][69500,6550][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:06][69800,6580][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:07][70200,6620][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,-2.0,0.2)  r:(0,0,0)""",
            """[11/28/2026 11:42:08][71000,6700][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 5 (Receive: Opponent serve FAULT -> 0 local hits, localWon = true)
            """[11/28/2026 11:42:10][74000,7000][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/28/2026 11:42:11][74500,7050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:11][74500,7050][GameLogic]setting current state from PotentialStrictFaultHeight to PostServiceHit""",
            """[11/28/2026 11:42:12][75200,7120][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // Point 6 (Receive: Local returns serve and wins rally -> 1 local hit, localWon = true)
            """[11/28/2026 11:42:20][84000,8000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:21][84500,8050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:21][84500,8050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:21][84800,8080][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:22][85200,8120][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/28/2026 11:42:22][85500,8150][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.4,13.0)  r:(12000,0,0)""",
            """[11/28/2026 11:42:22][85500,8150][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/28/2026 11:42:23][86500,8250][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            // Point 7 (Local Serve: Opponent returns, local hits 3rd ball winner -> 3 shots, NOT unreturned serve)
            """[11/28/2026 11:42:25][89000,8500][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:26][89500,8550][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:26][89500,8550][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:26][89800,8580][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/28/2026 11:42:27][90200,8620][MPMatch]Received ball hit from opponent: p:(0.10,0.95,1.50)  v:(0.0,1.2,-10.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:27][90200,8620][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[11/28/2026 11:42:28][90700,8670][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.4,13.0)  r:(12000,0,0)""",
            """[11/28/2026 11:42:28][90700,8670][GameLogic]setting current state from PostBounce to PostHit""",
            """[11/28/2026 11:42:29][91500,8750][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val m = out.matchUpdates.single()
        assertEquals(3, m.statsDelta.serveCount)
        assertEquals(2, m.statsDelta.totalRallyShots)
        assertEquals(1, m.statsDelta.pendulumBackspinCount)
        assertEquals(1, m.statsDelta.revPendulumTopspinCount)
        assertEquals(1, m.statsDelta.serveLightCount)
        assertEquals(1, m.statsDelta.serveHeavyCount)

        // Opponent stats: 4 serves + 2 rally shots
        assertEquals(4, m.opponentStatsDelta.serveCount)
        assertEquals(4, m.opponentStatsDelta.flatServeCount)

        // All 7 points recorded: 2 unreturned serves (1-shot untouched + 2-shot opp failed receive), 1 3-shot serve win,
        // 2 failed receives (1 untouched + 1 local mis-hit), 1 opp fault, 1 2-shot receive win
        assertEquals(7, m.statsDelta.totalRallies)
        assertEquals(7, m.statsDelta.within3Count)
        assertEquals(3, m.pointWinsDelta.serveTotalPoints)
        assertEquals(3, m.pointWinsDelta.serveWonPoints)
        assertEquals(2, m.pointWinsDelta.serveUnreturnedCount)
        assertEquals(0, m.pointWinsDelta.serveFaultCount)
        assertEquals(4, m.pointWinsDelta.receiveTotalPoints)
        assertEquals(2, m.pointWinsDelta.receiveWonPoints)
        assertEquals(2, m.pointWinsDelta.receiveErrorCount)
        assertEquals(1, m.pointWinsDelta.receiveOpponentFaultCount)
        assertEquals(5, m.pointWinsDelta.within3Won)
    }

    // Verifies local and opponent serve faults are counted across net faults, mis-hits, whiffs, and ignores let resets.
    @Test
    fun `tracks local and opponent serve faults across net faults, mis-hits, whiffs, and ignores let resets`() {
        val logLines = listOf(
            """[11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/28/2026 11:41:00][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // 1. Local classified serve into the net -> serveTotalPoints +1, serveFaultCount +1
            """[11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-4000,0,0)""",
            """[11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:41:52][56500,5150][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            // 2. Local downward/backward mis-hit serve rejected by StrokeClassifier -> serveTotalPoints +1, serveFaultCount +1
            """[11/28/2026 11:41:55][59000,5400][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:41:56][59500,5450][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-2.5,0.1)  r:(0,0,0)""",
            """[11/28/2026 11:41:57][60500,5550][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitNearSide""",
            // 3. Local whiffed toss / strict toss fault (Sending ball toss with no hit) -> serveTotalPoints +1, serveFaultCount +1
            """[11/28/2026 11:42:00][64000,6000][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/28/2026 11:42:00][64100,6010][MPMatch]Sending ball toss to opponent: p:(0.12,1.31,-1.56)  v:(0.30,2.09,-0.77)""",
            """[11/28/2026 11:42:02][66000,6200][GameLogic]Local Response:PongGameResponse_SenderLoss_DidNotHitNearSide""",
            // 4. Local serve followed by Reset (let) -> must NOT increment serveTotalPoints or serveFaultCount
            """[11/28/2026 11:42:05][69000,6500][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:06][69500,6550][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-4000,0,0)""",
            """[11/28/2026 11:42:06][69500,6550][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:07][70500,6650][GameLogic]Local Response:PongGameResponse_Reset""",
            // 5a. Opponent whiffed toss fault -> receiveTotalPoints +1, receiveWonPoints +1, receiveOpponentFaultCount +1
            """[11/28/2026 11:42:10][74000,7000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:10][74100,7010][MPMatch]Received ball toss from opponent: pos:(-0.03,1.27,1.74) vel:(0.0,1.8,-0.1) rrate:(0,0,0)""",
            """[11/28/2026 11:42:12][76000,7200][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitNearSide""",
            // 5b. Opponent net serve fault -> receiveTotalPoints +1, receiveWonPoints +1, receiveOpponentFaultCount +1
            """[11/28/2026 11:42:15][79000,7500][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/28/2026 11:42:16][79500,7550][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:42:16][79500,7550][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/28/2026 11:42:17][80500,7650][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val m = out.matchUpdates.single()
        assertEquals(3, m.pointWinsDelta.serveTotalPoints)
        assertEquals(0, m.pointWinsDelta.serveWonPoints)
        assertEquals(3, m.pointWinsDelta.serveFaultCount)
        assertEquals(2, m.pointWinsDelta.receiveTotalPoints)
        assertEquals(2, m.pointWinsDelta.receiveWonPoints)
        assertEquals(2, m.pointWinsDelta.receiveOpponentFaultCount)
    }

    // Verifies PongGameResponse_ServiceFault_* responses, strict serve states, TossLow re-serves, and dead-ball PrePoint hits.
    @Test
    fun `parses ServiceFault_DidNotHitFarSide, ServiceFault_DidNotHitNearSide, strict serve states, TossLow re-serves, and dead-ball PrePoint hits`() {
        val logLines = listOf(
            """[11/29/2026 18:20:50][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[11/29/2026 18:20:51][5000,200][RoomPosition]calling MoveUserIntoPosition(TableSideB)""",
            """[11/29/2026 18:20:52][6000,300][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78984991","Ranked":"True","Winner":"-1","HomeUserId":"3333174","AwayUserId":"304879","Players":[{"Id":"1","userId":"3333174","userName":"jacobAnakin","CurrentELO":"2465","Team":"0"},{"Id":"2","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}""",
            // 1. Opponent serve edge bounce-back: PostToss -> PostServiceHit -> Received ball hit -> PostServiceBounce -> ServiceFault_DidNotHitFarSide
            """[11/29/2026 18:22:39][10000,1000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/29/2026 18:22:39][10001,1000][MPMatch]Received ball toss from opponent: pos:(0.31,1.22,-1.88) vel:(0.37,1.97,-0.3) rrate:(0,0,0)""",
            """[11/29/2026 18:22:40][10500,1060][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/29/2026 18:22:40][10501,1060][MPMatch]Received ball hit from opponent: pos:(0.48,1.02,-2.04) vel:(-0.27,-2.20,6.66) rrate:(-8434,5854,-1169)""",
            """[11/29/2026 18:22:40][10600,1072][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/29/2026 18:22:41][11500,1180][GameLogic]Local Response:PongGameResponse_ServiceFault_DidNotHitFarSide""",
            """[11/29/2026 18:22:41][11500,1180][GameLogic]Remote Response:PongGameResponse_ServiceFault_DidNotHitFarSide""",
            """[11/29/2026 18:22:41][11500,1180][GameLogic]setting current state from PostServiceBounce to PrePoint""",
            // 2. Opponent strict-height serve miss: PotentialStrictFaultHeight -> PostServiceStrictHitHeight -> ServiceFault_DidNotHitNearSide
            """[11/29/2026 18:24:09][20000,2000][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/29/2026 18:24:09][20001,2000][MPMatch]Received ball toss from opponent: pos:(0.24,1.22,-1.80) vel:(0.45,1.78,-0.53) rrate:(0,0,0)""",
            """[11/29/2026 18:24:10][20500,2060][GameLogic]setting current state from PotentialStrictFaultHeight to PostServiceStrictHitHeight""",
            """[11/29/2026 18:24:10][20501,2060][MPMatch]Received ball hit from opponent: pos:(0.43,1.01,-2.04) vel:(-0.12,-2.18,6.01) rrate:(-6328,4644,-860)""",
            """[11/29/2026 18:24:10][20600,2072][GameLogic]Local Response:PongGameResponse_ServiceFault_DidNotHitNearSide""",
            """[11/29/2026 18:24:10][20600,2072][GameLogic]setting current state from PostServiceStrictHitHeight to PrePoint""",
            // 3. Opponent net-clip serve fault: PostServiceBounce -> PotentialLet -> ServiceFault_DidNotHitFarSide
            """[11/29/2026 18:24:22][30000,3000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/29/2026 18:24:22][30001,3000][MPMatch]Received ball toss from opponent: pos:(0.30,1.20,-1.80) vel:(0.30,1.90,-0.4) rrate:(0,0,0)""",
            """[11/29/2026 18:24:23][30500,3060][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/29/2026 18:24:23][30501,3060][MPMatch]Received ball hit from opponent: pos:(0.35,1.04,-1.96) vel:(0.01,-0.22,7.49) rrate:(-6767,5462,-1774)""",
            """[11/29/2026 18:24:23][30700,3084][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[11/29/2026 18:24:23][30750,3090][GameLogic]setting current state from PostServiceBounce to PotentialLet""",
            """[11/29/2026 18:24:23][30900,3108][GameLogic]Remote Response:PongGameResponse_ServiceFault_DidNotHitFarSide""",
            """[11/29/2026 18:24:23][30900,3108][GameLogic]setting current state from PotentialLet to PrePoint""",
            // 4. Opponent TossLow re-serve + dead-ball batting in PrePoint -> must NOT award a point/fault or pollute next point
            """[11/29/2026 18:25:00][40000,4000][GameLogic]setting current state from PrePoint to PotentialStrictFaultHeight""",
            """[11/29/2026 18:25:00][40001,4000][MPMatch]Received ball toss from opponent: pos:(0.25,1.22,-1.85) vel:(0.39,1.75,-0.5) rrate:(0,0,0)""",
            """[11/29/2026 18:25:01][40500,4060][GameLogic]setting current state from PotentialStrictFaultHeight to PostServiceStrictHitHeight""",
            """[11/29/2026 18:25:01][40501,4060][MPMatch]Received ball hit from opponent: pos:(0.42,1.02,-2.05) vel:(-0.19,-2.16,7.23) rrate:(-4579,5290,-641)""",
            """[11/29/2026 18:25:01][40600,4072][GameLogic]setting current state from PostServiceStrictHitHeight to PostServiceStrictBounceHeight""",
            """[11/29/2026 18:25:01][40900,4108][GameLogic]Remote Response:PongGameResponse_ServiceFault_TossLow""",
            """[11/29/2026 18:25:01][40901,4108][GameLogic]Changing [pointRunning] from [True] to [False] from changeIndex:1002""",
            """[11/29/2026 18:25:01][40902,4108][GameLogic]setting current state from PostServiceStrictBounceHeight to PrePoint""",
            """[11/29/2026 18:25:01][41000,4120][MPMatch]Sending ball hit to opponent: p:(0.63,0.95,1.47)  v:(-2.21,2.27,-4.64)  r:(14133,-2883,-5717)""",
            // 5. Local serve fault via PongGameResponse_ServiceFault_DidNotHitFarSide
            """[11/29/2026 18:25:10][50000,5000][GameLogic]setting current state from PrePoint to PostToss""",
            """[11/29/2026 18:25:10][50001,5000][MPMatch]Sending ball toss to opponent: p:(-0.19,1.33,1.66)  v:(-0.11,3.45,0.60)""",
            """[11/29/2026 18:25:11][50500,5060][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[11/29/2026 18:25:11][50501,5060][MPMatch]Sending ball hit to opponent: p:(-0.26,1.08,2.08)  v:(1.28,-1.07,-5.59)  r:(13623,2673,-1000)""",
            """[11/29/2026 18:25:12][51500,5180][GameLogic]Local Response:PongGameResponse_ServiceFault_DidNotHitFarSide""",
            """[11/29/2026 18:25:12][51500,5180][GameLogic]setting current state from PostServiceHit to PrePoint"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.29.2026.11.38.13.AM.log",
            fileStartTimeMs = 1_795_920_050_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val m = out.matchUpdates.single()
        assertEquals(1, m.statsDelta.serveCount)
        assertEquals(0, m.statsDelta.totalRallyShots)
        assertEquals(4, m.opponentStatsDelta.serveCount)
        assertEquals(0, m.opponentStatsDelta.totalRallyShots)
        assertEquals(3, m.opponentShotWinsDelta.serveDecidedShots)
        assertEquals(0, m.opponentShotWinsDelta.serveWonShots)
        assertEquals(1, m.pointWinsDelta.serveTotalPoints)
        assertEquals(0, m.pointWinsDelta.serveWonPoints)
        assertEquals(1, m.pointWinsDelta.serveFaultCount)
        assertEquals(3, m.pointWinsDelta.receiveTotalPoints)
        assertEquals(3, m.pointWinsDelta.receiveWonPoints)
        assertEquals(3, m.pointWinsDelta.receiveOpponentFaultCount)
    }

    // Verifies totalShotCount accurately counts both local and opponent hits across longer rallies (10+ shots).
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

        val m = out.matchUpdates.single()
        assertEquals(1, m.statsDelta.totalRallies)
        assertEquals(1, m.statsDelta.tenPlusCount)
        assertEquals(1, m.pointWinsDelta.tenPlusWon)
    }

    // Verifies Free Practice counts toss-delimited rallies across both sides while keeping toss-less strokes out of rally length.
    @Test
    fun `free practice counts toss-delimited rallies across both sides and ignores toss-less feeds for rally length`() {
        val logLines = listOf(
            """[11/28/2026 11:40:55][1000,50][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            // Toss-less strokes (ball machine / feed): 2 local strokes -> should count in strokes, NOT rallies
            """[11/28/2026 11:41:00][5000,200][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(8000,0,0)""",
            """[11/28/2026 11:41:02][7000,400][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.5,7.5)  r:(-4000,0,0)""",
            // Rally 1 (between tosses): local toss -> local serve -> opp -> local -> opp -> local -> opp (6 total shots => 5..9 bucket)
            """[11/28/2026 11:41:10][15000,1000][MPMatch]Sending ball toss to opponent: p:(0.12,1.31,-1.56)  v:(0.30,2.09,-0.77)""",
            """[11/28/2026 11:41:11][15500,1050][MPMatch]Sending ball hit to opponent: p:(0.26,1.15,-1.92)  v:(-0.25,-0.53,4.81)  r:(11780,402,981)""",
            """[11/28/2026 11:41:12][16500,1150][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:13][17500,1250][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(8000,0,0)""",
            """[11/28/2026 11:41:14][18500,1350][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:15][19500,1450][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(8000,0,0)""",
            """[11/28/2026 11:41:16][20500,1550][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)""",
            // Rally 2 (opponent toss -> closes Rally 1! opp serve + local return = 2 shots => within3 bucket, closed by Closed file)
            """[11/28/2026 11:41:20][25000,2000][MPMatch]Received ball toss from opponent: pos:(-0.03,1.27,1.74) vel:(1.01,1.59,-0.27) rrate:(0,0,0)""",
            """[11/28/2026 11:41:21][25500,2050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9)  v:(0.0,-0.5,-5.0)  r:(0,0,0)""",
            """[11/28/2026 11:41:22][26500,2150][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(8000,0,0)""",
            """[11/28/2026 11:41:25][Info]Closed file at 11/28/2026 11:41:25"""
        )

        val parser = EttLogParser(
            fileName = "ALL-11.28.2026.11.40.55.AM.log",
            fileStartTimeMs = 1_795_833_655_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val fp = out.freePracticeDeltas.single().stats
        // 1 serve + 5 rally shots (including 2 toss-less + 2 in Rally 1 + 1 in Rally 2)
        assertEquals(1, fp.serveCount)
        assertEquals(5, fp.totalRallyShots)
        // 2 toss-delimited rallies: Rally 1 (6 shots -> 6..9) and Rally 2 (2 shots -> <=3 & <=5)
        assertEquals(2, fp.totalRallies)
        assertEquals(1, fp.within3Count)
        assertEquals(1, fp.within5Count)
        assertEquals(1, fp.sixToNineCount)
        assertEquals(0, fp.tenPlusCount)
        // Serve peak spin (11780 deg/s ~= 32.72 rev/s topspin) is included in maxTopRevPerSec even if rally peak is lower.
        assertEquals(11780f / 360f, fp.maxTopRevPerSec, 0.2f)
    }

    @Test
    fun `rolls back speculative Local Response on gameLogicHeld changeIndex 8 and ignores vertical spawner packet`() {
        val logLines = listOf(
            """[12/01/2026 16:07:05][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[12/01/2026 16:07:06][4000,150][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[12/01/2026 16:07:10][5000,200][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"79019999","Ranked":"True","Winner":"-1","HomeUserId":"304879","AwayUserId":"999999","Players":[{"Id":"1","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"2","userId":"999999","userName":"opp","CurrentELO":"2200","Team":"1"}],"Rounds":[]}]}""",
            // Dead warmup stroke before first PrePoint->PostToss must be ignored
            """[12/01/2026 16:07:11][5500,220][MPMatch]Sending ball hit to opponent: p:(0.30,0.95,-1.50)  v:(0.0,1.2,8.0)  r:(4000,0,0)""",
            // Vertical ball-spawner packet (horiz speed == 0) must be ignored
            """[12/01/2026 16:07:15][8000,400][GameLogic]setting current state from PrePoint to PostToss""",
            """[12/01/2026 16:07:16][8500,450][MPMatch]Received ball hit from opponent: pos:(0.00,1.25,1.55) vel:(0.00,-1.40,0.00) rrate:(0,0,0)""",
            // Actual serve and speculative Local Response rolled back by changeIndex:8
            """[12/01/2026 16:07:17][9000,500][MPMatch]Sending ball hit to opponent: p:(0.25,1.10,-1.90)  v:(0.0,-0.4,5.5)  r:(-14400,3600,0)""",
            """[12/01/2026 16:07:17][9000,500][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[12/01/2026 16:07:17][9200,520][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[12/01/2026 16:07:18][9500,550][GameLogic]Changing [gameLogicHeld] from [False] to [True] (changeIndex:7)""",
            """[12/01/2026 16:07:18][9510,551][GameLogic]Local Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            """[12/01/2026 16:07:18][9600,560][GameLogic]Changing [gameLogicHeld] from [True] to [False] (changeIndex:8)""",
            """[12/01/2026 16:07:18][9610,561][MPMatch]Received ball hit from opponent: pos:(0.10,0.95,1.50) vel:(0.0,1.2,-9.0) rrate:(0,0,0)""",
            """[12/01/2026 16:07:19][9620,562][GameLogic]setting current state from PostServiceBounce to PostBounce""",
            """[12/01/2026 16:07:19][10100,610][GameLogic]Local Response:PongGameResponse_SenderWin_OpponentDidNotHit""",
            """[12/01/2026 16:07:19][10110,611][GameLogic]Changing [pointRunning] from [True] to [False] (changeIndex:9)"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.01.2026.4.07.05.PM.log",
            fileStartTimeMs = 1_796_096_825_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val m = out.matchUpdates.single()
        assertEquals(1, m.statsDelta.serveCount)
        assertEquals(0, m.statsDelta.totalRallyShots)
        assertEquals(40f, m.statsDelta.maxBackRevPerSec, 0.2f)
        assertEquals(10f, m.statsDelta.maxSideRevPerSec, 0.2f)
        // Exactly 1 decided point (not 2!), won by opponent (lastHitter = OPPONENT, ReceiverWin)
        assertEquals(1, m.pointWinsDelta.serveTotalPoints)
        assertEquals(0, m.pointWinsDelta.serveWonPoints)
        assertEquals(0, m.pointWinsDelta.serveUnreturnedCount)
        // Opponent hit count excludes vertical spawner packet
        assertEquals(1, m.opponentStatsDelta.totalRallyShots)
    }

    @Test
    fun `infers local return via MirrorSpace and closes free practice rally on 6s idle`() {
        val logLines = listOf(
            """[12/01/2026 16:07:05][3000,100][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            // Free practice toss-started rally with 5 shots (must stay in within5, NOT sixToNine) and close on 6s gap
            """[12/01/2026 16:07:10][10000,500][MPMatch]Sending ball toss to opponent: p:(0.10,1.30,-1.50) v:(0.2,2.0,-0.5)""",
            """[12/01/2026 16:07:11][10500,550][MPMatch]Sending ball hit to opponent: p:(0.25,1.10,-1.90) v:(0.0,-0.4,5.5) r:(0,0,0)""",
            """[12/01/2026 16:07:12][11500,650][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5) v:(0.0,1.2,-6.0) r:(0,0,0)""",
            """[12/01/2026 16:07:13][12500,750][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50) v:(0.0,1.5,8.0) r:(0,0,0)""",
            """[12/01/2026 16:07:14][13500,850][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5) v:(0.0,1.2,-6.0) r:(0,0,0)""",
            """[12/01/2026 16:07:15][14500,950][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50) v:(0.0,1.5,8.0) r:(0,0,0)""",
            // 7-second gap -> triggers 6s idle closure before next warmup hit
            """[12/01/2026 16:07:22][21500,1650][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50) v:(0.0,1.5,8.0) r:(0,0,0)""",
            // Switch into match: opponent serves, MirrorSpace records local return contact without Sending ball hit
            """[12/01/2026 16:07:30][30000,2500][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[12/01/2026 16:07:31][31000,2600][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"79020001","Ranked":"False","Winner":"-1","HomeUserId":"304879","AwayUserId":"999999","Players":[{"Id":"1","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"2","userId":"999999","userName":"opp","CurrentELO":"2200","Team":"1"}],"Rounds":[]}]}""",
            """[12/01/2026 16:07:35][35000,3000][GameLogic]setting current state from PrePoint to PostToss""",
            """[12/01/2026 16:07:36][35500,3050][MPMatch]Received ball hit from opponent: p:(0.0,1.1,1.9) v:(0.0,-0.5,-5.5) r:(0,0,0)""",
            """[12/01/2026 16:07:36][35500,3050][GameLogic]setting current state from PostToss to PostServiceHit""",
            """[12/01/2026 16:07:36][35800,3080][GameLogic]setting current state from PostServiceHit to PostServiceBounce""",
            """[12/01/2026 16:07:37][36200,3120][MirrorSpace]Contact pos:(0.20,0.90,-1.40)""",
            """[12/01/2026 16:07:38][37000,3200][GameLogic]Remote Response:PongGameResponse_SenderWin_OpponentDidNotHit"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.01.2026.4.07.05.PM.log",
            fileStartTimeMs = 1_796_096_825_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        val fp = out.freePracticeDeltas.single().stats
        assertEquals(1, fp.totalRallies)
        assertEquals(1, fp.within5Count)
        assertEquals(0, fp.sixToNineCount)

        val m = out.matchUpdates.single()
        assertEquals(1, m.pointWinsDelta.receiveTotalPoints)
        assertEquals(0, m.pointWinsDelta.receiveWonPoints)
        assertEquals(1, m.pointWinsDelta.receiveErrorCount)
    }

    // Verifies custom-room matches and rallies between other players do not create matches or inflate free-practice rallies/streaks.
    @Test
    fun `ignores third-party custom room match and non-participated remote free practice rallies`() {
        val logLines = listOf(
            """[12/05/2026 21:57:54][7012,251][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[12/05/2026 21:58:45][58654,6314][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            // Two remote players rally in free practice while local player sits out (0 local hits -> must NOT count rally or streak)
            """[12/05/2026 22:55:00][3433165,410558][MPMatch]Received ball toss from opponent: pos:(0.30,1.07,-1.47) vel:(0.01,2.40,-0.83)""",
            """[12/05/2026 22:55:00][3433673,410619][MPMatch]Received ball hit from opponent: pos:(0.30,1.02,-1.87) vel:(-0.55,-1.07,5.71) rrate:(0,0,0)""",
            """[12/05/2026 22:55:01][3434590,410729][MPMatch]Received ball hit from opponent: pos:(0.17,0.93,1.27) vel:(0.20,0.71,-4.44) rrate:(0,0,0)""",
            """[12/05/2026 22:55:02][3435000,410780][MPMatch]Received ball hit from opponent: pos:(-0.20,0.95,-1.40) vel:(0.30,1.20,6.10) rrate:(0,0,0)""",
            // Local player participates in a 2-shot free-practice rally -> counts as 1 rally and bestRallyStreak = 2
            """[12/05/2026 23:00:00][3700000,450000][MPMatch]Sending ball toss to opponent: p:(0.11,1.31,-1.67)  v:(0.48,1.84,-0.50)""",
            """[12/05/2026 23:00:01][3700500,450060][MPMatch]Sending ball hit to opponent: p:(0.26,1.15,-1.92)  v:(-0.25,-0.53,4.81)  r:(11780,402,981)""",
            """[12/05/2026 23:00:02][3701500,450180][MPMatch]Received ball hit from opponent: pos:(0.10,1.00,1.50) vel:(0.00,1.20,-6.00) rrate:(0,0,0)""",
            // Two other players (Kaiha vs snsn) start, play, and finish a match while local player spectates
            """    FullSnapshot reads {"PlayerIds":[1745,140923],"PlayerELOs":[2704,2371],"PlayerNames":["Kaiha","snsn"],"RoundScores":[],"MatchId":"79091546"}""",
            """[12/05/2026 23:07:07][4160109,497648][RoomPosition]calling MoveUserIntoPosition(Spectator)""",
            """[12/05/2026 23:07:07][4160161,497652][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"79091546","Ranked":"False","Winner":"-1","HomeUserId":"1745","AwayUserId":"140923","Players":[{"Id":"158183067","userId":"1745","userName":"Kaiha","CurrentELO":"2704","Team":"0"},{"Id":"158183068","userId":"140923","userName":"snsn","CurrentELO":"2371","Team":"1"}],"Rounds":[]}]}""",
            """[12/05/2026 23:07:20][4173000,499100][GameLogic]setting current state from PrePoint to PostToss""",
            """[12/05/2026 23:07:21][4173500,499160][MPMatch]Received ball toss from opponent: pos:(-0.20,1.30,-1.40) vel:(0.10,2.20,0.20) rrate:(0,0,0)""",
            """[12/05/2026 23:07:22][4174000,499220][MPMatch]Received ball hit from opponent: pos:(-0.30,1.01,-1.87) vel:(1.20,-0.80,6.10) rrate:(0,0,0)""",
            """[12/05/2026 23:07:23][4175000,499340][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide""",
            """Snapshot reads: {"PlayerIds":[1745,140923],"PlayerNames":["Kaiha","snsn"],"RoundScores":[[6,11],[12,10],[10,12]],"MatchId":"79091546","MatchWinner":"140923"}""",
            """[12/05/2026 23:14:32][4605232,551008][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"79091546","Ranked":"False","Winner":"1","HomeUserId":"1745","AwayUserId":"140923","Players":[{"Id":"158183067","userId":"1745","userName":"Kaiha","CurrentELO":"2704","Team":"0"},{"Id":"158183068","userId":"140923","userName":"snsn","CurrentELO":"2371","Team":"1"}],"Rounds":[{"Id":"1","RoundNumber":"0","HomeScore":"6","AwayScore":"11"},{"Id":"2","RoundNumber":"0","HomeScore":"12","AwayScore":"10"},{"Id":"3","RoundNumber":"0","HomeScore":"10","AwayScore":"11"}]}]}""",
            """[12/05/2026 23:14:32][4605324,551012][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[12/06/2026 00:16:04][Info]Closed file at 12/06/2026 00:16:04"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.05.2026.9.57.46.PM.log",
            fileStartTimeMs = 1_796_475_466_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertTrue(out.matchUpdates.isEmpty())
        assertNull(out.activeMatchId)
        assertNull(out.currentOpponent)
        assertEquals(1, out.newlyIngestedShotCount)
        assertEquals(2, out.bestRallyStreak)
        val fp = out.freePracticeDeltas.single().stats
        assertEquals(1, fp.serveCount)
        assertEquals(0, fp.totalRallyShots)
        assertEquals(1, fp.totalRallies)
        assertEquals(1, fp.within3Count)
    }

    // Verifies solo ballMachine launches (including v.y > 0.5) count individually as ballMachineCount, not serves or rallies.
    @Test
    fun `solo ball machine returns are counted individually and excluded from serves and rallies`() {
        val logLines = listOf(
            """[12/13/2026 16:41:59][5157,139][Trackables-Info]OnEnable Trackable Prefab:MirrorPongManager(Clone)""",
            """[12/13/2026 16:41:59][5186,139][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[12/13/2026 16:42:26][31956,3070][Info]GAME STATE PREV Home CURRENT ballMachine""",
            """[12/13/2026 16:42:26][32037,3076][Trackables-Info]OnEnable Trackable Prefab:BallLauncherMesh""",
            // Fast upward ball machine launch (previously triggered warmup serve override)
            """[12/13/2026 16:43:35][101619,11384][MPMatch]Sending ball toss to opponent: p:(0.977,0.980,2.475)  v:(-5.901,2.400,-16.490)""",
            // Unreturned feed (ignored)
            """[12/13/2026 16:43:38][103820,11648][MPMatch]Sending ball toss to opponent: p:(0.977,0.980,2.475)  v:(-5.901,2.400,-16.490)""",
            // Returned shot 311ms later -> ballMachineCount += 1
            """[12/13/2026 16:43:38][104131,11685][MPMatch]Sending ball hit to opponent: p:(-0.374,0.978,-1.695)  v:(3.178,1.625,9.422)  r:(24007.9,13790.0,-7790.9)""",
            // Low-angle ball machine launch (v.y <= 0.5) + returned shot -> ballMachineCount += 1
            """[12/13/2026 16:43:40][106020,11912][MPMatch]Sending ball toss to opponent: p:(-0.343,1.072,1.869)  v:(0.623,0.329,-5.773)""",
            """[12/13/2026 16:43:40][106330,11949][MPMatch]Sending ball hit to opponent: p:(0.250,0.980,-1.715)  v:(1.229,2.047,9.917)  r:(25666.3,-3466.3,-1762.8)""",
            """[12/13/2026 17:29:55][Info]Closed file at 12/13/2026 17:29:55"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.13.2026.4.41.54.PM.log",
            fileStartTimeMs = 1_797_147_714_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newlyIngestedShotCount)
        assertEquals(0, out.bestRallyStreak)
        val fp = out.freePracticeDeltas.single().stats
        assertEquals(0, fp.serveCount)
        assertEquals(0, fp.totalRallyShots)
        assertEquals(0, fp.totalRallies)
        assertEquals(2, fp.ballMachineCount)
        assertEquals(2, fp.totalShots)
        assertEquals(1, fp.forehandCount)
        assertEquals(1, fp.backhandCount)
        assertEquals(2, fp.topspinCount)
    }

    // Verifies custom-room ball machine filtering: ignores remote players' hits on local/remote launchers,
    // counts local returns against a remote launcher as ballMachineCount, and restores normal serves afterward.
    @Test
    fun `custom room ball machine filters remote players and tracks local machine returns`() {
        val logLines = listOf(
            """[12/12/2026 22:01:54][7877,286][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}""",
            """[12/12/2026 22:02:06][19948,1630][Info]GAME STATE PREV LoadingMultiplayer CURRENT FreeHit_MP""",
            """[12/12/2026 23:01:00][3550000,400000][RoomPosition]calling MoveUserIntoPosition(TableSideB)""",
            // Local player spawns BallLauncherMesh for another player (snsn) -> snsn hits must be ignored
            """[12/12/2026 23:01:29][3582777,403058][Trackables-Info]OnEnable Trackable Prefab:BallLauncherMesh""",
            """[12/12/2026 23:07:23][3936287,445142][MPMatch]Sending ball toss to opponent: p:(0.977,0.980,2.475)  v:(-5.901,2.400,-16.490)""",
            """[12/12/2026 23:07:23][3936638,445184][MPMatch]Received ball hit from opponent: pos:(-0.353,0.973,-1.626) vel:(1.237,1.330,10.086) rrate:(0,0,0)""",
            """[12/12/2026 23:12:46][4259530,483575][Trackables-Info]UnregisterTrackablePrefab called on BallLauncherMesh""",
            // Local player moves to TableSideA and hits against remote player's BallLauncherMesh(snsn)
            """[12/12/2026 23:13:10][4283258,486363][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[12/12/2026 23:16:05][4458291,507222][Trackables-Info]in ReadInitBytes for trackable:BallLauncherMesh(snsn) with pos: (0,0.763,1.800) rot:(0,1,0,0)scale:(0.25,0.25,0.25) and heldInBody==null as:True""",
            """[12/12/2026 23:16:05][4458291,507222][Trackables-Info]OnEnable Trackable Prefab:BallLauncherMesh(snsn)""",
            // Remote launcher fires at TableSideA -> local player returns it -> counted as ballMachineCount
            """[12/12/2026 23:16:07][4460200,507451][MPMatch]Received ball hit from opponent: pos:(0.0,0.931,1.681) vel:(0.0,2.453,-6.330) rrate:(0,0,0)""",
            """[12/12/2026 23:16:07][4460620,507501][MPMatch]Sending ball hit to opponent: p:(0.250,0.980,-1.700)  v:(1.200,2.100,9.500)  r:(22000.0,0.0,0.0)""",
            // Remote launcher removed, followed by a normal human serve toss
            """[12/12/2026 23:17:04][4518027,514347][Trackables-Info]Destroying prefab with id:33,5620,140923 name:BallLauncherMesh and owner:snsn  connectionID:""",
            """[12/12/2026 23:18:00][4574000,521000][MPMatch]Sending ball toss to opponent: p:(0.122,1.316,-1.564)  v:(0.304,2.090,-0.771)""",
            """[12/12/2026 23:18:01][4574500,521060][MPMatch]Sending ball hit to opponent: p:(0.265,1.156,-1.926)  v:(-0.253,-0.530,4.819)  r:(11780.2,402.2,981.7)""",
            """[12/12/2026 23:18:05][Info]Closed file at 12/12/2026 23:18:05"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.12.2026.10.01.46.PM.log",
            fileStartTimeMs = 1_797_080_506_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(2, out.newlyIngestedShotCount)
        val fp = out.freePracticeDeltas.single().stats
        assertEquals(1, fp.ballMachineCount)
        assertEquals(1, fp.serveCount)
        assertEquals(0, fp.totalRallyShots)
        assertEquals(1, fp.totalRallies)
        assertEquals(2, fp.totalShots)
    }

    // Verifies Echo Mode (`echoMachine` / `EchoMachineBall`) returns count in `ballMachineCount`, reject backward mishits,
    // and clear Echo Mode state cleanly when transitioning out to normal warmup/match play.
    @Test
    fun `echo mode returns are counted in machine category and reset on state exit`() {
        val logLines = listOf(
            """[12/16/2026 17:55:51][109,0][Info]Loading Settings JSON for object:ElevenSettings {"paddleHand":"Right"}""",
            """[12/16/2026 17:56:57][66618,7018][Info]GAME STATE PREV Home CURRENT echoMachine""",
            """[12/16/2026 17:56:57][66869,7025][RoomPosition]calling MoveUserIntoPosition(TableSideA)""",
            """[12/16/2026 17:57:03][72703,7715][Physics-Info]Running collectListeners for EchoMachineBall""",
            // Valid BH return (pos.x = -0.283 < -0.10)
            """[12/16/2026 17:57:08][77897,8335][Physics-BallCollisions]..postCollisionState:{pos:(-0.283,1.044,-1.155),vel:(2.418,1.630,12.244),rRate:(14426.409,2341.586,-4151.224)}""",
            // Valid FH return (pos.x = 0.669 > 0.10)
            """[12/16/2026 17:57:18][87840,9528][Physics-BallCollisions]..postCollisionState:{pos:(0.669,1.094,-1.129),vel:(-4.190,0.774,10.001),rRate:(27473.932,-3689.537,11875.934)}""",
            // Backward mishit (vel.z = -2.128 <= 0.5) -> ignored by StrokeClassifier
            """[12/16/2026 17:57:22][91000,9900][Physics-BallCollisions]..postCollisionState:{pos:(0.554,1.010,-1.490),vel:(2.540,3.167,-2.128),rRate:(4000.0,1000.0,500.0)}""",
            """[12/16/2026 17:57:40][109576,12133][Physics-Info]Actually destroying the fun ball component for game object: EchoMachineBall""",
            // Exit to QuickMatchWarmup and hit a normal serve
            """[12/16/2026 18:25:23][1772204,210898][Info]GAME STATE PREV echoMachine CURRENT QuickMatchWarmup""",
            """[12/16/2026 18:25:25][1774000,211100][MPMatch]Sending ball toss to opponent: p:(0.122,1.316,-1.564)  v:(0.304,2.090,-0.771)""",
            """[12/16/2026 18:25:26][1774500,211160][MPMatch]Sending ball hit to opponent: p:(0.265,1.156,-1.926)  v:(-0.253,-0.530,4.819)  r:(11780.2,402.2,981.7)""",
            """[12/16/2026 18:25:30][Info]Closed file at 12/16/2026 18:25:30"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.16.2026.5.55.50.PM.log",
            fileStartTimeMs = 1_797_411_350_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        assertEquals(3, out.newlyIngestedShotCount)
        val fp = out.freePracticeDeltas.single().stats
        assertEquals(2, fp.ballMachineCount)
        assertEquals(1, fp.serveCount)
        assertEquals(0, fp.totalRallyShots)
        assertEquals(1, fp.totalRallies)
        assertEquals(3, fp.totalShots)
        assertEquals(1, fp.forehandCount)
        assertEquals(1, fp.backhandCount)
    }

    @Test
    fun parsesCustomRoomDoublesMatchesWithFourPlayersInvalidAndSpectatorFiltering() {
        val logLines = listOf(
            """[12/26/2026 22:01:13][100,0][Info]Loading Settings JSON for object:ElevenSettings {"paddleHand":"Right"}""",
            """[12/26/2026 22:01:20][200,1][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"100","UserName":"me"}}]}""",
            // 1) Spectator match -> must be skipped completely.
            """[12/26/2026 22:10:00][1000,10][Info]GAME STATE PREV FreeHit_MP CURRENT Match_MP""",
            """[12/26/2026 22:10:00][1010,11][RoomPosition]calling MoveUserIntoPosition(Spectator, lateral:0)""",
            """Snapshot reads: {"PlayerIds":[200,300],"PlayerELOs":[2000,2100],"PlayerNames":["a","b"],"RoundScores":[[11,5],[11,6]],"MatchId":"0","BestOf":"3","Ranked":"False","MatchWinner":"200","IsDoubles":"true","SecondaryPlayerIds":[400,500],"SecondaryPlayerELOs":[1900,1950],"SecondaryPlayerNames":["c","d"]}""",
            """[12/26/2026 22:15:00][2000,20][Info]GAME STATE PREV Match_MP CURRENT FreeHit_MP""",
            // 2) Forfeited incomplete match (Bo3, 0-1) -> persisted as incomplete/invalid with null winner.
            """[12/26/2026 22:20:00][3000,30][Info]GAME STATE PREV FreeHit_MP CURRENT Match_MP""",
            """[12/26/2026 22:20:00][3010,31][RoomPosition]calling MoveUserIntoPosition(TableSideA, lateral:0)""",
            """Snapshot reads: {"PlayerIds":[100,300],"PlayerELOs":[2200,2300],"PlayerNames":["me","opp1"],"RoundScores":[[6,11],[1,4]],"MatchId":"0","BestOf":"3","Ranked":"False","MatchWinner":"100","IsDoubles":"true","SecondaryPlayerIds":[200,400],"SecondaryPlayerELOs":[2100,2000],"SecondaryPlayerNames":["mate","opp2"]}""",
            """[12/26/2026 22:21:00][3500,40][MPMatch]  recieved forfeit...""",
            """[12/26/2026 22:21:01][3600,41][Info]GAME STATE PREV Match_MP CURRENT FreeHit_MP""",
            // 3) Complete match where local player is in Secondary seat (HitA2/HitB2).
            """[12/26/2026 22:30:00][5000,50][Info]GAME STATE PREV FreeHit_MP CURRENT Match_MP""",
            """[12/26/2026 22:30:00][5010,51][RoomPosition]calling MoveUserIntoPosition(TableSideA, lateral:0)""",
            """Snapshot reads: {"PlayerIds":[200,300],"PlayerELOs":[2100,2300],"PlayerNames":["mate","opp1"],"RoundScores":[],"MatchId":"0","BestOf":"3","Ranked":"False","MatchWinner":"0","IsDoubles":"true","SecondaryPlayerIds":[100,400],"SecondaryPlayerELOs":[2200,2000],"SecondaryPlayerNames":["me","opp2"]}""",
            """[12/26/2026 22:30:01][5100,52][GameLogic]Setting Doubles Server user:100 seat:SideA2 receiver:400 seat:SideB2""",
            """[12/26/2026 22:30:02][5200,53][GameLogic]setting current state from PrePoint to PostToss""",
            """[12/26/2026 22:30:03][5300,54][Physics-BallCollisions]..postCollisionState:{pos:(0.4,1.0,-1.5),vel:(-1.0,-1.0,5.0),rRate:(3600.0,1800.0,0.0)}""",
            "[12/26/2026 22:30:03][5300,54][GameLogic]0-0 : MyCollision:",
            "\t position:(0.4,1.0,-1.5)",
            "\t pongGameCollisionType:HitA2",
            "[12/26/2026 22:30:03][5300,54][GameLogic]setting current state from PostToss to PostServiceHit",
            "[12/26/2026 22:30:04][5800,60][MPMatch]Received ball hit from opponent: pos:(-0.4,1.0,1.4) vel:(1.0,2.0,-5.0) rrate:(-3600.0,0.0,0.0)",
            "[12/26/2026 22:30:04][5800,60][GameLogic]0-0 : YourCollision:",
            "\t position:(-0.4,1.0,1.4)",
            "\t pongGameCollisionType:HitB2",
            "[12/26/2026 22:30:05][6300,65][MPMatch]Received ball hit from opponent: pos:(0.3,1.0,-1.4) vel:(-0.5,2.0,6.0) rrate:(3600.0,0.0,0.0)",
            "[12/26/2026 22:30:05][6300,65][GameLogic]0-0 : YourCollision:",
            "\t position:(0.3,1.0,-1.4)",
            "\t pongGameCollisionType:HitA",
            "[12/26/2026 22:30:06][6800,70][MPMatch]Received ball hit from opponent: pos:(-0.2,1.0,1.4) vel:(0.5,2.0,-5.5) rrate:(-1800.0,0.0,0.0)",
            "[12/26/2026 22:30:06][6800,70][GameLogic]0-0 : YourCollision:",
            "\t position:(-0.2,1.0,1.4)",
            "\t pongGameCollisionType:HitB",
            """[12/26/2026 22:30:07][7000,72][Info]updating gameScore side A from 0 to 1""",
            """Snapshot reads: {"PlayerIds":[200,300],"PlayerELOs":[2100,2300],"PlayerNames":["mate","opp1"],"RoundScores":[[11,6],[11,8]],"MatchId":"0","BestOf":"3","Ranked":"False","MatchWinner":"200","IsDoubles":"true","SecondaryPlayerIds":[100,400],"SecondaryPlayerELOs":[2200,2000],"SecondaryPlayerNames":["me","opp2"]}""",
            """[12/26/2026 22:35:00][9000,90][Info]GAME STATE PREV Match_MP CURRENT FreeHit_MP""",
            """[12/26/2026 22:35:01][Info]Closed file at 12/26/2026 22:35:01"""
        )

        val parser = EttLogParser(
            fileName = "ALL-12.26.2026.10.01.00.PM.log",
            fileStartTimeMs = 1_798_290_000_000L,
            zoneId = ZoneOffset.UTC
        )
        logLines.forEach { parser.processLine(it) }
        val out = parser.drainOutput()

        // Spectator match skipped; only forfeited + completed match emitted.
        assertEquals(2, out.matchUpdates.size)
        assertTrue(out.freePracticeDeltas.isEmpty())

        val forfeited = out.matchUpdates[0]
        assertTrue(forfeited.isDoubles)
        assertTrue(forfeited.isIncomplete)
        assertNull(forfeited.isWinner)
        assertEquals(0, forfeited.localSetsWon)
        assertEquals(1, forfeited.opponentSetsWon)
        assertEquals(4, forfeited.doublesPlayersDelta.size)

        val completed = out.matchUpdates[1]
        assertTrue(completed.isDoubles)
        assertFalse(completed.isIncomplete)
        assertEquals(true, completed.isWinner)
        assertEquals(2, completed.localSetsWon)
        assertEquals(0, completed.opponentSetsWon)
        assertEquals("11-6, 11-8", completed.roundScores)
        assertEquals("opp1 & opp2", completed.opponentName)
        assertEquals(4, completed.doublesPlayersDelta.size)

        val byRole = completed.doublesPlayersDelta.associateBy { it.role }
        assertEquals(1, byRole.getValue(DoublesPlayerRole.LOCAL).stats.serveCount)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.LOCAL).pointWins.serveWonPoints)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.PARTNER).stats.totalRallyShots)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.OPPONENT_1).stats.totalRallyShots)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.OPPONENT_2).stats.totalRallyShots)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.OPPONENT_2).pointWins.receiveTotalPoints)
        assertEquals(0, byRole.getValue(DoublesPlayerRole.OPPONENT_2).pointWins.receiveWonPoints)
        // Teammates share identical rally-length counts and wins (including non-server/non-receiver partner).
        assertEquals(1, byRole.getValue(DoublesPlayerRole.LOCAL).pointWins.within5Won)
        assertEquals(1, byRole.getValue(DoublesPlayerRole.PARTNER).pointWins.within5Won)
        assertEquals(0, byRole.getValue(DoublesPlayerRole.OPPONENT_1).pointWins.within5Won)
        assertEquals(0, byRole.getValue(DoublesPlayerRole.OPPONENT_2).pointWins.within5Won)
        assertEquals(1, completed.pointWinsDelta.within5Won)

        // Verify JSON codec round-trip keeps all 4 players intact.
        val encoded = DoublesPlayerStatsCodec.encode(completed.doublesPlayersDelta)
        val decoded = DoublesPlayerStatsCodec.decode(encoded)
        assertEquals(completed.doublesPlayersDelta, decoded)
    }

    @Test
    fun parsesRealCustomRoomDoublesLogWhenAvailable() {
        val logFile = File("/Users/kin/Downloads/ALL-12.26.2026.10.01.12.PM.log")
        assumeTrue(logFile.exists())

        val parser = EttLogParser(
            fileName = logFile.name,
            fileStartTimeMs = 1_798_290_072_000L,
            zoneId = ZoneOffset.UTC
        )
        logFile.bufferedReader().useLines { seq ->
            seq.forEach { parser.processLine(it) }
        }
        val out = parser.drainOutput()

        println("=== REAL DOUBLES LOG PARSE SUMMARY: ${out.matchUpdates.size} matches ===")
        for ((idx, m) in out.matchUpdates.withIndex()) {
            val playersSummary = m.doublesPlayersDelta.joinToString(" | ") { p ->
                "${p.role}:${p.playerName}(srv=${p.stats.serveCount},ral=${p.stats.totalRallyShots},srvPts=${p.pointWins.serveWonPoints}/${p.pointWins.serveTotalPoints},rcvPts=${p.pointWins.receiveWonPoints}/${p.pointWins.receiveTotalPoints})"
            }
            println("M${idx + 1}: id=${m.matchId} vs=${m.opponentName} sets=${m.localSetsWon}-${m.opponentSetsWon} [${m.roundScores}] Bo${m.bestOf} inc=${m.isIncomplete} win=${m.isWinner} :: $playersSummary")
        }

        // 5 played matches (4 spectator matches skipped).
        assertEquals(5, out.matchUpdates.size)
        // Match 1 (forfeit 0-1 in Bo3) & Match 2 (incomplete 1-1 in Bo5) are invalid/incomplete.
        assertTrue(out.matchUpdates[0].isIncomplete)
        assertNull(out.matchUpdates[0].isWinner)
        assertTrue(out.matchUpdates[1].isIncomplete)
        assertNull(out.matchUpdates[1].isWinner)
        // Match 4 (2-0 win), Match 6 (1-2 loss, local Secondary), Match 7 (2-0 win) are valid.
        assertFalse(out.matchUpdates[2].isIncomplete)
        assertEquals(true, out.matchUpdates[2].isWinner)
        assertEquals("11-6, 11-8", out.matchUpdates[2].roundScores)
        assertFalse(out.matchUpdates[3].isIncomplete)
        assertEquals(false, out.matchUpdates[3].isWinner)
        assertEquals("6-11, 11-9, 9-11", out.matchUpdates[3].roundScores)
        assertFalse(out.matchUpdates[4].isIncomplete)
        assertEquals(true, out.matchUpdates[4].isWinner)
        assertEquals("11-6, 11-6", out.matchUpdates[4].roundScores)

        // Every doubles match contains exactly 4 players with separated hit stats and consistent team rally-length wins.
        out.matchUpdates.forEach { m ->
            assertTrue(m.isDoubles)
            assertEquals(4, m.doublesPlayersDelta.size)
            val byRole = m.doublesPlayersDelta.associateBy { it.role }
            val local = byRole.getValue(DoublesPlayerRole.LOCAL)
            val partner = byRole.getValue(DoublesPlayerRole.PARTNER)
            val opp1 = byRole.getValue(DoublesPlayerRole.OPPONENT_1)
            val opp2 = byRole.getValue(DoublesPlayerRole.OPPONENT_2)

            // All 4 players share identical rally-length totals; teammates share identical wins.
            assertEquals(local.stats.within3Count, partner.stats.within3Count)
            assertEquals(local.stats.within5Count, partner.stats.within5Count)
            assertEquals(local.stats.sixToNineCount, partner.stats.sixToNineCount)
            assertEquals(local.stats.tenPlusCount, partner.stats.tenPlusCount)
            assertEquals(local.pointWins.within3Won, partner.pointWins.within3Won)
            assertEquals(local.pointWins.within5Won, partner.pointWins.within5Won)
            assertEquals(local.pointWins.sixToNineWon, partner.pointWins.sixToNineWon)
            assertEquals(local.pointWins.tenPlusWon, partner.pointWins.tenPlusWon)
            assertEquals(opp1.pointWins.within3Won, opp2.pointWins.within3Won)
            assertEquals(opp1.pointWins.within5Won, opp2.pointWins.within5Won)
            assertEquals(opp1.pointWins.sixToNineWon, opp2.pointWins.sixToNineWon)
            assertEquals(opp1.pointWins.tenPlusWon, opp2.pointWins.tenPlusWon)
            assertEquals(local.stats.within3Count, local.pointWins.within3Won + opp1.pointWins.within3Won)
            assertEquals(local.stats.within5Count, local.pointWins.within5Won + opp1.pointWins.within5Won)
            assertEquals(local.stats.sixToNineCount, local.pointWins.sixToNineWon + opp1.pointWins.sixToNineWon)
            assertEquals(local.stats.tenPlusCount, local.pointWins.tenPlusWon + opp1.pointWins.tenPlusWon)
            println("  Rallies ${m.matchId}: <=3=${local.pointWins.within3Won}/${local.stats.within3Count}, <=5=${local.pointWins.within5Won}/${local.stats.within5Count}, 6-9=${local.pointWins.sixToNineWon}/${local.stats.sixToNineCount}, 10+=${local.pointWins.tenPlusWon}/${local.stats.tenPlusCount}")

            m.doublesPlayersDelta.forEach { p ->
                assertTrue("Expected shots for ${p.playerName} in ${m.matchId}", p.stats.totalShots > 0)
            }
        }
    }
}
