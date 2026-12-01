import SwiftUI

struct DayActivityListCard: View {
    let freePractice: FreePracticeSummaryRow?
    let matches: [MatchSummaryRow]
    let emptyText: String

    private var hasPractice: Bool {
        freePractice?.hasShots == true
    }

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

struct FreePracticeCardRow: View {
    let practice: FreePracticeSummaryRow

    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(L10n.string("free_practice_title"))
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                        .lineLimit(1)
                    Text(L10n.string("free_practice_badge"))
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(EttColors.middle)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(EttColors.middle.opacity(0.18)))
                }
                Text(L10n.format("subtitle_serves_rallies", Int64(practice.serveCount), Int64(practice.totalRallyShots)))
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)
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
                    .foregroundStyle(EttColors.middle)
                    .lineLimit(1)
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

struct MatchCardRow: View {
    let match: MatchSummaryRow

    private var timeText: String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.dateFormat = L10n.string("match_time_format")
        return fmt.string(from: Date(timeIntervalSince1970: Double(match.startedAtMs) / 1000.0))
    }

    private var opponentTitle: String {
        if let elo = match.opponentElo, !elo.isEmpty {
            return L10n.format("match_vs_with_elo", match.opponentName, elo)
        }
        return L10n.format("match_vs_no_elo", match.opponentName)
    }

    private var resultInfo: (tag: String, color: Color) {
        let hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
        switch match.isWinner {
        case true:
            let tag = hasSets
                ? L10n.format("match_result_win_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                : L10n.string("match_result_win")
            return (tag, EttColors.forehand)
        case false:
            let tag = hasSets
                ? L10n.format("match_result_loss_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                : L10n.string("match_result_loss")
            return (tag, EttColors.error)
        case nil:
            return (L10n.string("match_result_incomplete"), EttColors.warning)
        }
    }

    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(timeText)
                        .font(.caption)
                        .foregroundStyle(EttColors.textSecondary)
                    Text(opponentTitle)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                        .lineLimit(1)
                }

                HStack(spacing: 8) {
                    Text(L10n.string(match.isRanked ? "match_ranked_badge" : "match_casual_badge"))
                        .font(.caption2)
                        .foregroundStyle(EttColors.textSecondary)
                    Text(resultInfo.tag)
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(resultInfo.color)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(Capsule().fill(resultInfo.color.opacity(0.16)))
                    if let roundScores = match.roundScores, !roundScores.isEmpty {
                        Text(roundScores)
                            .font(.caption2)
                            .foregroundStyle(EttColors.textSecondary)
                            .lineLimit(1)
                    }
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

struct PeriodSummaryRow: View {
    let period: PeriodCountStats
    let isSelected: Bool
    let onTap: () -> Void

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

struct DayInPeriodCardRow: View {
    let day: PeriodCountStats
    let onTap: () -> Void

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
