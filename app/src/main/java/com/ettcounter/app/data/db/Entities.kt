package com.ettcounter.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Room entity tracking ingestion byte offsets and parser watermarks for each log file.
@Entity(tableName = "ingested_files")
data class IngestedFileEntity(
    // Log file name serving as the unique primary key.
    @PrimaryKey val fileName: String,
    // File start timestamp parsed from the file name in epoch milliseconds.
    val fileStartTimeMs: Long,
    // Total byte offset consumed so far from the log file.
    val lastByteOffset: Long,
    // Wall-clock timestamp in milliseconds of the last processed log line.
    val lastWallTimeMs: Long,
    // In-game elapsed milliseconds of the last processed log line.
    val lastElapsedMs: Long,
    // Frame index of the last processed log line.
    val lastFrame: Long,
    // Last detected dominant hand name recorded while reading this file.
    val lastPaddleHand: String?,
    // Last detected table side name recorded while reading this file.
    val lastTableSide: String?,
    // True once the file is no longer active or its closing log line was seen.
    val isFinalized: Boolean,
    // Epoch millisecond timestamp when this watermark record was last saved.
    val updatedAtMs: Long,
    // Last local player account ID observed while reading this or earlier files.
    val lastLocalPlayerId: String? = null,
    // Last local player username observed while reading this or earlier files.
    val lastLocalPlayerName: String? = null,
    // Active multiplayer match ID at the end of this log file batch, if any.
    val activeMatchId: String? = null,
    // Active multiplayer opponent display name at the end of this batch, if any.
    val activeOpponent: String? = null,
    // Active multiplayer opponent ELO string at the end of this batch, if known.
    val activeOpponentElo: String? = null
)

// Room entity representing a multiplayer match grouped directly by calendar day/week/month.
@Entity(
    tableName = "matches",
    indices = [
        Index("localDate"),
        Index("localWeek"),
        Index("localMonth"),
        Index("startedAtMs"),
        Index("opponentName")
    ]
)
data class MatchEntity(
    // Unique match ID supplied by the ETT server payload.
    @PrimaryKey val matchId: String,
    // Local calendar date bucket (yyyy-MM-dd) when the match started.
    val localDate: String,
    // Local ISO week bucket (yyyy-Www) when the match started.
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM) when the match started.
    val localMonth: String,
    // Opponent's display name for this match.
    val opponentName: String,
    // Opponent's ELO rating string at match time, if provided.
    val opponentElo: String?,
    // Whether the match was a ranked game.
    val isRanked: Boolean,
    // True if the local player won, false if lost, or null if unfinished.
    val isWinner: Boolean?,
    // Raw JSON array string of round scores from the server payload.
    val roundScoresJson: String?,
    // Match start timestamp in epoch milliseconds.
    val startedAtMs: Long,
    // Match end or latest update timestamp in epoch milliseconds.
    val endedAtMs: Long
)

// Room entity storing an individual classified local player shot event.
@Entity(
    tableName = "shot_events",
    indices = [
        Index("matchId"),
        Index("timestampMs"),
        Index("localDate"),
        Index("localWeek"),
        Index("localMonth")
    ]
)
data class ShotEventEntity(
    // Deterministic SHA-1 hash identifying this shot event for deduplication.
    @PrimaryKey val hitId: String,
    // ID of the active multiplayer match when the shot occurred, or null during free-hit practice.
    val matchId: String?,
    // Wall-clock timestamp of the shot in epoch milliseconds.
    val timestampMs: Long,
    // Local calendar date bucket (yyyy-MM-dd) when the shot occurred.
    val localDate: String,
    // Local ISO week bucket (yyyy-Www) when the shot occurred.
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM) when the shot occurred.
    val localMonth: String,
    // In-game elapsed time in milliseconds at shot contact.
    val elapsedMs: Long,
    // In-game simulation frame number at shot contact.
    val frame: Long,
    // Classified wing name (FOREHAND, BACKHAND, or MIDDLE).
    val wing: String,
    // True if this shot was a serve, false for rally shots.
    val isServe: Boolean,
    // Spin-based ServeType enum name when isServe is true, or null for rally shots.
    val serveType: String? = null,
    // Per-axis ServeSpinTier enum name when isServe is true, or null for rally shots.
    val serveSpinTier: String? = null,
    // Classified spin type name (TOPSPIN, CHOP, or FLAT).
    val spinType: String,
    // Classified stroke tier enum name.
    val strokeTier: String,
    // Post-contact ball speed in meters per second.
    val speedMps: Float,
    // Signed topspin/backspin rate in revolutions per second.
    val topRevPerSec: Float,
    // Signed sidespin rate in revolutions per second.
    val sideRevPerSec: Float,
    // Total ball spin magnitude in revolutions per second.
    val totalRevPerSec: Float,
    // Lateral contact position on the table in meters.
    val contactX: Float,
    // Vertical contact height above the floor in meters.
    val contactY: Float,
    // Depth contact position along the table in meters.
    val contactZ: Float,
    // Point outcome tag if this shot ended the point, or null otherwise.
    val pointOutcome: String? = null,
    // Whether the local player won the rally point containing this shot, or null if undecided.
    val pointWon: Boolean? = null
)

// Room entity storing a single decided multiplayer point to track true serve and receive point win rates.
@Entity(
    tableName = "match_points",
    indices = [
        Index("matchId"),
        Index("timestampMs"),
        Index("localDate"),
        Index("localWeek"),
        Index("localMonth")
    ]
)
data class MatchPointEntity(
    // Deterministic SHA-1 hash identifying this point for deduplication.
    @PrimaryKey val pointId: String,
    // ID of the multiplayer match in which the point was played.
    val matchId: String,
    // Wall-clock timestamp when the point ended in epoch milliseconds.
    val timestampMs: Long,
    // Local calendar date bucket (yyyy-MM-dd) when the point ended.
    val localDate: String,
    // Local ISO week bucket (yyyy-Www) when the point ended.
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM) when the point ended.
    val localMonth: String,
    // In-game elapsed time in milliseconds when the point ended.
    val elapsedMs: Long,
    // In-game simulation frame number when the point ended.
    val frame: Long,
    // True when the local player served this point; false when receiving the opponent's serve.
    val isLocalServe: Boolean,
    // True if the local player won the point, false if lost.
    val localWon: Boolean,
    // Point-ending GameLogic response tag (with PongGameResponse_ prefix stripped).
    val endOutcome: String,
    // Number of local shots struck during this point (0 for untouched aces or opponent serve faults).
    val localHitCount: Int,
    // Total shots struck by both players during this point (1 for untouched serve/receive aces and serve faults).
    val totalShotCount: Int = localHitCount
)
