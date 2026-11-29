package com.ettcounter.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Room DAO providing queries and transactional mutations for logs, matches, and shots.
@Dao
interface EttCounterDao {

    // --- Watermarks ---
    // Fetches the ingestion watermark record for a specific log file, if it exists.
    @Query("SELECT * FROM ingested_files WHERE fileName = :fileName LIMIT 1")
    suspend fun getIngestedFile(fileName: String): IngestedFileEntity?

    // Returns all ingested file watermarks ordered chronologically by file start time.
    @Query("SELECT * FROM ingested_files ORDER BY fileStartTimeMs ASC")
    suspend fun getAllIngestedFiles(): List<IngestedFileEntity>

    // Inserts or updates the ingestion watermark for a log file without cascading deletes.
    @Upsert
    suspend fun upsertIngestedFile(entity: IngestedFileEntity)

    // --- Matches / Shots ---
    // Fetches a single match by ID so incremental updates can preserve its original start timestamp.
    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    suspend fun getMatch(matchId: String): MatchEntity?

    // Inserts or updates a batch of multiplayer match records without deleting existing rows.
    @Upsert
    suspend fun upsertMatches(matches: List<MatchEntity>)

    // Inserts shot events while ignoring duplicate hitIds already stored.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShotsIgnoreDuplicates(shots: List<ShotEventEntity>): List<Long>

    // Inserts or updates shot events without deleting existing rows.
    @Upsert
    suspend fun upsertShots(shots: List<ShotEventEntity>): List<Long>

    // Inserts decided match points while ignoring duplicate pointIds already stored.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPointsIgnoreDuplicates(points: List<MatchPointEntity>): List<Long>

    // Inserts or updates decided match points without deleting existing rows.
    @Upsert
    suspend fun upsertPoints(points: List<MatchPointEntity>): List<Long>

    // Sets the point outcome on a previously inserted shot if not yet recorded.
    @Query(
        """
        UPDATE shot_events
        SET pointOutcome = :outcome
        WHERE hitId = :hitId AND pointOutcome IS NULL
        """
    )
    suspend fun updateShotOutcome(hitId: String, outcome: String)

    // Sets the rally point win/loss flag on previously inserted shots if not yet recorded.
    @Query(
        """
        UPDATE shot_events
        SET pointWon = :pointWon
        WHERE hitId IN (:hitIds) AND pointWon IS NULL
        """
    )
    suspend fun updateShotsPointWon(hitIds: List<String>, pointWon: Boolean)

    // Atomically persists a parsed batch of matches, shots, points, outcome, and watermark.
    @Transaction
    suspend fun commitParsedBatch(
        matches: List<MatchEntity>,
        shots: List<ShotEventEntity>,
        watermark: IngestedFileEntity,
        lastShotOutcomeUpdate: Pair<String, String>?,
        pointWonUpdates: List<Pair<String, Boolean>> = emptyList(),
        points: List<MatchPointEntity> = emptyList(),
        replaceExistingShots: Boolean = false
    ): Int {
        if (matches.isNotEmpty()) {
            val resolvedMatches = matches.map { match ->
                val existing = getMatch(match.matchId)
                if (existing != null) {
                    val useExistingStart = existing.startedAtMs <= match.startedAtMs
                    val resolvedOpponent = if (match.opponentName == "Opponent" && existing.opponentName.isNotBlank()) {
                        existing.opponentName
                    } else {
                        match.opponentName
                    }
                    match.copy(
                        localDate = if (useExistingStart) existing.localDate else match.localDate,
                        localWeek = if (useExistingStart) existing.localWeek else match.localWeek,
                        localMonth = if (useExistingStart) existing.localMonth else match.localMonth,
                        opponentName = resolvedOpponent,
                        opponentElo = match.opponentElo ?: existing.opponentElo,
                        isWinner = match.isWinner ?: existing.isWinner,
                        roundScoresJson = match.roundScoresJson ?: existing.roundScoresJson,
                        startedAtMs = if (useExistingStart) existing.startedAtMs else match.startedAtMs,
                        endedAtMs = maxOf(existing.endedAtMs, match.endedAtMs)
                    )
                } else {
                    match
                }
            }
            upsertMatches(resolvedMatches)
        }
        val insertedCount = if (shots.isNotEmpty()) {
            if (replaceExistingShots) {
                upsertShots(shots).count { it != -1L }
            } else {
                insertShotsIgnoreDuplicates(shots).count { it != -1L }
            }
        } else {
            0
        }
        if (lastShotOutcomeUpdate != null) {
            updateShotOutcome(lastShotOutcomeUpdate.first, lastShotOutcomeUpdate.second)
        }
        if (pointWonUpdates.isNotEmpty()) {
            val wonIds = pointWonUpdates.filter { it.second }.map { it.first }
            val lostIds = pointWonUpdates.filter { !it.second }.map { it.first }
            wonIds.chunked(500).forEach { updateShotsPointWon(it, true) }
            lostIds.chunked(500).forEach { updateShotsPointWon(it, false) }
        }
        if (points.isNotEmpty()) {
            if (replaceExistingShots) {
                upsertPoints(points)
            } else {
                insertPointsIgnoreDuplicates(points)
            }
        }
        upsertIngestedFile(watermark)
        return insertedCount
    }

