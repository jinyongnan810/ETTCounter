# ETTCounter Log-to-Data Mapping Specification

This document defines how raw log files (`ALL-*.log`) output by **Eleven Table Tennis** (hereafter ETT) are parsed, classified, persisted (Room / SwiftData), aggregated, and mapped to UI views in ETTCounter.

This specification reflects the current implementation across Android / Meta Quest (`common/` shared Kotlin module) and iOS (`ios/ETTCounter/` Swift implementation).

---

## 1. End-to-End Data Flow

```mermaid
flowchart LR
    ETT["ETT FileShareManager<br/>/getListing?path=logs<br/>/downloadFile?path=..."] --> Dir["HttpDirectoryParser<br/>(RemoteLogFile list)"]
    Dir --> Sync["HttpLogSyncManager<br/>(Range incremental fetch + watermarks)"]
    Sync --> Parser["EttLogParser<br/>(Line-by-line state machine)"]
    Parser --> Classifier["StrokeClassifier<br/>(Physics vectors -> shot classification)"]
    Classifier --> Parser
    Parser --> Batch["ParserOutput<br/>(Batch deltas + parser state)"]
    Batch --> DB["Persistence Layer<br/>Android/Quest: Room v7 (SQLite)<br/>iOS: SwiftData"]
    DB --> Agg["Aggregation Models<br/>PeriodCountStats / MatchSummaryRow<br/>FreePracticeSummaryRow"]
    Agg --> UI["UI Views<br/>Today / History<br/>FreePracticeDetail / MatchDetail"]
```

### Endpoint Resolution by Platform

| Platform | Base URL Resolution | Default Port |
| --- | --- | --- |
| **Meta Quest** | Fixed `http://127.0.0.1:8090` (`requiresRemoteQuestHost = false`) | `8090` |
| **Android** | Discovered via manual Wi-Fi LAN scan ([quest-lan-discovery.md](quest-lan-discovery.md)), saved in `QuestEndpointStore` (DataStore), and resolved via `QuestEndpointFormatter.parse()` | `8090` |
| **iOS** | Discovered via manual Wi-Fi LAN scan ([quest-lan-discovery.md](quest-lan-discovery.md)), saved in `UserDefaults` (`quest_host_input`), and resolved via `QuestEndpointFormatter.parse()` | `8090` |

---

## 2. Log Discovery, Timestamps, and Watermark Management

### 2.1 File Naming and Start Timestamps

- **Directory listing endpoint:** `GET /getListing?path=logs` (JSON `{"output": [...]}`; also includes an HTML directory index fallback parser)
- **Target filename pattern:** `ALL-MM.dd.yyyy.h.mm.ss.a.log` (e.g., `ALL-11.24.2026.7.20.40.PM.log`)
- **Extracted metadata (`RemoteLogFile`):**
  - `fileName` → `ingested_files.fileName` (PK)
  - `fileStartTimeMs` → `MM.dd.yyyy.h.mm.ss.a` converted to epoch milliseconds in the device's local time zone (`ZoneId.systemDefault()` / `TimeZone.current`)
  - `sizeBytes` → When equal to the stored `lastByteOffset`, the file is treated as unchanged and download is skipped

### 2.2 Line Prefixes and Time Buckets

Timestamps, elapsed milliseconds, and simulation frames are extracted from bracketed line prefixes:

```text
[11/24/2026 19:25:21][280615,32424][GameLogic]...
 ^^^^^^^^^^^^^^^^^^^  ^^^^^^ ^^^^^
 wallTimeMs           elapsed frame
```

- `wallTimeMs`: `MM/dd/yyyy HH:mm:ss` converted to epoch milliseconds in the local time zone (lines without a prefix inherit the previous `lastWallTimeMs`, initialized to `fileStartTimeMs`)
- `elapsedMs`, `frame`: Extracted from the second bracket `[elapsedMs,frame]` (lines without them inherit the previous values)
- **Calendar buckets (`TimeBucketFormatter`):**
  - `localDate`: `yyyy-MM-dd`
  - `localWeek`: `yyyy-Www` (ISO-8601 week numbering)
  - `localMonth`: `yyyy-MM`
  - Year aggregation key: `SUBSTR(localDate, 1, 4)` (Android/Quest SQL) or `String(localDate.prefix(4))` (iOS)

### 2.3 Incremental Sync & Deduplication Watermarks (`ingested_files`)

`HttpLogSyncManager` fetches only newly appended bytes using `Range: bytes=<lastByteOffset>-`. If the remote file shrinks or returns HTTP `416`, it resets to byte offset `0` and relies on watermark comparison to suppress duplicate emission.

