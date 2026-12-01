# ETTCounter Database Schema

ETTCounter persists pre-analyzed **Eleven Table Tennis** statistics in a local SQLite database managed by AndroidX Room.

- **Database file:** `ettcounter.db`
- **Room database class:** [`EttCounterDatabase`](../common/src/main/java/com/ettcounter/common/data/db/EttCounterDatabase.kt)
- **Entities:** [`Entities.kt`](../common/src/main/java/com/ettcounter/common/data/db/Entities.kt)
- **DAO / Queries:** [`EttCounterDao.kt`](../common/src/main/java/com/ettcounter/common/data/db/EttCounterDao.kt)
- **Exported Room schema:** [`7.json`](../common/schemas/com.ettcounter.common.data.db.EttCounterDatabase/7.json)
- **Current schema version:** `7`

> **Design Note:** Raw per-shot (`shot_events`) and per-point (`match_points`) tables were removed in v5 in favor of pre-aggregated session statistics (`free_practice_days` and `matches`) to keep annual database growth around ~2–3 MB/year instead of ~250–300 MB/year. See [`0001-pre-aggregated-session-statistics.md`](../docs/decisions/0001-pre-aggregated-session-statistics.md).

---

## Entity-Relationship Diagram

All `@Embedded` structs (`SessionStatsEmbedded`, `PointWinStatsEmbedded`, `ShotCategoryWinStatsEmbedded`, and `opp_`-prefixed opponent blocks) are flattened by Room into **native `INTEGER` and `REAL` SQLite columns** on `free_practice_days` and `matches`.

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
        TEXT activeOpponentHand "nullable"
    }

    free_practice_days {
        TEXT localDate PK "yyyy-MM-dd"
        TEXT localWeek "indexed (yyyy-Www)"
        TEXT localMonth "indexed (yyyy-MM)"
        INTEGER_REAL sessionStats "Flattened SessionStatsEmbedded columns"
    }

    matches {
        TEXT matchId PK
        TEXT localDate "indexed (yyyy-MM-dd)"
        TEXT localWeek "indexed (yyyy-Www)"
        TEXT localMonth "indexed (yyyy-MM)"
        TEXT opponentName "indexed"
        TEXT opponentElo "nullable"
        TEXT opponentHand "nullable (RIGHT/LEFT)"
        INTEGER isRanked "boolean (0/1)"
        INTEGER isWinner "nullable boolean"
        INTEGER localSetsWon "default 0"
        INTEGER opponentSetsWon "default 0"
        TEXT roundScores "nullable (e.g. 11-8, 11-9)"
        INTEGER startedAtMs "indexed"
        INTEGER endedAtMs
        INTEGER_REAL sessionStats "Flattened SessionStatsEmbedded columns"
        INTEGER_REAL pointWins "Flattened PointWinStatsEmbedded columns"
        INTEGER_REAL shotWins "Flattened ShotCategoryWinStatsEmbedded columns"
        INTEGER_REAL opp_sessionStats "Flattened SessionStatsEmbedded columns (opp_ prefix)"
        INTEGER_REAL opp_shotWins "Flattened ShotCategoryWinStatsEmbedded columns (opp_ prefix)"
    }
```

---

## Tables

### 1. `ingested_files` (`IngestedFileEntity`)

Tracks incremental byte offsets, parser watermarks, and mid-file resume context for each Eleven Table Tennis log file so syncs can resume without reprocessing, double-counting, or losing active match context.

- **Primary Key:** `fileName`
- **Columns:** `fileName`, `fileStartTimeMs`, `lastByteOffset`, `lastWallTimeMs`, `lastElapsedMs`, `lastFrame`, `lastPaddleHand`, `lastTableSide`, `isFinalized`, `updatedAtMs`, `lastLocalPlayerId`, `lastLocalPlayerName`, `activeMatchId`, `activeOpponent`, `activeOpponentElo`, `activeOpponentHand`.

---

### 2. `free_practice_days` (`FreePracticeDayEntity`)

Aggregates all non-match (`activeMatchId == null`) shots and toss-delimited rallies for a local calendar day into a single row, merged incrementally via `@Upsert` (`existing + delta`) during sync.

- **Primary Key:** `localDate` (`yyyy-MM-dd`)
- **Indexes:** `index_free_practice_days_localWeek` (`localWeek`), `index_free_practice_days_localMonth` (`localMonth`)
- **Embedded (`SessionStatsEmbedded`):**
  - Volume / Zone / Spin: `totalRallyShots`, `serveCount`, `forehandCount`, `middleCount`, `backhandCount`, `topspinCount`, `chopCount`, `flatCount`
  - Kinematics: `sumRallySpeedMps` (`REAL`), `maxSpeedMps` (rally-only), `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec` (serves + rally shots)
  - Serve Types (9): `pendulumTopspinCount`, `pendulumSidespinCount`, `pendulumBackspinCount`, `revPendulumTopspinCount`, `revPendulumSidespinCount`, `revPendulumBackspinCount`, `straightTopspinServeCount`, `straightBackspinServeCount`, `flatServeCount`
  - Serve Spin Tiers (3): `serveHeavyCount`, `serveLightCount`, `serveFlatTierCount`
  - Stroke Tiers (6): `heavyLoopCount`, `lightTopspinCount`, `fastDriveCount`, `flatBlockCount`, `pushLightChopCount`, `heavyChopCount`
  - Toss-Delimited Rally Lengths: `totalRallies`, `within3Count` (`1..3`), `within5Count` (`1..5`), `sixToNineCount` (`6..9`), `tenPlusCount` (`10+`)

---

### 3. `matches` (`MatchEntity`)

Stores multiplayer matches parsed from `MatchCreated`, `MatchFinished`, and `Snapshot reads` payloads along with pre-aggregated local and opponent (`opp_`-prefixed) statistics.

- **Primary Key:** `matchId`
- **Indexes:** `localDate`, `localWeek`, `localMonth`, `startedAtMs`, `opponentName`
- **Metadata:** `opponentName`, `opponentElo`, `opponentHand`, `isRanked`, `isWinner`, `localSetsWon`, `opponentSetsWon`, `roundScores` (normalized `local-opponent` scores such as `"11-8, 11-9"`), `startedAtMs`, `endedAtMs`.
- **Local Embedded Blocks:**
  - `SessionStatsEmbedded` (same columns as `free_practice_days`)
  - `PointWinStatsEmbedded`: `serveTotalPoints`, `serveWonPoints`, `serveUnreturnedCount`, `serveFaultCount`, `receiveTotalPoints`, `receiveWonPoints`, `receiveErrorCount`, `receiveOpponentFaultCount`, `within3Won`, `within5Won`, `sixToNineWon`, `tenPlusWon`
  - `ShotCategoryWinStatsEmbedded`: `(decidedShots, wonShots)` counters for `serve`, `rally`, `Wing` (3), `SpinType` (3), `ServeType` (9), `ServeSpinTier` (3), and `StrokeTier` (6)
- **Opponent Embedded Blocks (`opp_` prefix):**
  - `opp_SessionStatsEmbedded` and `opp_ShotCategoryWinStatsEmbedded` (point-level serve/receive/fault/rally-length win rates for the Opponent POV are computed directly as the zero-sum complement of `pointWins` and `stats`).
