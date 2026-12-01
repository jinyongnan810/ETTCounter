# Known Issues (Upstream Eleven Table Tennis Log Limitations)

This document tracks known limitations caused by Eleven Table Tennis (`ALL-*.log`) output itself rather than ETTCounter parsing or aggregation bugs.

## 1. Opponent Handedness Cannot Be Detected for Pico Headsets (`Neo3_L` / `Neo4_L`)

- **Symptom:**
  - In `MatchDetail` -> `Opponent` POV, the dominant hand badge `(RH)` / `(LH)` is omitted for Pico opponents (whereas Meta Quest opponents show `(RH)` or `(LH)`).
  - If the Pico opponent is left-handed, Opponent POV falls back to right-handed (`RIGHT`), inverting their Forehand / Backhand contact zones and Pendulum / Reverse Pendulum serve classifications.
- **Root Cause (ETT Log Behavior):**
  - For Meta Quest opponents, ETT spawns only the free-hand (non-paddle) controller trackable prefab (`Quest3TouchLeftModel(<player>)` for right-handed players, `Quest3TouchRightModel(<player>)` for left-handed players).
  - For Pico opponents (`Pico Neo 3`, `Pico 4`), ETT logs `OnEnable Trackable Prefab:Neo3_L(<player>)` / `OnEnable Trackable Prefab:Neo4_L(<player>)` without exposing a reliable dominant-hand indicator in `ALL-*.log`.
- **Status:** Known upstream limitation — no reliable workaround from `ALL-*.log` alone.

## 2. Rare Incomplete Final Set Score (`1–0` Instead of `2–0`)

- **Symptom:**
  - Occasionally a best-of-3 match won in straight sets is recorded with completed set count `1–0` and score e.g. `11-7, 10-4`, even though `MatchFinished.Winner` correctly marks the match as a `WIN`.
- **Root Cause (ETT Log Behavior):**
  - In rare matches, ETT terminates the match and emits `MatchFinished` before emitting the final `Snapshot reads` update, and omits the match-winning point from `MatchFinished.Rounds` (leaving the second set at `10` instead of `11`).
- **Status:** Known upstream limitation — `isWinner` reflects the authoritative `MatchFinished` winner, while displayed set scores reflect the latest scores present in the log.
