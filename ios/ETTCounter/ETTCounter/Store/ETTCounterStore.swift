import Foundation
import Observation
import SwiftData

@MainActor
@Observable
final class ETTCounterStore {
    static let collapsedListLimit = 8
    static let defaultQuestIpPrefix = "192.168."

    private enum PrefKeys {
        static let questHost = "quest_host_input"
        static let diagnosticsDismissed = "diagnostics_dismissed"
        static let localNetworkDeniedDismissed = "local_network_denied_dismissed"
        static let ipSetupDismissed = "ip_setup_dismissed"
    }

    private let modelContext: ModelContext
    private let defaults: UserDefaults
    private let syncManager: HttpLogSyncManager

    // Persisted preferences
    var questHostInput: String {
        didSet {
            defaults.set(questHostInput, forKey: PrefKeys.questHost)
        }
    }

    var diagnosticsDismissed: Bool {
        didSet {
            defaults.set(diagnosticsDismissed, forKey: PrefKeys.diagnosticsDismissed)
        }
    }

    var localNetworkDeniedDismissed: Bool {
        didSet {
            defaults.set(localNetworkDeniedDismissed, forKey: PrefKeys.localNetworkDeniedDismissed)
        }
    }

    var ipSetupDismissed: Bool {
        didSet {
            defaults.set(ipSetupDismissed, forKey: PrefKeys.ipSetupDismissed)
        }
    }

    // Navigation & Sync State
    var selectedTab: MainTab = .today
    var connectionState: ServerConnectionState = .idle
    var isSyncing: Bool = false

    // Today State
    var todayDateKey: String = TimeBucketFormatter.fromDate(Date()).localDate
    var todayStats: PeriodCountStats?
    var todayFreePractice: FreePracticeSummaryRow?
    var todayMatches: [MatchSummaryRow] = []

    // History State
    var granularity: PeriodGranularity = .day
    var selectedPeriodKey: String?
    var periodStatsList: [PeriodCountStats] = []
    var resolvedPeriodKey: String?
    var canGoPreviousPeriod: Bool = false
    var canGoNextPeriod: Bool = false
    var selectedPeriodStats: PeriodCountStats?
    var chartBreakdown: [PeriodCountStats] = []
    var freePracticeForSelectedDay: FreePracticeSummaryRow?
    var matchesForSelectedDay: [MatchSummaryRow] = []
    var daysInSelectedPeriod: [PeriodCountStats] = []
    var matchShotWinRates: MatchShotWinRateSummary = .empty

    // Cached raw records in memory for fast reactive aggregation
    private var cachedFreePracticeRecords: [FreePracticeDayRecord] = []
    private var cachedMatchRecords: [MatchRecord] = []

    // Serialized sync & maintenance task coordination
    private var activeSyncTask: Task<Void, Never>?
    private var activePipelineTask: Task<Void, Never>?
    private var syncGeneration: UInt64 = 0

    var resolvedEndpointDisplay: String? {
        if case let .valid(_, displayHostPort, _) = QuestEndpointFormatter.parse(questHostInput) {
            return displayHostPort
        }
        return nil
    }

    var resolvedActiveBaseUrl: String? {
        if case let .valid(_, _, baseUrl) = QuestEndpointFormatter.parse(questHostInput) {
            return baseUrl
        }
        return nil
    }

    init(
        modelContext: ModelContext,
        defaults: UserDefaults = .standard,
        syncManager: HttpLogSyncManager = HttpLogSyncManager()
    ) {
        self.modelContext = modelContext
        self.defaults = defaults
        self.syncManager = syncManager
        questHostInput = defaults.string(forKey: PrefKeys.questHost) ?? ""
        diagnosticsDismissed = defaults.bool(forKey: PrefKeys.diagnosticsDismissed)
        localNetworkDeniedDismissed = defaults.bool(forKey: PrefKeys.localNetworkDeniedDismissed)
        ipSetupDismissed = defaults.bool(forKey: PrefKeys.ipSetupDismissed)
        reloadFromDatabase()
    }

