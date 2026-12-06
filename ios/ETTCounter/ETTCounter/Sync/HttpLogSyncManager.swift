import Foundation

/// Summary returned by a single HTTP sync cycle across all remote Quest log files.
nonisolated struct SyncCycleResult: Sendable {
    /// Final connection/sync state after the cycle completes.
    let connectionState: ServerConnectionState
    /// Total newly ingested local shots across all synced files.
    let newlyIngestedShotCount: Int
    /// Latest opponent name from the active log file, if in a match.
    let latestOpponent: String?
    /// Latest opponent ELO from the active log file, if in a match.
    let latestOpponentElo: String?
    /// Current rally streak from the latest log file.
    let latestRallyStreak: Int
    /// Best rally streak seen in the latest log file.
    let latestBestRallyStreak: Int
}

/// Actor managing incremental HTTP Range log downloads, parser reuse, and watermark caching.
actor HttpLogSyncManager {
    /// Ephemeral uncached URLSession configured for LAN log polling.
    private let session: URLSession
    /// Timezone used for parsing log file names and line timestamps.
    private let timeZone: TimeZone

    /// Active EttLogParser instances keyed by log filename.
    private var parsers: [String: EttLogParser] = [:]
    /// Cached per-file ingestion watermarks loaded from SwiftData.
    private var cachedWatermarks: [String: IngestedFileSnapshot] = [:]
    /// Non-latest log files already finalized so they are skipped on future polls.
    private var finalizedNonLatestFiles: Set<String> = []
    /// Tracks whether initial watermarks have been loaded from SwiftData.
    private var watermarksLoaded: Bool = false

    /// Dominant hand carried forward from earlier log files in the session.
    private var carriedHand: DominantHand?
    /// Table side carried forward across log file rotations.
    private var carriedSide: TableSide = .spectator
    /// Local player user ID carried forward across log files.
    private var carriedLocalPlayerId: String?
    /// Local player username carried forward across log files.
    private var carriedLocalPlayerName: String?

    /// Mutual-exclusion flag serializing sync, reset, and endpoint-change operations.
    private var isSyncLocked: Bool = false
    /// FIFO queue of continuations waiting to acquire `isSyncLocked`.
    private var lockWaiters: [CheckedContinuation<Void, Never>] = []

    /// Initializes the ephemeral URLSession and stores the target timezone.
    init(timeZone: TimeZone = .current) {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 15
        config.timeoutIntervalForResource = 60
        config.waitsForConnectivity = true
        session = URLSession(configuration: config)
        self.timeZone = timeZone
    }

    /// Executes an HTTP request with Local Network permission wait-probe diagnostics.
    private func fetchData(for request: URLRequest) async throws -> (Data, URLResponse) {
        let delegate = ConnectivityWaitDelegate()
        defer { delegate.cleanup() }
        do {
            let result = try await session.data(for: request, delegate: delegate)
            try Task.checkCancellation()
            return result
        } catch is CancellationError {
            throw SyncFetchError.cancelled
        } catch let urlErr as URLError where urlErr.code == .cancelled {
            if Task.isCancelled {
                throw SyncFetchError.cancelled
            }
            switch delegate.cancellationReason {
            case .localNetworkDenied:
                throw SyncFetchError.localNetworkDenied
            case let .networkUnavailable(reason):
                throw SyncFetchError.unreachable(reason)
            case nil:
                throw SyncFetchError.cancelled
            }
        } catch {
            if Task.isCancelled {
                throw SyncFetchError.cancelled
            }
            if delegate.cancellationReason == .localNetworkDenied ||
                delegate.sawLocalNetworkDenied ||
                LocalNetworkDiagnostics.isLocalNetworkDeniedError(error)
            {
                throw SyncFetchError.localNetworkDenied
            }
            if let urlErr = error as? URLError,
               urlErr.code == .notConnectedToInternet,
               let url = request.url,
               await LocalNetworkDiagnostics.probeIsLocalNetworkDenied(for: url)
            {
                throw SyncFetchError.localNetworkDenied
            }
            throw SyncFetchError.unreachable(error.localizedDescription)
        }
    }

    /// Serializes async actor operations using a cooperative FIFO lock so actor reentrancy cannot overlap syncs.
    private func withSyncLock<T>(_ operation: () async throws -> T) async rethrows -> T {
        if isSyncLocked {
            await withCheckedContinuation { continuation in
                lockWaiters.append(continuation)
            }
        }
        isSyncLocked = true
        defer {
            if !lockWaiters.isEmpty {
                let next = lockWaiters.removeFirst()
                next.resume()
            } else {
                isSyncLocked = false
            }
        }
        return try await operation()
    }

    /// Clears all in-memory parsers, watermarks, and carried player metadata after wiping history.
    func resetRuntimeState() async {
        await withSyncLock {
            parsers.removeAll()
            cachedWatermarks.removeAll()
            finalizedNonLatestFiles.removeAll()
            watermarksLoaded = false
            carriedHand = nil
            carriedSide = .spectator
            carriedLocalPlayerId = nil
            carriedLocalPlayerName = nil
        }
    }

    /// Drops active parsers and finalized-file skips when switching Quest endpoints.
    func onEndpointChanged() async {
        await withSyncLock {
            parsers.removeAll()
            finalizedNonLatestFiles.removeAll()
        }
    }

    /// Runs a serialized incremental sync pass against the Quest HTTP log server.
    func syncOnce(
        baseUrl: String?,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000.0),
        loadWatermarks: @MainActor () -> [IngestedFileSnapshot],
        upsertWatermark: @MainActor (IngestedFileSnapshot) -> Void,
        commitBatch: @MainActor ([MatchBatchUpdate], [FreePracticeDayDelta], IngestedFileSnapshot) -> Void,
        onProgressState: @MainActor (ServerConnectionState) -> Void
    ) async -> SyncCycleResult {
        await withSyncLock {
            await syncOnceLocked(
                baseUrl: baseUrl,
                nowMs: nowMs,
                loadWatermarks: loadWatermarks,
                upsertWatermark: upsertWatermark,
                commitBatch: commitBatch,
                onProgressState: onProgressState
            )
        }
    }

    /// Core locked sync implementation: fetches file listing, skips finalized files, and tails updates.
    private func syncOnceLocked(
        baseUrl: String?,
        nowMs: Int64,
        loadWatermarks: @MainActor () -> [IngestedFileSnapshot],
        upsertWatermark: @MainActor (IngestedFileSnapshot) -> Void,
        commitBatch: @MainActor ([MatchBatchUpdate], [FreePracticeDayDelta], IngestedFileSnapshot) -> Void,
        onProgressState: @MainActor (ServerConnectionState) -> Void
    ) async -> SyncCycleResult {
        // Step 1: Validate task cancellation and normalize the base listing URL.
        if Task.isCancelled {
            return SyncCycleResult(
                connectionState: .idle,
                newlyIngestedShotCount: 0,
                latestOpponent: nil,
                latestOpponentElo: nil,
                latestRallyStreak: 0,
                latestBestRallyStreak: 0
            )
        }
        let trimmedBase = baseUrl?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        var rootBase = trimmedBase
        while rootBase.hasSuffix("/") { rootBase.removeLast() }

        guard !rootBase.isEmpty, let listingUrl = URL(string: "\(rootBase)/getListing?path=logs") else {
            return SyncCycleResult(
                connectionState: .hostNotConfigured,
                newlyIngestedShotCount: 0,
                latestOpponent: nil,
                latestOpponentElo: nil,
                latestRallyStreak: 0,
                latestBestRallyStreak: 0
            )
        }

        // Step 2: Fetch and parse `/getListing?path=logs`, mapping HTTP/network failures to connection states.
        let remoteFiles: [RemoteLogFile]
        do {
            var request = URLRequest(url: listingUrl)
            request.httpMethod = "GET"
            request.cachePolicy = .reloadIgnoringLocalCacheData
            request.timeoutInterval = 5
            let (data, response) = try await fetchData(for: request)
            try Task.checkCancellation()
            guard let httpResp = response as? HTTPURLResponse else {
                return SyncCycleResult(
                    connectionState: .unreachable(reason: "Invalid response", endpoint: rootBase),
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            }
            if (200 ..< 300).contains(httpResp.statusCode) {
                let body = String(data: data, encoding: .utf8) ?? ""
                remoteFiles = HttpDirectoryParser.parseFileShareListingJson(body, timeZone: timeZone)
            } else if httpResp.statusCode == 404 {
                return SyncCycleResult(
                    connectionState: .noLogsFound,
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            } else {
                return SyncCycleResult(
                    connectionState: .unreachable(reason: "HTTP \(httpResp.statusCode)", endpoint: rootBase),
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            }
        } catch let fetchErr as SyncFetchError {
            switch fetchErr {
            case .cancelled:
                return SyncCycleResult(
                    connectionState: .idle,
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            case .localNetworkDenied:
                return SyncCycleResult(
                    connectionState: .localNetworkDenied(endpoint: rootBase),
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            case let .unreachable(reason):
                return SyncCycleResult(
                    connectionState: .unreachable(reason: reason, endpoint: rootBase),
                    newlyIngestedShotCount: 0,
                    latestOpponent: nil,
                    latestOpponentElo: nil,
                    latestRallyStreak: 0,
                    latestBestRallyStreak: 0
                )
            }
        } catch is CancellationError {
            return SyncCycleResult(
                connectionState: .idle,
                newlyIngestedShotCount: 0,
                latestOpponent: nil,
                latestOpponentElo: nil,
                latestRallyStreak: 0,
                latestBestRallyStreak: 0
            )
        } catch {
            return SyncCycleResult(
                connectionState: .unreachable(reason: error.localizedDescription, endpoint: rootBase),
                newlyIngestedShotCount: 0,
                latestOpponent: nil,
                latestOpponentElo: nil,
                latestRallyStreak: 0,
                latestBestRallyStreak: 0
            )
        }

        if remoteFiles.isEmpty {
            return SyncCycleResult(
                connectionState: .noLogsFound,
                newlyIngestedShotCount: 0,
                latestOpponent: nil,
                latestOpponentElo: nil,
                latestRallyStreak: 0,
                latestBestRallyStreak: 0
            )
        }

        // Step 3: Lazy-load persisted file watermarks once from SwiftData.
        if !watermarksLoaded {
            let loaded = await loadWatermarks()
            for wm in loaded {
                cachedWatermarks[wm.fileName] = wm
                if let id = wm.lastLocalPlayerId { carriedLocalPlayerId = id }
                if let name = wm.lastLocalPlayerName { carriedLocalPlayerName = name }
            }
            watermarksLoaded = true
        }

        var syncedShotCount = 0
        var latestOpponent: String?
        var latestOpponentElo: String?
        var latestRallyStreak = 0
        var latestBestRallyStreak = 0
        var finalState: ServerConnectionState = .noLogsFound
        var lastFailureReason: String?
        var latestFileFailureReason: String?

        // Step 4: Count files requiring sync in this pass so progress ignores previously synced history.
        let totalFiles = remoteFiles.count
        let lastIndex = totalFiles - 1
        let pendingFileCount = remoteFiles.enumerated().reduce(into: 0) { count, entry in
            let (idx, file) = entry
            if !shouldSkipFile(
                remoteFile: file,
                isLatestFile: idx == lastIndex,
                existingWatermark: cachedWatermarks[file.fileName]
            ) {
                count += 1
            }
        }
        var pendingFileIndex = 0
        for (index, remoteFile) in remoteFiles.enumerated() {
            if Task.isCancelled {
                return SyncCycleResult(
                    connectionState: .idle,
                    newlyIngestedShotCount: syncedShotCount,
                    latestOpponent: latestOpponent,
                    latestOpponentElo: latestOpponentElo,
                    latestRallyStreak: latestRallyStreak,
                    latestBestRallyStreak: latestBestRallyStreak
                )
            }
            let isLatestFile = index == totalFiles - 1

            if !isLatestFile, finalizedNonLatestFiles.contains(remoteFile.fileName) {
                parsers.removeValue(forKey: remoteFile.fileName)
                continue
            }

            let existingWatermark = cachedWatermarks[remoteFile.fileName]
            let sizeMatchesOffset = existingWatermark != nil &&
                remoteFile.sizeBytes != nil &&
                remoteFile.sizeBytes == existingWatermark?.lastByteOffset

            if existingWatermark?.isFinalized == true, !isLatestFile {
                if let rawHand = existingWatermark?.lastPaddleHand, let hand = DominantHand(rawValue: rawHand) {
                    carriedHand = hand
                }
                if let rawSide = existingWatermark?.lastTableSide, let side = TableSide(rawValue: rawSide) {
                    carriedSide = side
                }
                carriedLocalPlayerId = existingWatermark?.lastLocalPlayerId ?? carriedLocalPlayerId
                carriedLocalPlayerName = existingWatermark?.lastLocalPlayerName ?? carriedLocalPlayerName
                finalizedNonLatestFiles.insert(remoteFile.fileName)
                parsers.removeValue(forKey: remoteFile.fileName)
                continue
            }

            if sizeMatchesOffset, let wm = existingWatermark {
                if !isLatestFile, !wm.isFinalized {
                    let finalizedWm = IngestedFileSnapshot(
                        fileName: wm.fileName,
                        fileStartTimeMs: wm.fileStartTimeMs,
                        lastByteOffset: wm.lastByteOffset,
                        lastWallTimeMs: wm.lastWallTimeMs,
                        lastElapsedMs: wm.lastElapsedMs,
                        lastFrame: wm.lastFrame,
                        lastPaddleHand: wm.lastPaddleHand,
                        lastTableSide: wm.lastTableSide,
                        isFinalized: true,
                        updatedAtMs: nowMs,
                        lastLocalPlayerId: wm.lastLocalPlayerId,
                        lastLocalPlayerName: wm.lastLocalPlayerName,
                        activeMatchId: wm.activeMatchId,
                        activeOpponent: wm.activeOpponent,
                        activeOpponentElo: wm.activeOpponentElo,
                        activeOpponentHand: wm.activeOpponentHand
                    )
                    await upsertWatermark(finalizedWm)
                    cachedWatermarks[remoteFile.fileName] = finalizedWm
                }
                if let rawHand = wm.lastPaddleHand, let hand = DominantHand(rawValue: rawHand) {
                    carriedHand = hand
                }
                if let rawSide = wm.lastTableSide, let side = TableSide(rawValue: rawSide) {
                    carriedSide = side
                }
                carriedLocalPlayerId = wm.lastLocalPlayerId ?? carriedLocalPlayerId
                carriedLocalPlayerName = wm.lastLocalPlayerName ?? carriedLocalPlayerName
                if !isLatestFile {
                    finalizedNonLatestFiles.insert(remoteFile.fileName)
                    parsers.removeValue(forKey: remoteFile.fileName)
                } else {
                    finalState = .synced(activeFileName: remoteFile.fileName, tableSide: carriedSide, detectedHand: carriedHand)
                }
                continue
            }

            pendingFileIndex += 1
            let progress = ServerConnectionState.syncing(
                currentFile: remoteFile.fileName,
                fileIndex: pendingFileIndex,
                totalFiles: pendingFileCount
            )
            await onProgressState(progress)

            do {
                let outcome = try await syncSingleFile(
                    rootBase: rootBase,
                    remoteFile: remoteFile,
                    existingWatermark: existingWatermark,
                    isLatestFile: isLatestFile,
                    nowMs: nowMs,
                    commitBatch: commitBatch
                )
                switch outcome {
                case let .success(fileResult):
                    syncedShotCount += fileResult.insertedShotCount
                    if !isLatestFile {
                        finalizedNonLatestFiles.insert(remoteFile.fileName)
                    }
                    if isLatestFile {
                        latestOpponent = fileResult.opponent
                        latestOpponentElo = fileResult.opponentElo
                        latestRallyStreak = fileResult.rallyStreak
                        latestBestRallyStreak = fileResult.bestRallyStreak
                    }
                    finalState = .synced(
                        activeFileName: remoteFile.fileName,
                        tableSide: fileResult.tableSide,
                        detectedHand: fileResult.detectedHand
                    )
                case let .failure(reason):
                    lastFailureReason = reason
                    if isLatestFile {
                        latestFileFailureReason = reason
                    }
                case .localNetworkDenied:
                    return SyncCycleResult(
                        connectionState: .localNetworkDenied(endpoint: rootBase),
                        newlyIngestedShotCount: syncedShotCount,
                        latestOpponent: latestOpponent,
                        latestOpponentElo: latestOpponentElo,
                        latestRallyStreak: latestRallyStreak,
                        latestBestRallyStreak: latestBestRallyStreak
                    )
                }
            } catch is CancellationError {
                return SyncCycleResult(
                    connectionState: .idle,
                    newlyIngestedShotCount: syncedShotCount,
                    latestOpponent: latestOpponent,
                    latestOpponentElo: latestOpponentElo,
                    latestRallyStreak: latestRallyStreak,
                    latestBestRallyStreak: latestBestRallyStreak
                )
            } catch {
                lastFailureReason = error.localizedDescription
                if isLatestFile {
                    latestFileFailureReason = error.localizedDescription
                }
            }
        }

        // Step 5: Resolve final connection state (surfacing latest-file errors) and return summary.
        if let latestErr = latestFileFailureReason {
            finalState = .unreachable(reason: latestErr, endpoint: rootBase)
        } else if case .noLogsFound = finalState {
            if let err = lastFailureReason {
                finalState = .unreachable(reason: err, endpoint: rootBase)
            } else if let latest = remoteFiles.last {
                finalState = .synced(activeFileName: latest.fileName, tableSide: carriedSide, detectedHand: carriedHand)
            }
        }

        return SyncCycleResult(
            connectionState: finalState,
            newlyIngestedShotCount: syncedShotCount,
            latestOpponent: latestOpponent,
            latestOpponentElo: latestOpponentElo,
            latestRallyStreak: latestRallyStreak,
            latestBestRallyStreak: latestBestRallyStreak
        )
    }

    /// Returns true when a remote file is already finalized or unchanged at its persisted byte offset.
    private func shouldSkipFile(
        remoteFile: RemoteLogFile,
        isLatestFile: Bool,
        existingWatermark: IngestedFileSnapshot?
    ) -> Bool {
        if !isLatestFile, finalizedNonLatestFiles.contains(remoteFile.fileName) {
            return true
        }
        if existingWatermark?.isFinalized == true, !isLatestFile {
            return true
        }
        guard let existingWatermark, let sizeBytes = remoteFile.sizeBytes else {
            return false
        }
        return sizeBytes == existingWatermark.lastByteOffset
    }

    /// Outcome of downloading and parsing a single remote log file.
    private enum FileSyncOutcome {
        /// Sync succeeded with parsed summary metrics.
        case success(FileSyncResult)
        /// Non-fatal file-level HTTP or parse error.
        case failure(String)
        /// Request blocked by iOS Local Network permission.
        case localNetworkDenied
    }

    /// Per-file sync metrics surfaced back to the sync loop.
    private struct FileSyncResult {
        /// Number of new local shots ingested from this chunk.
        let insertedShotCount: Int
        /// Local player's table side after processing the chunk.
        let tableSide: TableSide
        /// Detected dominant hand after processing the chunk.
        let detectedHand: DominantHand?
        /// Active opponent username at chunk end, if any.
        let opponent: String?
        /// Active opponent ELO at chunk end, if any.
        let opponentElo: String?
        /// Active rally streak at chunk end.
        let rallyStreak: Int
        /// Best rally streak seen in this file.
        let bestRallyStreak: Int
    }

    /// Downloads new bytes from a single log file using HTTP Range requests, parses complete lines, and commits deltas.
    private func syncSingleFile(
        rootBase: String,
        remoteFile: RemoteLogFile,
        existingWatermark: IngestedFileSnapshot?,
        isLatestFile: Bool,
        nowMs: Int64,
        commitBatch: @MainActor ([MatchBatchUpdate], [FreePracticeDayDelta], IngestedFileSnapshot) -> Void
    ) async throws -> FileSyncOutcome {
        // Step 1: Compute byte offset (resetting if remote file shrank) and build Range download request.
        var offset: Int64 = existingWatermark?.lastByteOffset ?? 0
        if let sizeBytes = remoteFile.sizeBytes, sizeBytes < offset {
            offset = 0
            parsers.removeValue(forKey: remoteFile.fileName)
        }

        var allowedChars = CharacterSet.urlQueryAllowed
        allowedChars.remove(charactersIn: "&+=?")
        let encodedPath = remoteFile.remotePath.addingPercentEncoding(withAllowedCharacters: allowedChars) ?? remoteFile.remotePath
        guard let fileUrl = URL(string: "\(rootBase)/downloadFile?path=\(encodedPath)") else {
            return .failure("Invalid URL")
        }

        var request = URLRequest(url: fileUrl)
        request.httpMethod = "GET"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        if offset > 0 {
            request.setValue("bytes=\(offset)-", forHTTPHeaderField: "Range")
        }

        // Step 2: Obtain or recreate an EttLogParser seeded with resume state from the watermark.
        let effectiveWatermark = existingWatermark.map {
            IngestedFileSnapshot(
                fileName: $0.fileName,
                fileStartTimeMs: $0.fileStartTimeMs,
                lastByteOffset: offset,
                lastWallTimeMs: $0.lastWallTimeMs,
                lastElapsedMs: $0.lastElapsedMs,
                lastFrame: $0.lastFrame,
                lastPaddleHand: $0.lastPaddleHand,
                lastTableSide: $0.lastTableSide,
                isFinalized: $0.isFinalized,
                updatedAtMs: $0.updatedAtMs,
                lastLocalPlayerId: $0.lastLocalPlayerId,
                lastLocalPlayerName: $0.lastLocalPlayerName,
                activeMatchId: $0.activeMatchId,
                activeOpponent: $0.activeOpponent,
                activeOpponentElo: $0.activeOpponentElo,
                activeOpponentHand: $0.activeOpponentHand
            )
        }
        let resumeFromOffset = offset > 0
        let parser = getOrCreateParser(
            remoteFile: remoteFile,
            watermark: effectiveWatermark,
            useTimestampWatermark: !resumeFromOffset && existingWatermark != nil,
            initialLocalPlayerId: effectiveWatermark?.lastLocalPlayerId ?? carriedLocalPlayerId,
            initialLocalPlayerName: effectiveWatermark?.lastLocalPlayerName ?? carriedLocalPlayerName,
            initialActiveMatchId: resumeFromOffset ? effectiveWatermark?.activeMatchId : nil,
            initialOpponent: resumeFromOffset ? effectiveWatermark?.activeOpponent : nil,
            initialOpponentElo: resumeFromOffset ? effectiveWatermark?.activeOpponentElo : nil,
            initialOpponentHand: resumeFromOffset
                ? effectiveWatermark?.activeOpponentHand.flatMap(DominantHand.init(rawValue:))
                : nil
        )

        // Step 3: Download file bytes, handle 206/200/416 responses, and feed complete lines to the parser.
        var parserTouched = false
        let bytesConsumed: Int64
        do {
            let (data, response) = try await fetchData(for: request)
            try Task.checkCancellation()
            guard let httpResp = response as? HTTPURLResponse else {
                return .failure("Invalid response")
            }
            switch httpResp.statusCode {
            case 206:
                bytesConsumed = consumeData(data, parser: parser) { parserTouched = true }
            case 200:
                if offset > 0 {
                    if Int64(data.count) > offset {
                        bytesConsumed = consumeData(data.dropFirst(Int(offset)), parser: parser) { parserTouched = true }
                    } else {
                        bytesConsumed = 0
                    }
                } else {
                    bytesConsumed = consumeData(data, parser: parser) { parserTouched = true }
                }
            case 416:
                let contentRange = httpResp.value(forHTTPHeaderField: "Content-Range")
                let totalLen = contentRange?.split(separator: "/").last.flatMap { Int64($0) }
                if let totalLen, totalLen < offset {
                    parsers.removeValue(forKey: remoteFile.fileName)
                    let resetWm = existingWatermark.map {
                        IngestedFileSnapshot(
                            fileName: $0.fileName,
                            fileStartTimeMs: $0.fileStartTimeMs,
                            lastByteOffset: 0,
                            lastWallTimeMs: $0.lastWallTimeMs,
                            lastElapsedMs: $0.lastElapsedMs,
                            lastFrame: $0.lastFrame,
                            lastPaddleHand: $0.lastPaddleHand,
                            lastTableSide: $0.lastTableSide,
                            isFinalized: $0.isFinalized,
                            updatedAtMs: $0.updatedAtMs,
                            lastLocalPlayerId: $0.lastLocalPlayerId,
                            lastLocalPlayerName: $0.lastLocalPlayerName,
                            activeMatchId: $0.activeMatchId,
                            activeOpponent: $0.activeOpponent,
                            activeOpponentElo: $0.activeOpponentElo,
                            activeOpponentHand: $0.activeOpponentHand
                        )
                    }
                    return try await syncSingleFile(
                        rootBase: rootBase,
                        remoteFile: remoteFile,
                        existingWatermark: resetWm,
                        isLatestFile: isLatestFile,
                        nowMs: nowMs,
                        commitBatch: commitBatch
                    )
                }
                bytesConsumed = 0
            default:
                return .failure("HTTP \(httpResp.statusCode)")
            }
        } catch let fetchErr as SyncFetchError {
            switch fetchErr {
            case .cancelled:
                throw CancellationError()
            case .localNetworkDenied:
                return .localNetworkDenied
            case let .unreachable(reason):
                return .failure(reason)
            }
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            return .failure(error.localizedDescription)
        }

        if Task.isCancelled {
            if parserTouched {
                parsers.removeValue(forKey: remoteFile.fileName)
            }
            throw CancellationError()
        }

        // Step 4: Drain parsed deltas, build the updated watermark, and commit changes to SwiftData.
        let newOffset = offset + bytesConsumed
        let output = parser.drainOutput()
        carriedHand = output.detectedHand ?? carriedHand
        carriedSide = output.tableSide
        carriedLocalPlayerId = output.localPlayerId ?? carriedLocalPlayerId
        carriedLocalPlayerName = output.localPlayerName ?? carriedLocalPlayerName

        let fileStartMs: Int64 = if remoteFile.fileStartTimeMs > 0 {
            remoteFile.fileStartTimeMs
        } else if let existingStart = existingWatermark?.fileStartTimeMs, existingStart > 0 {
            existingStart
        } else {
            nowMs
        }

        let isFinalized = !isLatestFile || output.closedFileSeen
        let newWatermark = IngestedFileSnapshot(
            fileName: remoteFile.fileName,
            fileStartTimeMs: fileStartMs,
            lastByteOffset: newOffset,
            lastWallTimeMs: output.lastWallTimeMs,
            lastElapsedMs: output.lastElapsedMs,
            lastFrame: output.lastFrame,
            lastPaddleHand: (output.detectedHand ?? carriedHand)?.rawValue,
            lastTableSide: output.tableSide.rawValue,
            isFinalized: isFinalized,
            updatedAtMs: nowMs,
            lastLocalPlayerId: output.localPlayerId ?? existingWatermark?.lastLocalPlayerId ?? carriedLocalPlayerId,
            lastLocalPlayerName: output.localPlayerName ?? existingWatermark?.lastLocalPlayerName ?? carriedLocalPlayerName,
            activeMatchId: output.activeMatchId,
            activeOpponent: output.currentOpponent,
            activeOpponentElo: output.currentOpponentElo,
            activeOpponentHand: output.currentOpponentHand?.rawValue
        )

        if !output.freePracticeDeltas.isEmpty ||
            !output.matchUpdates.isEmpty ||
            bytesConsumed > 0 ||
            existingWatermark == nil ||
            newWatermark.isFinalized != existingWatermark?.isFinalized
        {
            await commitBatch(output.matchUpdates, output.freePracticeDeltas, newWatermark)
            cachedWatermarks[remoteFile.fileName] = newWatermark
        }

        if isFinalized {
            parsers.removeValue(forKey: remoteFile.fileName)
        }

        return .success(
            FileSyncResult(
                insertedShotCount: output.newlyIngestedShotCount,
                tableSide: output.tableSide,
                detectedHand: output.detectedHand ?? carriedHand,
                opponent: output.currentOpponent,
                opponentElo: output.currentOpponentElo,
                rallyStreak: output.currentRallyStreak,
                bestRallyStreak: output.bestRallyStreak
            )
        )
    }

    /// Returns a cached EttLogParser for `remoteFile` or instantiates a new one with resume state.
    private func getOrCreateParser(
        remoteFile: RemoteLogFile,
        watermark: IngestedFileSnapshot?,
        useTimestampWatermark: Bool,
        initialLocalPlayerId: String?,
        initialLocalPlayerName: String?,
        initialActiveMatchId: String?,
        initialOpponent: String?,
        initialOpponentElo: String?,
        initialOpponentHand: DominantHand?
    ) -> EttLogParser {
        if let existing = parsers[remoteFile.fileName] {
            return existing
        }
        let initHand = watermark?.lastPaddleHand.flatMap(DominantHand.init(rawValue:)) ?? carriedHand
        let initSide = watermark?.lastTableSide.flatMap(TableSide.init(rawValue:)) ?? carriedSide
        let parser = EttLogParser(
            fileName: remoteFile.fileName,
            fileStartTimeMs: remoteFile.fileStartTimeMs,
            initialHand: initHand,
            initialTableSide: initSide,
            initialLocalPlayerId: initialLocalPlayerId,
            initialLocalPlayerName: initialLocalPlayerName,
            initialActiveMatchId: initialActiveMatchId,
            initialOpponent: initialOpponent,
            initialOpponentElo: initialOpponentElo,
            initialOpponentHand: initialOpponentHand,
            watermarkWallTimeMs: useTimestampWatermark ? (watermark?.lastWallTimeMs ?? 0) : 0,
            watermarkElapsedMs: useTimestampWatermark ? (watermark?.lastElapsedMs ?? -1) : -1,
            watermarkFrame: useTimestampWatermark ? (watermark?.lastFrame ?? -1) : -1,
            timeZone: timeZone
        )
        parsers[remoteFile.fileName] = parser
        return parser
    }

    /// Streams newline-terminated lines from downloaded bytes to the parser and returns committed byte count.
    private func consumeData<D: DataProtocol>(
        _ data: D,
        parser: EttLogParser,
        onLineProcessed: () -> Void
    ) -> Int64 where D.Index == Int {
        var bytesCommitted: Int64 = 0
        var lineStart = data.startIndex
        let newlineByte: UInt8 = 0x0A

        var idx = data.startIndex
        while idx < data.endIndex {
            if data[idx] == newlineByte {
                let endIdx = data.index(after: idx)
                let slice = Data(data[lineStart ..< endIdx])
                if let lineStr = String(data: slice, encoding: .utf8) ?? String(data: slice, encoding: .isoLatin1) {
                    onLineProcessed()
                    parser.processLine(lineStr)
                }
                bytesCommitted += Int64(slice.count)
                lineStart = endIdx
            }
            idx = data.index(after: idx)
        }
        return bytesCommitted
    }
}
