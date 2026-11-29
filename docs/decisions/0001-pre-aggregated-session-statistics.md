# 0001: Replace Raw Shot and Point Storage with Pre-Aggregated Session Statistics

- **Status:** Accepted
- **Date:** 2026-11-29
- **Target Schema Version:** `5` (replaces v4)

---

## Context & Problem Statement

In schema v4 (`EttCounterDatabase`), ETTCounter persists every classified local ball contact in `shot_events` (23 columns, SHA-1 `hitId` primary key, and 5 B-tree indexes) and every decided multiplayer point in `match_points` (13 columns, SHA-1 `pointId` primary key, and 5 B-tree indexes).

At ~1,000 shots per day (~365,000 shot rows per year), `ettcounter.db` grows to roughly **250–300 MB/year**. At the same time:

1. **Raw shot data is never rendered:** None of the UI views (`Today`, `History`, `FreePracticeDetailView`, `MatchDetailView`) display individual shots, 3D contact coordinates (`contactX`, `contactY`, `contactZ`), `pointOutcome`, or `observeRecentShots`. Every screen consumes aggregated counts, speed/spin metrics, rally-length distributions, and category win-rate breakdowns.
2. **Query overhead scales linearly with lifetime shots:** Every reactive Room query (`observeDailyStats`, `observeWeeklyStats`, `observeMonthlyStats`, `observeAllTimeStats`, `observeMatchShotWinRates`, etc.) scans and groups across all historical rows in `shot_events` and `match_points`.
3. **Threshold immutability is acceptable:** It is an accepted trade-off that future changes to classification thresholds (e.g., center deadzone, speed, or spin tier boundaries) will not retroactively recompute already-analyzed historical statistics unless history is cleared and raw Eleven Table Tennis logs are re-synced.

---

## Decision

Remove per-shot (`shot_events`) and per-point (`match_points`) persistence entirely and store only **pre-analyzed, aggregated session statistics** alongside log-file ingestion watermarks.

### 1. Three-Table Target Schema

All `@Embedded` structs (`SessionStatsEmbedded`, `MatchWinStatsEmbedded`, and `opp_`-prefixed opponent stats) are flattened by Room into **native `INTEGER` and `REAL` SQLite columns** (not JSON strings) so Room queries aggregate directly with `SUM(...)` and `MAX(...)` with zero JSON parsing.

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
        INTEGER_REAL matchWinStats "Flattened MatchWinStatsEmbedded columns"
        INTEGER_REAL opp_sessionStats "Flattened SessionStatsEmbedded columns (opp_ prefix)"
        INTEGER_REAL opp_shotWins "Flattened ShotCategoryWinStatsEmbedded columns (opp_ prefix)"
    }