| Column (`ingested_files` / `IngestedFileRecord`) | Source / Updater | Purpose |
| --- | --- | --- |
| `fileName` (PK) | `RemoteLogFile.fileName` | Log file identifier |
| `fileStartTimeMs` | Parsed from filename (fallback: current time) | Chronological ordering |
| `lastByteOffset` | `offset + bytesConsumed` (up to complete `\n`-terminated lines) | Next HTTP `Range` resume offset |
| `lastWallTimeMs` | `wallTimeMs` of the last processed line | Deduplication watermark on re-read |
| `lastElapsedMs` | `elapsedMs` of the last processed line | Deduplication watermark on re-read |
| `lastFrame` | `frame` of the last processed line | Deduplication watermark on re-read |
| `lastPaddleHand` | `"paddleHand"` line (carried across sequential files) | Dominant hand (`RIGHT` / `LEFT`) |
| `lastTableSide` | `MoveUserIntoPosition(...)` (carried across sequential files) | Table side (`SIDE_A` / `SIDE_B` / `SPECTATOR`) |
| `isFinalized` | `true` for non-latest files or when `[Info]Closed file at` is seen | Skips re-checking completed older logs |
| `updatedAtMs` | Timestamp when the watermark batch was committed | Audit metadata |
| `lastLocalPlayerId` | `user.Id` from `"Authenticated"` JSON (carried across files) | Identifies local player in matches and `RoundScores` |
| `lastLocalPlayerName` | `user.UserName` from `"Authenticated"` JSON (carried across files) | Identifies local player and excludes self in Trackables |
| `activeMatchId` | Match `Id` between `MatchCreated` and `MatchFinished` | Preserves active match context across mid-match sync resumes |
| `activeOpponent` | Opponent username from `MatchCreated` | Same as above |
| `activeOpponentElo` | Opponent ELO from `MatchCreated` | Same as above |
| `activeOpponentHand` | Opponent dominant hand detected from `[Trackables-Info]` | Same as above |

---

## 3. Log Line Patterns and Field Mapping

`EttLogParser.isRelevantLine()` filters input to lines matching the patterns below (plus indented continuation lines immediately following a `MyCollision` header line).

### 3.1 Session Environment & Player Identity

| Log Line Pattern | Extracted Fields | Target (Parser State / DB) | Notes |
| --- | --- | --- | --- |
| `application version -- <ver>` | First whitespace-delimited token | `ParserOutput.appVersion` | In-memory output only (not persisted in DB) |
| `"paddleHand"` | `"Right"` / `"Left"` (case-insensitive) | `detectedHand` (`DominantHand`) → `ingested_files.lastPaddleHand` | Defaults to `RIGHT` during classification if unobserved |
| `MoveUserIntoPosition(<arg>)` | `TableSideA` / `TableSideB` / other | `tableSide` (`SIDE_A` / `SIDE_B` / `SPECTATOR`) → `ingested_files.lastTableSide` | Side A = negative Z half, Side B = positive Z half |
| `GAME STATE PREV ... CURRENT <state>` | `<state>` token (`ballMachine`, `echoMachine`, `FreeHit_MP`, `Match_MP`, `Match_SP`, `Home`, etc.) | `inSoloBallMachine`, `inEchoMachine`, `echoMachineBallActive`, `activeLocalLauncher` / `activeRemoteLaunchers` | Sets `inSoloBallMachine = true` on `ballMachine`, `inEchoMachine = true` on `echoMachine`, and clears `inMirrorPractice`; clears `echoMachineBallActive` when leaving `echoMachine` and clears launcher state when entering `Home`, `Match_*`, or `LoadingMultiplayer` |
| `EchoMachineBall` lifecycle (`Running collectListeners for EchoMachineBall`, `Actually destroying the fun ball component for game object: EchoMachineBall`) | — | `echoMachineBallActive` | Tracks when an Echo Mode ball is active (`true` on collectListeners, `false` on destroy) and closes any open free-practice rally |
| `BallLauncherMesh` trackables (`OnEnable Trackable Prefab:BallLauncherMesh*`, `in ReadInitBytes for trackable:BallLauncherMesh(...)`, `UnregisterTrackablePrefab called on BallLauncherMesh`, `Destroying prefab with id:... name:BallLauncherMesh`) | Local vs. remote `<owner>` and init `pos` | `activeLocalLauncher`, `activeRemoteLaunchers`, `remoteLauncherPositions` | Distinguishes local vs. remote `BallLauncherMesh` in custom rooms (`FreeHit_MP`) and clears `inMirrorPractice` |
| Lines containing `Model(` (e.g., `[Trackables-Info]OnEnable Trackable Prefab:Quest3TouchLeftModel(hihoney)`) | `LeftModel(<owner>)` → `RIGHT`<br>`RightModel(<owner>)` → `LEFT` | `opponentHandsByName[owner]`<br>If `owner == currentOpponent`, updates `currentOpponentHand` → `ingested_files.activeOpponentHand`, `matches.opponentHand` | When a player holds the paddle in one hand, ETT logs the **non-paddle (free-hand) controller prefab**, so `LeftModel` maps to `RIGHT`-handed and `RightModel` maps to `LEFT`-handed. Empty owners, `"Clone"`, and `localPlayerName` are ignored |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + `"Authenticated"` | `data[0].user` (or root `user`) `Id`/`id`, `UserName`/`userName` | `localPlayerId` → `ingested_files.lastLocalPlayerId`<br>`localPlayerName` → `ingested_files.lastLocalPlayerName` | Anchor for resolving the local player in `MatchCreated`, `MatchFinished`, and `Snapshot reads` |
| `[Info]Closed file at` | — | Closes any active free-practice rally and sets `closedFileSeen = true` | Marks `ingested_files.isFinalized = true` |

