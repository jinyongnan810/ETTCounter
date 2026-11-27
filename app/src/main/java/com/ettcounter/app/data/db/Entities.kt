package com.ettcounter.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "ingested_files")
data class IngestedFileEntity(
    @PrimaryKey val fileName: String,
    val fileStartTimeMs: Long,
    val lastByteOffset: Long,
    val lastWallTimeMs: Long,
    val lastElapsedMs: Long,
    val lastFrame: Long,
    val lastPaddleHand: String?,
    val lastTableSide: String?,
    val isFinalized: Boolean,
    val updatedAtMs: Long
)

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
    @PrimaryKey val sessionId: String,
    val fileName: String,
    val appVersion: String?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val localDate: String,
    val localWeek: String,
    val localMonth: String,
    val localPlayerName: String?,
    val localPlayerId: String?,
    val dominantHand: String,
    val bestRallyStreak: Int = 0
)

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
    @PrimaryKey val matchId: String,
    val sessionId: String,
    val opponentName: String,
    val opponentElo: String?,
    val isRanked: Boolean,
    val isWinner: Boolean?,
    val roundScoresJson: String?,
    val startedAtMs: Long,
    val endedAtMs: Long
)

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
    @PrimaryKey val hitId: String,
    val sessionId: String,
    val matchId: String?,
    val timestampMs: Long,
    val localDate: String,
    val localWeek: String,
    val localMonth: String,
    val elapsedMs: Long,
    val frame: Long,
    val wing: String,
    val isServe: Boolean,
    val spinType: String,
    val strokeTier: String,
    val speedMps: Float,
    val topRevPerSec: Float,
    val sideRevPerSec: Float,
    val totalRevPerSec: Float,
    val contactX: Float,
    val contactY: Float,
    val contactZ: Float,
    val pointOutcome: String? = null
)
