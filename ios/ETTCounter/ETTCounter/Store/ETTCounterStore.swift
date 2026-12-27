import Foundation
import Observation
import SwiftData
#if canImport(UIKit)
    import UIKit
#endif

/// Main-actor observable state store driving sync, SwiftData persistence, and UI projections.
@MainActor
@Observable
final class ETTCounterStore {
    /// Maximum number of daily/session rows shown before expanding.
    static let collapsedListLimit = 8

    /// UserDefaults key constants for persisted app preferences.
    private enum PrefKeys {
        /// Stored Quest host/IP string.
        static let questHost = "quest_host_input"
        /// Whether the connection diagnostics banner was dismissed.
        static let diagnosticsDismissed = "diagnostics_dismissed"
        /// Whether the local-network-denied banner was dismissed.
        static let localNetworkDeniedDismissed = "local_network_denied_dismissed"
        /// Whether the initial IP setup banner was dismissed.
        static let ipSetupDismissed = "ip_setup_dismissed"
        /// Whether the iOS Local Network permission prompt has been resolved at least once.
        static let hasPromptedLocalNetwork = "has_prompted_local_network"
    }

    /// SwiftData context used to read and persist records.
    private let modelContext: ModelContext
    /// Backing UserDefaults store for host and banner preferences.
    private let defaults: UserDefaults
    /// Incremental HTTP log sync coordinator.
    private let syncManager: HttpLogSyncManager
    /// Manual Wi-Fi LAN scanner probing port 8090 for an active ETT FileShareManager server.
    private let lanScanner: QuestLanScanner
    /// Handler toggling screen auto-lock while sync is active.
    private let onIdleTimerDisabledChanged: @MainActor (Bool) -> Void

    // Persisted preferences
    /// Raw Quest host/port input string saved to UserDefaults.
    var questHostInput: String {
        didSet {
            defaults.set(questHostInput, forKey: PrefKeys.questHost)
        }
    }

    /// Whether the user dismissed the unreachable-host diagnostics panel.
    var diagnosticsDismissed: Bool {
        didSet {
            defaults.set(diagnosticsDismissed, forKey: PrefKeys.diagnosticsDismissed)
        }
    }

    /// Whether the user dismissed the Local Network permission warning banner.
    var localNetworkDeniedDismissed: Bool {
        didSet {
            defaults.set(localNetworkDeniedDismissed, forKey: PrefKeys.localNetworkDeniedDismissed)
        }
    }

    /// Whether the user dismissed the first-run Quest IP setup card.
    var ipSetupDismissed: Bool {
        didSet {
            defaults.set(ipSetupDismissed, forKey: PrefKeys.ipSetupDismissed)
        }
    }

    /// Whether the iOS Local Network permission prompt has already been resolved.
    var hasPromptedLocalNetwork: Bool {
        didSet {
            defaults.set(hasPromptedLocalNetwork, forKey: PrefKeys.hasPromptedLocalNetwork)
        }
    }

    // Navigation & Sync State
    /// Currently selected top-level tab (Today vs History).
    var selectedTab: MainTab = .today
    /// Current connection/sync status with the Quest HTTP log server.
    var connectionState: ServerConnectionState = .idle
    /// Current manual Wi-Fi Quest discovery status for onboarding and Settings.
    var questDiscoveryState: QuestDiscoveryState = .idle
    /// True while an active sync pipeline task is running; disables auto-lock while syncing.
    var isSyncing: Bool = false {
        didSet {
            guard isSyncing != oldValue else { return }
            onIdleTimerDisabledChanged(isSyncing)
        }
    }

    // Today State
    /// Current local calendar date key (`yyyy-MM-dd`).
    var todayDateKey: String = TimeBucketFormatter.fromDate(Date()).localDate
    /// Combined shot and match stats for today.
    var todayStats: PeriodCountStats?
    /// Today's free-practice summary row.
    var todayFreePractice: FreePracticeSummaryRow?
    /// Today's matches sorted newest-first.
    var todayMatches: [MatchSummaryRow] = []

    // History State
    /// Selected time-aggregation granularity in HistoryView.
    var granularity: PeriodGranularity = .day
    /// Explicitly chosen period key, or nil to auto-select latest/today.
    var selectedPeriodKey: String?
    /// Aggregated stats for all periods matching `granularity`, newest first.
    var periodStatsList: [PeriodCountStats] = []
    /// Effective active period key after applying defaults/fallbacks.
    var resolvedPeriodKey: String?
    /// Whether stepping to an older period is enabled.
    var canGoPreviousPeriod: Bool = false
    /// Whether stepping to a newer period is enabled.
    var canGoNextPeriod: Bool = false
    /// Aggregated stats for `resolvedPeriodKey`, if any data exists.
    var selectedPeriodStats: PeriodCountStats?
    /// Chronological (oldest-first) period stats used to render charts.
    var chartBreakdown: [PeriodCountStats] = []
    /// Free-practice summary for the selected day when granularity is `.day`.
    var freePracticeForSelectedDay: FreePracticeSummaryRow?
    /// Matches played on the selected day when granularity is `.day`.
    var matchesForSelectedDay: [MatchSummaryRow] = []
    /// Per-day breakdown inside the selected week, month, or year.
    var daysInSelectedPeriod: [PeriodCountStats] = []
    /// Aggregated match shot win rates for `resolvedPeriodKey`.
    var matchShotWinRates: MatchShotWinRateSummary = .empty

