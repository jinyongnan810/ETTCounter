package com.ettcounter.app.data.db

import androidx.room.Room
import com.ettcounter.common.data.db.EttCounterDao
import com.ettcounter.common.data.db.EttCounterDatabase
import com.ettcounter.common.data.db.MatchEntity
import com.ettcounter.common.data.db.PointWinStatsEmbedded
import com.ettcounter.common.data.db.SessionStatsEmbedded
import com.ettcounter.common.data.db.ShotCategoryWinStatsEmbedded
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Robolectric Room DAO tests verifying zero-set invalid matches are excluded from match counts, W/L, and win rates.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EttCounterDaoInvalidMatchTest {

    // In-memory Room database instance created per test case.
    private lateinit var database: EttCounterDatabase

    // DAO under test backed by the in-memory database.
    private lateinit var dao: EttCounterDao

    // Initializes a fresh in-memory Room database before each test.
    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            EttCounterDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()
        dao = database.dao()
    }

    // Closes the in-memory Room database after each test.
    @After
    fun tearDown() {
        database.close()
    }

    // Builds a synthetic MatchEntity for DAO aggregation test cases.
    private fun createMatch(
        matchId: String,
        localDate: String,
        isWinner: Boolean?,
        localSetsWon: Int,
        opponentSetsWon: Int,
        serveCount: Int,
        totalRallyShots: Int,
        serveWonPoints: Int
    ): MatchEntity {
        return MatchEntity(
            matchId = matchId,
            localDate = localDate,
            localWeek = "2026-W50",
            localMonth = "2026-12",
            opponentName = "Opponent",
            opponentElo = null,
            isRanked = true,
            isWinner = isWinner,
            localSetsWon = localSetsWon,
            opponentSetsWon = opponentSetsWon,
            startedAtMs = 1_700_000_000_000L,
            endedAtMs = 1_700_000_060_000L,
            stats = SessionStatsEmbedded(
                serveCount = serveCount,
                totalRallyShots = totalRallyShots,
                forehandCount = totalRallyShots
            ),
            pointWins = PointWinStatsEmbedded(
                serveTotalPoints = serveCount,
                serveWonPoints = serveWonPoints
            ),
            shotWins = ShotCategoryWinStatsEmbedded(
                serveDecidedShots = serveCount,
                serveWonShots = serveWonPoints
            )
        )
    }

    // Verifies zero-set matches stay listed by date but are excluded from matchCount, W/L, and period win rates.
    @Test
    fun zeroSetInvalidMatchesAreExcludedFromCountsWinLossAndWinRates() = runBlocking {
        // Step 1: Insert 0-set matches (null, true, false raw isWinner) plus valid win/loss matches.
        dao.upsertMatches(
            listOf(
                createMatch(
                    matchId = "day1-invalid-null",
                    localDate = "2026-12-08",
                    isWinner = null,
                    localSetsWon = 0,
                    opponentSetsWon = 0,
                    serveCount = 2,
                    totalRallyShots = 3,
                    serveWonPoints = 1
                ),
                createMatch(
                    matchId = "day1-invalid-win",
                    localDate = "2026-12-08",
                    isWinner = true,
                    localSetsWon = 0,
                    opponentSetsWon = 0,
                    serveCount = 4,
                    totalRallyShots = 6,
                    serveWonPoints = 4
                ),
                createMatch(
                    matchId = "day1-valid-win",
                    localDate = "2026-12-08",
                    isWinner = true,
                    localSetsWon = 2,
                    opponentSetsWon = 1,
                    serveCount = 10,
                    totalRallyShots = 20,
                    serveWonPoints = 7
                ),
                createMatch(
                    matchId = "day1-valid-loss",
                    localDate = "2026-12-08",
                    isWinner = false,
                    localSetsWon = 1,
                    opponentSetsWon = 2,
                    serveCount = 8,
                    totalRallyShots = 15,
                    serveWonPoints = 3
                ),
                createMatch(
                    matchId = "day2-invalid-only",
                    localDate = "2026-12-09",
                    isWinner = false,
                    localSetsWon = 0,
                    opponentSetsWon = 0,
                    serveCount = 5,
                    totalRallyShots = 5,
                    serveWonPoints = 0
                )
            )
        )

        // Step 2: Confirm observeMatchesForDate still surfaces all day-1 matches including invalid ones.
        val day1Matches = dao.observeMatchesForDate("2026-12-08").first()
        assertEquals(4, day1Matches.size)
        assertEquals(2, day1Matches.count { it.isInvalid })

        // Step 3: Verify day-1 and day-2 single-date rollups exclude 0-set matches from counts/W-L while keeping shots.
        val day1Stats = dao.observeStatsForDate("2026-12-08").first()
        assertNotNull(day1Stats)
        assertEquals(2, day1Stats!!.matchCount)
        assertEquals(1, day1Stats.matchWins)
        assertEquals(1, day1Stats.matchLosses)
        assertEquals(24, day1Stats.serveCount)
        assertEquals(44, day1Stats.totalRallyShots)

        val day2Stats = dao.observeStatsForDate("2026-12-09").first()
        assertNotNull(day2Stats)
        assertEquals(0, day2Stats!!.matchCount)
        assertEquals(0, day2Stats.matchWins)
        assertEquals(0, day2Stats.matchLosses)
        assertEquals(5, day2Stats.serveCount)

        // Step 4: Verify daily, weekly, monthly, yearly, all-time, and breakdown rollups exclude invalid matches.
        val dailyList = dao.observeDailyStats().first().associateBy { it.periodKey }
        assertEquals(2, dailyList.getValue("2026-12-08").matchCount)
        assertEquals(1, dailyList.getValue("2026-12-08").matchWins)
        assertEquals(1, dailyList.getValue("2026-12-08").matchLosses)
        assertEquals(0, dailyList.getValue("2026-12-09").matchCount)
        assertEquals(0, dailyList.getValue("2026-12-09").matchLosses)

        val week = dao.observeWeeklyStats().first().single()
        assertEquals(2, week.matchCount)
        assertEquals(1, week.matchWins)
        assertEquals(1, week.matchLosses)

        val month = dao.observeMonthlyStats().first().single()
        assertEquals(2, month.matchCount)
        assertEquals(1, month.matchWins)
        assertEquals(1, month.matchLosses)

        val year = dao.observeYearlyStats().first().single()
        assertEquals(2, year.matchCount)
        assertEquals(1, year.matchWins)
        assertEquals(1, year.matchLosses)

        val allTime = dao.observeAllTimeStats().first()
        assertNotNull(allTime)
        assertEquals(2, allTime!!.matchCount)
        assertEquals(1, allTime.matchWins)
        assertEquals(1, allTime.matchLosses)

        val weekBreakdown = dao.observeDailyBreakdownInWeek("2026-W50").first().associateBy { it.periodKey }
        val monthBreakdown = dao.observeDailyBreakdownInMonth("2026-12").first().associateBy { it.periodKey }
        val yearBreakdown = dao.observeDailyBreakdownInYear("2026").first().associateBy { it.periodKey }
        assertEquals(2, weekBreakdown.getValue("2026-12-08").matchCount)
        assertEquals(0, weekBreakdown.getValue("2026-12-09").matchCount)
        assertEquals(2, monthBreakdown.getValue("2026-12-08").matchCount)
        assertEquals(0, monthBreakdown.getValue("2026-12-09").matchCount)
        assertEquals(2, yearBreakdown.getValue("2026-12-08").matchCount)
        assertEquals(0, yearBreakdown.getValue("2026-12-09").matchCount)

        // Step 5: Verify match-period win rates exclude shots/points from 0-set invalid matches.
        val day1WinRates = dao.observeMatchPeriodWinRates("DAY", "2026-12-08").first().toSummary()
        assertEquals(18, day1WinRates.pointOverall.decidedShots)
        assertEquals(10, day1WinRates.pointOverall.wonShots)

        val day2WinRates = dao.observeMatchPeriodWinRates("DAY", "2026-12-09").first().toSummary()
        assertEquals(0, day2WinRates.pointOverall.decidedShots)
        assertEquals(0, day2WinRates.totalMatchShots)
    }
}