    // --- Period Aggregations (Day / Week / Month / All-Time) ---

    // Streams daily aggregated shot and match statistics ordered from newest to oldest day.
    @Query(
        """
        SELECT
            days.periodKey AS periodKey,
            COALESCE(s.totalRallyShots, 0) AS totalRallyShots,
            COALESCE(s.forehandCount, 0) AS forehandCount,
            COALESCE(s.backhandCount, 0) AS backhandCount,
            COALESCE(s.middleCount, 0) AS middleCount,
            COALESCE(s.serveCount, 0) AS serveCount,
            COALESCE(s.topspinCount, 0) AS topspinCount,
            COALESCE(s.chopCount, 0) AS chopCount,
            COALESCE(s.flatCount, 0) AS flatCount,
            COALESCE(m.matchCount, 0) AS matchCount,
            1 AS activeDaysCount,
            COALESCE(s.avgSpeedMps, 0) AS avgSpeedMps,
            COALESCE(s.maxSpeedMps, 0) AS maxSpeedMps,
            COALESCE(s.maxTopRevPerSec, 0) AS maxTopRevPerSec,
            COALESCE(s.maxBackRevPerSec, 0) AS maxBackRevPerSec,
            COALESCE(s.maxSideRevPerSec, 0) AS maxSideRevPerSec
        FROM (
            SELECT localDate AS periodKey FROM shot_events
            UNION
            SELECT localDate AS periodKey FROM matches
        ) days
        LEFT JOIN (
            SELECT
                localDate,
                SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
                SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
                SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
                COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
            FROM shot_events
            GROUP BY localDate
        ) s ON days.periodKey = s.localDate
        LEFT JOIN (
            SELECT localDate, COUNT(*) AS matchCount
            FROM matches
            GROUP BY localDate
        ) m ON days.periodKey = m.localDate
        ORDER BY days.periodKey DESC
        """
    )
    fun observeDailyStats(): Flow<List<PeriodCountStats>>

