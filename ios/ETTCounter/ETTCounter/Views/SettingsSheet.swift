import SwiftUI

struct SettingsSheet: View {
    @Environment(ETTCounterStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    @State private var hostInput: String = ""
    @State private var hostError: Bool = false
    @State private var confirmClear: Bool = false
    @State private var showConnectionHelp: Bool = false
    @State private var showAboutApp: Bool = false

    private var versionName: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0"
    }

    private var helperInfo: (text: String, isError: Bool) {
        if hostError {
            return (L10n.string("ip_input_error"), true)
        }
        if case let .valid(_, _, baseUrl) = QuestEndpointFormatter.parse(hostInput) {
            return (L10n.format("settings_quest_endpoint_preview", baseUrl), false)
        }
        return (L10n.string("ip_input_helper"), false)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    // Meta Quest Connection
                    VStack(alignment: .leading, spacing: 10) {
                        Text(L10n.string("settings_quest_ip_title"))
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(EttColors.textPrimary)

                        Text(L10n.string("settings_quest_ip_desc"))
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)

                        VStack(alignment: .leading, spacing: 6) {
                            Text(L10n.string("ip_input_label"))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(hostError ? EttColors.error : EttColors.middle)

                            TextField(L10n.string("ip_input_placeholder"), text: $hostInput)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .keyboardType(.URL)
                                .submitLabel(.done)
                                .onSubmit { submitHost() }
                                .onChange(of: hostInput) {
                                    if hostError { hostError = false }
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 11)
                                .foregroundStyle(EttColors.textPrimary)
                                .background(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .fill(EttColors.background)
                                )
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .strokeBorder(hostError ? EttColors.error : EttColors.border, lineWidth: 1)
                                )

                            Text(helperInfo.text)
                                .font(.caption2)
                                .foregroundStyle(helperInfo.isError ? EttColors.error : EttColors.textSecondary)
                        }

                        Button(action: submitHost) {
                            Text(L10n.string("action_save_sync"))
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(Color(hex: 0x052E16))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(Capsule().fill(EttColors.forehand))
                        }
                    }
                    .padding(16)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(EttColors.surface)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(EttColors.border, lineWidth: 1)
                    )

                    // Recorded Data
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(L10n.string("settings_data_title"))
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(EttColors.textPrimary)
                                Text(L10n.string(confirmClear ? "confirm_clear_history" : "settings_data_desc"))
                                    .font(.caption)
                                    .foregroundStyle(confirmClear ? EttColors.error : EttColors.textSecondary)
                            }
                            Spacer()
                            if !confirmClear {
                                Button {
                                    withAnimation { confirmClear = true }
                                } label: {
                                    Text(L10n.string("action_clear_history"))
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(EttColors.error)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 8)
                                        .background(Capsule().fill(EttColors.error.opacity(0.16)))
                                        .overlay(Capsule().strokeBorder(EttColors.error.opacity(0.45), lineWidth: 1))
                                }
                            }
                        }

                        if confirmClear {
                            HStack(spacing: 10) {
                                Button {
                                    withAnimation { confirmClear = false }
                                } label: {
                                    Text(L10n.string("action_cancel"))
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(EttColors.textPrimary)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 10)
                                        .background(Capsule().fill(EttColors.surfaceVariant))
                                        .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
                                }

                                Button {
                                    store.clearAllHistory()
                                    dismiss()
                                } label: {
                                    Text(L10n.string("action_confirm_delete"))
                                        .font(.subheadline.weight(.bold))
                                        .foregroundStyle(.white)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 10)
                                        .background(Capsule().fill(EttColors.error))
                                }
                            }
                        }
                    }
                    .padding(16)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(EttColors.surface)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(EttColors.border, lineWidth: 1)
                    )

                    // About & Privacy
                    VStack(spacing: 10) {
                        Button {
                            showAboutApp = true
                        } label: {
                            Label(L10n.string("settings_about_button"), systemImage: "info.circle")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(EttColors.textPrimary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Capsule().fill(EttColors.surface))
                                .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
                        }

                        if let privacyURL = URL(string: L10n.string("privacy_policy_url")) {
                            Link(destination: privacyURL) {
                                Label(L10n.string("settings_privacy_policy"), systemImage: "arrow.up.right.square")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(EttColors.textPrimary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(Capsule().fill(EttColors.surface))
                                    .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
                            }
                        }

                        Text(L10n.format("settings_version_format", versionName))
                            .font(.caption2)
                            .foregroundStyle(EttColors.textSecondary)
                            .padding(.top, 4)
                    }
                }
                .padding(16)
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("settings_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        showConnectionHelp = true
                    } label: {
                        Image(systemName: "questionmark.circle")
                            .foregroundStyle(EttColors.textSecondary)
                    }
                    .accessibilityLabel(L10n.string("cd_connection_help"))
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(L10n.string("action_done")) {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                    .foregroundStyle(EttColors.middle)
                }
            }
            .onAppear {
                hostInput = store.questHostInput.isEmpty ? ETTCounterStore.defaultQuestIpPrefix : store.questHostInput
            }
            .sheet(isPresented: $showConnectionHelp) {
                ConnectionHelpSheet(remoteEndpoint: store.resolvedEndpointDisplay)
            }
            .sheet(isPresented: $showAboutApp) {
                AboutAppSheet(versionName: versionName)
            }
        }
    }

    private func submitHost() {
        let ok = store.saveQuestHost(hostInput)
        hostError = !ok
        if ok {
            dismiss()
        }
    }
}

