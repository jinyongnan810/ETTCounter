package com.ettcounter.common.sync

import com.ettcounter.common.data.db.EttCounterDao
import com.ettcounter.common.data.db.FreePracticeDayEntity
import com.ettcounter.common.data.db.IngestedFileEntity
import com.ettcounter.common.data.db.MatchBatchUpdate
import com.ettcounter.common.data.db.MatchEntity
import com.ettcounter.common.data.db.MatchPeriodWinRateProjection
import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.model.ServerConnectionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class QuestEndpointFormatterTest {

    @Test
    fun `parses bare ipv4 with default 8090 port`() {
        val result = QuestEndpointFormatter.parse("192.168.1.45")
        assertTrue(result is QuestEndpointFormatter.EndpointParseResult.Valid)
        val valid = result as QuestEndpointFormatter.EndpointParseResult.Valid
        assertEquals("192.168.1.45", valid.cleanedInput)
        assertEquals("192.168.1.45:8090", valid.displayHostPort)
        assertEquals("http://192.168.1.45:8090", valid.baseUrl)
    }

    @Test
    fun `parses scheme and custom port and trims trailing slash`() {
        val result = QuestEndpointFormatter.parse("  http://quest-3.local:9090/  ")
        assertTrue(result is QuestEndpointFormatter.EndpointParseResult.Valid)
        val valid = result as QuestEndpointFormatter.EndpointParseResult.Valid
        assertEquals("quest-3.local:9090", valid.cleanedInput)
        assertEquals("quest-3.local:9090", valid.displayHostPort)
        assertEquals("http://quest-3.local:9090", valid.baseUrl)
    }

    @Test
    fun `parses explicit default port cleanly`() {
        val result = QuestEndpointFormatter.parse("http://10.0.0.12:8090")
        assertTrue(result is QuestEndpointFormatter.EndpointParseResult.Valid)
        val valid = result as QuestEndpointFormatter.EndpointParseResult.Valid
        assertEquals("10.0.0.12", valid.cleanedInput)
        assertEquals("http://10.0.0.12:8090", valid.baseUrl)
    }

    @Test
    fun `returns Empty for blank input`() {
        assertEquals(QuestEndpointFormatter.EndpointParseResult.Empty, QuestEndpointFormatter.parse("   "))
    }

    @Test
    fun `rejects invalid ipv4, unsupported schemes, paths, and out-of-range ports`() {
        val invalidInputs = listOf(
            "999.168.1.1",
            "192.168.1",
            "https://192.168.1.45",
            "192.168.1.45/logs",
            "192.168.1.45:0",
            "192.168.1.45:70000",
            "192.168.1.45:abc",
            "http://",
            "192.168.1.45?foo=bar"
        )
        invalidInputs.forEach { input ->
            assertEquals("Expected Invalid for '$input'", QuestEndpointFormatter.EndpointParseResult.Invalid, QuestEndpointFormatter.parse(input))
        }
    }

    @Test
    fun `syncOnce returns HostNotConfigured when dynamic baseUrlProvider returns null`() = runTest {
        val manager = HttpLogSyncManager(
            dao = NoOpDao(),
            baseUrlProvider = { null },
            zoneId = ZoneOffset.UTC
        )
        val result = manager.syncOnce()
        assertEquals(ServerConnectionState.HostNotConfigured, result.connectionState)
        assertEquals(0, result.newlyIngestedShotCount)
    }

    @Test
    fun `syncOnce switches dynamically to newly configured MockWebServer endpoint`() = runTest {
        var currentUrl: String? = null
        val manager = HttpLogSyncManager(
            dao = NoOpDao(),
            baseUrlProvider = { currentUrl },
            zoneId = ZoneOffset.UTC
        )
        assertEquals(ServerConnectionState.HostNotConfigured, manager.syncOnce().connectionState)

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"output":[]}"""))
            currentUrl = server.url("/").toString()
            manager.onEndpointChanged()
            val result = manager.syncOnce()
            assertEquals(ServerConnectionState.NoLogsFound, result.connectionState)
        } finally {
            server.shutdown()
        }
    }

    private class NoOpDao : EttCounterDao {
        override suspend fun getIngestedFile(fileName: String): IngestedFileEntity? = null
        override suspend fun getAllIngestedFiles(): List<IngestedFileEntity> = emptyList()
        override suspend fun upsertIngestedFile(entity: IngestedFileEntity) = Unit
        override suspend fun getFreePracticeDay(localDate: String): FreePracticeDayEntity? = null
        override suspend fun upsertFreePracticeDays(days: List<FreePracticeDayEntity>) = Unit
        override suspend fun getMatch(matchId: String): MatchEntity? = null
        override suspend fun upsertMatches(matches: List<MatchEntity>) = Unit
        override fun observeDailyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeWeeklyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeMonthlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeYearlyStats(): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeAllTimeStats(): Flow<PeriodCountStats> = flowOf()
        override fun observeStatsForDate(localDate: String): Flow<PeriodCountStats> = flowOf()
        override fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeDailyBreakdownInYear(localYear: String): Flow<List<PeriodCountStats>> = flowOf(emptyList())
        override fun observeMatchPeriodWinRates(granularity: String, periodKey: String): Flow<MatchPeriodWinRateProjection> = flowOf()
        override fun observeFreePracticeDay(localDate: String): Flow<FreePracticeDayEntity?> = flowOf(null)
        override fun observeMatchesForDate(localDate: String): Flow<List<MatchEntity>> = flowOf(emptyList())
        override fun observeMatch(matchId: String): Flow<MatchEntity?> = flowOf(null)
        override fun observeCollectedMatches(): Flow<List<MatchEntity>> = flowOf(emptyList())
        override suspend fun updateMatchCollection(matchId: String, isCollected: Boolean) = Unit
        override suspend fun deleteAllFreePracticeDays() = Unit
        override suspend fun deleteAllMatches() = Unit
        override suspend fun deleteAllWatermarks() = Unit
    }
}
