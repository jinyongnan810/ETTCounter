package com.ettcounter.common.sync

import com.ettcounter.common.data.db.EttCounterDao
import com.ettcounter.common.data.db.FreePracticeDayEntity
import com.ettcounter.common.data.db.IngestedFileEntity
import com.ettcounter.common.data.db.MatchBatchUpdate
import com.ettcounter.common.data.db.MatchEntity
import com.ettcounter.common.data.db.MatchPeriodWinRateProjection
import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.model.ServerConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

// Unit tests for HttpLogSyncManager covering unreachable servers, incremental delta merging, and progress updates.
class HttpLogSyncManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var fakeDao: FakeEttCounterDao

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        fakeDao = FakeEttCounterDao()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `returns Unreachable when port is closed`() = runTest {
        val url = server.url("/").toString()
        server.shutdown()

        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = url, zoneId = ZoneOffset.UTC)
        val result = manager.syncOnce()
        assertTrue(result.connectionState is ServerConnectionState.Unreachable)
    }

    @Test
    fun `returns NoLogsFound when getListing has no ALL log files`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"output":[]}""")
        )
        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        val result = manager.syncOnce()
        assertEquals(ServerConnectionState.NoLogsFound, result.connectionState)
    }

    @Test
    fun `syncs older files chronologically via FileShareManager JSON and skips unchanged files`() = runTest {
        val file1 = "ALL-11.24.2026.7.20.40.PM.log"
        val file2 = "ALL-11.26.2026.10.03.06.PM.log"

        val content1 = """
            [11/24/2026 19:20:40]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.436.37
              "paddleHand":"Right",
            [11/24/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/24/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"

        var content2 = """
            [11/26/2026 22:03:06]Beginning of log "ALL" Full filename: $file2 -- application version -- 0.444.2
            [11/26/2026 22:03:12][5917,149][RoomPosition]calling MoveUserIntoPosition(TableSideB)
            [11/26/2026 22:10:25][439242,51195][MPMatch]Sending ball hit to opponent: p:(0.40,1.00,1.50)  v:(0.0,1.8,-7.0)  r:(-9000,0,0)
        """.trimIndent() + "\n"

        var downloadRequestsCount = 0

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> {
                        val size1 = content1.toByteArray(Charsets.UTF_8).size
                        val size2 = content2.toByteArray(Charsets.UTF_8).size
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {"output":[
                              {"name":"$file2","path":"logs/$file2","type":"file","lastModified":"1795702781558","size":"$size2"},
                              {"name":"$file1","path":"logs/$file1","type":"file","lastModified":"1795518630725","size":"$size1"}
                            ]}
                            """.trimIndent()
                        )
                    }
                    path.startsWith("/downloadFile?path=") -> {
                        downloadRequestsCount++
                        when {
                            path.contains(file1) -> MockResponse().setResponseCode(200).setBody(content1)
                            path.contains(file2) -> MockResponse().setResponseCode(200).setBody(content2)
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val progressStates = mutableListOf<ServerConnectionState>()
        val manager = HttpLogSyncManager(
            dao = fakeDao,
            baseUrl = server.url("/").toString(),
            onProgressState = { progressStates.add(it) },
            zoneId = ZoneOffset.UTC
        )

        // Sync #1: syncs both files (1 shot from 2026-11-24, 1 shot from 2026-11-26)
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Synced)
        assertEquals(2, res1.newlyIngestedShotCount)
        assertEquals(
            listOf(
                ServerConnectionState.Syncing(file1, 1, 2),
                ServerConnectionState.Syncing(file2, 2, 2)
            ),
            progressStates
        )
        assertEquals(2, fakeDao.totalFreePracticeShots())
        assertEquals(2, downloadRequestsCount)
        assertTrue(fakeDao.watermarks[file1]!!.isFinalized)
        assertEquals(content1.toByteArray().size.toLong(), fakeDao.watermarks[file1]!!.lastByteOffset)
        assertEquals(content2.toByteArray().size.toLong(), fakeDao.watermarks[file2]!!.lastByteOffset)

        // Sync #2 with NO size change: ZERO download requests!
        downloadRequestsCount = 0
        val res2 = manager.syncOnce(nowMs = 2_000_000_001_000L)
        assertEquals(2, fakeDao.totalFreePracticeShots())
        assertEquals(0, downloadRequestsCount)
        assertEquals(0, res2.newlyIngestedShotCount)

        // Append partial line without newline -> must NOT advance offset or emit partial shot
        val incompleteLine = "[11/26/2026 22:10:27][440459,51341][MPMatch]Sending ball hit to opponent: p:(-0.45,1.0"
        content2 += incompleteLine
        manager.syncOnce(nowMs = 2_000_000_002_000L)
        assertEquals(2, fakeDao.totalFreePracticeShots())

        // Complete the line with newline -> must emit the 3rd shot cleanly even when server returns 200 OK full file
        content2 += "5,1.50)  v:(0.0,1.9,-7.5)  r:(-10000,0,0)\n"
        val res4 = manager.syncOnce(nowMs = 2_000_000_003_000L)
        assertEquals(3, fakeDao.totalFreePracticeShots())
        assertEquals(1, res4.newlyIngestedShotCount)
        assertEquals(2, fakeDao.freePracticeDays["2026-11-26"]!!.stats.totalRallyShots)
    }

    @Test
    fun `syncs single active file after initial sync and switches cleanly when new file is created`() = runTest {
        val file1 = "ALL-11.24.2026.7.20.40.PM.log"
        val file2 = "ALL-11.26.2026.10.03.06.PM.log"
        val file3 = "ALL-11.27.2026.9.00.00.AM.log"

        val content1 = """
            [11/24/2026 19:20:40]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.436.37
              "paddleHand":"Right",
            [11/24/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/24/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"

        var content2 = """
            [11/26/2026 22:03:06]Beginning of log "ALL" Full filename: $file2 -- application version -- 0.444.2
            [11/26/2026 22:03:12][5917,149][RoomPosition]calling MoveUserIntoPosition(TableSideB)
            [11/26/2026 22:10:25][439242,51195][MPMatch]Sending ball hit to opponent: p:(0.40,1.00,1.50)  v:(0.0,1.8,-7.0)  r:(-9000,0,0)
        """.trimIndent() + "\n"

        var content3: String? = null
        val downloadedFiles = mutableListOf<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> {
                        val entries = mutableListOf(
                            """{"name":"$file1","path":"logs/$file1","type":"file","size":"${content1.toByteArray().size}"}""",
                            """{"name":"$file2","path":"logs/$file2","type":"file","size":"${content2.toByteArray().size}"}"""
                        )
                        content3?.let { c3 ->
                            entries.add("""{"name":"$file3","path":"logs/$file3","type":"file","size":"${c3.toByteArray().size}"}""")
                        }
                        MockResponse().setResponseCode(200).setBody("""{"output":[${entries.joinToString(",")}]}""")
                    }
                    path.startsWith("/downloadFile?path=") -> {
                        when {
                            path.contains(file1) -> {
                                downloadedFiles.add(file1)
                                MockResponse().setResponseCode(200).setBody(content1)
                            }
                            path.contains(file2) -> {
                                downloadedFiles.add(file2)
                                MockResponse().setResponseCode(200).setBody(content2)
                            }
                            path.contains(file3) && content3 != null -> {
                                downloadedFiles.add(file3)
                                MockResponse().setResponseCode(200).setBody(content3!!)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val manager = HttpLogSyncManager(
            dao = fakeDao,
            baseUrl = server.url("/").toString(),
            zoneId = ZoneOffset.UTC
        )

        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Synced)
        assertEquals(listOf(file1, file2), downloadedFiles)
        assertEquals(1, fakeDao.watermarkReadAllCalls)

        downloadedFiles.clear()
        fakeDao.watermarkReadAllCalls = 0
        fakeDao.watermarkReadSingleCalls = 0
        content2 += "[11/26/2026 22:10:30][444000,51500][MPMatch]Sending ball hit to opponent: p:(-0.45,1.05,1.50)  v:(0.0,1.9,-7.5)  r:(-10000,0,0)\n"
        val res2 = manager.syncOnce(nowMs = 2_000_000_010_000L)
        assertEquals(listOf(file2), downloadedFiles)
        assertEquals(0, fakeDao.watermarkReadAllCalls)
        assertEquals(0, fakeDao.watermarkReadSingleCalls)
        assertEquals(1, res2.newlyIngestedShotCount)

        downloadedFiles.clear()
        val res3 = manager.syncOnce(nowMs = 2_000_000_020_000L)
        assertTrue(downloadedFiles.isEmpty())
        assertEquals(0, fakeDao.watermarkReadAllCalls)
        assertEquals(0, fakeDao.watermarkReadSingleCalls)
        assertEquals(ServerConnectionState.Synced(file2, com.ettcounter.common.model.TableSide.SIDE_B, com.ettcounter.common.model.DominantHand.RIGHT), res3.connectionState)

        content3 = """
            [11/27/2026 09:00:00]Beginning of log "ALL" Full filename: $file3 -- application version -- 0.444.2
            [11/27/2026 09:00:05][5000,100][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/27/2026 09:00:10][10000,200][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"
        val res4 = manager.syncOnce(nowMs = 2_000_000_030_000L)
        assertEquals(listOf(file3), downloadedFiles)
        assertTrue(fakeDao.watermarks[file2]!!.isFinalized)
        assertEquals(1, res4.newlyIngestedShotCount)
        assertEquals(file3, (res4.connectionState as ServerConnectionState.Synced).activeFileName)
    }

    @Test
    fun `carries local player identity across resume when MatchFinished arrives after restart`() = runTest {
        val file1 = "ALL-11.28.2026.11.40.55.AM.log"
        var content = """
            [11/28/2026 11:40:55]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.444.2
            [11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}
            [11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}]}]}
        """.trimIndent() + "\n"

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> MockResponse().setResponseCode(200).setBody(
                        """{"output":[{"name":"$file1","path":"logs/$file1","type":"file","size":"${content.toByteArray().size}"}]}"""
                    )
                    path.startsWith("/downloadFile?path=") -> MockResponse().setResponseCode(200).setBody(content)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val manager1 = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        val res1 = manager1.syncOnce(nowMs = 2_000_000_000_000L)
        assertEquals("hihoney", res1.latestOpponent)
        assertEquals("2319", res1.latestOpponentElo)
        assertEquals(null, fakeDao.matches["78963129"]!!.isWinner)

        content += """
            [11/28/2026 11:44:37][222266,25335][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"78963129","Ranked":"False","Winner":"1","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}]}]}
        """.trimIndent() + "\n"

        val manager2 = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        manager2.syncOnce(nowMs = 2_000_000_100_000L)
        val match = fakeDao.matches["78963129"]!!
        assertEquals("hihoney", match.opponentName)
        assertEquals("2319", match.opponentElo)
        assertEquals(true, match.isWinner)
        assertTrue(match.endedAtMs > match.startedAtMs)
    }

    @Test
    fun `updates point wins across batches when point ends in a later sync`() = runTest {
        val file1 = "ALL-11.28.2026.11.40.55.AM.log"
        var content = """
            [11/28/2026 11:40:55]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.444.2
            [11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}
            [11/28/2026 11:41:00][4000,150][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"78963129","Ranked":"False","Winner":"-1","Players":[{"Id":"157926233","userId":"1649434","userName":"hihoney","CurrentELO":"2319","Team":"0"},{"Id":"157926234","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}]}]}
            [11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostToss
            [11/28/2026 11:41:51][55500,5050][MPMatch]Sending ball hit to opponent: p:(0.30,1.10,-1.90)  v:(0.0,-0.5,5.0)  r:(-4000,0,0)
            [11/28/2026 11:41:51][55500,5050][GameLogic]setting current state from PostToss to PostServiceHit
        """.trimIndent() + "\n"

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> MockResponse().setResponseCode(200).setBody(
                        """{"output":[{"name":"$file1","path":"logs/$file1","type":"file","size":"${content.toByteArray().size}"}]}"""
                    )
                    path.startsWith("/downloadFile?path=") -> MockResponse().setResponseCode(200).setBody(content)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        manager.syncOnce(nowMs = 2_000_000_000_000L)
        val afterBatch1 = fakeDao.matches["78963129"]!!
        assertEquals(1, afterBatch1.stats.serveCount)
        assertEquals(0, afterBatch1.shotWins.serveDecidedShots)

        // Append opponent return + local rally shot + opponent error ending the point in batch 2.
        content += """
            [11/28/2026 11:41:52][56500,5150][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)
            [11/28/2026 11:41:53][57500,5250][GameLogic]setting current state from PostBounce to PostHit
            [11/28/2026 11:41:53][57500,5250][MPMatch]Sending ball hit to opponent: p:(0.40,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(10000,0,0)
            [11/28/2026 11:41:54][58500,5350][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.0,-5.0)  r:(0,0,0)
            [11/28/2026 11:41:55][59500,5450][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide
        """.trimIndent() + "\n"

        manager.syncOnce(nowMs = 2_000_000_005_000L)
        val afterBatch2 = fakeDao.matches["78963129"]!!
        assertEquals(1, afterBatch2.stats.serveCount)
        assertEquals(1, afterBatch2.stats.totalRallyShots)
        assertEquals(1, afterBatch2.shotWins.serveDecidedShots)
        assertEquals(1, afterBatch2.shotWins.serveWonShots)
        assertEquals(1, afterBatch2.shotWins.rallyDecidedShots)
        assertEquals(1, afterBatch2.shotWins.rallyWonShots)
        assertEquals(1, afterBatch2.pointWins.serveTotalPoints)
        assertEquals(1, afterBatch2.pointWins.serveWonPoints)
        assertEquals(1, afterBatch2.stats.within5Count)
        assertEquals(1, afterBatch2.pointWins.within5Won)
    }

    @Test
    fun `preserves all matches and free-hit practice of the day across match completion, trailing logs, restarts, and multiple log files`() = runTest {
        val file1 = "ALL-11.28.2026.11.40.55.AM.log"
        val file2 = "ALL-11.28.2026.2.15.00.PM.log"

        var content1 = """
            [11/28/2026 11:40:55]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.444.2
            [11/28/2026 11:40:58][3000,100][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Response","messageId":"0","data":[{"response":"Authenticated","user":{"Id":"304879","UserName":"kinn"}}]}
            [11/28/2026 11:41:00][4000,150][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/28/2026 11:41:10][14000,1000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(8000,0,0)
            [11/28/2026 11:41:43][48513,4498][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"m1","Ranked":"True","Winner":"-1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"1","userId":"1649434","userName":"alice","CurrentELO":"2319","Team":"0"},{"Id":"2","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}
            [11/28/2026 11:41:50][55000,5000][GameLogic]setting current state from PrePoint to PostBounce
            [11/28/2026 11:42:00][65000,6000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(9000,0,0)
            [11/28/2026 11:44:37][222266,25335][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"m1","Ranked":"True","Winner":"1","HomeUserId":"1649434","AwayUserId":"304879","Players":[{"Id":"1","userId":"1649434","userName":"alice","CurrentELO":"2319","Team":"0"},{"Id":"2","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"1"}],"Rounds":[]}]}
        """.trimIndent() + "\n"

        var content2: String? = null

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> {
                        val entries = mutableListOf(
                            """{"name":"$file1","path":"logs/$file1","type":"file","size":"${content1.toByteArray().size}"}"""
                        )
                        content2?.let { c2 ->
                            entries.add("""{"name":"$file2","path":"logs/$file2","type":"file","size":"${c2.toByteArray().size}"}""")
                        }
                        MockResponse().setResponseCode(200).setBody("""{"output":[${entries.joinToString(",")}]}""")
                    }
                    path.startsWith("/downloadFile?path=") -> when {
                        path.contains(file1) -> MockResponse().setResponseCode(200).setBody(content1)
                        path.contains(file2) && content2 != null -> MockResponse().setResponseCode(200).setBody(content2!!)
                        else -> MockResponse().setResponseCode(404)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Sync #1: warmup shot + Match 1 finished.
        val manager1 = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        manager1.syncOnce(nowMs = 2_000_000_000_000L)
        assertEquals(1, fakeDao.matches.size)
        assertEquals(true, fakeDao.matches["m1"]!!.isWinner)
        assertEquals(1, fakeDao.matches["m1"]!!.stats.totalRallyShots)
        assertEquals(1, fakeDao.freePracticeDays["2026-11-28"]!!.stats.totalRallyShots)

        // Sync #2: inter-match free-hit shot + Match 2 created + Game 1 shot.
        content1 += """
            [11/28/2026 11:45:00][245000,28000][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(-8000,0,0)
            [11/28/2026 11:46:00][305000,35000][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"m2","Ranked":"False","Winner":"-1","HomeUserId":"304879","AwayUserId":"999","Players":[{"Id":"3","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"4","userId":"999","userName":"bob","CurrentELO":"2100","Team":"1"}],"Rounds":[]}]}
            [11/28/2026 11:46:05][310000,35500][GameLogic]setting current state from PrePoint to PostBounce
            [11/28/2026 11:46:10][315000,36000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.6,8.0)  r:(8500,0,0)
        """.trimIndent() + "\n"
        manager1.syncOnce(nowMs = 2_000_000_010_000L)
        assertEquals(2, fakeDao.matches.size)
        assertEquals(true, fakeDao.matches["m1"]!!.isWinner)
        assertNull(fakeDao.matches["m2"]!!.isWinner)
        assertEquals(1, fakeDao.matches["m2"]!!.stats.totalRallyShots)
        assertEquals(2, fakeDao.freePracticeDays["2026-11-28"]!!.stats.totalRallyShots)

        // Sync #3 (new HttpLogSyncManager simulating app restart): Match 2 Game 2 shot + MatchFinished on same frame/timestamp!
        content1 += """
            [11/28/2026 11:46:10][315000,36000][MPMatch]Sending ball hit to opponent: p:(-0.40,0.95,-1.50)  v:(0.0,1.7,9.0)  r:(-9000,0,0)
            [11/28/2026 11:48:00][425000,49000][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"m2","Ranked":"False","Winner":"1","HomeUserId":"304879","AwayUserId":"999","Players":[{"Id":"3","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"4","userId":"999","userName":"bob","CurrentELO":"2100","Team":"1"}],"Rounds":[]}]}
        """.trimIndent() + "\n"
        val manager2 = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        manager2.syncOnce(nowMs = 2_000_000_020_000L)
        assertEquals(2, fakeDao.matches.size)
        assertEquals(true, fakeDao.matches["m1"]!!.isWinner)
        assertEquals(false, fakeDao.matches["m2"]!!.isWinner)
        assertEquals("2026-11-28", fakeDao.matches["m2"]!!.localDate)
        assertEquals(2, fakeDao.matches["m2"]!!.stats.totalRallyShots)

        // Sync #4: trailing post-match chatter + Closed file marker.
        content1 += """
            [11/28/2026 11:49:00][485000,56000][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/28/2026 11:50:00][Info]Closed file at 11/28/2026 11:50:00
        """.trimIndent() + "\n"
        manager2.syncOnce(nowMs = 2_000_000_030_000L)
        assertEquals(2, fakeDao.matches.size)
        assertEquals(2, fakeDao.freePracticeDays["2026-11-28"]!!.stats.totalRallyShots)

        // Sync #5: second log file on the same day with more free-hit practice and Match 3.
        content2 = """
            [11/28/2026 14:15:00]Beginning of log "ALL" Full filename: $file2 -- application version -- 0.444.2
            [11/28/2026 14:15:05][5000,100][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/28/2026 14:15:10][10000,200][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(8000,0,0)
            [11/28/2026 14:16:00][60000,1200][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"m3","Ranked":"True","Winner":"-1","HomeUserId":"304879","AwayUserId":"888","Players":[{"Id":"5","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"6","userId":"888","userName":"carol","CurrentELO":"2350","Team":"1"}],"Rounds":[]}]}
            [11/28/2026 14:17:00][120000,2400][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchFinished","data":[{"Id":"m3","Ranked":"True","Winner":"0","HomeUserId":"304879","AwayUserId":"888","Players":[{"Id":"5","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"6","userId":"888","userName":"carol","CurrentELO":"2350","Team":"1"}],"Rounds":[]}]}
        """.trimIndent() + "\n"
        manager2.syncOnce(nowMs = 2_000_000_040_000L)

        assertEquals(3, fakeDao.matches.size)
        assertTrue(fakeDao.matches.values.all { it.localDate == "2026-11-28" })
        assertEquals(true, fakeDao.matches["m3"]!!.isWinner)
        assertEquals(3, fakeDao.freePracticeDays["2026-11-28"]!!.stats.totalRallyShots)
    }

    @Test
    fun `rolls back partial parser state and reports Unreachable when download fails mid-stream`() = runTest {
        val file1 = "ALL-11.24.2026.7.20.40.PM.log"
        val file2 = "ALL-11.26.2026.10.03.06.PM.log"

        val content1 = """
            [11/24/2026 19:20:40]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.436.37
            [11/24/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/24/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"

        val content2 = """
            [11/26/2026 22:03:06]Beginning of log "ALL" Full filename: $file2 -- application version -- 0.444.2
            [11/26/2026 22:03:12][5917,149][RoomPosition]calling MoveUserIntoPosition(TableSideB)
            [11/26/2026 22:10:25][439242,51195][MPMatch]Sending ball hit to opponent: p:(0.40,1.00,1.50)  v:(0.0,1.8,-7.0)  r:(-9000,0,0)
            [11/26/2026 22:10:30][444000,51500][MPMatch]Sending ball hit to opponent: p:(-0.45,1.05,1.50)  v:(0.0,1.9,-7.5)  r:(-10000,0,0)
        """.trimIndent() + "\n"

        var failFile2Download = true

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {"output":[
                          {"name":"$file1","path":"logs/$file1","type":"file","size":"${content1.toByteArray().size}"},
                          {"name":"$file2","path":"logs/$file2","type":"file","size":"${content2.toByteArray().size}"}
                        ]}
                        """.trimIndent()
                    )
                    path.startsWith("/downloadFile?path=") && path.contains(file1) ->
                        MockResponse().setResponseCode(200).setBody(content1)
                    path.startsWith("/downloadFile?path=") && path.contains(file2) -> {
                        if (failFile2Download) {
                            MockResponse()
                                .setResponseCode(200)
                                .setBody(content2)
                                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                        } else {
                            MockResponse().setResponseCode(200).setBody(content2)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)

        // Attempt 1: file1 commits (1 shot), file2 disconnects mid-stream -> must report Unreachable, NOT Synced.
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Unreachable)
        assertEquals(1, fakeDao.totalFreePracticeShots())
        assertNull(fakeDao.watermarks[file2])

        // Attempt 2: file2 succeeds -> must have exact 2 shots in file2 (3 total), no duplicated partial shots!
        failFile2Download = false
        val res2 = manager.syncOnce(nowMs = 2_000_000_005_000L)
        assertTrue(res2.connectionState is ServerConnectionState.Synced)
        assertEquals(3, fakeDao.totalFreePracticeShots())
        assertEquals(2, fakeDao.freePracticeDays["2026-11-26"]!!.stats.totalRallyShots)
    }

    @Test
    fun `aborts in-flight sync on cancellation and serializes resetRuntimeState safely`() = runTest {
        val file1 = "ALL-11.24.2026.7.20.40.PM.log"
        val content1 = """
            [11/24/2026 19:20:40]Beginning of log "ALL" Full filename: $file1 -- application version -- 0.436.37
            [11/24/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/24/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"

        var throttleDownload = true
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> MockResponse().setResponseCode(200).setBody(
                        """{"output":[{"name":"$file1","path":"logs/$file1","type":"file","size":"${content1.toByteArray().size}"}]}"""
                    )
                    path.startsWith("/downloadFile?path=") -> {
                        val resp = MockResponse().setResponseCode(200).setBody(content1)
                        if (throttleDownload) resp.setHeadersDelay(5, java.util.concurrent.TimeUnit.SECONDS)
                        resp
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        val syncJob = launch(Dispatchers.IO) {
            try {
                manager.syncOnce(nowMs = 2_000_000_000_000L)
            } catch (_: CancellationException) {
                // expected
            }
        }
        delay(100)
        syncJob.cancel()
        val resetDeferred = async(Dispatchers.IO) {
            manager.resetRuntimeState()
        }
        syncJob.join()
        resetDeferred.await()

        throttleDownload = false
        val res = kotlinx.coroutines.withContext(Dispatchers.IO) {
            manager.syncOnce(nowMs = 2_000_000_005_000L)
        }
        assertTrue(res.connectionState is ServerConnectionState.Synced)
        assertEquals(1, fakeDao.totalFreePracticeShots())
    }

    @Test
    fun `reports sync progress relative to pending files rather than already-synced files`() = runTest {
        val fileCount = 31
        val fileNames = (1..fileCount).map { idx ->
            val day = idx.toString().padStart(2, '0')
            "ALL-10.$day.2026.7.20.40.PM.log"
        }
        val contents = fileNames.mapIndexed { idx, name ->
            val day = (idx + 1).toString().padStart(2, '0')
            """
                [10/$day/2026 19:20:40]Beginning of log "ALL" Full filename: $name -- application version -- 0.444.2
                [10/$day/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
                [10/$day/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
            """.trimIndent() + "\n"
        }.toMutableList()
        var extraFileName: String? = null
        var extraContent: String? = null

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> {
                        val entries = fileNames.mapIndexed { idx, name ->
                            """{"name":"$name","path":"logs/$name","type":"file","size":"${contents[idx].toByteArray().size}"}"""
                        }.toMutableList()
                        if (extraFileName != null && extraContent != null) {
                            entries.add("""{"name":"$extraFileName","path":"logs/$extraFileName","type":"file","size":"${extraContent!!.toByteArray().size}"}""")
                        }
                        MockResponse().setResponseCode(200).setBody("""{"output":[${entries.joinToString(",")}]}""")
                    }
                    path.startsWith("/downloadFile?path=") -> {
                        val matchedIdx = fileNames.indexOfFirst { path.contains(it) }
                        when {
                            matchedIdx >= 0 -> MockResponse().setResponseCode(200).setBody(contents[matchedIdx])
                            extraFileName != null && path.contains(extraFileName!!) && extraContent != null ->
                                MockResponse().setResponseCode(200).setBody(extraContent!!)
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val progressStates = mutableListOf<ServerConnectionState>()
        val manager = HttpLogSyncManager(
            dao = fakeDao,
            baseUrl = server.url("/").toString(),
            onProgressState = { progressStates.add(it) },
            zoneId = ZoneOffset.UTC
        )

        // Sync #1: all 31 files need syncing -> (1/31) through (31/31).
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Synced)
        assertEquals(fileCount, progressStates.size)
        assertEquals(ServerConnectionState.Syncing(fileNames.first(), 1, fileCount), progressStates.first())
        assertEquals(ServerConnectionState.Syncing(fileNames.last(), fileCount, fileCount), progressStates.last())

        // Sync #2: only the 31st (latest) file has new data -> (1/1), NOT (31/31).
        progressStates.clear()
        contents[fileCount - 1] += "[10/31/2026 19:24:20][219000,25000][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(-8000,0,0)\n"
        val res2 = manager.syncOnce(nowMs = 2_000_000_010_000L)
        assertTrue(res2.connectionState is ServerConnectionState.Synced)
        assertEquals(listOf(ServerConnectionState.Syncing(fileNames.last(), 1, 1)), progressStates)

        // Sync #3: 31st file grew AND a new 32nd file appeared -> (1/2) and (2/2), NOT (31/32) and (32/32).
        progressStates.clear()
        contents[fileCount - 1] += "[10/31/2026 19:24:25][224000,25500][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)\n"
        extraFileName = "ALL-12.01.2026.7.20.40.PM.log"
        extraContent = """
            [12/01/2026 19:20:40]Beginning of log "ALL" Full filename: $extraFileName -- application version -- 0.444.2
            [12/01/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [12/01/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"
        val res3 = manager.syncOnce(nowMs = 2_000_000_020_000L)
        assertTrue(res3.connectionState is ServerConnectionState.Synced)
        assertEquals(
            listOf(
                ServerConnectionState.Syncing(fileNames.last(), 1, 2),
                ServerConnectionState.Syncing(extraFileName!!, 2, 2)
            ),
            progressStates
        )
    }

    @Test
    fun `quiet sync with emitProgress false skips progress callbacks while returning Synced`() = runTest {
        val fileName = "ALL-12.02.2026.7.20.40.PM.log"
        val content = """
            [12/02/2026 19:20:40]Beginning of log "ALL" Full filename: $fileName -- application version -- 0.444.2
            [12/02/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [12/02/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> MockResponse().setResponseCode(200).setBody(
                        """{"output":[{"name":"$fileName","path":"logs/$fileName","type":"file","size":"${content.toByteArray().size}"}]}"""
                    )
                    path.startsWith("/downloadFile?path=") -> MockResponse().setResponseCode(200).setBody(content)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val progressStates = mutableListOf<ServerConnectionState>()
        val manager = HttpLogSyncManager(
            dao = fakeDao,
            baseUrl = server.url("/").toString(),
            onProgressState = { progressStates.add(it) },
            zoneId = ZoneOffset.UTC
        )

        val result = manager.syncOnce(nowMs = 2_000_000_030_000L, emitProgress = false)
        assertTrue(result.connectionState is ServerConnectionState.Synced)
        assertTrue(progressStates.isEmpty())
        assertEquals(1, fakeDao.totalFreePracticeShots())
    }

    // In-memory EttCounterDao fake used to verify sync delta persistence without a SQLite database.
    private class FakeEttCounterDao : EttCounterDao {
        var watermarkReadSingleCalls = 0
        var watermarkReadAllCalls = 0
        val watermarks = mutableMapOf<String, IngestedFileEntity>()
        val freePracticeDays = mutableMapOf<String, FreePracticeDayEntity>()
        val matches = mutableMapOf<String, MatchEntity>()

        fun totalFreePracticeShots(): Int =
            freePracticeDays.values.sumOf { it.stats.totalRallyShots + it.stats.serveCount }

        override suspend fun getIngestedFile(fileName: String): IngestedFileEntity? {
            watermarkReadSingleCalls++
            return watermarks[fileName]
        }

        override suspend fun getAllIngestedFiles(): List<IngestedFileEntity> {
            watermarkReadAllCalls++
            return watermarks.values.toList()
        }

        override suspend fun upsertIngestedFile(entity: IngestedFileEntity) {
            watermarks[entity.fileName] = entity
        }

        override suspend fun getFreePracticeDay(localDate: String): FreePracticeDayEntity? =
            freePracticeDays[localDate]

        override suspend fun upsertFreePracticeDays(days: List<FreePracticeDayEntity>) {
            days.forEach { freePracticeDays[it.localDate] = it }
        }

        override suspend fun getMatch(matchId: String): MatchEntity? = matches[matchId]

        override suspend fun upsertMatches(matches: List<MatchEntity>) {
            matches.forEach { this.matches[it.matchId] = it }
        }

        override fun observeDailyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeWeeklyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeMonthlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeYearlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeAllTimeStats(): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats("ALL", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f, 0f)
        )
        override fun observeStatsForDate(localDate: String): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats(localDate, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f, 0f)
        )
        override fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeDailyBreakdownInYear(localYear: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeMatchPeriodWinRates(granularity: String, periodKey: String): Flow<MatchPeriodWinRateProjection> =
            flowOf(MatchPeriodWinRateProjection())
        override fun observeFreePracticeDay(localDate: String): Flow<FreePracticeDayEntity?> = flowOf(null)
        override fun observeMatchesForDate(localDate: String): Flow<List<MatchEntity>> = flowOf(emptyList())
        override fun observeMatch(matchId: String): Flow<MatchEntity?> = flowOf(null)
        override fun observeCollectedMatches(): Flow<List<MatchEntity>> = flowOf(emptyList())
        override suspend fun updateMatchCollection(matchId: String, isCollected: Boolean) {
            matches[matchId]?.let { matches[matchId] = it.copy(isCollected = isCollected) }
        }
        override suspend fun deleteAllFreePracticeDays() = freePracticeDays.clear()
        override suspend fun deleteAllMatches() = matches.clear()
        override suspend fun deleteAllWatermarks() = watermarks.clear()
    }
}