    // Streams ISO-weekly aggregated shot and match statistics ordered from newest to oldest week.
    @Query(
        """
        SELECT
            weeks.periodKey AS periodKey,
            COALESCE(s.totalRallyShots, 0) AS totalRallyShots,
            COALESCE(s.forehandCount, 0) AS forehandCount,
            COALESCE(s.backhandCount, 0) AS backhandCount,
            COALESCE(s.middleCount, 0) AS middleCount,
            COALESCE(s.serveCount, 0) AS serveCount,
            COALESCE(s.topspinCount, 0) AS topspinCount,
            COALESCE(s.chopCount, 0) AS chopCount,
            COALESCE(s.flatCount, 0) AS flatCount,
            COALESCE(m.matchCount, 0) AS matchCount,
            weeks.activeDaysCount AS activeDaysCount,
            COALESCE(s.avgSpeedMps, 0) AS avgSpeedMps,
            COALESCE(s.maxSpeedMps, 0) AS maxSpeedMps,
            COALESCE(s.maxTopRevPerSec, 0) AS maxTopRevPerSec,
            COALESCE(s.maxBackRevPerSec, 0) AS maxBackRevPerSec,
            COALESCE(s.maxSideRevPerSec, 0) AS maxSideRevPerSec
        FROM (
            SELECT localWeek AS periodKey, COUNT(*) AS activeDaysCount
            FROM (
                SELECT localWeek, localDate FROM shot_events
                UNION
                SELECT localWeek, localDate FROM matches
            )
            GROUP BY localWeek
        ) weeks
        LEFT JOIN (
            SELECT
                localWeek,
                SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
                SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
                SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
                COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
            FROM shot_events
            GROUP BY localWeek
        ) s ON weeks.periodKey = s.localWeek
        LEFT JOIN (
            SELECT localWeek, COUNT(*) AS matchCount
            FROM matches
            GROUP BY localWeek
        ) m ON weeks.periodKey = m.localWeek
        ORDER BY weeks.periodKey DESC
        """
    )
    fun observeWeeklyStats(): Flow<List<PeriodCountStats>>

    // Streams monthly aggregated shot and match statistics ordered from newest to oldest month.
    @Query(
        """
        SELECT
            months.periodKey AS periodKey,
            COALESCE(s.totalRallyShots, 0) AS totalRallyShots,
            COALESCE(s.forehandCount, 0) AS forehandCount,
            COALESCE(s.backhandCount, 0) AS backhandCount,
            COALESCE(s.middleCount, 0) AS middleCount,
            COALESCE(s.serveCount, 0) AS serveCount,
            COALESCE(s.topspinCount, 0) AS topspinCount,
            COALESCE(s.chopCount, 0) AS chopCount,
            COALESCE(s.flatCount, 0) AS flatCount,
            COALESCE(m.matchCount, 0) AS matchCount,
            months.activeDaysCount AS activeDaysCount,
            COALESCE(s.avgSpeedMps, 0) AS avgSpeedMps,
            COALESCE(s.maxSpeedMps, 0) AS maxSpeedMps,
            COALESCE(s.maxTopRevPerSec, 0) AS maxTopRevPerSec,
            COALESCE(s.maxBackRevPerSec, 0) AS maxBackRevPerSec,
            COALESCE(s.maxSideRevPerSec, 0) AS maxSideRevPerSec
        FROM (
            SELECT localMonth AS periodKey, COUNT(*) AS activeDaysCount
            FROM (
                SELECT localMonth, localDate FROM shot_events
                UNION
                SELECT localMonth, localDate FROM matches
            )
            GROUP BY localMonth
        ) months
        LEFT JOIN (
            SELECT
                localMonth,
                SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
                SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
                SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
                COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
            FROM shot_events
            GROUP BY localMonth
        ) s ON months.periodKey = s.localMonth
        LEFT JOIN (
            SELECT localMonth, COUNT(*) AS matchCount
            FROM matches
            GROUP BY localMonth
        ) m ON months.periodKey = m.localMonth
        ORDER BY months.periodKey DESC
        """
    )
    fun observeMonthlyStats(): Flow<List<PeriodCountStats>>

    // Streams all-time aggregated shot and match statistics across all recorded days.
    @Query(
        """
        SELECT
            'ALL' AS periodKey,
            COALESCE(SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END), 0) AS totalRallyShots,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END), 0) AS forehandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END), 0) AS backhandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END), 0) AS middleCount,
            COALESCE(SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END), 0) AS serveCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END), 0) AS topspinCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END), 0) AS chopCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END), 0) AS flatCount,
            (SELECT COUNT(*) FROM matches) AS matchCount,
            (SELECT COUNT(*) FROM (SELECT localDate FROM shot_events UNION SELECT localDate FROM matches)) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
        FROM shot_events
        """
    )
    fun observeAllTimeStats(): Flow<PeriodCountStats>

