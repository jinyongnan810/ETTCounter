# Sample ETT Logs

This directory contains real Eleven Table Tennis (`ALL-*.log`) sample logs preserved for parser investigation and regression reference.

## `custom-room-practice-sample.log`

- **Original filename:** `ALL-12.05.2026.9.57.46.PM.log`
- **ETT version:** `0.452.0`
- **Time span:** `2026-12-05 21:57:46` – `2026-12-06 00:16:05` (143,680 lines)
- **Local player:** `kinn` (`Id: "304879"`)
- **Room:** Custom room `custom_ettjapan` (`MultiplayerFreeHitActivity`)
- **Other room participants:** `hanahana` (`123277`), `snsn` (`140923`), `Kaiha` (`1745`)

### Why This Sample Exists

This log reproduces two multi-user custom-room behaviors in ETT logs that `EttLogParser` must filter out:

1. **Spectating a third-party match (`23:07:07` – `23:14:32`)**
   - While `kinn` was in the room, `Kaiha` (`HomeUserId: "1745"`, Team `0`) and `snsn` (`AwayUserId: "140923"`, Team `1`) played an unranked 3-set match (`MatchId: "79091546"`, final score `6-11, 12-10, 10-12`, winner `snsn`).
   - ETT still logs `FullSnapshot reads` (line 72896), `MoveUserIntoPosition(Spectator)` (line 72972), `MatchCreated` (line 73180), `MPMatch` ball toss/hit packets, `Remote Response` events, `Snapshot reads`, and `MatchFinished` (line 84301) for spectators.
   - `EttLogParser` must verify that `localPlayerId` / `localPlayerName` is actually one of the match participants before tracking a match or reading `Snapshot` scores.

2. **Remote-only free-practice rallies while sitting out (e.g., `22:55`, `23:45` – `00:15`)**
   - In `MultiplayerFreeHitActivity` with 3+ players, when two other users rally at the table while the local player is not hitting (`Sending ball hit` = 0, `tableSide` still `TableSideA`), ETT logs `Received ball toss from opponent` and `Received ball hit from opponent` for both players' shots.
   - `EttLogParser` must ignore `Received ball toss` / `Received ball hit` while `Spectator` and require at least one local hit (`freePracticeHasLocalHit`) before committing a free-practice rally or updating `bestRallyStreak`.

## `ranked-custom-matches.log`

- **Original filename:** `ALL-11.24.2026.7.20.40.PM.log`
- **ETT version:** `0.436.37`
- **Time span:** `2026-11-24 19:20:40` – `2026-11-24 20:10:20` (225,554 lines)
- **Local player:** `kinn` (`Id: "304879"`)
- **Session contents:** Single-player AI practice (`SingleplayerMatchActivity`) followed by 9 completed multiplayer matches (`Ranked: "False"`, `IsAutoMatched: "False"`) against `crazydino123`, `QuirkySeal1657` (x3), `camera-acc`, `PicoFanskes` (x3), and `Suezo`.

### Why This Sample Exists

This log serves as a baseline reference for standard local-player match and practice parsing:

1. **`MyCollision` + `MPMatch` deduplication**
   - Contains 3,714 `MyCollision:` blocks alongside `[MPMatch]Sending ball hit to opponent:` lines used to verify same-frame/position deduplication.
2. **`Snapshot reads` vs. `MatchFinished.Rounds` precedence**
   - In 7 of the 9 matches, `MatchFinished.Rounds` stops at `10` points on the final set (omitting the match-winning 11th point), while `Snapshot reads` (435 occurrences) records the complete final score.
3. **Opponent headset trackables**
   - Includes Meta Quest opponent controller prefabs (`Quest3Touch*`) for dominant-hand inference and a Pico 4 opponent (`PicoFanskes`, `Neo4_*`) illustrating the upstream Pico handedness limitation.

## `solo-ball-machine-sample.log`

- **Original filename:** `ALL-12.13.2026.4.41.54.PM.log` (excerpt: lines 1–7,000 of 22,138)
- **ETT version:** `0.464.0`
- **Time span:** `2026-12-13 16:41:54` – `2026-12-13 16:47:20`
- **Local player:** `kinn` (`Id: "304879"`)
- **Mode:** Single-player Ball Machine (`GAME STATE PREV Home CURRENT ballMachine`)

