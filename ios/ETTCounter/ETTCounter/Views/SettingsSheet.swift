import SwiftUI
#if canImport(UIKit)
    import UIKit
#endif

/// Modal sheet for configuring the Quest IP, clearing stored history, and opening help/about pages.
struct SettingsSheet: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Environment action to close the settings sheet.
    @Environment(\.dismiss) private var dismiss
    /// Environment action to open iOS Settings or external URLs.
    @Environment(\.openURL) private var openURL

    /// Editable Quest host/IP string in the text field.
    @State private var hostInput: String = ""
    /// Initial host value loaded on appear to track edits.
    @State private var baselineInput: String = ""
    /// True once the user has modified `hostInput` away from `baselineInput`.
    @State private var hasEdited: Bool = false
    /// True after a save attempt fails validation.
    @State private var submitFailed: Bool = false
    /// Toggles inline two-step confirmation for clearing all persisted data.
    @State private var confirmClear: Bool = false
    /// Controls presentation of ConnectionHelpSheet.
    @State private var showConnectionHelp: Bool = false
    /// Controls presentation of AboutAppSheet.
    @State private var showAboutApp: Bool = false

    /// App marketing version string from Info.plist.
    private var versionName: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0"
    }

    /// True when `hostInput` parses as a valid host/IPv4/IPv6 endpoint.
    private var isValidHost: Bool {
        if case .valid = QuestEndpointFormatter.parse(hostInput) {
            return true
        }
        return false
    }

    /// True when validation error styling should be shown on the host field.
    private var hostError: Bool {
        submitFailed || (hasEdited && !isValidHost)
    }

    /// Settings form layout with LAN permission alert, Quest IP card, clear data card, and info links.
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    // Step 1: Show Local Network permission card if LAN access is currently denied.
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

                    // Step 2: Render Meta Quest IP/host input and Save & Sync action.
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

                    // Step 3: Render Recorded Data card with inline confirmation for clearing history.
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

                    // Step 4: Render About, Privacy Policy, and app version footer.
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

    /// Validates and saves the entered Quest host/IP, dismissing the sheet on success.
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

/// Help modal explaining how to enable the Eleven Table Tennis file share server on Meta Quest.
struct ConnectionHelpSheet: View {
    /// Environment action to dismiss the help sheet.
    @Environment(\.dismiss) private var dismiss
    /// Formatted `host:port` endpoint displayed inside the instructions, if configured.
    let remoteEndpoint: String?

    /// Scrollable setup guide with numbered instruction pills.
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

/// Modal presenting app description, data/physics disclaimer, and version number.
struct AboutAppSheet: View {
    /// Environment action to dismiss the about sheet.
    @Environment(\.dismiss) private var dismiss
    /// App version string displayed at the bottom of the sheet.
    let versionName: String

    /// Scrollable cards describing the app and its local-only architecture.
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

    /// Renders a styled informational section card with title and body text.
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

/// Modal explaining how match win rates, serve/receive outcomes, and rally-length buckets are calculated.
struct WinRateHelpSheet: View {
    /// Environment action to dismiss the help sheet.
    @Environment(\.dismiss) private var dismiss

    /// Scrollable reference cards for each win-rate metric category.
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

    /// Renders a single titled help explanation card.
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

/// Sheet presenting per-set scores and overall match result for a MatchSummaryRow.
struct MatchScoreSheet: View {
    /// Match whose set scores and outcome are displayed.
    let match: MatchSummaryRow

    /// Individual set score strings split from `match.roundScores`.
    private var sets: [String] {
        (match.roundScores ?? "")
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }

    /// Formatted opponent header including ELO when available.
    private var opponentTitle: String {
        if let elo = match.opponentElo, !elo.isEmpty {
            return L10n.format("match_vs_with_elo", match.opponentName, elo)
        }
        return L10n.format("match_vs_no_elo", match.opponentName)
    }

    /// Colors a set score green for won sets, red for lost sets, or primary text otherwise.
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

    /// Scrollable sheet displaying match header, W/L badge, and set-by-set score rows.
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    // Step 1: Render opponent title, ranked/casual badge, and overall set score pill.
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

                    // Step 2: Render empty message or a card row for each recorded set.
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