    // Streams aggregated shot and match statistics for a single local calendar date.
    @Query(
        """
        SELECT
            :localDate AS periodKey,
            COALESCE(SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END), 0) AS totalRallyShots,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END), 0) AS forehandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END), 0) AS backhandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END), 0) AS middleCount,
            COALESCE(SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END), 0) AS serveCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END), 0) AS topspinCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END), 0) AS chopCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END), 0) AS flatCount,
            (SELECT COUNT(*) FROM matches WHERE localDate = :localDate) AS matchCount,
            CASE WHEN COUNT(*) > 0 OR (SELECT COUNT(*) FROM matches WHERE localDate = :localDate) > 0 THEN 1 ELSE 0 END AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
        FROM shot_events
        WHERE localDate = :localDate
        """
    )
    fun observeStatsForDate(localDate: String): Flow<PeriodCountStats>

    // Streams daily breakdown stats within a given ISO week ordered chronologically.
    @Query(
        """
        SELECT
            days.periodKey AS periodKey,
            COALESCE(s.totalRallyShots, 0) AS totalRallyShots,
            COALESCE(s.forehandCount, 0) AS forehandCount,
            COALESCE(s.backhandCount, 0) AS backhandCount,
            COALESCE(s.middleCount, 0) AS middleCount,
            COALESCE(s.serveCount, 0) AS serveCount,
            COALESCE(s.topspinCount, 0) AS topspinCount,
            COALESCE(s.chopCount, 0) AS chopCount,
            COALESCE(s.flatCount, 0) AS flatCount,
            COALESCE(m.matchCount, 0) AS matchCount,
            1 AS activeDaysCount,
            COALESCE(s.avgSpeedMps, 0) AS avgSpeedMps,
            COALESCE(s.maxSpeedMps, 0) AS maxSpeedMps,
            COALESCE(s.maxTopRevPerSec, 0) AS maxTopRevPerSec,
            COALESCE(s.maxBackRevPerSec, 0) AS maxBackRevPerSec,
            COALESCE(s.maxSideRevPerSec, 0) AS maxSideRevPerSec
        FROM (
            SELECT localDate AS periodKey FROM shot_events WHERE localWeek = :localWeek
            UNION
            SELECT localDate AS periodKey FROM matches WHERE localWeek = :localWeek
        ) days
        LEFT JOIN (
            SELECT
                localDate,
                SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
                SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
                SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
                COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
            FROM shot_events
            WHERE localWeek = :localWeek
            GROUP BY localDate
        ) s ON days.periodKey = s.localDate
        LEFT JOIN (
            SELECT localDate, COUNT(*) AS matchCount
            FROM matches
            WHERE localWeek = :localWeek
            GROUP BY localDate
        ) m ON days.periodKey = m.localDate
        ORDER BY days.periodKey ASC
        """
    )
    fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>>