### 3.2 Match Lifecycle & Scores

| Log Line Pattern | Extracted Fields | Target (`matches` / `MatchBatchUpdate`) | Notes |
| --- | --- | --- | --- |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + `key == "MatchCreated"` | `Id`, `Ranked`, `Players[]` (`userName`/`UserName`/`censoredName`, `userId`/`UserId`/`Id`, `CurrentELO`/`ELO`, `Team`), `HomeUserId`, `AwayUserId` | `activeMatchId = Id`<br>`matches.matchId`, `localDate/Week/Month`, `opponentName`, `opponentElo`, `opponentHand`, `isRanked`, `startedAtMs`, `endedAtMs` | Closes any open free-practice rally. When `localPlayerId`/`localPlayerName` is known and absent from the match participants (`localTeam < 0`), ignores third-party custom-room matches. Otherwise initializes `gameState = PRE_POINT` and `isMatchPointDead = true` until active state transitions |
| `Snapshot reads` and `"RoundScores"` (e.g., `Snapshot reads: {...}` / `FullSnapshot reads {...}`) | `MatchId`, `PlayerIds[]`, `PlayerNames[]`, `RoundScores[[p0,p1], ...]` | `matches.localSetsWon`, `matches.opponentSetsWon`, `matches.roundScores` (normalized `local-opponent` order, e.g., `"11-8, 11-9"`) | Resolves `localIdx` from `PlayerIds`/`PlayerNames` (ignoring snapshots where the known local player is absent). Skips `0-0` sets; counts a set won when `max >= 11 && |diff| >= 2`. If total points advance by exactly `1` relative to the previous snapshot while unattributed point shots exist, also finalizes the pending point outcome as a fallback |
| `[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]` + (`key == "MatchFinished"` or `msgType == "Response" && State == "Completed"` with `"Rounds"`) | `Id`, `Ranked`, `Winner`, `Players[]`, `HomeUserId`, `AwayUserId`, `Rounds[]` | `matches.isWinner` (`winnerSide == localTeam`), `endedAtMs`, `isRanked`, `opponentName/Elo/Hand`. Uses `Rounds[]` (`HomeScore`/`AwayScore`) as fallback for `localSetsWon`/`opponentSetsWon`/`roundScores` only when no `Snapshot` score was recorded | Ignores third-party custom-room matches where the known local player is absent (`localTeam < 0`). `MatchFinished` clears `activeMatchId` and active opponent state and resets `gameState = NULL_STATE`. `Snapshot reads` takes precedence because `MatchFinished.Rounds` can omit the final point |

### 3.3 Rally State Machine, Collisions, and Hit Events

