package com.ettcounter.common.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Room DAO providing queries and transactional delta-upsert mutations for watermarks, free practice days, and matches.
@Dao
interface EttCounterDao {

    // --- Watermarks ---
    // Fetches the ingestion watermark record for a specific log file, if it exists.
    @Query("SELECT * FROM ingested_files WHERE fileName = :fileName LIMIT 1")
    suspend fun getIngestedFile(fileName: String): IngestedFileEntity?

    // Returns all ingested file watermarks ordered chronologically by file start time.
    @Query("SELECT * FROM ingested_files ORDER BY fileStartTimeMs ASC")
    suspend fun getAllIngestedFiles(): List<IngestedFileEntity>

    // Inserts or updates the ingestion watermark for a log file.
    @Upsert
    suspend fun upsertIngestedFile(entity: IngestedFileEntity)

    // --- Free Practice & Matches ---
    // Fetches a single free-practice day record by localDate for delta merging.
    @Query("SELECT * FROM free_practice_days WHERE localDate = :localDate LIMIT 1")
    suspend fun getFreePracticeDay(localDate: String): FreePracticeDayEntity?

    // Inserts or updates aggregated free-practice day records.
    @Upsert
    suspend fun upsertFreePracticeDays(days: List<FreePracticeDayEntity>)

    // Fetches a single match by ID so incremental updates can merge stats and preserve original metadata.
    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    suspend fun getMatch(matchId: String): MatchEntity?

    // Inserts or updates a batch of multiplayer match records.
    @Upsert
    suspend fun upsertMatches(matches: List<MatchEntity>)

    // Atomically merges parsed match updates and daily free-practice deltas alongside updating the file watermark.
    @Transaction
    suspend fun commitParsedBatch(
        matchUpdates: List<MatchBatchUpdate>,
        freePracticeDeltas: List<FreePracticeDayEntity>,
        watermark: IngestedFileEntity
    ) {
        if (matchUpdates.isNotEmpty()) {
            val resolvedMatches = matchUpdates.map { delta ->
                val existing = getMatch(delta.matchId)
                if (existing != null) {
                    val useExistingStart = existing.startedAtMs <= delta.startedAtMs
                    val resolvedOpponent = if (delta.opponentName == "Opponent" && existing.opponentName.isNotBlank()) {
                        existing.opponentName
                    } else {
                        delta.opponentName
                    }
                    val preferDeltaScore = delta.roundScores != null && (
                        existing.roundScores == null ||
                            delta.hasSnapshotRoundScores ||
                            (delta.localSetsWon + delta.opponentSetsWon) >= (existing.localSetsWon + existing.opponentSetsWon)
                        )
                    val mergedDoublesPlayers = DoublesPlayerStatsCodec.mergeLists(
                        existing = existing.doublesPlayers,
                        delta = delta.doublesPlayersDelta
                    )
                    val resolvedBestOf = delta.bestOf ?: existing.bestOf
                    val resolvedSetsLocal = if (preferDeltaScore) delta.localSetsWon else existing.localSetsWon
                    val resolvedSetsOpp = if (preferDeltaScore) delta.opponentSetsWon else existing.opponentSetsWon
                    val resolvedIsDoubles = existing.isDoubles || delta.isDoubles
                    val resolvedIncomplete = if (resolvedIsDoubles) {
                        val reqSets = if (resolvedBestOf != null && resolvedBestOf > 0) resolvedBestOf / 2 + 1 else 2
                        delta.isIncomplete || maxOf(resolvedSetsLocal, resolvedSetsOpp) < reqSets
                    } else {
                        delta.isIncomplete
                    }
                    MatchEntity(
                        matchId = delta.matchId,
                        localDate = if (useExistingStart) existing.localDate else delta.localDate,
                        localWeek = if (useExistingStart) existing.localWeek else delta.localWeek,
                        localMonth = if (useExistingStart) existing.localMonth else delta.localMonth,
                        opponentName = resolvedOpponent,
                        opponentElo = delta.opponentElo ?: existing.opponentElo,
                        opponentHand = delta.opponentHand ?: existing.opponentHand,
                        isRanked = delta.isRanked ?: existing.isRanked,
                        isWinner = delta.isWinner ?: existing.isWinner,
                        localSetsWon = resolvedSetsLocal,
                        opponentSetsWon = resolvedSetsOpp,
                        roundScores = if (preferDeltaScore) delta.roundScores else existing.roundScores,
                        startedAtMs = if (useExistingStart) existing.startedAtMs else delta.startedAtMs,
                        endedAtMs = maxOf(existing.endedAtMs, delta.endedAtMs),
                        isCollected = existing.isCollected,
                        isDoubles = resolvedIsDoubles,
                        bestOf = resolvedBestOf,
                        isIncomplete = resolvedIncomplete,
                        doublesPlayersJson = DoublesPlayerStatsCodec.encode(mergedDoublesPlayers),
                        stats = existing.stats.mergeWith(delta.statsDelta),
                        pointWins = existing.pointWins.mergeWith(delta.pointWinsDelta),
                        shotWins = existing.shotWins.mergeWith(delta.shotWinsDelta),
                        opponentStats = existing.opponentStats.mergeWith(delta.opponentStatsDelta),
                        opponentShotWins = existing.opponentShotWins.mergeWith(delta.opponentShotWinsDelta)
                    )
                } else {
                    MatchEntity(
                        matchId = delta.matchId,
                        localDate = delta.localDate,
                        localWeek = delta.localWeek,
                        localMonth = delta.localMonth,
                        opponentName = delta.opponentName,
                        opponentElo = delta.opponentElo,
                        opponentHand = delta.opponentHand,
                        isRanked = delta.isRanked ?: false,
                        isWinner = delta.isWinner,
                        localSetsWon = delta.localSetsWon,
                        opponentSetsWon = delta.opponentSetsWon,
                        roundScores = delta.roundScores,
                        startedAtMs = delta.startedAtMs,
                        endedAtMs = delta.endedAtMs,
                        isDoubles = delta.isDoubles,
                        bestOf = delta.bestOf,
                        isIncomplete = delta.isIncomplete,
                        doublesPlayersJson = DoublesPlayerStatsCodec.encode(delta.doublesPlayersDelta),
                        stats = delta.statsDelta,
                        pointWins = delta.pointWinsDelta,
                        shotWins = delta.shotWinsDelta,
                        opponentStats = delta.opponentStatsDelta,
                        opponentShotWins = delta.opponentShotWinsDelta
                    )
                }
            }
            upsertMatches(resolvedMatches)
        }

        if (freePracticeDeltas.isNotEmpty()) {
            val resolvedDays = freePracticeDeltas.map { delta ->
                val existing = getFreePracticeDay(delta.localDate)
                if (existing != null) {
                    existing.copy(stats = existing.stats.mergeWith(delta.stats))
                } else {
                    delta
                }
            }
            upsertFreePracticeDays(resolvedDays)
        }

        upsertIngestedFile(watermark)
    }

