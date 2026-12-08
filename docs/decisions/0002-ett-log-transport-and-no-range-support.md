# 0002: ETT Log Transport Limitations and Lack of Server-Side `Range` / Realtime Telemetry API

- **Status:** Accepted
- **Date:** 2026-12-08
- **Applies To:** `common/` (`HttpLogSyncManager.kt`), `ios/` (`HttpLogSyncManager.swift`), `docs/specs/log-mapping.md`

---

## Context & Investigation

We investigated two questions regarding Eleven Table Tennis (ETT) data ingestion:

1. **Whether ETT exposes a public real-time telemetry API for ball rotation/speed (`rRate`, `vel`, `pos`).**
   - Public ElevenVR Web APIs (used by community wrappers and tournament/scoreboard tools) expose only account profiles, ELO ratings, leaderboards, match history/scores, and replay share codes—not per-ball physics or spin telemetry.
   - Granular shot physics (`[Physics-BallCollisions]..postCollisionState` and `[MPMatch]` vectors) are only written locally into `ALL-*.log` when **Logging Enabled** is turned on, and served over LAN/loopback by ETT's built-in **File Sharing** HTTP server (`FileShareManager` on port `8090`).

2. **Whether ETT's `FileShareManager` supports HTTP `Range` requests or any tail/offset endpoint for incremental log downloads.**
   - Observed directly against a live ETT server (`Server: Mono-HTTPAPI/1.0` on port `8090`) via iOS sync logs, `curl`, and browser inspection of `/FileShareManager/index.html` and `/FileShareManager/app.js`:
     - **`FileShareManager/app.js` exposes only 4 HTTP endpoints:**
       - `GET /getListing?path=<encodedPath>`
       - `GET /downloadFile?path=<encodedPath>`
       - `PUT /uploadFile?path=<encodedPath>&filename=<encodedName>`
       - `DELETE /deleteFile?path=<encodedPath>`
     - **No partial-read, offset, tail, WebSocket, or SSE endpoints exist.** Even ETT's own built-in Tail viewer (`loadTailFile` in `app.js`, capped at `50 MB`) fetches the entire file via `fetch("/downloadFile?path=...", { method: "GET", cache: "no-store" })` and slices lines client-side.
     - **HTTP `Range` headers are ignored:** Both open-ended (`Range: bytes=<offset>-`) and closed (`Range: bytes=0-99`) requests to `/downloadFile` omit `Accept-Ranges` and return `HTTP/1.1 200 OK` with `Content-Length` equal to the full file size.

---

## Decision

1. **Expect `HTTP 200 OK` full-file responses from `FileShareManager` as the normal upstream behavior.**
   - When an active `ALL-*.log` file grows (`remoteFile.sizeBytes != existingWatermark.lastByteOffset`), `FileShareManager` transfers the full file over HTTP regardless of the `Range` header.
   - ETTCounter minimizes unnecessary transfers and duplicate work by:
     - Checking `sizeBytes == lastByteOffset` from `/getListing?path=logs` and skipping `/downloadFile` completely when unchanged, and skipping finalized non-latest files (`isFinalized == true`).
     - Skipping already-processed bytes client-side (`skipExactBytes` on Android/Meta Quest; `data.dropFirst(Int(offset))` on iOS) before feeding `EttLogParser`, so old lines are never re-parsed or duplicated.

2. **Retain `Range: bytes=<offset>-` and `206` / `416` handling as harmless forward-compatibility.**
   - `Mono-HTTPAPI/1.0` ignores `Range` cleanly and returns `200`, so keeping the `Range` header and `206` branch costs nothing and will automatically avoid full-file downloads if For Fun Labs adds `Range` support in a future ETT update.

3. **Keep transport/memory realities in mind for future optimization:**
   - **Bandwidth:** Polling an actively growing 30 MB log over Wi-Fi transfers 30 MB per changed poll; polling intervals and manual refresh behavior must account for this.
   - **iOS memory:** Android/Meta Quest (`HttpLogSyncManager.kt`) streams `InputStream` and discards bytes up to `offset` before parsing, whereas iOS (`HttpLogSyncManager.swift`) currently buffers the full `200` `Data` payload via `URLSession.data(for:)` before calling `dropFirst(Int(offset))`. If large active logs cause memory pressure on iOS, switching the iOS `200` path to `URLSession.bytes(for:)` will avoid holding the full file in RAM.