    // Streams daily breakdown stats within a given calendar month ordered chronologically.
    @Query(
        """
        SELECT
            days.periodKey AS periodKey,
            COALESCE(s.totalRallyShots, 0) AS totalRallyShots,
            COALESCE(s.forehandCount, 0) AS forehandCount,
            COALESCE(s.backhandCount, 0) AS backhandCount,
            COALESCE(s.middleCount, 0) AS middleCount,
            COALESCE(s.serveCount, 0) AS serveCount,
            COALESCE(s.topspinCount, 0) AS topspinCount,
            COALESCE(s.chopCount, 0) AS chopCount,
            COALESCE(s.flatCount, 0) AS flatCount,
            COALESCE(m.matchCount, 0) AS matchCount,
            1 AS activeDaysCount,
            COALESCE(s.avgSpeedMps, 0) AS avgSpeedMps,
            COALESCE(s.maxSpeedMps, 0) AS maxSpeedMps,
            COALESCE(s.maxTopRevPerSec, 0) AS maxTopRevPerSec,
            COALESCE(s.maxBackRevPerSec, 0) AS maxBackRevPerSec,
            COALESCE(s.maxSideRevPerSec, 0) AS maxSideRevPerSec
        FROM (
            SELECT localDate AS periodKey FROM shot_events WHERE localMonth = :localMonth
            UNION
            SELECT localDate AS periodKey FROM matches WHERE localMonth = :localMonth
        ) days
        LEFT JOIN (
            SELECT
                localDate,
                SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
                SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
                SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
                SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
                SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
                COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
                COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
            FROM shot_events
            WHERE localMonth = :localMonth
            GROUP BY localDate
        ) s ON days.periodKey = s.localDate
        LEFT JOIN (
            SELECT localDate, COUNT(*) AS matchCount
            FROM matches
            WHERE localMonth = :localMonth
            GROUP BY localDate
        ) m ON days.periodKey = m.localDate
        ORDER BY days.periodKey ASC
        """
    )
    fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>>

    // Streams match-only shot winrate groupings (free practice excluded) for the requested period.
    @Query(
        """
        SELECT
            se.isServe,
            se.serveType,
            se.serveSpinTier,
            se.wing,
            se.spinType,
            se.strokeTier,
            COUNT(*) AS totalShots,
            SUM(CASE WHEN se.pointWon IS NOT NULL THEN 1 ELSE 0 END) AS decidedShots,
            SUM(CASE WHEN se.pointWon = 1 THEN 1 ELSE 0 END) AS wonShots
        FROM shot_events se
        LEFT JOIN matches m ON se.matchId = m.matchId
        WHERE se.matchId IS NOT NULL
          AND (
            :granularity = 'ALL_TIME'
            OR (:granularity = 'DAY' AND COALESCE(m.localDate, se.localDate) = :periodKey)
            OR (:granularity = 'WEEK' AND COALESCE(m.localWeek, se.localWeek) = :periodKey)
            OR (:granularity = 'MONTH' AND COALESCE(m.localMonth, se.localMonth) = :periodKey)
          )
        GROUP BY se.isServe, se.serveType, se.serveSpinTier, se.wing, se.spinType, se.strokeTier
        """
    )
    fun observeMatchShotWinRates(granularity: String, periodKey: String): Flow<List<MatchShotWinRateRow>>

    // Streams shot winrate groupings for a single multiplayer match.
    @Query(
        """
        SELECT
            isServe,
            serveType,
            serveSpinTier,
            wing,
            spinType,
            strokeTier,
            COUNT(*) AS totalShots,
            SUM(CASE WHEN pointWon IS NOT NULL THEN 1 ELSE 0 END) AS decidedShots,
            SUM(CASE WHEN pointWon = 1 THEN 1 ELSE 0 END) AS wonShots
        FROM shot_events
        WHERE matchId = :matchId
        GROUP BY isServe, serveType, serveSpinTier, wing, spinType, strokeTier
        """
    )
    fun observeMatchShotWinRatesForMatch(matchId: String): Flow<List<MatchShotWinRateRow>>

