import SwiftUI

/// Card listing a day's free-practice entry and match rows with navigation links.
struct DayActivityListCard: View {
    /// Optional free-practice summary row for the day.
    let freePractice: FreePracticeSummaryRow?
    /// Matches played on that day, ordered newest-first.
    let matches: [MatchSummaryRow]
    /// Localized placeholder text shown when no sessions exist for the day.
    let emptyText: String

    /// True if the free-practice summary has at least one recorded shot.
    private var hasPractice: Bool {
        freePractice?.hasShots == true
    }

    /// Section card displaying empty copy or tappable navigation rows for practice and matches.
    var body: some View {
        SectionCard(title: L10n.string("section_day_activity")) {
            if !hasPractice, matches.isEmpty {
                Text(emptyText)
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
            } else {
                VStack(spacing: 8) {
                    if let freePractice, freePractice.hasShots {
                        NavigationLink(value: DayActivitySelection.freePractice(localDate: freePractice.localDate)) {
                            FreePracticeCardRow(practice: freePractice)
                        }
                        .buttonStyle(.plain)
                    }
                    ForEach(matches) { match in
                        NavigationLink(value: DayActivitySelection.match(matchId: match.matchId)) {
                            MatchCardRow(match: match)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }
}

/// Compact row summarizing a day's free-practice shot total and zone distribution bar.
struct FreePracticeCardRow: View {
    /// Free-practice summary data for the row.
    let practice: FreePracticeSummaryRow

    /// Row layout with title/badge on the left and mini zone bar + shot count on the right.
    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                Text(L10n.string("free_practice_title"))
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.textPrimary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Text(L10n.string("free_practice_badge"))
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(EttColors.middle)
                    .lineLimit(1)
                    .fixedSize()
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(EttColors.middle.opacity(0.18)))
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                MiniZoneBar(
                    forehand: practice.forehandCount,
                    middle: practice.middleCount,
                    backhand: practice.backhandCount
                )
                Text(L10n.format("shots_count_short", Int64(practice.totalShots)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textPrimary)
                    .lineLimit(1)
                    .fixedSize()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(EttColors.textSecondary)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(EttColors.surfaceVariant)
        )
    }
}

/// Compact row displaying match start time, opponent, ranked badge, W/L pill, and shot summary.
struct MatchCardRow: View {
    /// Match summary row rendered in the activity list.
    let match: MatchSummaryRow
    /// Displays local calendar date alongside start time when true.
    var showDate: Bool = false

    /// Formatted start time (or date + time) string for the match.
    private var timeText: String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.dateFormat = L10n.string(showDate ? "match_date_time_format" : "match_time_format")
        return fmt.string(from: Date(timeIntervalSince1970: Double(match.startedAtMs) / 1000.0))
    }

    /// Localized "vs <Opponent>" header text.
    private var opponentTitle: String {
        L10n.format("match_vs_no_elo", match.opponentName)
    }

    /// Formatted result badge label and semantic accent color.
    private var resultInfo: (tag: String, color: Color) {
        match.resultBadgeInfo
    }

    /// Row layout with match metadata on the left and mini zone bar + shot count on the right.
    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                if showDate {
                    Text(timeText)
                        .font(.caption)
                        .foregroundStyle(EttColors.textSecondary)
                        .fixedSize()
                    Text(opponentTitle)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                } else {
                    HStack(spacing: 6) {
                        Text(timeText)
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)
                            .fixedSize()
                        Text(opponentTitle)
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(EttColors.textPrimary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                }

                HStack(spacing: 8) {
                    let baseMode = L10n.string(match.isRanked ? "match_ranked_badge" : "match_casual_badge")
                    let modeText = match.isDoubles ? "\(baseMode) · \(L10n.string("match_doubles_badge"))" : baseMode
                    Text(modeText)
                        .font(.caption2)
                        .foregroundStyle(EttColors.textSecondary)
                    Text(resultInfo.tag)
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(resultInfo.color)
                        .lineLimit(1)
                        .fixedSize()
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(resultInfo.color.opacity(0.16)))
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                MiniZoneBar(
                    forehand: match.forehandCount,
                    middle: match.middleCount,
                    backhand: match.backhandCount
                )
                Text(L10n.format("shots_count_short", Int64(match.totalShots)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textPrimary)
                    .lineLimit(1)
                    .fixedSize()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(EttColors.textSecondary)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(EttColors.surfaceVariant)
        )
    }
}

/// Selectable row representing a week, month, or year bucket in HistoryView.
struct PeriodSummaryRow: View {
    /// Rolled-up statistics for the period.
    let period: PeriodCountStats
    /// Highlights the row when it matches the currently active period.
    let isSelected: Bool
    /// Action triggered when the user taps the row.
    let onTap: () -> Void

    /// Selectable card row displaying period key, match/serve summary, mini zone bar, and total shots.
    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(period.periodKey)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                    Text(
                        (period.matchWins + period.matchLosses > 0)
                            ? L10n.format("period_row_subtitle_record", Int64(period.matchCount), Int64(period.matchWins), Int64(period.matchLosses), Int64(period.serveCount))
                            : L10n.format("period_row_subtitle", Int64(period.matchCount), Int64(period.serveCount))
                    )
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
                }

                Spacer(minLength: 8)

                HStack(spacing: 8) {
                    MiniZoneBar(
                        forehand: period.forehandCount,
                        middle: period.middleCount,
                        backhand: period.backhandCount
                    )
                    Text(L10n.format("shots_count_short", Int64(period.totalShots)))
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(isSelected ? EttColors.middle.opacity(0.16) : EttColors.surfaceVariant)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(isSelected ? EttColors.middle.opacity(0.5) : .clear, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }
}

extension MatchSummaryRow {
    /// Formatted result badge text and semantic accent color shared across match views.
    var resultBadgeInfo: (tag: String, color: Color) {
        if isInvalid {
            return (L10n.string("match_result_invalid"), EttColors.textSecondary)
        }
        let hasSets = localSetsWon > 0 || opponentSetsWon > 0
        switch isWinner {
        case true:
            let tag = hasSets
                ? L10n.format("match_result_win_sets", Int64(localSetsWon), Int64(opponentSetsWon))
                : L10n.string("match_result_win")
            return (tag, EttColors.forehand)
        case false:
            let tag = hasSets
                ? L10n.format("match_result_loss_sets", Int64(localSetsWon), Int64(opponentSetsWon))
                : L10n.string("match_result_loss")
            return (tag, EttColors.error)
        case nil:
            return (L10n.string("match_result_incomplete"), EttColors.warning)
        }
    }
}

/// Tappable row for drilling down from a multi-day period into a specific day.
struct DayInPeriodCardRow: View {
    /// Daily rolled-up statistics for the active day.
    let day: PeriodCountStats
    /// Action triggered when the user taps the day row.
    let onTap: () -> Void

    /// Card row displaying date, match/serve subtitle, mini zone bar, and shot total.
    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(day.periodKey)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                    Text(
                        (day.matchWins + day.matchLosses > 0)
                            ? L10n.format("period_row_subtitle_record", Int64(day.matchCount), Int64(day.matchWins), Int64(day.matchLosses), Int64(day.serveCount))
                            : L10n.format("period_row_subtitle", Int64(day.matchCount), Int64(day.serveCount))
                    )
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
                }

                Spacer(minLength: 8)

                HStack(spacing: 8) {
                    MiniZoneBar(
                        forehand: day.forehandCount,
                        middle: day.middleCount,
                        backhand: day.backhandCount
                    )
                    Text(L10n.format("shots_count_short", Int64(day.totalShots)))
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.middle)
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(EttColors.textSecondary)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(EttColors.surfaceVariant)
            )
        }
        .buttonStyle(.plain)
    }
}
