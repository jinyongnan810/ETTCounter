package com.ettcounter.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Room entity tracking ingestion byte offsets and parser watermarks for each log file.
@Entity(tableName = "ingested_files")
data class IngestedFileEntity(
    // Log file name serving as the unique primary key.
    @PrimaryKey val fileName: String,
    // Session start timestamp parsed from the file name in epoch milliseconds.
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
    val updatedAtMs: Long
)

// Room entity representing a single play session corresponding to one log file.
@Entity(
    tableName = "play_sessions",
    indices = [
        Index("startedAtMs"),
        Index("localDate"),
        Index("localWeek"),
        Index("localMonth")
    ]
)
data class PlaySessionEntity(
    // Unique session identifier matching the source log file name.
    @PrimaryKey val sessionId: String,
    // Name of the ETT log file for this session.
    val fileName: String,
    // Eleven Table Tennis application version string parsed from the log header.
    val appVersion: String?,
    // Session start timestamp in epoch milliseconds.
    val startedAtMs: Long,
    // Timestamp in epoch milliseconds of the last observed event in the session.
    val endedAtMs: Long,
    // Local calendar date bucket (yyyy-MM-dd) for the session start.
    val localDate: String,
    // Local ISO week bucket (yyyy-Www) for the session start.
    val localWeek: String,
    // Local calendar month bucket (yyyy-MM) for the session start.
    val localMonth: String,
    // Local player's username parsed from server authentication JSON.
    val localPlayerName: String?,
    // Local player's account ID parsed from server authentication JSON.
    val localPlayerId: String?,
    // Dominant hand name used for shot classification in this session.
    val dominantHand: String,
    // Longest consecutive rally streak reached during this session.
    val bestRallyStreak: Int = 0
)

// Room entity representing a multiplayer match within a play session.
@Entity(
    tableName = "matches",
    foreignKeys = [
        ForeignKey(
            entity = PlaySessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("sessionId"),
        Index("startedAtMs"),
        Index("opponentName")
    ]
)
data class MatchEntity(
    // Unique match ID supplied by the ETT server payload.
    @PrimaryKey val matchId: String,
    // Foreign key referencing the parent PlaySessionEntity.
    val sessionId: String,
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
    foreignKeys = [
        ForeignKey(
            entity = PlaySessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("sessionId"),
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
    // Foreign key referencing the parent PlaySessionEntity.
    val sessionId: String,
    // ID of the active multiplayer match when the shot occurred, or null in solo play.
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
