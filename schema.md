# ETTCounter Database Schema

ETTCounter persists parsed **Eleven Table Tennis** log data in a local SQLite database managed by AndroidX Room.

- **Database file:** `ettcounter.db`
- **Room database class:** [`EttCounterDatabase`](app/src/main/java/com/ettcounter/app/data/db/EttCounterDatabase.kt)
- **Entities:** [`Entities.kt`](app/src/main/java/com/ettcounter/app/data/db/Entities.kt)
- **DAO / Queries:** [`EttCounterDao.kt`](app/src/main/java/com/ettcounter/app/data/db/EttCounterDao.kt)
- **Exported Room schema:** [`4.json`](app/schemas/com.ettcounter.app.data.db.EttCounterDatabase/4.json)
- **Current schema version:** `4`

---

## Entity-Relationship Diagram

Dashed lines represent logical/indexed associations without a database-level `FOREIGN KEY` or `ON DELETE CASCADE` constraint.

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
        TEXT lastLocalPlayerId "nullable"
        TEXT lastLocalPlayerName "nullable"
        TEXT activeMatchId "nullable"
        TEXT activeOpponent "nullable"
        TEXT activeOpponentElo "nullable"
    }

    matches {
        TEXT matchId PK
        TEXT localDate
        TEXT localWeek
        TEXT localMonth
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
        TEXT matchId "nullable; indexed"
        INTEGER timestampMs
        TEXT localDate
        TEXT localWeek
        TEXT localMonth
        INTEGER elapsedMs
        INTEGER frame
        TEXT wing
        INTEGER isServe "boolean (0/1)"
        TEXT serveType "nullable"
        TEXT serveSpinTier "nullable"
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
        INTEGER pointWon "nullable boolean"
    }

    match_points {
        TEXT pointId PK
        TEXT matchId "indexed"
        INTEGER timestampMs
        TEXT localDate
        TEXT localWeek
        TEXT localMonth
        INTEGER elapsedMs
        INTEGER frame
        INTEGER isLocalServe "boolean (0/1)"
        INTEGER localWon "boolean (0/1)"
        TEXT endOutcome
        INTEGER localHitCount
        INTEGER totalShotCount
    }

    matches |o..o{ shot_events : "matchId (nullable; logical)"
    matches ||..o{ match_points : "matchId (logical)"
```

---

## Relationship Summary

- **Day → Matches (`1:N`, indexed):** `matches.localDate`, `localWeek`, and `localMonth` link each match directly to its calendar period (`EttCounterDao.observeMatchSummariesForDate`).
- **Day → Free-Hit Practice (`1:N`, indexed):** All `shot_events` with `matchId IS NULL` on a given `localDate` are aggregated together as that day's Free Hit Practice (`EttCounterDao.observeFreePracticeSummaryForDate`).
- **Match → Shot Events (`0..1:N`, logical):** `shot_events.matchId` stores the active `matches.matchId` during multiplayer matches and is `NULL` during solo/free-hit practice. It is indexed for fast match summary and win-rate joins without a SQLite `FOREIGN KEY` cascade.

---

## Tables

### 1. `ingested_files` (`IngestedFileEntity`)

Tracks incremental byte offsets, parser watermarks, and mid-file resume context for each Eleven Table Tennis log file so syncs can resume without reprocessing, duplicating shots, or losing active match context.

- **Primary Key:** `fileName`
- **Foreign Keys:** None
- **Indexes:** None

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `fileName` | `TEXT` | `String` | `NOT NULL` | **PK.** Log file name. |
| `fileStartTimeMs` | `INTEGER` | `Long` | `NOT NULL` | File start timestamp parsed from the file name (epoch ms). |
| `lastByteOffset` | `INTEGER` | `Long` | `NOT NULL` | Total bytes consumed so far from the log file. |
| `lastWallTimeMs` | `INTEGER` | `Long` | `NOT NULL` | Wall-clock timestamp of the last processed log line (epoch ms). |
| `lastElapsedMs` | `INTEGER` | `Long` | `NOT NULL` | In-game elapsed time of the last processed log line (ms). |
| `lastFrame` | `INTEGER` | `Long` | `NOT NULL` | Simulation frame index of the last processed log line. |
| `lastPaddleHand` | `TEXT` | `String?` | `NULL` | Last detected `DominantHand` (`RIGHT`, `LEFT`). |
| `lastTableSide` | `TEXT` | `String?` | `NULL` | Last detected `TableSide` (`SIDE_A`, `SIDE_B`, `SPECTATOR`). |
| `isFinalized` | `INTEGER` | `Boolean` | `NOT NULL` | `1` once the file is inactive or `[Info]Closed file at` was observed; `0` otherwise. |
| `updatedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Timestamp when this watermark row was last persisted (epoch ms). |
| `lastLocalPlayerId` | `TEXT` | `String?` | `NULL` | Local player account ID observed while reading this or earlier logs. |
| `lastLocalPlayerName` | `TEXT` | `String?` | `NULL` | Local player username observed while reading this or earlier logs. |
| `activeMatchId` | `TEXT` | `String?` | `NULL` | Active match ID at the end of the latest parsed batch for this file. |
| `activeOpponent` | `TEXT` | `String?` | `NULL` | Active match opponent name at the end of the latest parsed batch. |
| `activeOpponentElo` | `TEXT` | `String?` | `NULL` | Active match opponent ELO at the end of the latest parsed batch. |

---

### 2. `matches` (`MatchEntity`)

Stores multiplayer matches parsed from inbound `MatchCreated` and `MatchFinished` server JSON payloads, bucketed directly by local day, ISO week, and month.

- **Primary Key:** `matchId`
- **Foreign Keys:** None
- **Indexes:**
  - `index_matches_localDate` (`localDate`)
  - `index_matches_localWeek` (`localWeek`)
  - `index_matches_localMonth` (`localMonth`)
  - `index_matches_startedAtMs` (`startedAtMs`)
  - `index_matches_opponentName` (`opponentName`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `matchId` | `TEXT` | `String` | `NOT NULL` | **PK.** Unique match ID supplied by the ETT server payload. |
| `localDate` | `TEXT` | `String` | `NOT NULL` | Local calendar date bucket for match start (`yyyy-MM-dd`). |
| `localWeek` | `TEXT` | `String` | `NOT NULL` | Local ISO-8601 week bucket for match start (`yyyy-Www`). |
| `localMonth` | `TEXT` | `String` | `NOT NULL` | Local calendar month bucket for match start (`yyyy-MM`). |
| `opponentName` | `TEXT` | `String` | `NOT NULL` | Opponent's display name (defaults to `"Opponent"` if absent). |
| `opponentElo` | `TEXT` | `String?` | `NULL` | Opponent's ELO rating string at match time. |
| `isRanked` | `INTEGER` | `Boolean` | `NOT NULL` | `1` for ranked matches, `0` for unranked/casual matches. |
| `isWinner` | `INTEGER` | `Boolean?` | `NULL` | `1` if the local player won, `0` if lost, or `NULL` if unfinished/unknown. |
| `roundScoresJson` | `TEXT` | `String?` | `NULL` | Raw JSON array string of `Rounds` from the server payload. |
| `startedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Match start timestamp (epoch ms). |
| `endedAtMs` | `INTEGER` | `Long` | `NOT NULL` | Match end or latest update timestamp (epoch ms). |

---

### 3. `shot_events` (`ShotEventEntity`)

Stores each validated and classified local-player ball contact (serves and rally strokes), pre-bucketed by local day, ISO week, and month for fast chart, daily free-hit practice, and match aggregations.

- **Primary Key:** `hitId`
- **Foreign Keys:** None
- **Indexes:**
  - `index_shot_events_matchId` (`matchId`)
  - `index_shot_events_timestampMs` (`timestampMs`)
  - `index_shot_events_localDate` (`localDate`)
  - `index_shot_events_localWeek` (`localWeek`)
  - `index_shot_events_localMonth` (`localMonth`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `hitId` | `TEXT` | `String` | `NOT NULL` | **PK.** Deterministic SHA-1 hex digest of `fileName\|wallTimeMs\|elapsedMs\|frame\|mmCoords` for deduplication. |
| `matchId` | `TEXT` | `String?` | `NULL` | Active `matches.matchId` when struck, or `NULL` during solo/free-hit practice. |
| `timestampMs` | `INTEGER` | `Long` | `NOT NULL` | Wall-clock timestamp of the shot (epoch ms). |
| `localDate` | `TEXT` | `String` | `NOT NULL` | Local calendar date bucket (`yyyy-MM-dd`). |
| `localWeek` | `TEXT` | `String` | `NOT NULL` | Local ISO-8601 week bucket (`yyyy-Www`). |
| `localMonth` | `TEXT` | `String` | `NOT NULL` | Local calendar month bucket (`yyyy-MM`). |
| `elapsedMs` | `INTEGER` | `Long` | `NOT NULL` | In-game elapsed time at contact (ms). |
| `frame` | `INTEGER` | `Long` | `NOT NULL` | In-game simulation frame index at contact. |
| `wing` | `TEXT` | `String` | `NOT NULL` | `Wing` enum name: `FOREHAND`, `BACKHAND`, or `MIDDLE`. |
| `isServe` | `INTEGER` | `Boolean` | `NOT NULL` | `1` when struck in `POST_SERVICE_HIT` state (serve); `0` for rally shots. |
| `serveType` | `TEXT` | `String?` | `NULL` | `ServeType` enum name (`PENDULUM_TOPSPIN`, `PENDULUM_SIDESPIN`, `PENDULUM_BACKSPIN`, `REV_PENDULUM_TOPSPIN`, `REV_PENDULUM_SIDESPIN`, `REV_PENDULUM_BACKSPIN`, `TOPSPIN`, `BACKSPIN`, `FLAT`) when `isServe = 1`; `NULL` for rally shots. |
| `serveSpinTier` | `TEXT` | `String?` | `NULL` | `ServeSpinTier` enum name (`HEAVY`, `LIGHT`, `FLAT`) when `isServe = 1`; `NULL` for rally shots. |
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
| `pointWon` | `INTEGER` | `Boolean?` | `NULL` | `1` if the local player won the rally point containing this shot, `0` if lost, or `NULL` if undecided. |

---

### 4. `match_points` (`MatchPointEntity`)

Stores one row per decided multiplayer point so serve and receive point win rates (including untouched opponent aces and opponent serve faults) are tracked accurately.

- **Primary Key:** `pointId`
- **Foreign Keys:** None
- **Indexes:**
  - `index_match_points_matchId` (`matchId`)
  - `index_match_points_timestampMs` (`timestampMs`)
  - `index_match_points_localDate` (`localDate`)
  - `index_match_points_localWeek` (`localWeek`)
  - `index_match_points_localMonth` (`localMonth`)

| Column | SQLite Type | Kotlin Type | Nullable | Description |
| :--- | :--- | :--- | :--- | :--- |
| `pointId` | `TEXT` | `String` | `NOT NULL` | **PK.** Deterministic SHA-1 hex digest of `fileName\|matchId\|wallTimeMs\|elapsedMs\|frame\|isLocalServe`. |
| `matchId` | `TEXT` | `String` | `NOT NULL` | Active `matches.matchId` in which the point was played. |
| `timestampMs` | `INTEGER` | `Long` | `NOT NULL` | Wall-clock timestamp when the point ended (epoch ms). |
| `localDate` | `TEXT` | `String` | `NOT NULL` | Local calendar date bucket (`yyyy-MM-dd`). |
| `localWeek` | `TEXT` | `String` | `NOT NULL` | Local ISO-8601 week bucket (`yyyy-Www`). |
| `localMonth` | `TEXT` | `String` | `NOT NULL` | Local calendar month bucket (`yyyy-MM`). |
| `elapsedMs` | `INTEGER` | `Long` | `NOT NULL` | In-game elapsed time when the point ended (ms). |
| `frame` | `INTEGER` | `Long` | `NOT NULL` | In-game simulation frame index when the point ended. |
| `isLocalServe` | `INTEGER` | `Boolean` | `NOT NULL` | `1` if the local player served this point; `0` if receiving the opponent's serve. |
| `localWon` | `INTEGER` | `Boolean` | `NOT NULL` | `1` if the local player won the point; `0` if lost. |
| `endOutcome` | `TEXT` | `String` | `NOT NULL` | Point-ending `GameLogic` response tag (with `PongGameResponse_` prefix stripped). |
| `localHitCount` | `INTEGER` | `Int` | `NOT NULL` | Number of local shots struck during this point (`0` on untouched aces or opponent serve faults). |
| `totalShotCount` | `INTEGER` | `Int` | `NOT NULL` | Total shots struck by both players during this point (`1` on untouched serve/receive aces and serve faults). |
