# ETTCounter Database Schema

ETTCounter persists parsed **Eleven Table Tennis** log data in a local SQLite database managed by AndroidX Room.

- **Database file:** `ettcounter.db`
- **Room database class:** [`EttCounterDatabase`](app/src/main/java/com/ettcounter/app/data/db/EttCounterDatabase.kt)
- **Entities:** [`Entities.kt`](app/src/main/java/com/ettcounter/app/data/db/Entities.kt)
- **DAO / Queries:** [`EttCounterDao.kt`](app/src/main/java/com/ettcounter/app/data/db/EttCounterDao.kt)
- **Exported Room schema:** [`3.json`](app/schemas/com.ettcounter.app.data.db.EttCounterDatabase/3.json)
- **Current schema version:** `3` (identity hash `e17374d8febd78341bfc6bc62794ce67`)

---

## Entity-Relationship Diagram

Solid lines represent enforced SQLite foreign keys; dashed lines represent logical/indexed associations without a database-level `FOREIGN KEY` constraint.

```mermaid
erDiagram
    ingested_files {
        TEXT fileName PK
        INTEGER fileStartTimeMs
        INTEGER lastByteOffset
        INTEGER lastWallTimeMs
        INTEGER lastElapsedMs
        INTEGER lastFrame
        TEXT lastPaddleHand "nullable"
        TEXT lastTableSide "nullable"
        INTEGER isFinalized "boolean (0/1)"
        INTEGER updatedAtMs
    }

    play_sessions {
        TEXT sessionId PK
        TEXT fileName
        TEXT appVersion "nullable"
        INTEGER startedAtMs
        INTEGER endedAtMs
        TEXT localDate
        TEXT localWeek
        TEXT localMonth
        TEXT localPlayerName "nullable"
        TEXT localPlayerId "nullable"
        TEXT dominantHand
        INTEGER bestRallyStreak
    }

    matches {
        TEXT matchId PK
        TEXT sessionId FK
        TEXT opponentName
        TEXT opponentElo "nullable"
        INTEGER isRanked "boolean (0/1)"
        INTEGER isWinner "nullable boolean"
        TEXT roundScoresJson "nullable JSON"
        INTEGER startedAtMs
        INTEGER endedAtMs
    }

    shot_events {
        TEXT hitId PK
        TEXT sessionId FK
        TEXT matchId "nullable; indexed"
        INTEGER timestampMs
        TEXT localDate
        TEXT localWeek
        TEXT localMonth
        INTEGER elapsedMs
        INTEGER frame
        TEXT wing
        INTEGER isServe "boolean (0/1)"
        TEXT spinType
        TEXT strokeTier
        REAL speedMps
        REAL topRevPerSec
        REAL sideRevPerSec
        REAL totalRevPerSec
        REAL contactX
        REAL contactY
        REAL contactZ
        TEXT pointOutcome "nullable"
    }

    ingested_files ||..|| play_sessions : "1:1 via fileName / sessionId (logical)"
    play_sessions ||--o{ matches : "sessionId (ON DELETE CASCADE)"
    play_sessions ||--o{ shot_events : "sessionId (ON DELETE CASCADE)"
    matches |o..o{ shot_events : "matchId (nullable; logical)"
```

---

## Relationship Summary

- **Log Ingestion Watermark ↔ Session (`1:1`, logical):** `HttpLogSyncManager` uses `remoteFile.fileName` as both `ingested_files.fileName` and `play_sessions.sessionId` (and `play_sessions.fileName`).
- **Session → Matches (`1:N`, enforced FK):** `matches.sessionId` references `play_sessions.sessionId` with `ON DELETE CASCADE`.
- **Session → Shot Events (`1:N`, enforced FK):** `shot_events.sessionId` references `play_sessions.sessionId` with `ON DELETE CASCADE`.
- **Match → Shot Events (`0..1:N`, logical):** `shot_events.matchId` stores the active `matches.matchId` during multiplayer matches and is `NULL` during solo/free play. It is indexed for fast match summary joins (`EttCounterDao.observeMatchSummariesForSession`), without a SQLite foreign key constraint.

---

## Tables

### 1. `ingested_files` (`IngestedFileEntity`)

Tracks incremental byte offsets and parser watermarks for each Eleven Table Tennis log file so live tailing and backfills can resume without reprocessing or duplicating shots.

