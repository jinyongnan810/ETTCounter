import SwiftUI

/// Historical analytics screen supporting day, week, month, and year navigation and drill-down.
struct HistoryView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Callback opening the Settings sheet.
    let onOpenSettings: () -> Void
    /// Callback opening the Win Rate Help guide sheet.
    let onShowWinRateHelp: () -> Void

    /// Expands the period list beyond `collapsedListLimit`.
    @State private var showAllPeriods: Bool = false
    /// Expands the active-days-in-period list beyond `collapsedListLimit`.
    @State private var showAllActiveDays: Bool = false

    /// Adaptive historical charts, period summaries, match win-rate cards, and session lists.
    var body: some View {
        @Bindable var bindableStore = store

        NavigationStack {
            GeometryReader { proxy in
                let contentWidth = min(max(proxy.size.width - 32, 0), 1160)
                let isCompact = proxy.size.width < 600
                let isExpanded = proxy.size.width >= 820
                let activePeriodKey = store.resolvedPeriodKey ?? store.selectedPeriodStats?.periodKey
                let weekRangeSubtitle: String? = (store.granularity == .week && activePeriodKey != nil)
                    ? TimeBucketFormatter.formatIsoWeekDateRange(activePeriodKey!)
                    : nil

                ScrollView {
                    VStack(spacing: 12) {
                        // Step 1: Show connection status banner if needed.
                        ConnectionStatusBanner(
                            containerWidth: contentWidth,
                            onOpenSettings: onOpenSettings
                        )

                        // Step 2: Build granularity segmented picker and previous/next period stepper.
                        let granularityControl = Picker("", selection: Binding(
                            get: { store.granularity },
                            set: { store.selectGranularity($0) }
                        )) {
                            ForEach(PeriodGranularity.allCases) { gran in
                                Text(gran.label).tag(gran)
                            }
                        }
                        .pickerStyle(.segmented)

                        let periodStepper = HStack(spacing: 10) {
                            Button {
                                store.selectPreviousPeriod()
                            } label: {
                                Image(systemName: "chevron.left")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(store.canGoPreviousPeriod ? EttColors.textPrimary : EttColors.textSecondary.opacity(0.4))
                                    .frame(width: 34, height: 34)
                                    .background(Circle().fill(EttColors.surfaceVariant))
                                    .overlay(Circle().strokeBorder(EttColors.border, lineWidth: 1))
                            }
                            .disabled(!store.canGoPreviousPeriod)
                            .accessibilityLabel(L10n.string("cd_previous_period"))

                            VStack(spacing: 1) {
                                Text(activePeriodKey ?? L10n.string("label_no_data"))
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(EttColors.textPrimary)
                                if let weekRangeSubtitle {
                                    Text(weekRangeSubtitle)
                                        .font(.caption2)
                                        .foregroundStyle(EttColors.textSecondary)
                                }
                            }
                            .frame(minWidth: 90)

                            Button {
                                store.selectNextPeriod()
                            } label: {
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(store.canGoNextPeriod ? EttColors.textPrimary : EttColors.textSecondary.opacity(0.4))
                                    .frame(width: 34, height: 34)
                                    .background(Circle().fill(EttColors.surfaceVariant))
                                    .overlay(Circle().strokeBorder(EttColors.border, lineWidth: 1))
                            }
                            .disabled(!store.canGoNextPeriod)
                            .accessibilityLabel(L10n.string("cd_next_period"))
                        }

                        if isCompact {
                            VStack(spacing: 8) {
                                granularityControl
                                HStack {
                                    Spacer()
                                    periodStepper
                                }
                            }
                        } else {
                            HStack(spacing: 16) {
                                granularityControl
                                    .frame(maxWidth: 360)
                                Spacer()
                                periodStepper
                            }
                        }

                        // Step 3: Build interactive calendar heatmap (day mode) or stacked bar chart (week/month/year).
                        let chartTitle: String = switch store.granularity {
                        case .day: L10n.string("chart_title_day")
                        case .week: L10n.string("chart_title_week")
                        case .month: L10n.string("chart_title_month")
                        case .year: L10n.string("chart_title_year")
                        }

                        let chartCard = SectionCard(
                            title: chartTitle,
                            trailing: {
                                if store.granularity == .day, !isCompact {
                                    CalendarLegend()
                                }
                            }
                        ) {
                            if store.granularity == .day {
                                VStack(alignment: .leading, spacing: 8) {
                                    if isCompact {
                                        CalendarLegend()
                                            .frame(maxWidth: .infinity, alignment: .trailing)
                                    }
                                    MonthCalendarChart(
                                        items: store.chartBreakdown,
                                        selectedKey: activePeriodKey,
                                        onSelectPeriod: { store.selectPeriodByKey($0) }
                                    )
                                }
                            } else {
                                PeriodStackedBarChart(
                                    granularity: store.granularity,
                                    items: store.chartBreakdown,
                                    selectedKey: activePeriodKey,
                                    onSelectPeriod: { store.selectPeriodByKey($0) }
                                )
                            }
                        }

                        // Step 4: Build period summary card and pair it with the chart on wide viewports.
                        let summaryTitle = L10n.format("section_period_summary", store.granularity.label)
                        let periodSummaryCard = SectionCard(
                            title: summaryTitle,
                            trailing: {
                                if let stats = store.selectedPeriodStats, store.granularity != .day {
                                    Text(L10n.format("period_summary_days_badge", Int64(stats.activeDaysCount)))
                                        .font(.caption2)
                                        .foregroundStyle(EttColors.textSecondary)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 3)
                                        .background(Capsule().fill(EttColors.surfaceVariant))
                                }
                            }
                        ) {
                            if let stats = store.selectedPeriodStats {
                                PeriodSummaryCardContent(
                                    stats: stats,
                                    containerWidth: isExpanded ? contentWidth * 0.45 : contentWidth
                                )
                            } else {
                                Text(L10n.string("empty_recorded_data"))
                                    .font(.caption)
                                    .foregroundStyle(EttColors.textSecondary)
                            }
                        }

                        if isExpanded {
                            HStack(alignment: .top, spacing: 12) {
                                chartCard.frame(maxWidth: .infinity)
                                periodSummaryCard.frame(maxWidth: .infinity)
                            }
                        } else {
                            chartCard
                            periodSummaryCard
                        }

                        // Step 5: Render period-wide match shot win-rate breakdown card.
                        MatchShotWinRatesCard(
                            winRates: store.matchShotWinRates,
                            containerWidth: contentWidth,
                            onShowHelp: onShowWinRateHelp
                        )

                        // Step 6: Show day sessions in day mode, or period list + active-days drilldown otherwise.
                        if store.granularity == .day {
                            DayActivityListCard(
                                freePractice: store.freePracticeForSelectedDay,
                                matches: store.matchesForSelectedDay,
                                emptyText: L10n.string("empty_day_activity")
                            )
                        } else {
                            let listTitleKey: String.LocalizationValue = switch store.granularity {
                            case .day: "period_list_title_day"
                            case .week: "period_list_title_week"
                            case .month: "period_list_title_month"
                            case .year: "period_list_title_year"
                            }
                            let visiblePeriods = showAllPeriods
                                ? store.periodStatsList
                                : Array(store.periodStatsList.prefix(ETTCounterStore.collapsedListLimit))

                            let allPeriodsCard = SectionCard(
                                title: L10n.format(listTitleKey, Int64(store.periodStatsList.count))
                            ) {
                                VStack(spacing: 6) {
                                    ForEach(visiblePeriods) { period in
                                        PeriodSummaryRow(
                                            period: period,
                                            isSelected: period.periodKey == activePeriodKey
                                        ) {
                                            store.selectPeriodByKey(period.periodKey)
                                        }
                                    }
                                    if store.periodStatsList.count > ETTCounterStore.collapsedListLimit {
                                        Button {
                                            showAllPeriods.toggle()
                                        } label: {
                                            Text(showAllPeriods
                                                ? L10n.string("action_show_less")
                                                : L10n.format("action_show_all_items", Int64(store.periodStatsList.count)))
                                                .font(.caption.weight(.bold))
                                                .foregroundStyle(EttColors.textPrimary)
                                                .frame(maxWidth: .infinity)
                                                .padding(.vertical, 9)
                                                .background(Capsule().fill(EttColors.surfaceVariant))
                                                .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
                                        }
                                    }
                                }
                            }

                            let visibleDays = showAllActiveDays
                                ? store.daysInSelectedPeriod
                                : Array(store.daysInSelectedPeriod.prefix(ETTCounterStore.collapsedListLimit))

                            let activeDaysCard = SectionCard(
                                title: L10n.format("section_days_in_period", Int64(store.daysInSelectedPeriod.count))
                            ) {
                                VStack(spacing: 6) {
                                    ForEach(visibleDays) { day in
                                        DayInPeriodCardRow(day: day) {
                                            store.selectPeriodByKey(day.periodKey)
                                        }
                                    }
                                    if store.daysInSelectedPeriod.count > ETTCounterStore.collapsedListLimit {
                                        Button {
                                            showAllActiveDays.toggle()
                                        } label: {
                                            Text(showAllActiveDays
                                                ? L10n.string("action_show_less")
                                                : L10n.format("action_show_all_items", Int64(store.daysInSelectedPeriod.count)))
                                                .font(.caption.weight(.bold))
                                                .foregroundStyle(EttColors.textPrimary)
                                                .frame(maxWidth: .infinity)
                                                .padding(.vertical, 9)
                                                .background(Capsule().fill(EttColors.surfaceVariant))
                                                .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
                                        }
                                    }
                                }
                            }

                            if isExpanded {
                                HStack(alignment: .top, spacing: 12) {
                                    allPeriodsCard.frame(maxWidth: .infinity)
                                    activeDaysCard.frame(maxWidth: .infinity)
                                }
                            } else {
                                allPeriodsCard
                                activeDaysCard
                            }
                        }
                    }
                    .frame(maxWidth: 1160)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .frame(maxWidth: .infinity)
                }
                .refreshable {
                    await store.refreshNow()
                }
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("tab_history"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            // Step 7: Wire toolbar status/settings, navigation destinations, and list collapse resets.
            .toolbar {
                if #available(iOS 26.0, *) {
                    ToolbarItem(placement: .topBarLeading) {
                        ConnectionStatusDot(
                            state: store.connectionState,
                            endpointDisplay: store.resolvedEndpointDisplay,
                            onTap: onOpenSettings
                        )
                    }
                    .sharedBackgroundVisibility(.hidden)
                } else {
                    ToolbarItem(placement: .topBarLeading) {
                        ConnectionStatusDot(
                            state: store.connectionState,
                            endpointDisplay: store.resolvedEndpointDisplay,
                            onTap: onOpenSettings
                        )
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(action: onOpenSettings) {
                        Image(systemName: "gearshape.fill")
                            .foregroundStyle(EttColors.textPrimary)
                    }
                    .accessibilityLabel(L10n.string("cd_settings"))
                }
            }
            .navigationDestination(for: DayActivitySelection.self) { selection in
                switch selection {
                case let .freePractice(localDate):
                    FreePracticeDetailView(
                        localDate: localDate,
                        onOpenSettings: onOpenSettings
                    )
                case let .match(matchId):
                    MatchDetailView(
                        matchId: matchId,
                        onOpenSettings: onOpenSettings,
                        onShowWinRateHelp: onShowWinRateHelp
                    )
                }
            }
            .onChange(of: store.granularity) { _, _ in
                showAllPeriods = false
                showAllActiveDays = false
            }
            .onChange(of: store.resolvedPeriodKey) { _, _ in
                showAllActiveDays = false
            }
        }
    }
}