    // Collection State
    /// Starred matches ordered newest-first by match start time.
    var collectionMatches: [MatchSummaryRow] = []

    // Cached raw records in memory for fast reactive aggregation
    /// Cached SwiftData free-practice day records.
    private var cachedFreePracticeRecords: [FreePracticeDayRecord] = []
    /// Cached SwiftData match records sorted newest-first.
    private var cachedMatchRecords: [MatchRecord] = []

    // Serialized sync & maintenance task coordination
    /// Currently running foreground sync task, if any.
    private var activeSyncTask: Task<Void, Never>?
    /// Currently running manual Wi-Fi scan task, if any.
    private var activeScanTask: Task<Void, Never>?
    /// Latest serialized pipeline task (sync, endpoint reset, or clear history).
    private var activePipelineTask: Task<Void, Never>?
    /// Monotonic generation counter to ignore stale callbacks from cancelled tasks.
    private var syncGeneration: UInt64 = 0

    /// Normalized `host:port` display string for the configured Quest endpoint.
    var resolvedEndpointDisplay: String? {
        if case let .valid(_, displayHostPort, _) = QuestEndpointFormatter.parse(questHostInput) {
            return displayHostPort
        }
        return nil
    }

    /// Full HTTP base URL for the configured Quest log server.
    var resolvedActiveBaseUrl: String? {
        if case let .valid(_, _, baseUrl) = QuestEndpointFormatter.parse(questHostInput) {
            return baseUrl
        }
        return nil
    }

    /// Restores saved preferences and loads persisted history from SwiftData.
    init(
        modelContext: ModelContext,
        defaults: UserDefaults = .standard,
        syncManager: HttpLogSyncManager = HttpLogSyncManager(),
        lanScanner: QuestLanScanner = QuestLanScanner(),
        onIdleTimerDisabledChanged: (@MainActor (Bool) -> Void)? = nil
    ) {
        self.modelContext = modelContext
        self.defaults = defaults
        self.syncManager = syncManager
        self.lanScanner = lanScanner
        self.onIdleTimerDisabledChanged = onIdleTimerDisabledChanged ?? { disabled in
            #if canImport(UIKit)
                UIApplication.shared.isIdleTimerDisabled = disabled
            #endif
        }
        questHostInput = defaults.string(forKey: PrefKeys.questHost) ?? ""
        diagnosticsDismissed = defaults.bool(forKey: PrefKeys.diagnosticsDismissed)
        localNetworkDeniedDismissed = defaults.bool(forKey: PrefKeys.localNetworkDeniedDismissed)
        ipSetupDismissed = defaults.bool(forKey: PrefKeys.ipSetupDismissed)
        hasPromptedLocalNetwork = defaults.bool(forKey: PrefKeys.hasPromptedLocalNetwork)
        reloadFromDatabase()
    }

    // MARK: - Lifecycle & Sync

    /// Refreshes today's date bucket and starts a sync when the app enters the foreground.
    func onForeground() {
        todayDateKey = TimeBucketFormatter.fromDate(Date()).localDate
        recomputeProjections()

        guard case .valid = QuestEndpointFormatter.parse(questHostInput) else {
            // Preserve an active scan or denied card across foreground transitions (e.g. closing the system prompt).
            guard activeScanTask == nil else { return }
            if case .localNetworkDenied = connectionState {
                return
            }
            connectionState = .hostNotConfigured
            return
        }
        syncNow()
    }

    /// Cancels any active sync or manual scan task when the app moves to the background.
    func onBackground() {
        if let scanTask = activeScanTask {
            activeScanTask = nil
            scanTask.cancel()
            if questDiscoveryState == .scanning {
                questDiscoveryState = .idle
            }
        }
        guard let running = activeSyncTask else { return }
        syncGeneration &+= 1
        activeSyncTask = nil
        isSyncing = false
        running.cancel()
    }

    /// Triggers an asynchronous sync pass if one is not already running.
    func syncNow() {
        _ = startSyncPipeline(cancelExisting: false)
    }

    /// Triggers a sync pass and awaits completion for pull-to-refresh gestures.
    func refreshNow() async {
        guard let task = startSyncPipeline(cancelExisting: false) else { return }
        await task.value
    }

