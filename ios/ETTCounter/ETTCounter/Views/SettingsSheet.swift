import SwiftUI
#if canImport(UIKit)
    import UIKit
#endif

struct SettingsSheet: View {
    @Environment(ETTCounterStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var hostInput: String = ""
    @State private var baselineInput: String = ""
    @State private var hasEdited: Bool = false
    @State private var submitFailed: Bool = false
    @State private var confirmClear: Bool = false
    @State private var showConnectionHelp: Bool = false
    @State private var showAboutApp: Bool = false

    private var versionName: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0"
    }

    private var isValidHost: Bool {
        if case .valid = QuestEndpointFormatter.parse(hostInput) {
            return true
        }
        return false
    }

    private var hostError: Bool {
        submitFailed || (hasEdited && !isValidHost)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if case .localNetworkDenied = store.connectionState {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 8) {
                                Image(systemName: "wifi.exclamationmark")
                                    .foregroundStyle(EttColors.error)
                                Text(L10n.string("diag_title_local_network_denied"))
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(EttColors.error)
                            }

                            Text(L10n.string("settings_local_network_denied_desc"))
                                .font(.caption)
                                .foregroundStyle(EttColors.textPrimary)
                                .fixedSize(horizontal: false, vertical: true)

                            Button {
                                #if canImport(UIKit)
                                    if let url = URL(string: UIApplication.openSettingsURLString) {
                                        openURL(url)
                                    }
                                #endif
                            } label: {
                                Label(L10n.string("action_open_settings"), systemImage: "gear")
                                    .font(.subheadline.weight(.bold))
                                    .foregroundStyle(Color(hex: 0x0B1220))
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .background(Capsule().fill(EttColors.middle))
                            }
                        }
                        .padding(16)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(EttColors.error.opacity(0.12))
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(EttColors.error.opacity(0.55), lineWidth: 1)
                        )
                    }

                    // Meta Quest Connection
                    VStack(alignment: .leading, spacing: 10) {
                        Text(L10n.string("settings_quest_ip_title"))
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(EttColors.textPrimary)

                        Text(L10n.string("settings_quest_ip_desc"))
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)

                        QuestIpInputField(
                            hostInput: $hostInput,
                            isError: hostError,
                            onUserEdit: {
                                if hostInput != baselineInput {
                                    hasEdited = true
                                }
                                if submitFailed { submitFailed = false }
                            },
                            onSubmit: submitHost
                        )

                        Button(action: submitHost) {
                            Text(L10n.string("action_save_sync"))
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(Color(hex: 0x052E16))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(Capsule().fill(EttColors.forehand))
                        }
                        .disabled(!isValidHost)
                        .opacity(isValidHost ? 1.0 : 0.45)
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
                let initial = store.questHostInput.isEmpty ? ETTCounterStore.defaultQuestIpPrefix : store.questHostInput
                baselineInput = initial
                hostInput = initial
                hasEdited = false
                submitFailed = false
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
        guard isValidHost else {
            hasEdited = true
            submitFailed = true
            return
        }
        let ok = store.saveQuestHost(hostInput)
        submitFailed = !ok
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

                    ConnectionStepPills(
                        includeIpStep: true,
                        isCompact: true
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

    private func setScoreColor(_ scoreText: String) -> Color {
        let parts = scoreText.split { $0 == "-" || $0 == "–" }
        if parts.count >= 2,
           let localPts = Int(parts[0].trimmingCharacters(in: .whitespaces)),
           let oppPts = Int(parts[1].trimmingCharacters(in: .whitespaces))
        {
            if localPts > oppPts { return EttColors.forehand }
            if localPts < oppPts { return EttColors.error }
        }
        return EttColors.textPrimary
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
                                        .foregroundStyle(setScoreColor(scoreText))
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
        }
        .presentationDetents([.medium])
    }
}
