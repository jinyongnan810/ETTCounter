package com.ettcounter.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface EttCounterDao {

    // --- Watermarks ---
    @Query("SELECT * FROM ingested_files WHERE fileName = :fileName LIMIT 1")
    suspend fun getIngestedFile(fileName: String): IngestedFileEntity?

    @Query("SELECT * FROM ingested_files ORDER BY fileStartTimeMs ASC")
    suspend fun getAllIngestedFiles(): List<IngestedFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIngestedFile(entity: IngestedFileEntity)

    // --- Sessions / Matches / Shots ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: PlaySessionEntity)

    @Query("SELECT * FROM play_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): PlaySessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatches(matches: List<MatchEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShotsIgnoreDuplicates(shots: List<ShotEventEntity>): List<Long>

    @Query(
        """
        UPDATE shot_events
        SET pointOutcome = :outcome
        WHERE hitId = :hitId AND pointOutcome IS NULL
        """
    )
    suspend fun updateShotOutcome(hitId: String, outcome: String)

    @Transaction
    suspend fun commitParsedBatch(
        session: PlaySessionEntity,
        matches: List<MatchEntity>,
        shots: List<ShotEventEntity>,
        watermark: IngestedFileEntity,
        lastShotOutcomeUpdate: Pair<String, String>?
    ): Int {
        upsertSession(session)
        if (matches.isNotEmpty()) {
            upsertMatches(matches)
        }
        val insertedCount = if (shots.isNotEmpty()) {
            insertShotsIgnoreDuplicates(shots).count { it != -1L }
        } else {
            0
        }
        if (lastShotOutcomeUpdate != null) {
            updateShotOutcome(lastShotOutcomeUpdate.first, lastShotOutcomeUpdate.second)
        }
        upsertIngestedFile(watermark)
        return insertedCount
    }

    // --- Period Aggregations (Day / Week / Month / All-Time) ---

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

    // --- Sessions & Matches ---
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

    @Query("SELECT * FROM shot_events ORDER BY timestampMs DESC, elapsedMs DESC LIMIT :limit")
    fun observeRecentShots(limit: Int): Flow<List<ShotEventEntity>>

    @Query("DELETE FROM shot_events")
    suspend fun deleteAllShots()

    @Query("DELETE FROM matches")
    suspend fun deleteAllMatches()

    @Query("DELETE FROM play_sessions")
    suspend fun deleteAllSessions()

    @Query("DELETE FROM ingested_files")
    suspend fun deleteAllWatermarks()

    @Transaction
    suspend fun clearAllData() {
        deleteAllShots()
        deleteAllMatches()
        deleteAllSessions()
        deleteAllWatermarks()
    }
}