    /// Coordinates serialized sync execution, cancellation, and progress/batch callbacks.
    @discardableResult
    private func startSyncPipeline(
        cancelExisting: Bool,
        beforeSync: (@MainActor () async -> Void)? = nil
    ) -> Task<Void, Never>? {
        // Step 1: Refresh today's key and projections immediately before network I/O.
        todayDateKey = TimeBucketFormatter.fromDate(Date()).localDate
        recomputeProjections()
        if !cancelExisting, let existing = activeSyncTask {
            return existing
        }

        // Step 2: Optionally cancel an in-flight sync and validate the configured Quest URL.
        let previousTask = activePipelineTask
        let toCancel = cancelExisting ? activeSyncTask : nil
        toCancel?.cancel()

        guard let activeBase = resolvedActiveBaseUrl else {
            activeSyncTask = nil
            isSyncing = false
            connectionState = .hostNotConfigured
            return nil
        }

        // Step 3: Advance generation token and launch a serialized task awaiting any prior pipeline step.
        syncGeneration &+= 1
        let generation = syncGeneration
        isSyncing = true

        let task = Task { @MainActor [weak self] in
            await previousTask?.value
            if let beforeSync {
                await beforeSync()
            }
            guard let self, !Task.isCancelled, syncGeneration == generation else {
                if let self, syncGeneration == generation {
                    isSyncing = false
                    activeSyncTask = nil
                }
                return
            }

            // Step 4: Run incremental HTTP sync with watermark and batch commit closures.
            let result = await syncManager.syncOnce(
                baseUrl: activeBase,
                loadWatermarks: { [weak self] in
                    self?.loadAllIngestedSnapshots() ?? []
                },
                upsertWatermark: { [weak self] snapshot in
                    self?.upsertWatermark(snapshot)
                },
                commitBatch: { [weak self] matchUpdates, fpDeltas, watermark in
                    guard let self, !Task.isCancelled, syncGeneration == generation else { return }
                    commitParsedBatch(
                        matchUpdates: matchUpdates,
                        freePracticeDeltas: fpDeltas,
                        watermark: watermark
                    )
                },
                onProgressState: { [weak self] progress in
                    guard let self, !Task.isCancelled, syncGeneration == generation else { return }
                    connectionState = progress
                }
            )

            // Step 5: Publish final connection state and clear running flags if still current.
            guard !Task.isCancelled, syncGeneration == generation else {
                if syncGeneration == generation {
                    isSyncing = false
                    activeSyncTask = nil
                }
                return
            }
            connectionState = result.connectionState
            switch result.connectionState {
            case .synced, .noLogsFound:
                localNetworkDeniedDismissed = false
            default:
                break
            }
            isSyncing = false
            activeSyncTask = nil
        }

        activeSyncTask = task
        activePipelineTask = task
        return task
    }

