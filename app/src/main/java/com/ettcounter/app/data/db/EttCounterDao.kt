package com.ettcounter.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

// Room DAO providing queries and transactional mutations for logs, sessions, matches, and shots.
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
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIngestedFile(entity: IngestedFileEntity)

    // --- Sessions / Matches / Shots ---
    // Inserts or replaces a play session summary record.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: PlaySessionEntity)

    // Fetches a single play session by its session ID, or null if absent.
    @Query("SELECT * FROM play_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): PlaySessionEntity?

    // Fetches the most recent session with a known local player identity, if any.
    @Query("SELECT * FROM play_sessions WHERE localPlayerId IS NOT NULL OR localPlayerName IS NOT NULL ORDER BY startedAtMs DESC LIMIT 1")
    suspend fun getLatestSessionWithLocalPlayer(): PlaySessionEntity?

    // Fetches a single match by ID so incremental updates can preserve its original start timestamp.
    @Query("SELECT * FROM matches WHERE matchId = :matchId LIMIT 1")
    suspend fun getMatch(matchId: String): MatchEntity?

    // Inserts or updates a batch of multiplayer match records.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatches(matches: List<MatchEntity>)

    // Inserts shot events while ignoring duplicate hitIds already stored.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShotsIgnoreDuplicates(shots: List<ShotEventEntity>): List<Long>

    // Inserts or replaces shot events so re-ingesting logs updates corrected classification fields.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShots(shots: List<ShotEventEntity>): List<Long>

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

    // Atomically persists a parsed batch of session, matches, shots, outcome, and watermark.
    @Transaction
    suspend fun commitParsedBatch(
        session: PlaySessionEntity,
        matches: List<MatchEntity>,
        shots: List<ShotEventEntity>,
        watermark: IngestedFileEntity,
        lastShotOutcomeUpdate: Pair<String, String>?,
        pointWonUpdates: List<Pair<String, Boolean>> = emptyList(),
        replaceExistingShots: Boolean = false
    ): Int {
        upsertSession(session)
        if (matches.isNotEmpty()) {
            val resolvedMatches = matches.map { match ->
                val existing = getMatch(match.matchId)
                if (existing != null) {
                    match.copy(startedAtMs = minOf(existing.startedAtMs, match.startedAtMs))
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
        upsertIngestedFile(watermark)
        return insertedCount
    }

    // --- Period Aggregations (Day / Week / Month / All-Time) ---

    // Streams daily aggregated shot statistics ordered from newest to oldest day.
    @Query(
        """
        SELECT
            localDate AS periodKey,
            SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
            SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
            SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        GROUP BY localDate
        ORDER BY localDate DESC
        """
    )
    fun observeDailyStats(): Flow<List<PeriodCountStats>>

    // Streams ISO-weekly aggregated shot statistics ordered from newest to oldest week.
    @Query(
        """
        SELECT
            localWeek AS periodKey,
            SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
            SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
            SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        GROUP BY localWeek
        ORDER BY localWeek DESC
        """
    )
    fun observeWeeklyStats(): Flow<List<PeriodCountStats>>

    // Streams monthly aggregated shot statistics ordered from newest to oldest month.
    @Query(
        """
        SELECT
            localMonth AS periodKey,
            SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
            SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
            SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        GROUP BY localMonth
        ORDER BY localMonth DESC
        """
    )
    fun observeMonthlyStats(): Flow<List<PeriodCountStats>>

    // Streams all-time aggregated shot statistics across all recorded sessions.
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
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        """
    )
    fun observeAllTimeStats(): Flow<PeriodCountStats>

    // Streams aggregated shot statistics for a single local calendar date.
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
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        WHERE localDate = :localDate
        """
    )
    fun observeStatsForDate(localDate: String): Flow<PeriodCountStats>

    // Streams daily breakdown stats within a given ISO week ordered chronologically.
    @Query(
        """
        SELECT
            localDate AS periodKey,
            SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
            SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
            SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        WHERE localWeek = :localWeek
        GROUP BY localDate
        ORDER BY localDate ASC
        """
    )
    fun observeDailyBreakdownInWeek(localWeek: String): Flow<List<PeriodCountStats>>

    // Streams daily breakdown stats within a given calendar month ordered chronologically.
    @Query(
        """
        SELECT
            localDate AS periodKey,
            SUM(CASE WHEN isServe = 0 THEN 1 ELSE 0 END) AS totalRallyShots,
            SUM(CASE WHEN isServe = 0 AND wing = 'FOREHAND' THEN 1 ELSE 0 END) AS forehandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'BACKHAND' THEN 1 ELSE 0 END) AS backhandCount,
            SUM(CASE WHEN isServe = 0 AND wing = 'MIDDLE' THEN 1 ELSE 0 END) AS middleCount,
            SUM(CASE WHEN isServe = 1 THEN 1 ELSE 0 END) AS serveCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'TOPSPIN' THEN 1 ELSE 0 END) AS topspinCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'CHOP' THEN 1 ELSE 0 END) AS chopCount,
            SUM(CASE WHEN isServe = 0 AND spinType = 'FLAT' THEN 1 ELSE 0 END) AS flatCount,
            COUNT(DISTINCT sessionId) AS sessionCount,
            COUNT(DISTINCT matchId) AS matchCount,
            COUNT(DISTINCT localDate) AS activeDaysCount,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN speedMps END), 0) AS maxSpeedMps,
            COALESCE(AVG(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS avgTotalRevPerSec,
            COALESCE(MAX(CASE WHEN isServe = 0 THEN totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM shot_events
        WHERE localMonth = :localMonth
        GROUP BY localDate
        ORDER BY localDate ASC
        """
    )
    fun observeDailyBreakdownInMonth(localMonth: String): Flow<List<PeriodCountStats>>

    // Streams match-only shot winrate groupings (free practice excluded) for the requested period.
    @Query(
        """
        SELECT
            isServe,
            wing,
            spinType,
            strokeTier,
            COUNT(*) AS totalShots,
            SUM(CASE WHEN pointWon IS NOT NULL THEN 1 ELSE 0 END) AS decidedShots,
            SUM(CASE WHEN pointWon = 1 THEN 1 ELSE 0 END) AS wonShots
        FROM shot_events
        WHERE matchId IS NOT NULL
          AND (
            :granularity = 'ALL_TIME'
            OR (:granularity = 'DAY' AND localDate = :periodKey)
            OR (:granularity = 'WEEK' AND localWeek = :periodKey)
            OR (:granularity = 'MONTH' AND localMonth = :periodKey)
          )
        GROUP BY isServe, wing, spinType, strokeTier
        """
    )
    fun observeMatchShotWinRates(granularity: String, periodKey: String): Flow<List<MatchShotWinRateRow>>

    // --- Sessions & Matches ---
    // Streams all play sessions with their aggregated shot counts and speed/spin peaks.
    @Query(
        """
        SELECT
            ps.sessionId,
            ps.fileName,
            ps.startedAtMs,
            ps.endedAtMs,
            ps.localDate,
            ps.localWeek,
            ps.localMonth,
            ps.localPlayerName,
            ps.dominantHand,
            ps.bestRallyStreak,
            COALESCE(SUM(CASE WHEN se.isServe = 0 THEN 1 ELSE 0 END), 0) AS totalRallyShots,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'FOREHAND' THEN 1 ELSE 0 END), 0) AS forehandCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'BACKHAND' THEN 1 ELSE 0 END), 0) AS backhandCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.wing = 'MIDDLE' THEN 1 ELSE 0 END), 0) AS middleCount,
            COALESCE(SUM(CASE WHEN se.isServe = 1 THEN 1 ELSE 0 END), 0) AS serveCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'TOPSPIN' THEN 1 ELSE 0 END), 0) AS topspinCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'CHOP' THEN 1 ELSE 0 END), 0) AS chopCount,
            COALESCE(SUM(CASE WHEN se.isServe = 0 AND se.spinType = 'FLAT' THEN 1 ELSE 0 END), 0) AS flatCount,
            COUNT(DISTINCT se.matchId) AS matchCount,
            COALESCE(AVG(CASE WHEN se.isServe = 0 THEN se.speedMps END), 0) AS avgSpeedMps,
            COALESCE(MAX(CASE WHEN se.isServe = 0 THEN se.speedMps END), 0) AS maxSpeedMps,
            COALESCE(MAX(CASE WHEN se.isServe = 0 THEN se.totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM play_sessions ps
        LEFT JOIN shot_events se ON ps.sessionId = se.sessionId
        GROUP BY ps.sessionId
        ORDER BY ps.startedAtMs DESC
        """
    )
    fun observeAllSessionSummaries(): Flow<List<SessionSummaryRow>>

    // Streams match summaries and shot metrics belonging to a specific play session.
    @Query(
        """
        SELECT
            m.matchId,
            m.sessionId,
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
            COALESCE(MAX(CASE WHEN se.isServe = 0 THEN se.totalRevPerSec END), 0) AS maxTotalRevPerSec
        FROM matches m
        LEFT JOIN shot_events se ON m.matchId = se.matchId
        WHERE m.sessionId = :sessionId
        GROUP BY m.matchId
        ORDER BY m.startedAtMs DESC
        """
    )
    fun observeMatchSummariesForSession(sessionId: String): Flow<List<MatchSummaryRow>>

    // Streams the most recent shot events up to the specified row limit.
    @Query("SELECT * FROM shot_events ORDER BY timestampMs DESC, elapsedMs DESC LIMIT :limit")
    fun observeRecentShots(limit: Int): Flow<List<ShotEventEntity>>

    // Deletes all stored shot event rows.
    @Query("DELETE FROM shot_events")
    suspend fun deleteAllShots()

    // Deletes all stored match rows.
    @Query("DELETE FROM matches")
    suspend fun deleteAllMatches()

    // Deletes all stored play session rows.
    @Query("DELETE FROM play_sessions")
    suspend fun deleteAllSessions()

    // Deletes all ingested file watermark rows.
    @Query("DELETE FROM ingested_files")
    suspend fun deleteAllWatermarks()

    // Atomically wipes all shots, matches, sessions, and file watermarks from the database.
    @Transaction
    suspend fun clearAllData() {
        deleteAllShots()
        deleteAllMatches()
        deleteAllSessions()
        deleteAllWatermarks()
    }
}