| Log Line Pattern | Conditions & Extracted Fields | Parser Handling & Target |
| --- | --- | --- |
| `[GameLogic]Changing [pointRunning] from [True] to [False]` / `[False] to [True]` | `pointRunning` transition | Sets `isMatchPointDead = true` / `false` to ignore dead-ball hits between match points |
| `[GameLogic]setting current state from <A> to <B>` | `<B>` mapping:<br>• `PrePoint` → `PRE_POINT`<br>• `PostToss` → `POST_TOSS`<br>• `PotentialStrictFaultHeight` → `POTENTIAL_STRICT_FAULT_HEIGHT`<br>• `PostServiceHit`, `PostServiceStrictHitHeight` → `POST_SERVICE_HIT`<br>• `PostServiceBounce`, `PostServiceStrictBounceHeight`, `PotentialLet` → `POST_SERVICE_BOUNCE`<br>• `PostHit` → `POST_HIT`<br>• `PostBounce` → `POST_BOUNCE` | • `PRE_POINT`: sets `isMatchPointDead = true`, `pendingMpTossElapsedMs = -1`<br>• `POST_TOSS` / `POTENTIAL_STRICT_FAULT_HEIGHT`: sets `isMatchPointDead = false`; starts a free-practice rally when outside a match, or resets stale point buffers in a match<br>• `POST_SERVICE_HIT`: if the latest shot occurred on the same frame or within `±25ms`, promotes it to a serve (`upgradeLatestShotToServe`) and assigns `currentPointRole = SERVE` (for local) or `RECEIVE` (for opponent) |
| `[Physics-BallCollisions]..postCollisionState:{pos:(...),vel:(...),rRate:(...)}` | `pos`, `vel`, `rRate` + `elapsedMs`, `frame` | Buffered in `pendingPost*` for pairing with the immediately following `[GameLogic] ... : MyCollision:` block. When `activeMatchId == null && (inEchoMachine || echoMachineBallActive)`, emits directly into `emitClassifiedShot(...)` as `isBallMachine = true` and records deduplication state because Echo Mode does not emit `MyCollision` or `MPMatch` hit lines |
| `[GameLogic]... : MyCollision:` + indented fields (`position:`, `pongGameCollisionType:`) | `HitA`+`SIDE_A` or `HitB`+`SIDE_B` → **local hit**<br>Opposite side `HitA`/`HitB` → **opponent hit** | When paired (`pendingPostFrame == myCollFrame` or `|pendingPostElapsedMs - myCollElapsedMs| <= 25ms`):<br>• Local hit: passes vectors to `StrokeClassifier.classify(...)` and stores `(elapsedMs, frame, pos)` for deduplication. Unclassified match contacts (e.g., downward net mis-hits) are tracked via `recordUnclassifiedLocalMatchContact` for point hit counts and serve fault attribution<br>• Opposite hit (free practice rally only): increments `freePracticeRallyShots` if `pos.y >= 0.20`, `|vel| >= 0.5`, and not already counted by `MPMatch Received` |
| `[MPMatch]Sending ball hit to opponent: p:(...) v:(...) r:(...)` | `p` (pos), `v` (vel), `r` (rRate) | Deduplicated against `MyCollision` (same frame within `±25ms`, or within `±25ms` and `|dx|<0.05 && |dz|<0.05`). Otherwise classified as a local shot (covers multiplayer logs or contacts without `MyCollision`); unclassified match contacts are also tracked |
| `[MPMatch]Received ball hit from opponent: pos:(...) vel:(...) rrate:(...)` (also accepts `p:/v:/r:`) | `pos.y >= 0.20`, `|vel| >= 0.2`, and `hypot(vel.x, vel.z) >= 0.10` (filters out ball spawn/reset packets like `pos:(0,-10,0)` and vertical spawner drops) | • Updates `lastHitter = OPPONENT`, `pointOpponentHitCount += 1`, `currentRallyStreak += 1`<br>• Sets `currentPointRole = RECEIVE` if no local shot has occurred and state is pre-serve/serve<br>• **Free practice:** if `inFreePracticeRally && |vel| >= 0.5`, increments `freePracticeRallyShots` (not persisted to shot breakdown)<br>• **Match:** classifies using `oppSide` (`SIDE_A↔SIDE_B`) and `oppHand` (default `RIGHT`) via `StrokeClassifier.classify(...)` and writes to `matches.opp_*` and `pointOpponentShots` |
| `[MPMatch]Sending ball toss to opponent:` | `p:(...)`, `v:(...)` (or `pos:/vel:`) | • **Ball machine launch** (solo `ballMachine`, active `BallLauncherMesh` with opposite-side/high-speed launch, or opposite-side high-speed launch toward `tableSide`): clears `pendingMpTossElapsedMs`, closes any open free-practice rally, and arms `pendingBallMachineFeedElapsedMs` if aimed at `tableSide != SPECTATOR`<br>• **Human toss** (`y > 0.5`): sets `pendingMpTossElapsedMs = elapsedMs`. Outside matches, starts a toss-delimited free-practice rally. In matches with 0 shots so far, sets `currentPointRole = SERVE`, `lastHitter = LOCAL` (enables whiffed-toss fault attribution) |
| `[MPMatch]Received ball toss from opponent:` | `vel:(...)` or `v:(...)` with `y > 0.5` | Outside matches, starts a toss-delimited free-practice rally. In matches with 0 shots so far, sets `currentPointRole = RECEIVE`, `lastHitter = OPPONENT` |

> **Return Hit Inference (`MirrorSpace`) & Speculative Local Response Handling:**
> - **MirrorSpace return contact:** When a live match packet is interrupted before `[MPMatch]Sending ball hit` arrives, a player-side `MirrorSpace` ball-table/contact trace (`pos.y >= 0.20`, `!isMatchPointDead`) infers local/opponent receiver contact for fault vs. failed-return attribution.
> - **Speculative `Local Response:` buffering:** While `gameLogicHeld == true`, `[GameLogic]Local Response:` is held in `pendingLocalPointResponse`. It is **rolled back** on `[GameLogic]Changing [gameLogicHeld] from [True] to [False] (changeIndex:8)` or an intervening return hit, and **confirmed** on `pointRunning -> False`, `CONFIRMED_` state/response markers, or `Remote Response:`.