### Why This Sample Exists

This excerpt captures single-player Ball Machine behavior:

1. **Ball machine launches logged as `Sending ball toss to opponent`**
   - Every machine launch emits `[MPMatch]Sending ball toss to opponent:` from the opposite half (`z > 0` shooting toward `-Z`), frequently with `v.y > 0.5` (and occasionally `v.y <= 0.5`), followed ~300–350 ms later by `[Physics-BallCollisions]` + `[MPMatch]Sending ball hit to opponent:`.
   - `EttLogParser` must recognize `ballMachine` state / `BallLauncherMesh` / opposite-side launcher feeds so returns are classified as `ballMachineCount` rather than serves or rallies.
2. **Startup `MirrorPongManager(Clone)` interaction**
   - Includes `OnEnable Trackable Prefab:MirrorPongManager(Clone)` on Home startup before entering `ballMachine`, requiring `inMirrorPractice` to clear when `ballMachine` / `BallLauncherMesh` starts.

## `custom-room-ball-machine-sample.log`

- **Original filename:** `ALL-12.12.2026.10.01.46.PM.log` (excerpt: startup lines 1–5,200 + custom-room ball-machine window lines 84,700–112,000 of 153,331)
- **ETT version:** `0.464.0`
- **Time span:** `2026-12-12 22:01:46` – `22:02:06` (startup) and `22:58:13` – `23:20:03` (custom room)
- **Local player:** `kinn` (`Id: "304879"`)
- **Room:** Multiplayer custom room (`FreeHit_MP` / `MultiplayerFreeHitActivity`) with `snsn` (`140923`)

### Why This Sample Exists

This excerpt reproduces multiplayer custom-room Ball Machine cases for self-filtering:

1. **Local `BallLauncherMesh` summoned while a remote player hits (`23:01` – `23:12`)**
   - `kinn` enables `BallLauncherMesh` (no username suffix, `304879`) and emits `Sending ball toss` launches while `snsn` returns them (`Received ball hit from opponent`). `EttLogParser` must ignore `Received ball hit` and not count `snsn`'s returns for `kinn`.
2. **Remote `BallLauncherMesh(snsn)` trackable & feeds (`23:16` – `23:17`)**
   - `snsn` enables `BallLauncherMesh(snsn)` (`id:33,5620,140923`), whose launches appear as `[MPMatch]Received ball hit from opponent` originating at the launcher position (`(-0.0, 0.931, 1.681)`), followed by `Destroying prefab ... name:BallLauncherMesh and owner:snsn`.

## `echo-mode-sample.log`

- **Original filename:** `ALL-12.16.2026.5.55.50.PM.log` (excerpt: startup lines 1–3,900 + Echo Mode window lines 53,730–55,097 of 92,026)
- **ETT version:** `0.467.0`
- **Time span:** `2026-12-16 17:55:50` – `17:55:58` (startup) and `18:27:50` – `18:32:50` (Echo Mode + transition to Ball Machine)
- **Local player:** `kinn` (`Id: "304879"`)
- **Mode:** Echo Mode (`GAME STATE PREV Home CURRENT echoMachine`) followed by Ball Machine (`GAME STATE PREV echoMachine CURRENT ballMachine`)

### Why This Sample Exists

This excerpt captures Echo Mode behavior and how it differs from Ball Machine:

1. **Echo Mode collision logging (`18:27:50` – `18:31:06`)**
   - Enters `CURRENT echoMachine` and spawns `EchoMachineBall` (`Running collectListeners for EchoMachineBall` / `Actually destroying the fun ball component for game object: EchoMachineBall`) across two rounds.
   - Unlike Ball Machine or regular play, Echo Mode emits `[Physics-BallCollisions]..postCollisionState:{pos:(...),vel:(...),rRate:(...)}` without `[GameLogic] ... MyCollision:` or `[MPMatch]Sending ball hit to opponent:`.
   - Includes 45 `postCollisionState` collisions across the two rounds (44 valid forward returns and 1 backward mishit with `vel.z = -2.128` filtered out by `StrokeClassifier`).
2. **Transition back to Ball Machine (`18:32:40` – `18:32:50`)**
   - Switches from `echoMachine` to `ballMachine`, demonstrating the transition back to standard `Sending ball toss` + `postCollisionState` + `Sending ball hit` logging without double-counting.

