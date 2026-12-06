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