### 3.4 Point-Ending Responses (`[GameLogic]Local Response:` / `Remote Response:`)

After stripping the `PongGameResponse_` prefix after `Response:`, `resp` is handled as follows:

| Response Category | Example Values | Free Practice (`activeMatchId == null`) | Multiplayer Match (`activeMatchId != null`) |
| --- | --- | --- | --- |
| **Continue** | `Continue` | No-op | No-op |
| **Reset (Non-scoring)** | `Reset` | Discards active rally without counting | Resets active point state (no point/fault recorded) |
| **Other Non-scoring** | `ServiceFault_TossLow`, `Let*`, `ServiceLet*` | Closes active rally | Resets active point state (no point/fault recorded) |
| **Serve Fault** | `ServiceFault*` (except `TossLow`, e.g., `ServiceFault_DidNotHitFarSide`, `ServiceFault_DidNotHitNearSide`) | Closes active rally | `localWon`: `false` if `SERVE`, `true` if `RECEIVE`, else `lastHitter == OPPONENT` |
| **Point Decided** | `SenderWin*`, `SenderLoss*`, `ReceiverWin*`, `ReceiverLoss*` (e.g., `SenderWin_OpponentDidNotHit`, `SenderLoss_DidNotHitFarSide`, `SenderWin_DoubleBounce`) | Closes active rally | `SenderWin*`: won if `lastHitter == LOCAL`<br>`SenderLoss*`: won if `lastHitter == OPPONENT`<br>`ReceiverWin*`: won if `lastHitter == OPPONENT`<br>`ReceiverLoss*`: won if `lastHitter == LOCAL` |

> **Free Practice "Between Toss" Rally Rule & Ball Machine Separation:**
> Only rallies initiated by a human toss or serve (`Sending/Received ball toss`, `PostToss`, `PotentialStrictFaultHeight`, or a classified serve) where the local player hits at least once (`freePracticeHasLocalHit`) and is not spectating (`tableSide != SPECTATOR`) increment `totalRallies`, rally-length buckets, and `bestRallyStreak`. An open rally also closes on a **6s idle gap**, switching to `SPECTATOR`, or when free-practice activity disables.
>
> **Ball Machine & Echo Mode Returns (Solo & Custom Room):** Valid forward local returns (`MyCollision` / `Sending ball hit`, or `postCollisionState` in Echo Mode) in solo `ballMachine` mode, solo `echoMachine` mode (`EchoMachineBall`), or within `100–2500ms` of a ball-machine feed directed at the local player's `tableSide` (from either local `BallLauncherMesh` `Sending ball toss` or remote `BallLauncherMesh(<owner>)` `Received ball hit`) are tagged `isBallMachine = true` (`ballMachineCount`). They contribute to `totalShots`, Wing/Spin/StrokeTier breakdowns, and speed/spin peaks, while remaining separate from `serveCount`, `totalRallyShots`, and `totalRallies`. Remote players' hits (`Received ball hit`) are never counted.

---

## 4. Physics Vector to Shot Classification (`StrokeClassifier`)

Inputs: `pos (m)`, `vel (m/s)`, `rRateDegPerSec (deg/s)`, `tableSide`, `dominantHand`, `gameState`, `isServeOverride`

### 4.1 Sanity Filters (returns `null` if any check fails)

| Step | Condition | Purpose |
| --- | --- | --- |
| 1. Minimum height | `pos.y >= 0.20 m` | Filters floor bounces and ball spawns |
| 2. Table corridor bounds | `|pos.x| <= 2.50 m` and `|pos.z| <= 5.00 m` | Filters hits from adjacent lobby tables |
| 3. Minimum ball speed | `speedMps = |vel| >= 1.0 m/s` | Filters slow nudges or stationary ball touches |
| 4. Side resolution | When `SPECTATOR`: `pos.z < 0 && vel.z > 0.5` → Side A, `pos.z > 0 && vel.z < -0.5` → Side B (otherwise `null`) | Infers striker side during spectating |
| 5. Forward velocity | `fwdV = (isSideA ? vel.z : -vel.z) > 0.5 m/s` | Rejects backward deflections or edge rebounds |

### 4.2 Coordinate Normalization & Spin Projection

- `sideSign = isSideA ? +1 : -1`
- `handSign = (dominantHand == RIGHT) ? +1 : -1`
- **Normalized lateral coordinate:** `lat = pos.x * sideSign * handSign` (positive `+` is always forehand side, negative `-` is always backhand side)
- **Serve flag (`isServe`):** `isServeOverride || gameState ∈ {POST_SERVICE_HIT, POST_TOSS, POTENTIAL_STRICT_FAULT_HEIGHT}`
  - Warmup serve override (`isServeOverride`): `gameState ∈ {NULL_STATE, PRE_POINT}` and `100ms <= (elapsedMs - pendingMpTossElapsedMs) <= 2500ms`