struct ConnectionHelpSheet: View {
    @Environment(\.dismiss) private var dismiss
    let remoteEndpoint: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    let target = remoteEndpoint ?? L10n.string("ip_input_placeholder")
                    Text(L10n.format("connection_help_body_remote", target))
                        .font(.subheadline)
                        .foregroundStyle(EttColors.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)

                    StepPill(
                        label: L10n.string("diag_step_logging_label"),
                        path: L10n.string("diag_step_logging_path")
                    )
                    StepPill(
                        label: L10n.string("diag_step_sharing_label"),
                        path: L10n.string("diag_step_sharing_path")
                    )
                }
                .padding(16)
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("connection_help_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(L10n.string("action_done")) { dismiss() }
                        .foregroundStyle(EttColors.middle)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

struct AboutAppSheet: View {
    @Environment(\.dismiss) private var dismiss
    let versionName: String

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    infoBlock(
                        title: L10n.string("about_app_desc_title"),
                        body: L10n.string("about_app_desc_body")
                    )
                    infoBlock(
                        title: L10n.string("about_app_disclaimer_title"),
                        body: L10n.string("about_app_disclaimer_body")
                    )
                    Text(L10n.format("settings_version_format", versionName))
                        .font(.caption)
                        .foregroundStyle(EttColors.textSecondary)
                        .padding(.top, 4)
                }
                .padding(16)
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("about_app_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(L10n.string("action_done")) { dismiss() }
                        .foregroundStyle(EttColors.middle)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func infoBlock(title: String, body: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.subheadline.weight(.bold))
                .foregroundStyle(EttColors.middle)
            Text(body)
                .font(.caption)
                .foregroundStyle(EttColors.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(EttColors.surface))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(EttColors.border, lineWidth: 1))
    }
}

struct WinRateHelpSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 10) {
                    helpSection(title: L10n.string("winrate_help_scope_title"), body: L10n.string("winrate_help_scope_body"))
                    helpSection(title: L10n.string("winrate_help_rally_title"), body: L10n.string("winrate_help_rally_body"))
                    helpSection(title: L10n.string("winrate_help_serve_title"), body: L10n.string("winrate_help_serve_body"))
                    helpSection(title: L10n.string("winrate_help_receive_title"), body: L10n.string("winrate_help_receive_body"))
                    helpSection(title: L10n.string("winrate_help_serve_type_title"), body: L10n.string("winrate_help_serve_type_body"))
                    helpSection(title: L10n.string("winrate_help_rally_length_title"), body: L10n.string("winrate_help_rally_length_body"))
                }
                .padding(16)
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("winrate_help_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(L10n.string("action_done")) { dismiss() }
                        .foregroundStyle(EttColors.middle)
                }
            }
        }
    }

    private func helpSection(title: String, body: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.subheadline.weight(.bold))
                .foregroundStyle(EttColors.middle)
            Text(body)
                .font(.caption)
                .foregroundStyle(EttColors.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(EttColors.surface))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(EttColors.border, lineWidth: 1))
    }
}

struct MatchScoreSheet: View {
    @Environment(\.dismiss) private var dismiss
    let match: MatchSummaryRow

    private var sets: [String] {
        (match.roundScores ?? "")
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }

    private var opponentTitle: String {
        if let elo = match.opponentElo, !elo.isEmpty {
            return L10n.format("match_vs_with_elo", match.opponentName, elo)
        }
        return L10n.format("match_vs_no_elo", match.opponentName)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(opponentTitle)
                                .font(.headline.weight(.bold))
                                .foregroundStyle(EttColors.textPrimary)
                            Text(L10n.string(match.isRanked ? "match_ranked_badge" : "match_casual_badge"))
                                .font(.caption)
                                .foregroundStyle(EttColors.textSecondary)
                        }
                        Spacer()
                        let hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
                        let resultInfo: (String, Color) = switch match.isWinner {
                        case true:
                            (hasSets
                                ? L10n.format("match_result_win_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                                : L10n.string("match_result_win"), EttColors.forehand)
                        case false:
                            (hasSets
                                ? L10n.format("match_result_loss_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                                : L10n.string("match_result_loss"), EttColors.error)
                        case nil:
                            (L10n.string("match_result_incomplete"), EttColors.warning)
                        }
                        Text(resultInfo.0)
                            .font(.caption.weight(.heavy))
                            .foregroundStyle(resultInfo.1)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(resultInfo.1.opacity(0.16)))
                            .overlay(Capsule().strokeBorder(resultInfo.1.opacity(0.5), lineWidth: 1))
                    }

                    if sets.isEmpty {
                        Text(L10n.string("match_score_empty"))
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)
                            .padding(14)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(EttColors.surface))
                    } else {
                        VStack(spacing: 8) {
                            ForEach(Array(sets.enumerated()), id: \.offset) { idx, scoreText in
                                HStack {
                                    Text(L10n.format("match_score_set_label", Int64(idx + 1)))
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(EttColors.textSecondary)
                                    Spacer()
                                    Text(scoreText)
                                        .font(.headline.weight(.heavy))
                                        .foregroundStyle(EttColors.textPrimary)
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                                .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(EttColors.surface))
                                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(EttColors.border, lineWidth: 1))
                            }
                        }
                    }
                }
                .padding(16)
            }
            .background(EttColors.background.ignoresSafeArea())
            .navigationTitle(L10n.string("match_score_dialog_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(L10n.string("action_done")) { dismiss() }
                        .foregroundStyle(EttColors.middle)
                }
            }
        }
        .presentationDetents([.medium])
    }
}
