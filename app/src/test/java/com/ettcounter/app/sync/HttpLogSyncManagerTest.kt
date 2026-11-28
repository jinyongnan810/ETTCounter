package com.ettcounter.app.sync

import com.ettcounter.app.data.db.EttCounterDao
import com.ettcounter.app.data.db.FreePracticeSummaryRow
import com.ettcounter.app.data.db.IngestedFileEntity
import com.ettcounter.app.data.db.MatchEntity
import com.ettcounter.app.data.db.MatchPointEntity
import com.ettcounter.app.data.db.MatchPointSummaryRow
import com.ettcounter.app.data.db.MatchShotWinRateRow
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.model.ServerConnectionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

// Unit tests for HttpLogSyncManager covering unreachable servers, incremental sync, and progress updates.
class HttpLogSyncManagerTest {

    // Local MockWebServer instance simulating ETT's HTTP file share endpoints.
    private lateinit var server: MockWebServer
    // In-memory fake DAO storing watermarks, sessions, matches, and shots during tests.
    private lateinit var fakeDao: FakeEttCounterDao

    // Starts the mock HTTP server and initializes a fresh FakeEttCounterDao before each test.
    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        fakeDao = FakeEttCounterDao()
    }

    // Shuts down the mock HTTP server after each test completes.
    @After
    fun tearDown() {
        server.shutdown()
    }

    // Verifies syncOnce reports Unreachable when the HTTP port refuses connections.
    @Test
    fun `returns Unreachable when port is closed`() = runTest {
        val url = server.url("/").toString()
        server.shutdown()

        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = url, zoneId = ZoneOffset.UTC)
        val result = manager.syncOnce()
        assertTrue(result.connectionState is ServerConnectionState.Unreachable)
    }

    // Verifies syncOnce reports NoLogsFound when the directory listing contains no log files.
    @Test
    fun `returns NoLogsFound when getListing has no ALL log files`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"output":[]}""")
        )
        val manager = HttpLogSyncManager(dao = fakeDao, baseUrl = server.url("/").toString(), zoneId = ZoneOffset.UTC)
        val result = manager.syncOnce()
        assertEquals(ServerConnectionState.NoLogsFound, result.connectionState)
    }

    // Verifies chronological sync, size-based fast skip, and partial-line buffering.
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
            // Serves /getListing and /downloadFile responses using current in-memory log strings.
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

        // Sync #1: syncs both files (1 shot from file1, 1 shot from file2)
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Synced)
        assertEquals(2, res1.newlyIngestedShots.size)
        assertEquals(
            listOf(
                ServerConnectionState.Syncing(file1, 1, 2),
                ServerConnectionState.Syncing(file2, 2, 2)
            ),
            progressStates
        )
        assertEquals(2, fakeDao.shots.size)
        assertEquals(2, downloadRequestsCount)
        assertTrue(fakeDao.watermarks[file1]!!.isFinalized)
        assertEquals(content1.toByteArray().size.toLong(), fakeDao.watermarks[file1]!!.lastByteOffset)
        assertEquals(content2.toByteArray().size.toLong(), fakeDao.watermarks[file2]!!.lastByteOffset)

        // Sync #2 with NO size change: ZERO download requests!
        downloadRequestsCount = 0
        val res2 = manager.syncOnce(nowMs = 2_000_000_001_000L)
        assertEquals(2, fakeDao.shots.size)
        assertEquals(0, downloadRequestsCount)
        assertTrue(res2.newlyIngestedShots.isEmpty())

        // Append partial line without newline -> must NOT advance offset or emit partial shot
        val incompleteLine = "[11/26/2026 22:10:27][440459,51341][MPMatch]Sending ball hit to opponent: p:(-0.45,1.0"
        content2 += incompleteLine
        manager.syncOnce(nowMs = 2_000_000_002_000L)
        assertEquals(2, fakeDao.shots.size)

        // Complete the line with newline -> must emit the 3rd shot cleanly even when server returns 200 OK full file
        content2 += "5,1.50)  v:(0.0,1.9,-7.5)  r:(-10000,0,0)\n"
        val res4 = manager.syncOnce(nowMs = 2_000_000_003_000L)
        assertEquals(3, fakeDao.shots.size)
        assertEquals(1, res4.newlyIngestedShots.size)
    }

    // Verifies subsequent syncs only fetch the latest growing file with zero Room watermark reads and switch when a new file appears.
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

        // Initial sync downloads file1 and file2 and seeds watermarks once.
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Synced)
        assertEquals(listOf(file1, file2), downloadedFiles)
        assertEquals(1, fakeDao.watermarkReadAllCalls)

        // Subsequent sync with growth in file2 only downloads file2 and triggers zero Room watermark reads.
        downloadedFiles.clear()
        fakeDao.watermarkReadAllCalls = 0
        fakeDao.watermarkReadSingleCalls = 0
        content2 += "[11/26/2026 22:10:30][444000,51500][MPMatch]Sending ball hit to opponent: p:(-0.45,1.05,1.50)  v:(0.0,1.9,-7.5)  r:(-10000,0,0)\n"
        val res2 = manager.syncOnce(nowMs = 2_000_000_010_000L)
        assertEquals(listOf(file2), downloadedFiles)
        assertEquals(0, fakeDao.watermarkReadAllCalls)
        assertEquals(0, fakeDao.watermarkReadSingleCalls)
        assertEquals(1, res2.newlyIngestedShots.size)

        // Subsequent sync with no changes downloads nothing and performs zero Room reads.
        downloadedFiles.clear()
        val res3 = manager.syncOnce(nowMs = 2_000_000_020_000L)
        assertTrue(downloadedFiles.isEmpty())
        assertEquals(0, fakeDao.watermarkReadAllCalls)
        assertEquals(0, fakeDao.watermarkReadSingleCalls)
        assertEquals(ServerConnectionState.Synced(file2, com.ettcounter.app.model.TableSide.SIDE_B, com.ettcounter.app.model.DominantHand.RIGHT), res3.connectionState)

        // When file3 appears, file2 is finalized without re-downloading file1, and file3 becomes the latest synced file.
        content3 = """
            [11/27/2026 09:00:00]Beginning of log "ALL" Full filename: $file3 -- application version -- 0.444.2
            [11/27/2026 09:00:05][5000,100][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/27/2026 09:00:10][10000,200][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"
        val res4 = manager.syncOnce(nowMs = 2_000_000_030_000L)
        assertEquals(listOf(file3), downloadedFiles)
        assertTrue(fakeDao.watermarks[file2]!!.isFinalized)
        assertEquals(1, res4.newlyIngestedShots.size)
        assertEquals(file3, (res4.connectionState as ServerConnectionState.Synced).activeFileName)
    }

    // Verifies local player identity is preserved across manager restarts/resumes for MatchCreated and MatchFinished.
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

        // Simulate app/service restart: new HttpLogSyncManager reading from existing Room DAO & offset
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

    // Verifies deferred pointWon updates apply to all shots of a rally spanning two incremental sync batches.
    @Test
    fun `updates pointWon across batches when point ends in a later sync`() = runTest {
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
        assertEquals(1, fakeDao.shots.size)
        assertEquals(null, fakeDao.shots.values.first().pointWon)

        // Append opponent return + local rally shot + opponent error ending the point in batch 2.
        content += """
            [11/28/2026 11:41:52][56500,5150][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.2,-6.0)  r:(0,0,0)
            [11/28/2026 11:41:53][57500,5250][GameLogic]setting current state from PostBounce to PostHit
            [11/28/2026 11:41:53][57500,5250][MPMatch]Sending ball hit to opponent: p:(0.40,0.95,-1.50)  v:(0.0,1.5,8.0)  r:(10000,0,0)
            [11/28/2026 11:41:54][58500,5350][MPMatch]Received ball hit from opponent: p:(0.0,1.0,1.5)  v:(0.0,1.0,-5.0)  r:(0,0,0)
            [11/28/2026 11:41:55][59500,5450][GameLogic]Remote Response:PongGameResponse_SenderLoss_DidNotHitFarSide
        """.trimIndent() + "\n"

        manager.syncOnce(nowMs = 2_000_000_005_000L)
        assertEquals(2, fakeDao.shots.size)
        assertTrue(fakeDao.shots.values.all { it.pointWon == true })
        assertEquals(1, fakeDao.points.size)
        assertTrue(fakeDao.points.values.first().isLocalServe)
        assertTrue(fakeDao.points.values.first().localWon)
        assertEquals(4, fakeDao.points.values.first().totalShotCount)
    }

    // Verifies all matches and free-hit practice of a day remain intact across match completion, trailing logs, restarts, and multiple log files.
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
        assertEquals(2, fakeDao.shots.size)
        assertNull(fakeDao.shots.values.elementAt(0).matchId)
        assertEquals("m1", fakeDao.shots.values.elementAt(1).matchId)

        // Sync #2: inter-match free-hit shot + Match 2 created + Game 1 shot.
        content1 += """
            [11/28/2026 11:45:00][245000,28000][MPMatch]Sending ball hit to opponent: p:(-0.35,0.95,-1.50)  v:(0.0,1.5,7.0)  r:(-8000,0,0)
            [11/28/2026 11:46:00][305000,35000][TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]Received message from server:{"msgType":"Message","key":"MatchCreated","data":[{"Id":"m2","Ranked":"False","Winner":"-1","HomeUserId":"304879","AwayUserId":"999","Players":[{"Id":"3","userId":"304879","userName":"kinn","CurrentELO":"2287","Team":"0"},{"Id":"4","userId":"999","userName":"bob","CurrentELO":"2100","Team":"1"}],"Rounds":[]}]}
            [11/28/2026 11:46:10][315000,36000][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.6,8.0)  r:(8500,0,0)
        """.trimIndent() + "\n"
        manager1.syncOnce(nowMs = 2_000_000_010_000L)
        assertEquals(2, fakeDao.matches.size)
        assertEquals(true, fakeDao.matches["m1"]!!.isWinner)
        assertNull(fakeDao.matches["m2"]!!.isWinner)
        assertEquals(4, fakeDao.shots.size)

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
        assertEquals(5, fakeDao.shots.size)
        assertEquals("m2", fakeDao.shots.values.last().matchId)

        // Sync #4: trailing post-match chatter + Closed file marker (no shots, no match events).
        content1 += """
            [11/28/2026 11:49:00][485000,56000][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [11/28/2026 11:50:00][Info]Closed file at 11/28/2026 11:50:00
        """.trimIndent() + "\n"
        manager2.syncOnce(nowMs = 2_000_000_030_000L)
        assertEquals(2, fakeDao.matches.size)
        assertEquals(5, fakeDao.shots.size)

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
        val freeHitShots = fakeDao.shots.values.filter { it.matchId == null && it.localDate == "2026-11-28" }
        assertEquals(3, freeHitShots.size)
    }

    // In-memory EttCounterDao fake used to verify sync persistence without a SQLite database.
    private class FakeEttCounterDao : EttCounterDao {
        var watermarkReadSingleCalls = 0
        var watermarkReadAllCalls = 0
        // Stored file watermarks keyed by filename.
        val watermarks = mutableMapOf<String, IngestedFileEntity>()
        // Stored matches keyed by matchId.
        val matches = mutableMapOf<String, MatchEntity>()
        // Stored decided match points keyed by pointId.
        val points = linkedMapOf<String, MatchPointEntity>()
        // Stored shot events keyed by hitId in insertion order.
        val shots = linkedMapOf<String, ShotEventEntity>()

        // Returns the watermark for fileName, or null if not yet ingested.
        override suspend fun getIngestedFile(fileName: String): IngestedFileEntity? {
            watermarkReadSingleCalls++
            return watermarks[fileName]
        }
        // Returns all stored file watermarks.
        override suspend fun getAllIngestedFiles(): List<IngestedFileEntity> {
            watermarkReadAllCalls++
            return watermarks.values.toList()
        }
        // Inserts or updates a file watermark record.
        override suspend fun upsertIngestedFile(entity: IngestedFileEntity) {
            watermarks[entity.fileName] = entity
        }
        // Returns the match matching matchId, or null if absent.
        override suspend fun getMatch(matchId: String): MatchEntity? = matches[matchId]
        // Inserts or updates each match in the provided list.
        override suspend fun upsertMatches(matches: List<MatchEntity>) {
            matches.forEach { this.matches[it.matchId] = it }
        }
        // Inserts non-duplicate shots and returns row IDs or -1L for duplicates.
        override suspend fun insertShotsIgnoreDuplicates(shots: List<ShotEventEntity>): List<Long> {
            return shots.mapIndexed { idx, s ->
                if (this.shots.containsKey(s.hitId)) -1L else {
                    this.shots[s.hitId] = s
                    idx.toLong() + 1L
                }
            }
        }
        // Inserts or updates shots when re-ingesting logs from byte 0.
        override suspend fun upsertShots(shots: List<ShotEventEntity>): List<Long> {
            return shots.mapIndexed { idx, s ->
                this.shots[s.hitId] = s
                idx.toLong() + 1L
            }
        }
        // Inserts non-duplicate points and returns row IDs or -1L for duplicates.
        override suspend fun insertPointsIgnoreDuplicates(points: List<MatchPointEntity>): List<Long> {
            return points.mapIndexed { idx, p ->
                if (this.points.containsKey(p.pointId)) -1L else {
                    this.points[p.pointId] = p
                    idx.toLong() + 1L
                }
            }
        }
        // Inserts or updates decided points when re-ingesting logs from byte 0.
        override suspend fun upsertPoints(points: List<MatchPointEntity>): List<Long> {
            return points.mapIndexed { idx, p ->
                this.points[p.pointId] = p
                idx.toLong() + 1L
            }
        }
        // Updates the point outcome on a stored shot matching hitId.
        override suspend fun updateShotOutcome(hitId: String, outcome: String) {
            shots[hitId]?.let { shots[hitId] = it.copy(pointOutcome = outcome) }
        }
        // Updates pointWon on stored shots matching hitIds if not yet recorded.
        override suspend fun updateShotsPointWon(hitIds: List<String>, pointWon: Boolean) {
            hitIds.forEach { hitId ->
                shots[hitId]?.let { existing ->
                    if (existing.pointWon == null) {
                        shots[hitId] = existing.copy(pointWon = pointWon)
                    }
                }
            }
        }
        // Returns an empty flow for match shot winrates in tests.
        override fun observeMatchShotWinRates(granularity: String, periodKey: String): Flow<List<MatchShotWinRateRow>> =
            flowOf(emptyList())
        // Returns an empty flow for single-match shot winrates in tests.
        override fun observeMatchShotWinRatesForMatch(matchId: String): Flow<List<MatchShotWinRateRow>> =
            flowOf(emptyList())
        // Returns a null flow for match point summary in tests.
        override fun observeMatchPointSummary(granularity: String, periodKey: String): Flow<MatchPointSummaryRow?> =
            flowOf(null)
        // Returns a null flow for single-match point summary in tests.
        override fun observeMatchPointSummaryForMatch(matchId: String): Flow<MatchPointSummaryRow?> =
            flowOf(null)
        // Returns an empty flow for daily stats in tests.
        override fun observeDailyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        // Returns an empty flow for weekly stats in tests.
        override fun observeWeeklyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        // Returns an empty flow for monthly stats in tests.
        override fun observeMonthlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        // Returns a zeroed all-time stats flow for tests.
        override fun observeAllTimeStats(): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats("ALL", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f, 0f)
        )
        // Returns a zeroed stats flow for the requested localDate in tests.
        override fun observeStatsForDate(localDate: String): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats(localDate, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f, 0f)
        )
        // Returns an empty flow for weekly daily breakdowns in tests.
        override fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        // Returns an empty flow for monthly daily breakdowns in tests.
        override fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        // Returns a zeroed free-hit practice summary flow for the requested localDate in tests.
        override fun observeFreePracticeSummaryForDate(localDate: String): Flow<FreePracticeSummaryRow> = flowOf(
            FreePracticeSummaryRow(localDate, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f, 0f)
        )
        // Returns an empty flow for daily match summaries in tests.
        override fun observeMatchSummariesForDate(localDate: String): Flow<List<MatchSummaryRow>> = flowOf(emptyList())
        // Returns an empty flow for recent shots in tests.
        override fun observeRecentShots(limit: Int): Flow<List<ShotEventEntity>> = flowOf(emptyList())
        // Clears all stored shots.
        override suspend fun deleteAllShots() = shots.clear()
        // Clears all stored points.
        override suspend fun deleteAllPoints() = points.clear()
        // Clears all stored matches.
        override suspend fun deleteAllMatches() = matches.clear()
        // Clears all stored file watermarks.
        override suspend fun deleteAllWatermarks() = watermarks.clear()
    }
}
