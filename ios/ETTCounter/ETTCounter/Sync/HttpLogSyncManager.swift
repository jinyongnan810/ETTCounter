import Foundation

nonisolated struct SyncCycleResult: Sendable {
    let connectionState: ServerConnectionState
    let newlyIngestedShotCount: Int
    let latestOpponent: String?
    let latestOpponentElo: String?
    let latestRallyStreak: Int
    let latestBestRallyStreak: Int
}

actor HttpLogSyncManager {
    private let session: URLSession
    private let timeZone: TimeZone

    private var parsers: [String: EttLogParser] = [:]
    private var cachedWatermarks: [String: IngestedFileSnapshot] = [:]
    private var finalizedNonLatestFiles: Set<String> = []
    private var watermarksLoaded: Bool = false

    private var carriedHand: DominantHand?
    private var carriedSide: TableSide = .spectator
    private var carriedLocalPlayerId: String?
    private var carriedLocalPlayerName: String?

    private var isSyncLocked: Bool = false
    private var lockWaiters: [CheckedContinuation<Void, Never>] = []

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

    func onEndpointChanged() async {
        await withSyncLock {
            parsers.removeAll()
            finalizedNonLatestFiles.removeAll()
        }
    }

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

    private func syncOnceLocked(
        baseUrl: String?,
        nowMs: Int64,
        loadWatermarks: @MainActor () -> [IngestedFileSnapshot],
        upsertWatermark: @MainActor (IngestedFileSnapshot) -> Void,
        commitBatch: @MainActor ([MatchBatchUpdate], [FreePracticeDayDelta], IngestedFileSnapshot) -> Void,
        onProgressState: @MainActor (ServerConnectionState) -> Void
    ) async -> SyncCycleResult {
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

        let totalFiles = remoteFiles.count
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

            let progress = ServerConnectionState.syncing(
                currentFile: remoteFile.fileName,
                fileIndex: index + 1,
                totalFiles: totalFiles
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

    private enum FileSyncOutcome {
        case success(FileSyncResult)
        case failure(String)
        case localNetworkDenied
    }

    private struct FileSyncResult {
        let insertedShotCount: Int
        let tableSide: TableSide
        let detectedHand: DominantHand?
        let opponent: String?
        let opponentElo: String?
        let rallyStreak: Int
        let bestRallyStreak: Int
    }

    private func syncSingleFile(
        rootBase: String,
        remoteFile: RemoteLogFile,
        existingWatermark: IngestedFileSnapshot?,
        isLatestFile: Bool,
        nowMs: Int64,
        commitBatch: @MainActor ([MatchBatchUpdate], [FreePracticeDayDelta], IngestedFileSnapshot) -> Void
    ) async throws -> FileSyncOutcome {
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