- **Angular velocity conversion (deg/s → rev/s):**
  - Horizontal flight unit vector: `(hx, hz) = (vel.x, vel.z) / hypot(vel.x, vel.z)`
  - **Flight-aligned topspin/backspin (`topRevPerSec`):** `(rRate.x * hz - rRate.z * hx) / 360.0` (positive = topspin, negative = backspin; preserves full spin magnitude on crosscourt shots)
  - **Handedness-normalized sidespin (`sideRevPerSec`):** `(rRate.y * handSign) / 360.0` (positive = Pendulum, negative = Reverse Pendulum)
  - **Total spin magnitude (`totalRevPerSec`):** `|rRate| / 360.0`

### 4.3 Classification Thresholds

#### `Wing` (counted on rally shots)
| Enum | Condition |
| --- | --- |
| `FOREHAND` | `lat > +0.10 m` |
| `MIDDLE` | `-0.10 m <= lat <= +0.10 m` (center deadzone) |
| `BACKHAND` | `lat < -0.10 m` |

#### `SpinType` (counted on rally shots)
| Enum | Condition (`topRevPerSec`) |
| --- | --- |
| `TOPSPIN` | `>= 30.0 rev/s` (1,800 RPM) |
| `CHOP` | `<= -15.0 rev/s` (-900 RPM) |
| `FLAT` | `-15.0 < topRevPerSec < 30.0` |

#### `StrokeTier` (counted on rally shots, evaluated top-to-bottom)
| Priority | Enum | Condition |
| --- | --- | --- |
| 1 | `HEAVY_LOOP` | `topRevPerSec >= 100.0 rev/s` (6,000 RPM) |
| 2 | `HEAVY_CHOP` | `topRevPerSec <= -40.0 rev/s` (-2,400 RPM) |
| 3 | `PUSH_LIGHT_CHOP` | `topRevPerSec <= -15.0 rev/s` (-900 RPM) |
| 4 | `FAST_DRIVE` | `speedMps >= 12.0 m/s` (~43.2 km/h) |
| 5 | `LIGHT_TOPSPIN` | `topRevPerSec >= 30.0 rev/s` (1,800 RPM) |
| 6 | `FLAT_BLOCK` | Otherwise |

#### `ServeType` (9 categories, evaluated when `isServe == true`)
Uses a `20.0 rev/s` (1,200 RPM) threshold across `sideRevPerSec` (`>= +20`: Pendulum / `<= -20`: Rev Pendulum / between: straight) and `topRevPerSec` (`>= +20`: Topspin / `<= -20`: Backspin / between: flat):

| `sideRevPerSec` \ `topRevPerSec` | `>= +20` (Topspin) | `-20 < top < +20` | `<= -20` (Backspin) |
| --- | --- | --- | --- |
| `>= +20` (Pendulum) | `PENDULUM_TOPSPIN` | `PENDULUM_SIDESPIN` | `PENDULUM_BACKSPIN` |
| `<= -20` (Rev Pendulum) | `REV_PENDULUM_TOPSPIN` | `REV_PENDULUM_SIDESPIN` | `REV_PENDULUM_BACKSPIN` |
| `-20 < side < +20` | `TOPSPIN` | `FLAT` | `BACKSPIN` |

#### `ServeSpinTier` (3 intensity tiers, evaluated when `isServe == true`)
| Enum | Condition (`|topRevPerSec|` or `|sideRevPerSec|`) |
| --- | --- |
| `HEAVY` | Either axis `>= 40.0 rev/s` (2,400 RPM) |
| `LIGHT` | Either axis `>= 20.0 rev/s` (1,200 RPM, and both axes `< 40.0`) |
| `FLAT` | Both axes `< 20.0 rev/s` |

---

## 5. Persistence Layer Mapping

Raw per-shot and per-point rows are not persisted (see ADR `0001`). Only pre-aggregated daily free-practice rows, match rows, and file ingestion watermarks are stored.

### 5.1 Platform Storage Differences

| Aspect | Android / Meta Quest (`EttCounterDatabase` v9) | iOS (SwiftData) |
| --- | --- | --- |
| Engine | SQLite via Room (`ettcounter.db`) | SwiftData (`ModelContainer`) |
| Embedded structs | Flattened via `@Embedded` into **native `INTEGER` / `REAL` SQLite columns** for direct SQL `SUM`/`MAX` aggregation | `SessionStats`, `PointWinStats`, and `ShotCategoryWinStats` JSON-encoded into `Data` blobs; `ETTCounterStore` aggregates cached records in memory |
| Incremental commit | `@Transaction commitParsedBatch` reads existing rows, applies `mergeWith`, and writes via `@Upsert` | `ETTCounterStore.commitParsedBatch` fetches via `FetchDescriptor`, applies `mergeWith`, and calls `modelContext.save()` |

### 5.2 Tables / Models