    // --- Period Aggregations (Day / Week / Month / All-Time, Local Player POV) ---

    // Streams daily aggregated shot and match statistics ordered from newest to oldest day.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            1 AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            UNION ALL
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
        )
        GROUP BY periodKey
        ORDER BY periodKey DESC
        """
    )
    fun observeDailyStats(): Flow<List<PeriodCountStats>>

    // Streams ISO-weekly aggregated shot and match statistics ordered from newest to oldest week.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localWeek AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            UNION ALL
            SELECT
                localWeek AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
        )
        GROUP BY periodKey
        ORDER BY periodKey DESC
        """
    )
    fun observeWeeklyStats(): Flow<List<PeriodCountStats>>

    // Streams monthly aggregated shot and match statistics ordered from newest to oldest month.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localMonth AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            UNION ALL
            SELECT
                localMonth AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
        )
        GROUP BY periodKey
        ORDER BY periodKey DESC
        """
    )
    fun observeMonthlyStats(): Flow<List<PeriodCountStats>>

    // Streams yearly aggregated shot and match statistics ordered from newest to oldest year.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                SUBSTR(localDate, 1, 4) AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            UNION ALL
            SELECT
                SUBSTR(localDate, 1, 4) AS periodKey, localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
        )
        GROUP BY periodKey
        ORDER BY periodKey DESC
        """
    )
    fun observeYearlyStats(): Flow<List<PeriodCountStats>>

    // Streams all-time aggregated shot and match statistics across all recorded days.
    @Query(
        """
        SELECT
            'ALL' AS periodKey,
            COALESCE(SUM(totalRallyShots), 0) AS totalRallyShots,
            COALESCE(SUM(forehandCount), 0) AS forehandCount,
            COALESCE(SUM(backhandCount), 0) AS backhandCount,
            COALESCE(SUM(middleCount), 0) AS middleCount,
            COALESCE(SUM(serveCount), 0) AS serveCount,
            COALESCE(SUM(ballMachineCount), 0) AS ballMachineCount,
            COALESCE(SUM(topspinCount), 0) AS topspinCount,
            COALESCE(SUM(chopCount), 0) AS chopCount,
            COALESCE(SUM(flatCount), 0) AS flatCount,
            COALESCE(SUM(matchCount), 0) AS matchCount,
            COALESCE(SUM(matchWins), 0) AS matchWins,
            COALESCE(SUM(matchLosses), 0) AS matchLosses,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            CASE WHEN COALESCE(SUM(totalRallyShots + ballMachineCount), 0) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            COALESCE(MAX(maxSpeedMps), 0) AS maxSpeedMps,
            COALESCE(MAX(maxTopRevPerSec), 0) AS maxTopRevPerSec,
            COALESCE(MAX(maxBackRevPerSec), 0) AS maxBackRevPerSec,
            COALESCE(MAX(maxSideRevPerSec), 0) AS maxSideRevPerSec
        FROM (
            SELECT
                localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            UNION ALL
            SELECT
                localDate,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
        )
        """
    )
    fun observeAllTimeStats(): Flow<PeriodCountStats>

    // Streams aggregated shot and match statistics for a single local calendar date.
    @Query(
        """
        SELECT
            :localDate AS periodKey,
            COALESCE(SUM(totalRallyShots), 0) AS totalRallyShots,
            COALESCE(SUM(forehandCount), 0) AS forehandCount,
            COALESCE(SUM(backhandCount), 0) AS backhandCount,
            COALESCE(SUM(middleCount), 0) AS middleCount,
            COALESCE(SUM(serveCount), 0) AS serveCount,
            COALESCE(SUM(ballMachineCount), 0) AS ballMachineCount,
            COALESCE(SUM(topspinCount), 0) AS topspinCount,
            COALESCE(SUM(chopCount), 0) AS chopCount,
            COALESCE(SUM(flatCount), 0) AS flatCount,
            COALESCE(SUM(matchCount), 0) AS matchCount,
            COALESCE(SUM(matchWins), 0) AS matchWins,
            COALESCE(SUM(matchLosses), 0) AS matchLosses,
            CASE WHEN COUNT(*) > 0 THEN 1 ELSE 0 END AS activeDaysCount,
            CASE WHEN COALESCE(SUM(totalRallyShots + ballMachineCount), 0) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            COALESCE(MAX(maxSpeedMps), 0) AS maxSpeedMps,
            COALESCE(MAX(maxTopRevPerSec), 0) AS maxTopRevPerSec,
            COALESCE(MAX(maxBackRevPerSec), 0) AS maxBackRevPerSec,
            COALESCE(MAX(maxSideRevPerSec), 0) AS maxSideRevPerSec
        FROM (
            SELECT
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            WHERE localDate = :localDate
            UNION ALL
            SELECT
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
            WHERE localDate = :localDate
        )
        """
    )
    fun observeStatsForDate(localDate: String): Flow<PeriodCountStats>

    // Streams daily breakdown stats within a given ISO week ordered chronologically.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            1 AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            WHERE localWeek = :localWeek
            UNION ALL
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
            WHERE localWeek = :localWeek
        )
        GROUP BY periodKey
        ORDER BY periodKey ASC
        """
    )
    fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>>

    // Streams daily breakdown stats within a given calendar month ordered chronologically.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            1 AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            WHERE localMonth = :localMonth
            UNION ALL
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
            WHERE localMonth = :localMonth
        )
        GROUP BY periodKey
        ORDER BY periodKey ASC
        """
    )
    fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>>

    // Streams daily breakdown stats within a given calendar year ordered chronologically.
    @Query(
        """
        SELECT
            periodKey,
            SUM(totalRallyShots) AS totalRallyShots,
            SUM(forehandCount) AS forehandCount,
            SUM(backhandCount) AS backhandCount,
            SUM(middleCount) AS middleCount,
            SUM(serveCount) AS serveCount,
            SUM(ballMachineCount) AS ballMachineCount,
            SUM(topspinCount) AS topspinCount,
            SUM(chopCount) AS chopCount,
            SUM(flatCount) AS flatCount,
            SUM(matchCount) AS matchCount,
            SUM(matchWins) AS matchWins,
            SUM(matchLosses) AS matchLosses,
            1 AS activeDaysCount,
            CASE WHEN SUM(totalRallyShots + ballMachineCount) > 0 THEN SUM(sumRallySpeedMps) / SUM(totalRallyShots + ballMachineCount) ELSE 0 END AS avgSpeedMps,
            MAX(maxSpeedMps) AS maxSpeedMps,
            MAX(maxTopRevPerSec) AS maxTopRevPerSec,
            MAX(maxBackRevPerSec) AS maxBackRevPerSec,
            MAX(maxSideRevPerSec) AS maxSideRevPerSec
        FROM (
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                0 AS matchCount,
                0 AS matchWins,
                0 AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM free_practice_days
            WHERE SUBSTR(localDate, 1, 4) = :localYear
            UNION ALL
            SELECT
                localDate AS periodKey,
                totalRallyShots, forehandCount, backhandCount, middleCount, serveCount, ballMachineCount,
                topspinCount, chopCount, flatCount,
                -- Exclude invalid (0-set or incomplete) matches from match count and W/L totals.
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 THEN 1 ELSE 0 END AS matchCount,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 1 THEN 1 ELSE 0 END AS matchWins,
                CASE WHEN isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0 AND isWinner = 0 THEN 1 ELSE 0 END AS matchLosses,
                sumRallySpeedMps, maxSpeedMps, maxTopRevPerSec, maxBackRevPerSec, maxSideRevPerSec
            FROM matches
            WHERE SUBSTR(localDate, 1, 4) = :localYear
        )
        GROUP BY periodKey
        ORDER BY periodKey ASC
        """
    )
    fun observeDailyBreakdownInYear(localYear: String): Flow<List<PeriodCountStats>>

    // Streams aggregated match-only win-rate statistics across the requested granularity & periodKey.
    @Query(
        """
        SELECT
            COALESCE(SUM(totalRallyShots), 0) AS totalRallyShots,
            COALESCE(SUM(serveCount), 0) AS serveCount,
            COALESCE(SUM(ballMachineCount), 0) AS ballMachineCount,
            COALESCE(SUM(forehandCount), 0) AS forehandCount,
            COALESCE(SUM(middleCount), 0) AS middleCount,
            COALESCE(SUM(backhandCount), 0) AS backhandCount,
            COALESCE(SUM(topspinCount), 0) AS topspinCount,
            COALESCE(SUM(chopCount), 0) AS chopCount,
            COALESCE(SUM(flatCount), 0) AS flatCount,
            COALESCE(SUM(sumRallySpeedMps), 0.0) AS sumRallySpeedMps,
            COALESCE(MAX(maxSpeedMps), 0) AS maxSpeedMps,
            COALESCE(MAX(maxTopRevPerSec), 0) AS maxTopRevPerSec,
            COALESCE(MAX(maxBackRevPerSec), 0) AS maxBackRevPerSec,
            COALESCE(MAX(maxSideRevPerSec), 0) AS maxSideRevPerSec,
            COALESCE(SUM(pendulumTopspinCount), 0) AS pendulumTopspinCount,
            COALESCE(SUM(pendulumSidespinCount), 0) AS pendulumSidespinCount,
            COALESCE(SUM(pendulumBackspinCount), 0) AS pendulumBackspinCount,
            COALESCE(SUM(revPendulumTopspinCount), 0) AS revPendulumTopspinCount,
            COALESCE(SUM(revPendulumSidespinCount), 0) AS revPendulumSidespinCount,
            COALESCE(SUM(revPendulumBackspinCount), 0) AS revPendulumBackspinCount,
            COALESCE(SUM(straightTopspinServeCount), 0) AS straightTopspinServeCount,
            COALESCE(SUM(straightBackspinServeCount), 0) AS straightBackspinServeCount,
            COALESCE(SUM(flatServeCount), 0) AS flatServeCount,
            COALESCE(SUM(serveHeavyCount), 0) AS serveHeavyCount,
            COALESCE(SUM(serveLightCount), 0) AS serveLightCount,
            COALESCE(SUM(serveFlatTierCount), 0) AS serveFlatTierCount,
            COALESCE(SUM(heavyLoopCount), 0) AS heavyLoopCount,
            COALESCE(SUM(lightTopspinCount), 0) AS lightTopspinCount,
            COALESCE(SUM(fastDriveCount), 0) AS fastDriveCount,
            COALESCE(SUM(flatBlockCount), 0) AS flatBlockCount,
            COALESCE(SUM(pushLightChopCount), 0) AS pushLightChopCount,
            COALESCE(SUM(heavyChopCount), 0) AS heavyChopCount,
            COALESCE(SUM(totalRallies), 0) AS totalRallies,
            COALESCE(SUM(within3Count), 0) AS within3Count,
            COALESCE(SUM(within5Count), 0) AS within5Count,
            COALESCE(SUM(sixToNineCount), 0) AS sixToNineCount,
            COALESCE(SUM(tenPlusCount), 0) AS tenPlusCount,
            COALESCE(SUM(serveTotalPoints), 0) AS serveTotalPoints,
            COALESCE(SUM(serveWonPoints), 0) AS serveWonPoints,
            COALESCE(SUM(serveUnreturnedCount), 0) AS serveUnreturnedCount,
            COALESCE(SUM(serveFaultCount), 0) AS serveFaultCount,
            COALESCE(SUM(receiveTotalPoints), 0) AS receiveTotalPoints,
            COALESCE(SUM(receiveWonPoints), 0) AS receiveWonPoints,
            COALESCE(SUM(receiveErrorCount), 0) AS receiveErrorCount,
            COALESCE(SUM(receiveOpponentFaultCount), 0) AS receiveOpponentFaultCount,
            COALESCE(SUM(within3Won), 0) AS within3Won,
            COALESCE(SUM(within5Won), 0) AS within5Won,
            COALESCE(SUM(sixToNineWon), 0) AS sixToNineWon,
            COALESCE(SUM(tenPlusWon), 0) AS tenPlusWon,
            COALESCE(SUM(serveDecidedShots), 0) AS serveDecidedShots,
            COALESCE(SUM(serveWonShots), 0) AS serveWonShots,
            COALESCE(SUM(rallyDecidedShots), 0) AS rallyDecidedShots,
            COALESCE(SUM(rallyWonShots), 0) AS rallyWonShots,
            COALESCE(SUM(fhDecidedShots), 0) AS fhDecidedShots,
            COALESCE(SUM(fhWonShots), 0) AS fhWonShots,
            COALESCE(SUM(midDecidedShots), 0) AS midDecidedShots,
            COALESCE(SUM(midWonShots), 0) AS midWonShots,
            COALESCE(SUM(bhDecidedShots), 0) AS bhDecidedShots,
            COALESCE(SUM(bhWonShots), 0) AS bhWonShots,
            COALESCE(SUM(topspinDecidedShots), 0) AS topspinDecidedShots,
            COALESCE(SUM(topspinWonShots), 0) AS topspinWonShots,
            COALESCE(SUM(chopDecidedShots), 0) AS chopDecidedShots,
            COALESCE(SUM(chopWonShots), 0) AS chopWonShots,
            COALESCE(SUM(flatDecidedShots), 0) AS flatDecidedShots,
            COALESCE(SUM(flatWonShots), 0) AS flatWonShots,
            COALESCE(SUM(pendulumTopspinDecidedShots), 0) AS pendulumTopspinDecidedShots,
            COALESCE(SUM(pendulumTopspinWonShots), 0) AS pendulumTopspinWonShots,
            COALESCE(SUM(pendulumSidespinDecidedShots), 0) AS pendulumSidespinDecidedShots,
            COALESCE(SUM(pendulumSidespinWonShots), 0) AS pendulumSidespinWonShots,
            COALESCE(SUM(pendulumBackspinDecidedShots), 0) AS pendulumBackspinDecidedShots,
            COALESCE(SUM(pendulumBackspinWonShots), 0) AS pendulumBackspinWonShots,
            COALESCE(SUM(revPendulumTopspinDecidedShots), 0) AS revPendulumTopspinDecidedShots,
            COALESCE(SUM(revPendulumTopspinWonShots), 0) AS revPendulumTopspinWonShots,
            COALESCE(SUM(revPendulumSidespinDecidedShots), 0) AS revPendulumSidespinDecidedShots,
            COALESCE(SUM(revPendulumSidespinWonShots), 0) AS revPendulumSidespinWonShots,
            COALESCE(SUM(revPendulumBackspinDecidedShots), 0) AS revPendulumBackspinDecidedShots,
            COALESCE(SUM(revPendulumBackspinWonShots), 0) AS revPendulumBackspinWonShots,
            COALESCE(SUM(straightTopspinServeDecidedShots), 0) AS straightTopspinServeDecidedShots,
            COALESCE(SUM(straightTopspinServeWonShots), 0) AS straightTopspinServeWonShots,
            COALESCE(SUM(straightBackspinServeDecidedShots), 0) AS straightBackspinServeDecidedShots,
            COALESCE(SUM(straightBackspinServeWonShots), 0) AS straightBackspinServeWonShots,
            COALESCE(SUM(flatServeDecidedShots), 0) AS flatServeDecidedShots,
            COALESCE(SUM(flatServeWonShots), 0) AS flatServeWonShots,
            COALESCE(SUM(serveHeavyDecidedShots), 0) AS serveHeavyDecidedShots,
            COALESCE(SUM(serveHeavyWonShots), 0) AS serveHeavyWonShots,
            COALESCE(SUM(serveLightDecidedShots), 0) AS serveLightDecidedShots,
            COALESCE(SUM(serveLightWonShots), 0) AS serveLightWonShots,
            COALESCE(SUM(serveFlatTierDecidedShots), 0) AS serveFlatTierDecidedShots,
            COALESCE(SUM(serveFlatTierWonShots), 0) AS serveFlatTierWonShots,
            COALESCE(SUM(heavyLoopDecidedShots), 0) AS heavyLoopDecidedShots,
            COALESCE(SUM(heavyLoopWonShots), 0) AS heavyLoopWonShots,
            COALESCE(SUM(lightTopspinDecidedShots), 0) AS lightTopspinDecidedShots,
            COALESCE(SUM(lightTopspinWonShots), 0) AS lightTopspinWonShots,
            COALESCE(SUM(fastDriveDecidedShots), 0) AS fastDriveDecidedShots,
            COALESCE(SUM(fastDriveWonShots), 0) AS fastDriveWonShots,
            COALESCE(SUM(flatBlockDecidedShots), 0) AS flatBlockDecidedShots,
            COALESCE(SUM(flatBlockWonShots), 0) AS flatBlockWonShots,
            COALESCE(SUM(pushLightChopDecidedShots), 0) AS pushLightChopDecidedShots,
            COALESCE(SUM(pushLightChopWonShots), 0) AS pushLightChopWonShots,
            COALESCE(SUM(heavyChopDecidedShots), 0) AS heavyChopDecidedShots,
            COALESCE(SUM(heavyChopWonShots), 0) AS heavyChopWonShots
        FROM matches
        WHERE isIncomplete = 0 AND (localSetsWon + opponentSetsWon) > 0
          AND (
            (:granularity = 'YEAR' AND SUBSTR(localDate, 1, 4) = :periodKey)
            OR (:granularity = 'DAY' AND localDate = :periodKey)
            OR (:granularity = 'WEEK' AND localWeek = :periodKey)
            OR (:granularity = 'MONTH' AND localMonth = :periodKey)
        )
        """
    )
    fun observeMatchPeriodWinRates(granularity: String, periodKey: String): Flow<MatchPeriodWinRateProjection>

    // --- Day Activity (Free Practice + Matches) ---
    // Streams the grouped free-hit practice entity for a given calendar day.
    @Query("SELECT * FROM free_practice_days WHERE localDate = :localDate LIMIT 1")
    fun observeFreePracticeDay(localDate: String): Flow<FreePracticeDayEntity?>

    // Streams multiplayer match entities belonging to a specific local calendar date.
    @Query("SELECT * FROM matches WHERE localDate = :localDate ORDER BY startedAtMs DESC")
    fun observeMatchesForDate(localDate: String): Flow<List<MatchEntity>>

    // Streams a single multiplayer match entity by matchId.
    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    fun observeMatch(matchId: String): Flow<MatchEntity?>

    // Streams all matches marked in the user's collection ordered from newest to oldest match time.
    @Query("SELECT * FROM matches WHERE isCollected = 1 ORDER BY startedAtMs DESC")
    fun observeCollectedMatches(): Flow<List<MatchEntity>>

    // Updates whether a specific match is marked in the user's collection.
    @Query("UPDATE matches SET isCollected = :isCollected WHERE matchId = :matchId")
    suspend fun updateMatchCollection(matchId: String, isCollected: Boolean)

    // Deletes all stored free-practice day rows.
    @Query("DELETE FROM free_practice_days")
    suspend fun deleteAllFreePracticeDays()

    // Deletes all stored match rows.
    @Query("DELETE FROM matches")
    suspend fun deleteAllMatches()

    // Deletes all ingested file watermark rows.
    @Query("DELETE FROM ingested_files")
    suspend fun deleteAllWatermarks()

    // Atomically wipes all free-practice days, matches, and file watermarks from the database.
    @Transaction
    suspend fun clearAllData() {
        deleteAllFreePracticeDays()
        deleteAllMatches()
        deleteAllWatermarks()
    }
}