    // Streams match point serve/receive, ace, and rally-length winrate totals for the requested period.
    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 1 THEN 1 ELSE 0 END), 0) AS serveTotalPoints,
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 1 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS serveWonPoints,
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 1 AND mp.totalShotCount = 1 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS serveAceCount,
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 0 THEN 1 ELSE 0 END), 0) AS receiveTotalPoints,
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 0 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS receiveWonPoints,
            COALESCE(SUM(CASE WHEN mp.isLocalServe = 0 AND mp.totalShotCount = 1 AND mp.localWon = 0 THEN 1 ELSE 0 END), 0) AS receiveAceCount,
            COALESCE(SUM(CASE WHEN mp.totalShotCount <= 3 THEN 1 ELSE 0 END), 0) AS within3Total,
            COALESCE(SUM(CASE WHEN mp.totalShotCount <= 3 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS within3Won,
            COALESCE(SUM(CASE WHEN mp.totalShotCount <= 5 THEN 1 ELSE 0 END), 0) AS within5Total,
            COALESCE(SUM(CASE WHEN mp.totalShotCount <= 5 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS within5Won,
            COALESCE(SUM(CASE WHEN mp.totalShotCount BETWEEN 5 AND 9 THEN 1 ELSE 0 END), 0) AS fiveToNineTotal,
            COALESCE(SUM(CASE WHEN mp.totalShotCount BETWEEN 5 AND 9 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS fiveToNineWon,
            COALESCE(SUM(CASE WHEN mp.totalShotCount >= 10 THEN 1 ELSE 0 END), 0) AS tenPlusTotal,
            COALESCE(SUM(CASE WHEN mp.totalShotCount >= 10 AND mp.localWon = 1 THEN 1 ELSE 0 END), 0) AS tenPlusWon
        FROM match_points mp
        LEFT JOIN matches m ON mp.matchId = m.matchId
        WHERE (
            :granularity = 'ALL_TIME'
            OR (:granularity = 'DAY' AND COALESCE(m.localDate, mp.localDate) = :periodKey)
            OR (:granularity = 'WEEK' AND COALESCE(m.localWeek, mp.localWeek) = :periodKey)
            OR (:granularity = 'MONTH' AND COALESCE(m.localMonth, mp.localMonth) = :periodKey)
          )
        """
    )
    fun observeMatchPointSummary(granularity: String, periodKey: String): Flow<MatchPointSummaryRow?>

    // Streams match point serve/receive, ace, and rally-length winrate totals for a single multiplayer match.
    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN isLocalServe = 1 THEN 1 ELSE 0 END), 0) AS serveTotalPoints,
            COALESCE(SUM(CASE WHEN isLocalServe = 1 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS serveWonPoints,
            COALESCE(SUM(CASE WHEN isLocalServe = 1 AND totalShotCount = 1 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS serveAceCount,
            COALESCE(SUM(CASE WHEN isLocalServe = 0 THEN 1 ELSE 0 END), 0) AS receiveTotalPoints,
            COALESCE(SUM(CASE WHEN isLocalServe = 0 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS receiveWonPoints,
            COALESCE(SUM(CASE WHEN isLocalServe = 0 AND totalShotCount = 1 AND localWon = 0 THEN 1 ELSE 0 END), 0) AS receiveAceCount,
            COALESCE(SUM(CASE WHEN totalShotCount <= 3 THEN 1 ELSE 0 END), 0) AS within3Total,
            COALESCE(SUM(CASE WHEN totalShotCount <= 3 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS within3Won,
            COALESCE(SUM(CASE WHEN totalShotCount <= 5 THEN 1 ELSE 0 END), 0) AS within5Total,
            COALESCE(SUM(CASE WHEN totalShotCount <= 5 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS within5Won,
            COALESCE(SUM(CASE WHEN totalShotCount BETWEEN 5 AND 9 THEN 1 ELSE 0 END), 0) AS fiveToNineTotal,
            COALESCE(SUM(CASE WHEN totalShotCount BETWEEN 5 AND 9 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS fiveToNineWon,
            COALESCE(SUM(CASE WHEN totalShotCount >= 10 THEN 1 ELSE 0 END), 0) AS tenPlusTotal,
            COALESCE(SUM(CASE WHEN totalShotCount >= 10 AND localWon = 1 THEN 1 ELSE 0 END), 0) AS tenPlusWon
        FROM match_points
        WHERE matchId = :matchId
        """
    )
    fun observeMatchPointSummaryForMatch(matchId: String): Flow<MatchPointSummaryRow?>

    // --- Day Activity (Free Practice + Matches) ---
    // Streams aggregated free-hit practice shot statistics (matchId IS NULL) for a given day.
    @Query(
        """
        SELECT
            :localDate AS localDate,
            COALESCE(SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END), 0) AS totalRallyShots,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END), 0) AS forehandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END), 0) AS backhandCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END), 0) AS middleCount,
            COALESCE(SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END), 0) AS serveCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END), 0) AS topspinCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END), 0) AS chopCount,
            COALESCE(SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END), 0) AS flatCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec > 0 THEN topRevPerSec END), 0) AS maxTopRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 AND topRevPerSec < 0 THEN -topRevPerSec END), 0) AS maxBackRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN ABS(sideRevPerSec) END), 0) AS maxSideRevPerSec
        FROM shot_events
        WHERE localDate = :localDate AND matchId IS NULL
        """
    )
    fun observeFreePracticeSummaryForDate(localDate: String): Flow<FreePracticeSummaryRow>

    // Streams match summaries and shot metrics belonging to a specific local calendar date.
    @Query(
        """
        SELECT
            m.matchId,
            m.localDate,
            m.opponentName,
            m.opponentElo,
            m.isRanked,
            m.isWinner,
            m.roundScoresJson,
            m.startedAtMs,
            m.endedAtMs,
            COALESCE(SUM(CASE WHEN se.isServe = 0 THEN 1 ELSE 0 END), 0) AS totalRallyShots,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'FOREHAND' THEN 1 ELSE 0 END), 0) AS forehandCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'BACKHAND' THEN 1 ELSE 0 END), 0) AS backhandCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'MIDDLE' THEN 1 ELSE 0 END), 0) AS middleCount,
            COALESCE(SUM(CASE WHEN se.isServe = 1 THEN 1 ELSE 0 END), 0) AS serveCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'TOPSPIN' THEN 1 ELSE 0 END), 0) AS topspinCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'CHOP' THEN 1 ELSE 0 END), 0) AS chopCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'FLAT' THEN 1 ELSE 0 END), 0) AS flatCount,
            COALESCE(AVG(CASE WHEN se.isServe = 0 THEN se.speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN se.isServe = 0 THEN se.speedMps END), 0) AS maxSpeedMps,
            COALESCE(MAX(CASE WHEN se.isServe = 0 AND se.topRevPerSec > 0 THEN se.topRevPerSec END), 0) AS maxTopRevPerSec,
            COALESCE(MAX(CASE WHEN se.isServe = 0 AND se.topRevPerSec < 0 THEN -se.topRevPerSec END), 0) AS maxBackRevPerSec,
            COALESCE(MAX(CASE WHEN se.isServe = 0 THEN ABS(se.sideRevPerSec) END), 0) AS maxSideRevPerSec
        FROM matches m
        LEFT JOIN shot_events se ON m.matchId = se.matchId
        WHERE m.localDate = :localDate
        GROUP BY m.matchId
        ORDER BY m.startedAtMs DESC
        """
    )
    fun observeMatchSummariesForDate(localDate: String): Flow<List<MatchSummaryRow>>

    // Streams the most recent shot events up to the specified row limit.
    @Query("SELECT * FROM shot_events ORDER BY timestampMs DESC, elapsedMs DESC LIMIT :limit")
    fun observeRecentShots(limit: Int): Flow<List<ShotEventEntity>>

    // Deletes all stored shot event rows.
    @Query("DELETE FROM shot_events")
    suspend fun deleteAllShots()

    // Deletes all stored match point rows.
    @Query("DELETE FROM match_points")
    suspend fun deleteAllPoints()

    // Deletes all stored match rows.
    @Query("DELETE FROM matches")
    suspend fun deleteAllMatches()

    // Deletes all ingested file watermark rows.
    @Query("DELETE FROM ingested_files")
    suspend fun deleteAllWatermarks()

    // Atomically wipes all shots, points, matches, and file watermarks from the database.
    @Transaction
    suspend fun clearAllData() {
        deleteAllShots()
        deleteAllPoints()
        deleteAllMatches()
        deleteAllWatermarks()
    }
}