- **Primary Key:** `fileName`
- **Foreign Keys:** None
- **Indexes:** None

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `fileName` | `TEXT` | `String` | `NOT NULL` | **PK.** Log file name. |
| `fileStartTimeMs` | `INTEGER` | `Long` | `NOT NULL` | Session start timestamp parsed from the file name (epoch ms). |
| `lastByteOffset` | `INTEGER` | `Long` | `NOT NULL` | Total bytes consumed so far from the log file. |
| `lastWallTimeMs` | `INTEGER` | `Long` | `NOT NULL` | Wall-clock timestamp of the last processed log line (epoch ms). |
| `lastElapsedMs` | `INTEGER` | `Long` | `NOT NULL` | In-game elapsed time of the last processed log line (ms). |
| `lastFrame` | `INTEGER` | `Long` | `NOT NULL` | Simulation frame index of the last processed log line. |
| `lastPaddleHand` | `TEXT` | `String?` | `NULL` | Last detected `DominantHand` (`RIGHT`, `LEFT`). |
| `lastTableSide` | `TEXT` | `String?` | `NULL` | Last detected `TableSide` (`SIDE_A`, `SIDE_B`, `SPECTATOR`). |
| `isFinalized` | `INTEGER` | `Boolean` | `NOT NULL` | `1` once the file is inactive or `[Info]Closed file at` was observed; `0` otherwise. |
| `updatedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Timestamp when this watermark row was last persisted (epoch ms). |

---

### 2. `play_sessions` (`PlaySessionEntity`)

Represents a single Eleven Table Tennis play session corresponding to one log file.

- **Primary Key:** `sessionId`
- **Foreign Keys:** None
- **Indexes:**
  - `index_play_sessions_startedAtMs` (`startedAtMs`)
  - `index_play_sessions_localDate` (`localDate`)
  - `index_play_sessions_localWeek` (`localWeek`)
  - `index_play_sessions_localMonth` (`localMonth`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `sessionId` | `TEXT` | `String` | `NOT NULL` | **PK.** Unique session identifier (matches the source log `fileName`). |
| `fileName` | `TEXT` | `String` | `NOT NULL` | Source Eleven Table Tennis log file name. |
| `appVersion` | `TEXT` | `String?` | `NULL` | Eleven Table Tennis version string parsed from the log header. |
| `startedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Session start timestamp (epoch ms). |
| `endedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Timestamp of the last observed event in the session (epoch ms). |
| `localDate` | `TEXT` | `String` | `NOT NULL` | Local calendar date bucket for session start (`yyyy-MM-dd`). |
| `localWeek` | `TEXT` | `String` | `NOT NULL` | Local ISO-8601 week bucket for session start (`yyyy-Www`). |
| `localMonth` | `TEXT` | `String` | `NOT NULL` | Local calendar month bucket for session start (`yyyy-MM`). |
| `localPlayerName` | `TEXT` | `String?` | `NULL` | Local player's username parsed from server `Authenticated` JSON. |
| `localPlayerId` | `TEXT` | `String?` | `NULL` | Local player's account ID parsed from server `Authenticated` JSON. |
| `dominantHand` | `TEXT` | `String` | `NOT NULL` | `DominantHand` used for shot classification (`RIGHT`, `LEFT`). |
| `bestRallyStreak` | `INTEGER` | `Int` | `NOT NULL` | Longest consecutive rally streak recorded in this session (default `0`). |

---

### 3. `matches` (`MatchEntity`)

Stores multiplayer matches parsed from inbound `MatchCreated` and `MatchFinished` server JSON payloads within a session.

- **Primary Key:** `matchId`
- **Foreign Keys:**
  - `sessionId` → `play_sessions(sessionId)` (`ON DELETE CASCADE`, `ON UPDATE NO ACTION`)
- **Indexes:**
  - `index_matches_sessionId` (`sessionId`)
  - `index_matches_startedAtMs` (`startedAtMs`)
  - `index_matches_opponentName` (`opponentName`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `matchId` | `TEXT` | `String` | `NOT NULL` | **PK.** Unique match ID supplied by the ETT server payload. |
| `sessionId` | `TEXT` | `String` | `NOT NULL` | **FK.** References `play_sessions.sessionId`. |
| `opponentName` | `TEXT` | `String` | `NOT NULL` | Opponent's display name (defaults to `"Opponent"` if absent). |
| `opponentElo` | `TEXT` | `String?` | `NULL` | Opponent's ELO rating string at match time. |
| `isRanked` | `INTEGER` | `Boolean` | `NOT NULL` | `1` for ranked matches, `0` for unranked/casual matches. |
| `isWinner` | `INTEGER` | `Boolean?` | `NULL` | `1` if the local player won, `0` if lost, or `NULL` if unfinished/unknown. |
| `roundScoresJson` | `TEXT` | `String?` | `NULL` | Raw JSON array string of `Rounds` from the server payload. |
| `startedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Match start timestamp (epoch ms). |
| `endedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Match end or latest update timestamp (epoch ms). |

---

### 4. `shot_events` (`ShotEventEntity`)

Stores each validated and classified local-player ball contact (serves and rally strokes), pre-bucketed by local day, ISO week, and month for fast chart and history aggregations.

- **Primary Key:** `hitId`
- **Foreign Keys:**
  - `sessionId` → `play_sessions(sessionId)` (`ON DELETE CASCADE`, `ON UPDATE NO ACTION`)
- **Indexes:**
  - `index_shot_events_sessionId` (`sessionId`)
  - `index_shot_events_matchId` (`matchId`)
  - `index_shot_events_timestampMs` (`timestampMs`)
  - `index_shot_events_localDate` (`localDate`)
  - `index_shot_events_localWeek` (`localWeek`)
  - `index_shot_events_localMonth` (`localMonth`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `hitId` | `TEXT` | `String` | `NOT NULL` | **PK.** Deterministic SHA-1 hex digest of `fileName\|wallTimeMs\|elapsedMs\|frame\|mmCoords` for deduplication. |
| `sessionId` | `TEXT` | `String` | `NOT NULL` | **FK.** References `play_sessions.sessionId`. |
| `matchId` | `TEXT` | `String?` | `NULL` | Active `matches.matchId` when struck, or `NULL` during solo/free play. |
| `timestampMs` | `INTEGER` | `Long` | `NOT NULL` | Wall-clock timestamp of the shot (epoch ms). |
| `localDate` | `TEXT` | `String` | `NOT NULL` | Local calendar date bucket (`yyyy-MM-dd`). |
| `localWeek` | `TEXT` | `String` | `NOT NULL` | Local ISO-8601 week bucket (`yyyy-Www`). |
| `localMonth` | `TEXT` | `String` | `NOT NULL` | Local calendar month bucket (`yyyy-MM`). |
| `elapsedMs` | `INTEGER` | `Long` | `NOT NULL` | In-game elapsed time at contact (ms). |
| `frame` | `INTEGER` | `Long` | `NOT NULL` | In-game simulation frame index at contact. |
| `wing` | `TEXT` | `String` | `NOT NULL` | `Wing` enum name: `FOREHAND`, `BACKHAND`, or `MIDDLE`. |
| `isServe` | `INTEGER` | `Boolean` | `NOT NULL` | `1` when struck in `POST_SERVICE_HIT` state (serve); `0` for rally shots. |
| `spinType` | `TEXT` | `String` | `NOT NULL` | `SpinType` enum name: `TOPSPIN`, `CHOP`, or `FLAT`. |
| `strokeTier` | `TEXT` | `String` | `NOT NULL` | `StrokeTier` enum name: `HEAVY_LOOP`, `LIGHT_TOPSPIN`, `FAST_DRIVE`, `FLAT_BLOCK`, `PUSH_LIGHT_CHOP`, or `HEAVY_CHOP`. |
| `speedMps` | `REAL` | `Float` | `NOT NULL` | Post-contact ball speed in meters per second (`m/s`). |
| `topRevPerSec` | `REAL` | `Float` | `NOT NULL` | Signed topspin (`+`) / backspin (`-`) rate in revolutions per second (`rev/s`). |
| `sideRevPerSec` | `REAL` | `Float` | `NOT NULL` | Signed sidespin rate in revolutions per second (`rev/s`). |
| `totalRevPerSec` | `REAL` | `Float` | `NOT NULL` | Total ball spin magnitude in revolutions per second (`rev/s`). |
| `contactX` | `REAL` | `Float` | `NOT NULL` | Lateral table-space contact coordinate in meters. |
| `contactY` | `REAL` | `Float` | `NOT NULL` | Vertical contact height above the floor in meters. |
| `contactZ` | `REAL` | `Float` | `NOT NULL` | Depth table-space contact coordinate in meters. |
| `pointOutcome` | `TEXT` | `String?` | `NULL` | Point-ending `GameLogic` response tag (with `PongGameResponse_` prefix stripped) if this shot ended the point; `NULL` otherwise. |

---

## Schema Migration History

| Version | Migration | Summary |
| :--- | :--- | :--- |
| `1` → `2` | `EttCounterDatabase.MIGRATION_1_2` | Renames `shot_events` spin columns from `topRpm`, `sideRpm`, `totalRpm` to `topRevPerSec`, `sideRevPerSec`, `totalRevPerSec` and divides existing stored values by `60.0` to convert RPM to `rev/s`. |
| `2` → `3` | `EttCounterDatabase.MIGRATION_2_3` | Clears `ingested_files` watermarks so existing logs are re-parsed and repaired with updated serve and match detection without deleting stored shots from rotated logs. |