    // MARK: - Lifecycle & Sync

    func onForeground() {
        todayDateKey = TimeBucketFormatter.fromDate(Date()).localDate
        recomputeProjections()

        guard case .valid = QuestEndpointFormatter.parse(questHostInput) else {
            connectionState = .hostNotConfigured
            return
        }
        syncNow()
    }

    func onBackground() {
        guard let running = activeSyncTask else { return }
        syncGeneration &+= 1
        activeSyncTask = nil
        isSyncing = false
        running.cancel()
    }

    func syncNow() {
        _ = startSyncPipeline(cancelExisting: false)
    }

    func refreshNow() async {
        guard let task = startSyncPipeline(cancelExisting: false) else { return }
        await task.value
    }

    @discardableResult
    private func startSyncPipeline(
        cancelExisting: Bool,
        beforeSync: (@MainActor () async -> Void)? = nil
    ) -> Task<Void, Never>? {
        todayDateKey = TimeBucketFormatter.fromDate(Date()).localDate
        recomputeProjections()
        if !cancelExisting, let existing = activeSyncTask {
            return existing
        }

        let previousTask = activePipelineTask
        let toCancel = cancelExisting ? activeSyncTask : nil
        toCancel?.cancel()

        guard let activeBase = resolvedActiveBaseUrl else {
            activeSyncTask = nil
            isSyncing = false
            connectionState = .hostNotConfigured
            return nil
        }

        syncGeneration &+= 1
        let generation = syncGeneration
        isSyncing = true

        let task = Task { @MainActor [weak self] in
            await previousTask?.value
            if let beforeSync {
                await beforeSync()
            }
            guard let self, !Task.isCancelled, syncGeneration == generation else { return }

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

            guard !Task.isCancelled, syncGeneration == generation else { return }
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

    func saveQuestHost(_ rawInput: String) -> Bool {
        switch QuestEndpointFormatter.parse(rawInput) {
        case .invalid:
            return false
        case .empty:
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

    func dismissDiagnosticsPanel() {
        diagnosticsDismissed = true
    }

    func dismissLocalNetworkDeniedPanel() {
        localNetworkDeniedDismissed = true
    }

    func dismissIpSetupPanel() {
        ipSetupDismissed = true
    }

    func clearAllHistory() {
        selectedPeriodKey = nil
        let previousTask = activePipelineTask
        activeSyncTask?.cancel()
        activeSyncTask = nil
        syncGeneration &+= 1
        let generation = syncGeneration
        isSyncing = false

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

    func selectTab(_ tab: MainTab) {
        selectedTab = tab
    }

    func selectGranularity(_ newGranularity: PeriodGranularity) {
        granularity = newGranularity
        selectedPeriodKey = nil
        recomputeProjections()
    }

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

    func freePracticeSummary(for localDate: String) -> FreePracticeSummaryRow {
        if let record = cachedFreePracticeRecords.first(where: { $0.localDate == localDate }) {
            return record.toSummaryRow()
        }
        return FreePracticeSummaryRow(localDate: localDate, stats: SessionStats())
    }

    func matchSummary(for matchId: String) -> MatchSummaryRow? {
        cachedMatchRecords.first(where: { $0.matchId == matchId })?.toSummaryRow()
    }

    // MARK: - Persistence Mutations

    private func loadAllIngestedSnapshots() -> [IngestedFileSnapshot] {
        let descriptor = FetchDescriptor<IngestedFileRecord>(
            sortBy: [SortDescriptor(\.fileStartTimeMs, order: .forward)]
        )
        let records = (try? modelContext.fetch(descriptor)) ?? []
        return records.map { $0.toSnapshot() }
    }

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

    private func commitParsedBatch(
        matchUpdates: [MatchBatchUpdate],
        freePracticeDeltas: [FreePracticeDayDelta],
        watermark: IngestedFileSnapshot
    ) {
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
                    stats: delta.statsDelta,
                    pointWins: delta.pointWinsDelta,
                    shotWins: delta.shotWinsDelta,
                    opponentStats: delta.opponentStatsDelta,
                    opponentShotWins: delta.opponentShotWinsDelta
                )
                modelContext.insert(record)
            }
        }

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

    private func reloadFromDatabase() {
        cachedFreePracticeRecords = (try? modelContext.fetch(FetchDescriptor<FreePracticeDayRecord>())) ?? []
        let matchDesc = FetchDescriptor<MatchRecord>(
            sortBy: [SortDescriptor(\.startedAtMs, order: .reverse)]
        )
        cachedMatchRecords = (try? modelContext.fetch(matchDesc)) ?? []
        recomputeProjections()
    }

    // MARK: - Projection & Rollup Computations

    private func recomputeProjections() {
        // Today
        todayStats = computeStatsForDate(todayDateKey)
        todayFreePractice = freePracticeSummary(for: todayDateKey)
        todayMatches = cachedMatchRecords
            .filter { $0.localDate == todayDateKey }
            .map { $0.toSummaryRow() }

        // Period list (newest first)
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
    }

    private struct MutablePeriodAcc {
        var stats: SessionStats = .init()
        var matchCount: Int = 0
        var matchWins: Int = 0
        var matchLosses: Int = 0
        var activeDates: Set<String> = []
    }

    private func aggregatePeriodStats(
        keySelector: (FreePracticeDayRecord) -> String,
        matchKeySelector: (MatchRecord) -> String
    ) -> [PeriodCountStats] {
        var buckets: [String: MutablePeriodAcc] = [:]

        for fp in cachedFreePracticeRecords {
            let key = keySelector(fp)
            var acc = buckets[key] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(fp.stats)
            acc.activeDates.insert(fp.localDate)
            buckets[key] = acc
        }

        for m in cachedMatchRecords {
            let key = matchKeySelector(m)
            var acc = buckets[key] ?? MutablePeriodAcc()
            acc.stats = acc.stats.mergeWith(m.stats)
            acc.matchCount += 1
            if m.isWinner == true { acc.matchWins += 1 }
            if m.isWinner == false { acc.matchLosses += 1 }
            acc.activeDates.insert(m.localDate)
            buckets[key] = acc
        }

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
                    matchLosses: acc.matchLosses
                )
            }
            .sorted { $0.periodKey > $1.periodKey }
    }

    private func computeStatsForDate(_ localDate: String) -> PeriodCountStats {
        var combined = SessionStats()
        var matchCount = 0
        var matchWins = 0
        var matchLosses = 0
        var hasRows = false

        for fp in cachedFreePracticeRecords where fp.localDate == localDate {
            combined = combined.mergeWith(fp.stats)
            hasRows = true
        }
        for m in cachedMatchRecords where m.localDate == localDate {
            combined = combined.mergeWith(m.stats)
            matchCount += 1
            if m.isWinner == true { matchWins += 1 }
            if m.isWinner == false { matchLosses += 1 }
            hasRows = true
        }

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
            matchLosses: matchLosses
        )
    }

    private func computeDailyBreakdown(in granularity: PeriodGranularity, periodKey: String) -> [PeriodCountStats] {
        var buckets: [String: MutablePeriodAcc] = [:]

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
            acc.matchCount += 1
            if m.isWinner == true { acc.matchWins += 1 }
            if m.isWinner == false { acc.matchLosses += 1 }
            acc.activeDates.insert(m.localDate)
            buckets[m.localDate] = acc
        }

        // Newest first (matches MainViewModel.daysInPeriodFlow)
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
                    matchLosses: acc.matchLosses
                )
            }
            .sorted { $0.periodKey > $1.periodKey }
    }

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
            guard matchesPeriod else { continue }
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