1. **`free_practice_days` (`FreePracticeDayEntity` / `FreePracticeDayRecord`)**
   - Keys: `localDate` (PK), `localWeek`, `localMonth`
   - Embedded stats: `stats: SessionStatsEmbedded` / `SessionStats` (non-match local shots and toss-delimited rallies)
2. **`matches` (`MatchEntity` / `MatchRecord`)**
   - Keys: `matchId` (PK), indexed on `localDate`, `localWeek`, `localMonth`, `startedAtMs`, `opponentName`
   - Metadata: `opponentName`, `opponentElo`, `opponentHand`, `isRanked`, `isWinner`, `localSetsWon`, `opponentSetsWon`, `roundScores`, `startedAtMs`, `endedAtMs`
   - Local stats: `stats` (`SessionStats`), `pointWins` (`PointWinStats`), `shotWins` (`ShotCategoryWinStats`)
   - Opponent stats: `opponentStats` (`opp_` prefix), `opponentShotWins` (`opp_` prefix)

### 5.3 Embedded Struct Field Mapping

#### `SessionStatsEmbedded` / `SessionStats`
| Group | Fields | Update Rule |
| --- | --- | --- |
| Shot counts | `serveCount`, `totalRallyShots`, `ballMachineCount` | `isServe == true` increments `serveCount`; `isBallMachine == true` increments `ballMachineCount`; otherwise increments `totalRallyShots`. `totalShots = serveCount + totalRallyShots + ballMachineCount` |
| Wing / Spin / StrokeTier | `forehandCount`, `middleCount`, `backhandCount`, `topspinCount`, `chopCount`, `flatCount`, `heavyLoopCount`, `lightTopspinCount`, `fastDriveCount`, `flatBlockCount`, `pushLightChopCount`, `heavyChopCount` | Incremented on **non-serve shots (`totalRallyShots + ballMachineCount`)** |
| ServeType / ServeSpinTier | 9 serve type counters + 3 serve spin tier counters | Incremented on **serves (`isServe == true`) only** |
| Speed & spin peaks | `sumRallySpeedMps` (`Double`), `maxSpeedMps`, `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec` | `sumRallySpeedMps` and `maxSpeedMps` update on non-serve shots (`totalRallyShots + ballMachineCount`); `maxTopRevPerSec`, `maxBackRevPerSec` (`-topRevPerSec`), and `maxSideRevPerSec` (`abs(sideRevPerSec)`) include **all shots**. Mean speed is `sumRallySpeedMps / (totalRallyShots + ballMachineCount)` |
| Rally length distribution | `totalRallies`, `within3Count`, `within5Count`, `sixToNineCount`, `tenPlusCount` | Matches: total local + opponent hits in the point<br>Free practice: total local + opponent hits in a toss-delimited rally<br>*Note:* In Match Win Rates, `within3Count` (`1..3`) and `within5Count` (`1..5`) are cumulative buckets while `sixToNineCount` (`6..9`) and `tenPlusCount` (`10+`) are non-overlapping. In Free Practice breakdown (`SessionDistributionSummary`), `fourToFiveRallies` (`within5Count - within3Count`) gives mutually exclusive `1..3`, `4..5`, `6..9`, `10+` shares summing to `100%` |

#### `PointWinStatsEmbedded` / `PointWinStats` (Matches Only)
Updated at point end by `recordMatchPointOutcome`, where `totalShotCount = max(pointLocalShots.size, pointLocalHitCount) + pointOpponentHitCount` and `receiverHitCount` is the receiver's contact count.

| Field | Increment Condition |
| --- | --- |
| `serveTotalPoints` / `serveWonPoints` | `isLocalServe == true` / additionally `localWon == true` |
| `serveUnreturnedCount` | `isLocalServe && serverHitCount == 1 && localWon` (untouched aces + failed opponent receives) |
| `serveFaultCount` | `isLocalServe && receiverHitCount == 0 && !localWon` (net, long, or whiffed-toss serve faults) |
| `receiveTotalPoints` / `receiveWonPoints` | `isLocalServe == false` / additionally `localWon == true` |
| `receiveErrorCount` | `!isLocalServe && serverHitCount == 1 && !localWon` (untouched + touched-and-missed receives) |
| `receiveOpponentFaultCount` | `!isLocalServe && receiverHitCount == 0 && localWon` (opponent serve faults) |
| `within3Won`, `within5Won`, `sixToNineWon`, `tenPlusWon` | `localWon == true` and `totalShotCount` falls in `1..3`, `1..5`, `6..9`, or `10+` |

#### `ShotCategoryWinStatsEmbedded` / `ShotCategoryWinStats` (Matches Only)
When a point ends, all classified shots buffered in `pointLocalShots` and `pointOpponentShots` for that point inherit the point outcome (`localWon` for local, `!localWon` for opponent), incrementing `(DecidedShots, WonShots)` for:
- `serve`, `rally`, `Wing` (3), `SpinType` (3), `ServeType` (9), `ServeSpinTier` (3), and `StrokeTier` (6).