    /// Manually scans the local Wi-Fi subnet on port 8090 for Meta Quest, persisting the first match.
    func scanForQuest(onFound: (@MainActor () -> Void)? = nil) {
        guard activeScanTask == nil else { return }

        // Step 1: Cancel any active sync so scan and sync never race, then enter `.scanning`.
        activeSyncTask?.cancel()
        activeSyncTask = nil
        syncGeneration &+= 1
        isSyncing = false
        questDiscoveryState = .scanning

        let priorityHost = questHostInput
        let expectSystemPrompt = !hasPromptedLocalNetwork
        // Step 2: Run the bounded LAN scan and persist + sync only when a Quest responds.
        activeScanTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let result = await lanScanner.discoverQuest(
                priorityHost: priorityHost,
                expectSystemPrompt: expectSystemPrompt
            )
            activeScanTask = nil

            guard !Task.isCancelled else {
                if questDiscoveryState == .scanning {
                    questDiscoveryState = .idle
                }
                return
            }

            switch result {
            case let .found(hostIp):
                hasPromptedLocalNetwork = true
                if case let .valid(cleanedInput, displayHostPort, _) = QuestEndpointFormatter.parse(hostIp) {
                    let changed = cleanedInput != questHostInput
                    questHostInput = cleanedInput
                    diagnosticsDismissed = false
                    localNetworkDeniedDismissed = false
                    ipSetupDismissed = false
                    questDiscoveryState = .found(endpointDisplay: displayHostPort)
                    onFound?()
                    if changed {
                        _ = startSyncPipeline(cancelExisting: true) { [weak self] in
                            await self?.syncManager.onEndpointChanged()
                        }
                    } else {
                        syncNow()
                    }
                } else {
                    questDiscoveryState = .notFound
                }
            case .notFound:
                hasPromptedLocalNetwork = true
                questDiscoveryState = .notFound
            case .noWifiNetwork:
                questDiscoveryState = .noWifiNetwork
            case .localNetworkDenied:
                hasPromptedLocalNetwork = true
                questDiscoveryState = .localNetworkDenied
                localNetworkDeniedDismissed = false
                connectionState = .localNetworkDenied(endpoint: resolvedEndpointDisplay ?? "")
            }
        }
    }

    /// Validates, persists, and applies a new Quest host/IP input, returning false if malformed.
    func saveQuestHost(_ rawInput: String) -> Bool {
        // Step 1: Parse the raw input into invalid, empty, or valid normalized endpoint.
        switch QuestEndpointFormatter.parse(rawInput) {
        case .invalid:
            return false
        case .empty:
            // Step 2a: Cancel active syncs, clear stored host, and reset sync manager endpoint state.
            let previousTask = activePipelineTask
            activeSyncTask?.cancel()
            activeSyncTask = nil
            syncGeneration &+= 1
            let generation = syncGeneration
            isSyncing = false
            questHostInput = ""
            localNetworkDeniedDismissed = false
            ipSetupDismissed = false
            connectionState = .hostNotConfigured
            activePipelineTask = Task { @MainActor [weak self] in
                await previousTask?.value
                guard let self else { return }
                await syncManager.onEndpointChanged()
                if syncGeneration == generation {
                    connectionState = .hostNotConfigured
                }
            }
            return true
        case let .valid(cleanedInput, _, _):
            // Step 2b: Save cleaned host, un-dismiss banners, and restart sync if the host changed.
            let changed = cleanedInput != questHostInput
            questHostInput = cleanedInput
            diagnosticsDismissed = false
            localNetworkDeniedDismissed = false
            ipSetupDismissed = false
            if changed {
                _ = startSyncPipeline(cancelExisting: true) { [weak self] in
                    await self?.syncManager.onEndpointChanged()
                }
            } else {
                syncNow()
            }
            return true
        }
    }

    /// Hides the unreachable diagnostics panel until the host changes.
    func dismissDiagnosticsPanel() {
        diagnosticsDismissed = true
    }

    /// Hides the Local Network denied warning banner.
    func dismissLocalNetworkDeniedPanel() {
        localNetworkDeniedDismissed = true
    }

    /// Hides the inline IP setup card on TodayView.
    func dismissIpSetupPanel() {
        ipSetupDismissed = true
    }

    /// Deletes all persisted matches, free-practice days, and file watermarks, then resets sync state.
    func clearAllHistory() {
        // Step 1: Cancel any running scan or sync and bump generation to drop stale updates.
        selectedPeriodKey = nil
        activeScanTask?.cancel()
        activeScanTask = nil
        if questDiscoveryState == .scanning {
            questDiscoveryState = .idle
        }
        let previousTask = activePipelineTask
        activeSyncTask?.cancel()
        activeSyncTask = nil
        syncGeneration &+= 1
        let generation = syncGeneration
        isSyncing = false

        // Step 2: Wipe all three SwiftData model tables and refresh UI projections.
        do {
            try modelContext.delete(model: FreePracticeDayRecord.self)
            try modelContext.delete(model: MatchRecord.self)
            try modelContext.delete(model: IngestedFileRecord.self)
            try modelContext.save()
        } catch {
            // Keep UI responsive even if delete throws
        }
        reloadFromDatabase()
        connectionState = resolvedActiveBaseUrl == nil ? .hostNotConfigured : .idle

        // Step 3: Reset in-memory parser caches inside syncManager once prior tasks finish.
        activePipelineTask = Task { @MainActor [weak self] in
            await previousTask?.value
            guard let self else { return }
            await syncManager.resetRuntimeState()
            if syncGeneration == generation {
                connectionState = resolvedActiveBaseUrl == nil ? .hostNotConfigured : .idle
            }
        }
    }

    // MARK: - History Navigation

    /// Switches the active root tab.
    func selectTab(_ tab: MainTab) {
        selectedTab = tab
    }

    /// Changes History granularity and resets period selection to the newest period.
    func selectGranularity(_ newGranularity: PeriodGranularity) {
        granularity = newGranularity
        selectedPeriodKey = nil
        recomputeProjections()
    }

    /// Steps History selection backward by one period if within bounds.
    func selectPreviousPeriod() {
        guard canGoPreviousPeriod else { return }
        if let target = HistoryPeriodSelector.stepPreviousPeriodKey(
            granularity: granularity,
            list: periodStatsList,
            activeKey: resolvedPeriodKey
        ) {
            selectedPeriodKey = target
            recomputeProjections()
        }
    }

    /// Steps History selection forward by one period if within bounds.
    func selectNextPeriod() {
        guard canGoNextPeriod else { return }
        if let target = HistoryPeriodSelector.stepNextPeriodKey(
            granularity: granularity,
            list: periodStatsList,
            activeKey: resolvedPeriodKey,
            todayKey: todayDateKey
        ) {
            selectedPeriodKey = target
            recomputeProjections()
        }
    }

    /// Selects a specific period key, auto-switching to `.day` when given a `yyyy-MM-dd` date.
    func selectPeriodByKey(_ periodKey: String) {
        if periodKey.count == 10, granularity != .day {
            granularity = .day
            selectedPeriodKey = periodKey
        } else {
            selectedPeriodKey = periodKey
        }
        recomputeProjections()
    }

    // MARK: - Detail Lookups

    /// Returns the free-practice summary row for a given date, or an empty placeholder if none exists.
    func freePracticeSummary(for localDate: String) -> FreePracticeSummaryRow {
        if let record = cachedFreePracticeRecords.first(where: { $0.localDate == localDate }) {
            return record.toSummaryRow()
        }
        return FreePracticeSummaryRow(localDate: localDate, stats: SessionStats())
    }

    /// Looks up a match summary row by its unique match ID.
    func matchSummary(for matchId: String) -> MatchSummaryRow? {
        cachedMatchRecords.first(where: { $0.matchId == matchId })?.toSummaryRow()
    }

    /// Toggles whether a match is marked in the user's Collection.
    func toggleMatchCollection(matchId: String) {
        guard let record = cachedMatchRecords.first(where: { $0.matchId == matchId }) else { return }
        record.isCollected.toggle()
        try? modelContext.save()
        recomputeProjections()
    }

    /// Sets an explicit Collection membership state for a match (idempotent for swipe-to-remove).
    func setMatchCollection(matchId: String, isCollected: Bool) {
        guard let record = cachedMatchRecords.first(where: { $0.matchId == matchId }) else { return }
        guard record.isCollected != isCollected else { return }
        record.isCollected = isCollected
        try? modelContext.save()
        recomputeProjections()
    }

    // MARK: - Persistence Mutations

    /// Loads all persisted log-file watermarks ordered oldest-first by file start timestamp.
    private func loadAllIngestedSnapshots() -> [IngestedFileSnapshot] {
        let descriptor = FetchDescriptor<IngestedFileRecord>(
            sortBy: [SortDescriptor(\.fileStartTimeMs, order: .forward)]
        )
        let records = (try? modelContext.fetch(descriptor)) ?? []
        return records.map { $0.toSnapshot() }
    }

    /// Inserts or updates a single log-file watermark without modifying stats tables.
    private func upsertWatermark(_ snapshot: IngestedFileSnapshot) {
        let targetName = snapshot.fileName
        let descriptor = FetchDescriptor<IngestedFileRecord>(
            predicate: #Predicate { $0.fileName == targetName }
        )
        if let existing = (try? modelContext.fetch(descriptor))?.first {
            existing.apply(snapshot: snapshot)
        } else {
            modelContext.insert(IngestedFileRecord(snapshot: snapshot))
        }
        try? modelContext.save()
    }

    /// Atomically persists match deltas, free-practice deltas, and the file watermark, then reloads projections.
    private func commitParsedBatch(
        matchUpdates: [MatchBatchUpdate],
        freePracticeDeltas: [FreePracticeDayDelta],
        watermark: IngestedFileSnapshot
    ) {
        // Step 1: Upsert each match batch update, merging incremental stats and reconciling scores.
        for delta in matchUpdates {
            let targetMatchId = delta.matchId
            let descriptor = FetchDescriptor<MatchRecord>(
                predicate: #Predicate { $0.matchId == targetMatchId }
            )
            if let existing = (try? modelContext.fetch(descriptor))?.first {
                let useExistingStart = existing.startedAtMs <= delta.startedAtMs
                let resolvedOpponent = (delta.opponentName == "Opponent" && !existing.opponentName.trimmingCharacters(in: .whitespaces).isEmpty)
                    ? existing.opponentName
                    : delta.opponentName
                let preferDeltaScore = delta.roundScores != nil && (
                    existing.roundScores == nil ||
                        delta.hasSnapshotRoundScores ||
                        (delta.localSetsWon + delta.opponentSetsWon) >= (existing.localSetsWon + existing.opponentSetsWon)
                )

                if !useExistingStart {
                    existing.localDate = delta.localDate
                    existing.localWeek = delta.localWeek
                    existing.localMonth = delta.localMonth
                    existing.startedAtMs = delta.startedAtMs
                }
                let resolvedBestOf = delta.bestOf ?? existing.bestOf
                let resolvedSetsLocal = preferDeltaScore ? delta.localSetsWon : existing.localSetsWon
                let resolvedSetsOpp = preferDeltaScore ? delta.opponentSetsWon : existing.opponentSetsWon
                let resolvedIsDoubles = existing.isDoubles || delta.isDoubles
                let resolvedIncomplete: Bool
                if resolvedIsDoubles {
                    let reqSets = (resolvedBestOf ?? 0) > 0 ? (resolvedBestOf! / 2 + 1) : 2
                    resolvedIncomplete = delta.isIncomplete || max(resolvedSetsLocal, resolvedSetsOpp) < reqSets
                } else {
                    resolvedIncomplete = delta.isIncomplete
                }
                existing.opponentName = resolvedOpponent
                existing.opponentElo = delta.opponentElo ?? existing.opponentElo
                existing.opponentHand = delta.opponentHand ?? existing.opponentHand
                existing.isRanked = delta.isRanked ?? existing.isRanked
                existing.isWinner = delta.isWinner ?? existing.isWinner
                if preferDeltaScore {
                    existing.localSetsWon = delta.localSetsWon
                    existing.opponentSetsWon = delta.opponentSetsWon
                    existing.roundScores = delta.roundScores
                }
                existing.isDoubles = resolvedIsDoubles
                existing.bestOf = resolvedBestOf
                existing.isIncomplete = resolvedIncomplete
                existing.doublesPlayers = DoublesPlayerStats.mergeLists(
                    existing: existing.doublesPlayers,
                    delta: delta.doublesPlayersDelta
                )
                existing.endedAtMs = max(existing.endedAtMs, delta.endedAtMs)
                existing.stats = existing.stats.mergeWith(delta.statsDelta)
                existing.pointWins = existing.pointWins.mergeWith(delta.pointWinsDelta)
                existing.shotWins = existing.shotWins.mergeWith(delta.shotWinsDelta)
                existing.opponentStats = existing.opponentStats.mergeWith(delta.opponentStatsDelta)
                existing.opponentShotWins = existing.opponentShotWins.mergeWith(delta.opponentShotWinsDelta)
            } else {
                let record = MatchRecord(
                    matchId: delta.matchId,
                    localDate: delta.localDate,
                    localWeek: delta.localWeek,
                    localMonth: delta.localMonth,
                    opponentName: delta.opponentName,
                    opponentElo: delta.opponentElo,
                    opponentHand: delta.opponentHand,
                    isRanked: delta.isRanked ?? false,
                    isWinner: delta.isWinner,
                    localSetsWon: delta.localSetsWon,
                    opponentSetsWon: delta.opponentSetsWon,
                    roundScores: delta.roundScores,
                    startedAtMs: delta.startedAtMs,
                    endedAtMs: delta.endedAtMs,
                    isDoubles: delta.isDoubles,
                    bestOf: delta.bestOf,
                    isIncomplete: delta.isIncomplete,
                    doublesPlayers: delta.doublesPlayersDelta,
                    stats: delta.statsDelta,
                    pointWins: delta.pointWinsDelta,
                    shotWins: delta.shotWinsDelta,
                    opponentStats: delta.opponentStatsDelta,
                    opponentShotWins: delta.opponentShotWinsDelta
                )
                modelContext.insert(record)
            }
        }

        // Step 2: Upsert each free-practice daily delta by merging into existing day records.
        for delta in freePracticeDeltas {
            let targetDate = delta.localDate
            let descriptor = FetchDescriptor<FreePracticeDayRecord>(
                predicate: #Predicate { $0.localDate == targetDate }
            )
            if let existing = (try? modelContext.fetch(descriptor))?.first {
                existing.stats = existing.stats.mergeWith(delta.stats)
            } else {
                modelContext.insert(
                    FreePracticeDayRecord(
                        localDate: delta.localDate,
                        localWeek: delta.localWeek,
                        localMonth: delta.localMonth,
                        stats: delta.stats
                    )
                )
            }
        }

        // Step 3: Save the updated file watermark and commit the transaction.
        let targetFile = watermark.fileName
        let wmDesc = FetchDescriptor<IngestedFileRecord>(
            predicate: #Predicate { $0.fileName == targetFile }
        )
        if let existingWm = (try? modelContext.fetch(wmDesc))?.first {
            existingWm.apply(snapshot: watermark)
        } else {
            modelContext.insert(IngestedFileRecord(snapshot: watermark))
        }

        try? modelContext.save()
        reloadFromDatabase()
    }

    /// Reloads cached free-practice and match records from SwiftData and updates projections.
    private func reloadFromDatabase() {
        cachedFreePracticeRecords = (try? modelContext.fetch(FetchDescriptor<FreePracticeDayRecord>())) ?? []
        let matchDesc = FetchDescriptor<MatchRecord>(
            sortBy: [SortDescriptor(\.startedAtMs, order: .reverse)]
        )
        cachedMatchRecords = (try? modelContext.fetch(matchDesc)) ?? []
        recomputeProjections()
    }

    // MARK: - Projection & Rollup Computations

    /// Recomputes Today and History UI projections from cached SwiftData records.
    private func recomputeProjections() {
        // Step 1: Compute Today dashboard stats, free-practice row, and matches.
        todayStats = computeStatsForDate(todayDateKey)
        todayFreePractice = freePracticeSummary(for: todayDateKey)
        todayMatches = cachedMatchRecords
            .filter { $0.localDate == todayDateKey }
            .map { $0.toSummaryRow() }

        // Step 2: Build period rollups for all four granularities and pick the active list.
        let dailyStats = aggregatePeriodStats(keySelector: { $0.localDate }, matchKeySelector: { $0.localDate })
        let weeklyStats = aggregatePeriodStats(keySelector: { $0.localWeek }, matchKeySelector: { $0.localWeek })
        let monthlyStats = aggregatePeriodStats(keySelector: { $0.localMonth }, matchKeySelector: { $0.localMonth })
        let yearlyStats = aggregatePeriodStats(
            keySelector: { String($0.localDate.prefix(4)) },
            matchKeySelector: { String($0.localDate.prefix(4)) }
        )

        switch granularity {
        case .day: periodStatsList = dailyStats
        case .week: periodStatsList = weeklyStats
        case .month: periodStatsList = monthlyStats
        case .year: periodStatsList = yearlyStats
        }

        chartBreakdown = periodStatsList.reversed()

        // Step 3: Resolve the active period key, stats card, and previous/next navigation bounds.
        let activeKey = HistoryPeriodSelector.resolveActivePeriodKey(
            granularity: granularity,
            list: periodStatsList,
            requestedKey: selectedPeriodKey,
            todayKey: todayDateKey
        )
        resolvedPeriodKey = activeKey
        selectedPeriodStats = activeKey.flatMap { key in
            periodStatsList.first(where: { $0.periodKey == key })
        }
        let bounds = HistoryPeriodSelector.computeStepBounds(
            granularity: granularity,
            list: periodStatsList,
            activeKey: activeKey,
            todayKey: todayDateKey
        )
        canGoPreviousPeriod = bounds.canPrevious
        canGoNextPeriod = bounds.canNext

        // Step 4: Populate either day-level sessions or multi-day breakdown rows and win rates.
        if granularity == .day, let activeKey {
            freePracticeForSelectedDay = freePracticeSummary(for: activeKey)
            matchesForSelectedDay = cachedMatchRecords
                .filter { $0.localDate == activeKey }
                .map { $0.toSummaryRow() }
            daysInSelectedPeriod = []
        } else if let activeKey {
            freePracticeForSelectedDay = nil
            matchesForSelectedDay = []
            daysInSelectedPeriod = computeDailyBreakdown(in: granularity, periodKey: activeKey)
        } else {
            freePracticeForSelectedDay = nil
            matchesForSelectedDay = []
            daysInSelectedPeriod = []
        }

        if let activeKey {
            matchShotWinRates = computeMatchPeriodWinRates(granularity: granularity, periodKey: activeKey)
        } else {
            matchShotWinRates = .empty
        }

        // Step 5: Project starred matches for the Collection tab (newest match first).
        collectionMatches = cachedMatchRecords
            .filter(\.isCollected)
            .map { $0.toSummaryRow() }
    }

    /// Temporary accumulator used while grouping records into period buckets.
    private struct MutablePeriodAcc {
        /// Combined shot statistics for the bucket.
        var stats: SessionStats = .init()
        /// Total matches played in the bucket.
        var matchCount: Int = 0
        /// Decided matches won in the bucket.
        var matchWins: Int = 0
        /// Decided matches lost in the bucket.
        var matchLosses: Int = 0
        /// Set of distinct active calendar dates in the bucket.
        var activeDates: Set<String> = []
    }

    /// Groups free-practice and match records by the supplied key selectors into newest-first PeriodCountStats.
    private func aggregatePeriodStats(
        keySelector: (FreePracticeDayRecord) -> String,
        matchKeySelector: (MatchRecord) -> String
    ) -> [PeriodCountStats] {
        var buckets: [String: MutablePeriodAcc] = [:]

        // Step 1: Merge free-practice records into their period buckets.
        for fp in cachedFreePracticeRecords {
            let key = keySelector(fp)
            var acc = buckets[key] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(fp.stats)
            acc.activeDates.insert(fp.localDate)
            buckets[key] = acc
        }

        // Step 2: Merge match records and W/L tallies into their period buckets.
        for m in cachedMatchRecords {
            let key = matchKeySelector(m)
            var acc = buckets[key] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(m.stats)
            if !m.isInvalid {
                acc.matchCount += 1
                if m.isWinner == true { acc.matchWins += 1 }
                if m.isWinner == false { acc.matchLosses += 1 }
            }
            acc.activeDates.insert(m.localDate)
            buckets[key] = acc
        }

        // Step 3: Materialize immutable PeriodCountStats sorted newest-first.
        return buckets
            .map { key, acc in
                PeriodCountStats(
                    periodKey: key,
                    totalRallyShots: acc.stats.totalRallyShots,
                    forehandCount: acc.stats.forehandCount,
                    backhandCount: acc.stats.backhandCount,
                    middleCount: acc.stats.middleCount,
                    serveCount: acc.stats.serveCount,
                    topspinCount: acc.stats.topspinCount,
                    chopCount: acc.stats.chopCount,
                    flatCount: acc.stats.flatCount,
                    matchCount: acc.matchCount,
                    activeDaysCount: acc.activeDates.count,
                    avgSpeedMps: acc.stats.avgSpeedMps,
                    maxSpeedMps: acc.stats.maxSpeedMps,
                    maxTopRevPerSec: acc.stats.maxTopRevPerSec,
                    maxBackRevPerSec: acc.stats.maxBackRevPerSec,
                    maxSideRevPerSec: acc.stats.maxSideRevPerSec,
                    matchWins: acc.matchWins,
                    matchLosses: acc.matchLosses,
                    ballMachineCount: acc.stats.ballMachineCount
                )
            }
            .sorted { $0.periodKey > $1.periodKey }
    }

    /// Aggregates combined free-practice and match statistics for a single `yyyy-MM-dd` date.
    private func computeStatsForDate(_ localDate: String) -> PeriodCountStats {
        var combined = SessionStats()
        var matchCount = 0
        var matchWins = 0
        var matchLosses = 0
        var hasRows = false

        // Step 1: Merge any free-practice record for the target date.
        for fp in cachedFreePracticeRecords where fp.localDate == localDate {
            combined = combined.mergeWith(fp.stats)
            hasRows = true
        }
        // Step 2: Merge all matches played on the target date.
        for m in cachedMatchRecords where m.localDate == localDate {
            combined = combined.mergeWith(m.stats)
            if !m.isInvalid {
                matchCount += 1
                if m.isWinner == true { matchWins += 1 }
                if m.isWinner == false { matchLosses += 1 }
            }
            hasRows = true
        }

        // Step 3: Return the consolidated PeriodCountStats row.
        return PeriodCountStats(
            periodKey: localDate,
            totalRallyShots: combined.totalRallyShots,
            forehandCount: combined.forehandCount,
            backhandCount: combined.backhandCount,
            middleCount: combined.middleCount,
            serveCount: combined.serveCount,
            topspinCount: combined.topspinCount,
            chopCount: combined.chopCount,
            flatCount: combined.flatCount,
            matchCount: matchCount,
            activeDaysCount: hasRows ? 1 : 0,
            avgSpeedMps: combined.avgSpeedMps,
            maxSpeedMps: combined.maxSpeedMps,
            maxTopRevPerSec: combined.maxTopRevPerSec,
            maxBackRevPerSec: combined.maxBackRevPerSec,
            maxSideRevPerSec: combined.maxSideRevPerSec,
            matchWins: matchWins,
            matchLosses: matchLosses,
            ballMachineCount: combined.ballMachineCount
        )
    }

    /// Produces per-day PeriodCountStats rows (newest-first) inside a week, month, or year period.
    private func computeDailyBreakdown(in granularity: PeriodGranularity, periodKey: String) -> [PeriodCountStats] {
        var buckets: [String: MutablePeriodAcc] = [:]

        // Step 1: Collect matching free-practice days within the selected period.
        for fp in cachedFreePracticeRecords {
            let matchesPeriod = switch granularity {
            case .day: fp.localDate == periodKey
            case .week: fp.localWeek == periodKey
            case .month: fp.localMonth == periodKey
            case .year: String(fp.localDate.prefix(4)) == periodKey
            }
            guard matchesPeriod else { continue }
            var acc = buckets[fp.localDate] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(fp.stats)
            acc.activeDates.insert(fp.localDate)
            buckets[fp.localDate] = acc
        }

        // Step 2: Collect matching match records grouped by their localDate.
        for m in cachedMatchRecords {
            let matchesPeriod = switch granularity {
            case .day: m.localDate == periodKey
            case .week: m.localWeek == periodKey
            case .month: m.localMonth == periodKey
            case .year: String(m.localDate.prefix(4)) == periodKey
            }
            guard matchesPeriod else { continue }
            var acc = buckets[m.localDate] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(m.stats)
            if !m.isInvalid {
                acc.matchCount += 1
                if m.isWinner == true { acc.matchWins += 1 }
                if m.isWinner == false { acc.matchLosses += 1 }
            }
            acc.activeDates.insert(m.localDate)
            buckets[m.localDate] = acc
        }

        // Step 3: Materialize newest-first daily PeriodCountStats (matches MainViewModel.daysInPeriodFlow).
        return buckets
            .map { key, acc in
                PeriodCountStats(
                    periodKey: key,
                    totalRallyShots: acc.stats.totalRallyShots,
                    forehandCount: acc.stats.forehandCount,
                    backhandCount: acc.stats.backhandCount,
                    middleCount: acc.stats.middleCount,
                    serveCount: acc.stats.serveCount,
                    topspinCount: acc.stats.topspinCount,
                    chopCount: acc.stats.chopCount,
                    flatCount: acc.stats.flatCount,
                    matchCount: acc.matchCount,
                    activeDaysCount: 1,
                    avgSpeedMps: acc.stats.avgSpeedMps,
                    maxSpeedMps: acc.stats.maxSpeedMps,
                    maxTopRevPerSec: acc.stats.maxTopRevPerSec,
                    maxBackRevPerSec: acc.stats.maxBackRevPerSec,
                    maxSideRevPerSec: acc.stats.maxSideRevPerSec,
                    matchWins: acc.matchWins,
                    matchLosses: acc.matchLosses,
                    ballMachineCount: acc.stats.ballMachineCount
                )
            }
            .sorted { $0.periodKey > $1.periodKey }
    }

    /// Aggregates match shot win rates across all matches falling within `periodKey`.
    private func computeMatchPeriodWinRates(granularity: PeriodGranularity, periodKey: String) -> MatchShotWinRateSummary {
        var totalStats = SessionStats()
        var totalPointWins = PointWinStats()
        var totalShotWins = ShotCategoryWinStats()

        for m in cachedMatchRecords {
            let matchesPeriod = switch granularity {
            case .day: m.localDate == periodKey
            case .week: m.localWeek == periodKey
            case .month: m.localMonth == periodKey
            case .year: String(m.localDate.prefix(4)) == periodKey
            }
            guard matchesPeriod, !m.isInvalid else { continue }
            totalStats = totalStats.mergeWith(m.stats)
            totalPointWins = totalPointWins.mergeWith(m.pointWins)
            totalShotWins = totalShotWins.mergeWith(m.shotWins)
        }

        return MatchShotWinRateSummary.fromAggregates(
            stats: totalStats,
            pointWins: totalPointWins,
            shotWins: totalShotWins
        )
    }
}
