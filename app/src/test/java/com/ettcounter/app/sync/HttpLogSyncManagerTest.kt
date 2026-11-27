package com.ettcounter.app.sync

import com.ettcounter.app.data.db.EttCounterDao
import com.ettcounter.app.data.db.IngestedFileEntity
import com.ettcounter.app.data.db.MatchEntity
import com.ettcounter.app.data.db.MatchSummaryRow
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.data.db.PlaySessionEntity
import com.ettcounter.app.data.db.SessionSummaryRow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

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
    fun `backfills older files chronologically via FileShareManager JSON and skips unchanged files`() = runTest {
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

        val manager = HttpLogSyncManager(
            dao = fakeDao,
            baseUrl = server.url("/").toString(),
            zoneId = ZoneOffset.UTC
        )

        // Sync #1: backfills both files (1 shot from file1, 1 shot from file2)
        val res1 = manager.syncOnce(nowMs = 2_000_000_000_000L)
        assertTrue(res1.connectionState is ServerConnectionState.Tailing)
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

    private class FakeEttCounterDao : EttCounterDao {
        val watermarks = mutableMapOf<String, IngestedFileEntity>()
        val sessions = mutableMapOf<String, PlaySessionEntity>()
        val matches = mutableMapOf<String, MatchEntity>()
        val shots = linkedMapOf<String, ShotEventEntity>()

        override suspend fun getIngestedFile(fileName: String) = watermarks[fileName]
        override suspend fun getAllIngestedFiles() = watermarks.values.toList()
        override suspend fun upsertIngestedFile(entity: IngestedFileEntity) {
            watermarks[entity.fileName] = entity
        }
        override suspend fun upsertSession(session: PlaySessionEntity) {
            sessions[session.sessionId] = session
        }
        override suspend fun getSession(sessionId: String) = sessions[sessionId]
        override suspend fun upsertMatches(matches: List<MatchEntity>) {
            matches.forEach { this.matches[it.matchId] = it }
        }
        override suspend fun insertShotsIgnoreDuplicates(shots: List<ShotEventEntity>): List<Long> {
            return shots.mapIndexed { idx, s ->
                if (this.shots.containsKey(s.hitId)) -1L else {
                    this.shots[s.hitId] = s
                    idx.toLong() + 1L
                }
            }
        }
        override suspend fun updateShotOutcome(hitId: String, outcome: String) {
            shots[hitId]?.let { shots[hitId] = it.copy(pointOutcome = outcome) }
        }
        override fun observeDailyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeWeeklyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeMonthlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeAllTimeStats(): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats("ALL", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f)
        )
        override fun observeStatsForDate(localDate: String): Flow<PeriodCountStats> = flowOf(
            PeriodCountStats(localDate, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0f, 0f, 0f, 0f)
        )
        override fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeAllSessionSummaries(): Flow<List<SessionSummaryRow>> = flowOf(emptyList())
        override fun observeMatchSummariesForSession(sessionId: String): Flow<List<MatchSummaryRow>> = flowOf(emptyList())
        override fun observeRecentShots(limit: Int): Flow<List<ShotEventEntity>> = flowOf(emptyList())
        override suspend fun deleteAllShots() = shots.clear()
        override suspend fun deleteAllMatches() = matches.clear()
        override suspend fun deleteAllSessions() = sessions.clear()
        override suspend fun deleteAllWatermarks() = watermarks.clear()
    }
}