---

## 6. Derived Aggregations and UI Mapping

### 6.1 Opponent POV Zero-Sum Complements (`MatchShotWinRateSummary.fromOpponentAggregates`)

Opponent shot-category win rates read directly from `opp_shotWins` / `opp_stats`, while point-level opponent outcomes are derived as zero-sum complements of local `pointWins` and `stats` without duplicate DB columns:

| Opponent POV Metric | Formula |
| --- | --- |
| Opponent serve total / won | `oppServeTotal = local.receiveTotalPoints` / `oppServeWon = local.receiveTotalPoints - local.receiveWonPoints` |
| Opponent serve unreturned / fault | `local.receiveErrorCount` / `local.receiveOpponentFaultCount` |
| Opponent receive total / won | `oppReceiveTotal = local.serveTotalPoints` / `oppReceiveWon = local.serveTotalPoints - local.serveWonPoints` |
| Opponent receive error / opp fault | `local.serveUnreturnedCount` / `local.serveFaultCount` |
| Rally length won (`<=3`, `<=5`, `6-9`, `10+`) | `matchStats.<bucket>Count - localPointWins.<bucket>Won` |

> **Overall Win Rate (`pointOverall`):** The overall win-rate badge on Match Win Rates displays `pointOverall` — `(serve.wonShots + receive.wonShots) / (serve.decidedShots + receive.decidedShots)` — so the headline win percentage matches actual points won rather than double-weighting long multi-shot rallies.

### 6.2 Period Rollups (`PeriodCountStats`)

Combines `free_practice_days` and `matches` (`UNION ALL` in Room; in-memory merge on iOS) grouped by `DAY`, `WEEK`, `MONTH`, `YEAR`, or `ALL` (strictly local player POV):

- `matchCount`: `SUM` (`0` for `free_practice_days`, `1` for `matches`)
- `activeDaysCount`: `COUNT(DISTINCT localDate)`
- `avgSpeedMps`: Weighted mean `SUM(sumRallySpeedMps) / SUM(totalRallyShots)`
- `maxSpeedMps`, `maxTopRevPerSec`, `maxBackRevPerSec`, `maxSideRevPerSec`: `MAX(...)`

### 6.3 UI Screen Data Mapping

| UI Screen / Component | Primary Data Sources | Displayed Data |
| --- | --- | --- |
| **Today Tab** (`TodayUiState` / `ETTCounterStore`) | • `observeStatsForDate(today)` → `PeriodCountStats`<br>• `observeFreePracticeDay(today)` → `FreePracticeSummaryRow`<br>• `observeMatchesForDate(today)` → `List<MatchSummaryRow>` | Today's total rally shots, serves, FH/MID/BH ratio, spin breakdown, avg/max speed, peak top/back/side spin, today's Free Practice card, and today's Match cards (win/loss, set score `localSetsWon-opponentSetsWon`, `roundScores`, ranked badge, opponent ELO) |
| **History Tab** (`HistoryUiState` / `ETTCounterStore`) | • `PeriodCountStats` list (Day / Week / Month / Year)<br>• `observeMatchPeriodWinRates` → `MatchShotWinRateSummary`<br>• `DAY`: selected day's `FreePracticeSummaryRow` & `List<MatchSummaryRow>`<br>• `WEEK/MONTH/YEAR`: daily breakdown `daysInSelectedPeriod` | Period summary card, stacked bar chart / monthly calendar heatmap, **Match Win-Rate Breakdown card** (matches only; excludes free practice), and day/activity list |
| **FreePracticeDetailView** | • `FreePracticeSummaryRow.distribution` (`SessionDistributionSummary`)<br>• `FreePracticeSummaryRow.stats` | Omits win rates and opponent POV; displays 4 category tabs (`Zone & Spin`, `Serve Types`, `Stroke Tiers`, `Rally Length`) with **Share % and counts (`count/total`)**, plus speed/spin peaks |
| **MatchDetailView** | • `MatchSummaryRow` (`stats` / `opponentStats`, `localWinRates` / `opponentWinRates`) | Match header (result, set score, `roundScores`, timestamps, opponent name/ELO/hand) + **`[ You | <Opponent> ]` POV switch** + 4-tab win-rate breakdown (overall, serve/receive win %, unreturned/fault/receive error, per-category `wonShots/decidedShots`, rally-length win rates) + speed/spin peaks |
| **Connection Status / Banner** | • `ServerConnectionState` (`Idle`, `HostNotConfigured`, `Unreachable`, `NoLogsFound`, `Syncing`, `Synced`) | Sync progress (`fileIndex / totalFiles`), Quest IP setup prompt (Android/iOS), and connection diagnostics |