```

- **`ingested_files` (`PK: fileName`):** Tracks byte offsets, `(lastWallTimeMs, lastElapsedMs, lastFrame)` watermarks, detected hand/table side/local player identity, and active match context (including `activeOpponentHand`) across incremental syncs.
- **`free_practice_days` (`PK: localDate`, indexed on `localWeek`, `localMonth`):** Groups all non-match (`activeMatchId == null`) shots for a single local calendar day into one row without unneeded `startedAtMs`/`updatedAtMs` timestamps. Subsequent syncs on the same day incrementally merge new shots into the existing day row.
- **`matches` (`PK: matchId`, indexed on `localDate`, `localWeek`, `localMonth`, `startedAtMs`, `opponentName`):** Stores multiplayer match metadata, parsed set scores, local player shot/rally/win-rate columns, and opponent shot/category-win columns in a single row.

### 2. Shared Statistics Structure (`SessionStatsEmbedded`)

Both `free_practice_days` and `matches` (plus the `opp_`-prefixed opponent block on `matches`) embed the exact same shot, kinematics, category, and rally-length native numeric columns (`@Embedded` in Room) so Day / Week / Month / All-Time queries roll up uniformly across both tables:

- **Volume & Contact Zone / Spin (`INTEGER`):**
  - `totalRallyShots`, `serveCount`
  - `forehandCount`, `middleCount`, `backhandCount` (`Wing`)
  - `topspinCount`, `chopCount`, `flatCount` (`SpinType`)
- **Kinematics (Exact Rollup Safe, `REAL`):**
  - `sumRallySpeedMps: Double` — accumulated sum of rally shot speeds so any period or combined rollup computes the exact weighted mean via `SUM(sumRallySpeedMps) / SUM(totalRallyShots)` rather than an unweighted average of averages.
  - `maxSpeedMps`, `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec` — merged across batches and rolled up across periods via `MAX(...)`.
- **Serve Types (9) & Serve Spin Tiers (3) (`INTEGER`):**
  - `PENDULUM_TOPSPIN`, `PENDULUM_SIDESPIN`, `PENDULUM_BACKSPIN`, `REV_PENDULUM_TOPSPIN`, `REV_PENDULUM_SIDESPIN`, `REV_PENDULUM_BACKSPIN`, `TOPSPIN`, `BACKSPIN`, `FLAT`.
  - `HEAVY`, `LIGHT`, `FLAT`.
- **Stroke Tiers (6) (`INTEGER`):**
  - `HEAVY_LOOP`, `LIGHT_TOPSPIN`, `FAST_DRIVE`, `FLAT_BLOCK`, `PUSH_LIGHT_CHOP`, `HEAVY_CHOP`.
- **Rally Length Distribution (`INTEGER`):**
  - `totalRallies`, `within3Count` (`1..3` shots), `within5Count` (`1..5` shots), `fiveToNineCount` (`5..9` shots), `tenPlusCount` (`10+` shots).

### 3. Match Set-Score Parsing & Display (Replacing `roundScoresJson`)

- **Why `roundScoresJson` is replaced:** ETT's `MatchFinished` server payload often reports `"Rounds"` before the final match-winning point is recorded (e.g., `9-10` instead of `9-11`), and nothing in the UI previously rendered raw `roundScoresJson`.
- **Authoritative source:** Parse `"RoundScores"` from `[MPMatch]` `Snapshot reads:` / `FullSnapshot reads` aligned with `"PlayerIds"` / `"PlayerNames"` for the active `MatchId` (falling back to `MatchFinished.Rounds` only if no snapshot was logged).
- **Stored fields & UI:** Normalize set scores into `localSetsWon: Int`, `opponentSetsWon: Int`, and `roundScores: String?` in `local-opponent` order (e.g., `"11-8, 11-9"` or `"7-11, 5-11"`), and display them on Match list cards (`Today` & `History`) and in the `MatchDetailView` header.

### 4. Match-Only Win Rate Counters (`MatchWinStatsEmbedded`)

Embedded on `matches` as native `INTEGER` columns for the local player:

- **Point-Level Outcomes (`PointWinStatsEmbedded`):**
  - `serveTotalPoints`, `serveWonPoints`, `serveAceCount`
  - `receiveTotalPoints`, `receiveWonPoints`, `receiveAceCount`
  - Rally-length win counts: `within3Won`, `within5Won`, `fiveToNineWon`, `tenPlusWon`
- **Category `(decidedShots, wonShots)` Counters (`ShotCategoryWinStatsEmbedded`):**
  - Aggregate `serve` (`serveDecidedShots`, `serveWonShots`) and `rally` (`rallyDecidedShots`, `rallyWonShots`).
  - Per-category `decidedShots` and `wonShots` for `Wing` (3), `SpinType` (3), `ServeType` (9), `ServeSpinTier` (3), and `StrokeTier` (6).
- **Mid-Rally Sync Handling:**
  - `EttLogParser` buffers the active point's classified local (and opponent) shot categories in memory, replacing `pointLocalHitIds` database backfills.
  - Shot volume/category/kinematics totals are emitted immediately; once the point-ending `[GameLogic]Local Response:` or `[GameLogic]Remote Response:` line arrives, the parser emits the `(decidedShots, wonShots)` increments and point-level outcomes for that batch.

### 5. Match Detail `[ You | Opponent ]` Point-of-View Switch

- **Scope:** Add a `[ You | <Opponent> ]` POV segmented switch inside `MatchDetailView` only. `Today` and `History` period totals and historical win-rate rollups remain strictly the local player's own shots.
- **Opponent Handedness Detection:**
  - Detect `opponentHand` (`RIGHT` / `LEFT`, defaulting to `RIGHT` if unobserved) from `[Trackables-Info]` non-paddle controller prefabs (`*LeftModel(<opponent>)` -> `RIGHT`; `*RightModel(<opponent>)` -> `LEFT`).
  - Persist `activeOpponentHand` in `ingested_files` and `opponentHand` on `matches` so mid-match sync resumes preserve the opponent's handedness.
- **Opponent Shot Classification:**
  - Classify `[MPMatch]Received ball hit from opponent: pos:(...) vel:(...) rrate:(...)` during active matches through `StrokeClassifier.classify(...)` using the opposite `TableSide` and `opponentHand` (invalid reset/spawn vectors such as `pos:(0,-10,0)` / `vel:(0,0,0)` are already filtered out by `StrokeClassifier`).
- **Opponent Storage & Zero-Sum Point Complement:**
  - Embed `@Embedded(prefix = "opp_") opponentStats: SessionStatsEmbedded` and `@Embedded(prefix = "opp_") opponentShotWins: ShotCategoryWinStatsEmbedded` on `matches`, updating opponent `(decidedShots, wonShots)` at point end with `!localWon`.
  - Derive all opponent point-level win metrics directly as the zero-sum complement of the match's existing point counters (`oppServePoints = localReceivePoints`, `oppServeWon = localReceiveTotal - localReceiveWon`, `oppServeAces = localReceiveAces`, `oppReceivePoints = localServePoints`, `oppReceiveWon = localServeTotal - localServeWon`, `oppReceiveAces = localServeAces`, and `oppWithin3Won = within3Count - localWithin3Won`, etc.) with zero duplicate point-outcome columns.

### 6. Free Practice Toss-Delimited Rally Counting & UI Parity

- **Rally Boundaries ("Between Toss"):**
  - In free practice (`activeMatchId == null`), a rally starts only when initiated by a toss or serve event (`[MPMatch]Sending ball toss to opponent:`, `[MPMatch]Received ball toss`, `[GameLogic]` state transitions to `PostToss` / `PotentialStrictFaultHeight`, or a classified serve hit).
  - Continuous toss-less feeds (such as ball-machine or multi-ball drills) still increment shot volume, zone, spin, speed, and stroke tier totals without creating artificial multi-hundred-shot rallies.
- **Rally Closing:**
  - An active free-practice rally with `>= 1` shot closes and increments `totalRallies` plus its matching length bucket (`within3Count`, `within5Count`, `fiveToNineCount`, `tenPlusCount`) when the next toss begins, `MatchCreated` is received, a point-ending `[GameLogic]` response occurs (e.g., offline AI), or `[Info]Closed file at` is reached.
- **Both Sides' Hits Counted:**
  - Both local hits and opponent/AI returns (`[MPMatch]Received ball hit from opponent:` and opposite-side `[GameLogic] MyCollision` `HitA`/`HitB`) increment the active free-practice rally's shot count so `≤3`, `≤5`, `5–9`, and `10+` share the exact same rally-length semantics as multiplayer matches.
- **UI Parity Without Win Rate:**
  - `FreePracticeDetailView` shares the same 4-tab categorized breakdown layout as `MatchDetailView` (`Zone & Spin`, `Serve Types`, `Stroke Tiers`, `Rally Length`), showing **Share % and Count** (e.g., `35% · 14/40`) with neutral category accent bars instead of win/loss percentages, and omitting win/loss-only metrics (Serve/Receive Win %, Aces).

### 7. Incremental Sync, `@Upsert`, and No Data Migration

- **Incremental Merge via `@Upsert`:**
  - Conflict resolution uses Room `@Upsert` inside a single `@Transaction` (`commitParsedBatch`). For both `free_practice_days` and `matches`, the DAO reads any existing row by primary key (`localDate` or `matchId`), merges the batch deltas (`count + delta`, `sumRallySpeedMps + deltaSum`, `maxOf(existingMax, batchMax)`), and persists the updated row via `@Upsert` alongside updating `ingested_files`.
  - If a log file shrinks or rotates (`HTTP 416` or `sizeBytes < offset`), re-reading from byte `0` remains idempotent via `(lastWallTimeMs, lastElapsedMs, lastFrame)` watermark gating in `EttLogParser`.
- **No Database Migration:**
  - As a single-user local app where uninstalling and reinstalling is acceptable, no v4-to-v5 SQL migration is required; `EttCounterDatabase` will bump to version `5` with destructive migration fallback (`fallbackToDestructiveMigration()`) / clean reinstall.

---

## Consequences

- **Storage Footprint (~99% Reduction):** Database growth drops from ~250–300 MB/year to ~2.5–3 MB/year (at most 365 rows/year in `free_practice_days`, one row per match in `matches` including embedded opponent stats, and one row per log file in `ingested_files`).
- **Query Performance:** `Today`, `Day`, `Week`, `Month`, and `All-Time` aggregations scan at most a few hundred to a few thousand summary rows instead of hundreds of thousands of raw shot events.
- **Accepted Trade-off:** Future changes to stroke or serve classification thresholds only apply to newly ingested shots unless the user clears local data and re-syncs from original Eleven Table Tennis log files.
