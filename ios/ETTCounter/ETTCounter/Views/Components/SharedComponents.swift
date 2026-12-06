import SwiftUI
#if canImport(UIKit)
    import UIKit
#endif

/// Wrapping horizontal layout that flows child views onto new lines when exceeding available width.
struct FlowLayout: Layout {
    /// Horizontal gap between adjacent items on the same line.
    var horizontalSpacing: CGFloat = 8
    /// Vertical gap between wrapped lines.
    var verticalSpacing: CGFloat = 6

    /// Measures wrapped line dimensions and returns the enclosing size.
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache _: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var currentX: CGFloat = 0
        var currentY: CGFloat = 0
        var lineHeight: CGFloat = 0
        var totalWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if currentX > 0, currentX + size.width > maxWidth {
                currentY += lineHeight + verticalSpacing
                currentX = 0
                lineHeight = 0
            }
            totalWidth = max(totalWidth, currentX + size.width)
            currentX += size.width + horizontalSpacing
            lineHeight = max(lineHeight, size.height)
        }
        return CGSize(width: proposal.width ?? totalWidth, height: currentY + lineHeight)
    }

    /// Positions each subview left-to-right, wrapping to a new row when `bounds.maxX` is exceeded.
    func placeSubviews(in bounds: CGRect, proposal _: ProposedViewSize, subviews: Subviews, cache _: inout ()) {
        var currentX = bounds.minX
        var currentY = bounds.minY
        var lineHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if currentX > bounds.minX, currentX + size.width > bounds.maxX {
                currentY += lineHeight + verticalSpacing
                currentX = bounds.minX
                lineHeight = 0
            }
            subview.place(
                at: CGPoint(x: currentX, y: currentY),
                anchor: .topLeading,
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            currentX += size.width + horizontalSpacing
            lineHeight = max(lineHeight, size.height)
        }
    }
}

/// Reusable elevated card container with a title, optional accessory/trailing views, and body content.
struct SectionCard<TitleAccessory: View, Trailing: View, Content: View>: View {
    /// Card header title text.
    let title: String
    /// Optional inline accessory view placed immediately after the title (e.g., help button).
    @ViewBuilder let titleAccessory: () -> TitleAccessory
    /// Optional trailing badge or legend aligned to the right of the header.
    @ViewBuilder let trailing: () -> Trailing
    /// Main body content of the card.
    @ViewBuilder let content: () -> Content

    /// Initializes a SectionCard with optional title accessory and trailing view builders.
    init(
        title: String,
        @ViewBuilder titleAccessory: @escaping () -> TitleAccessory = { EmptyView() },
        @ViewBuilder trailing: @escaping () -> Trailing = { EmptyView() },
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.title = title
        self.titleAccessory = titleAccessory
        self.trailing = trailing
        self.content = content
    }

    /// Styled rounded card containing the header row and body content.
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Text(title)
                        .font(.headline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                        .lineLimit(2)
                    titleAccessory()
                }
                Spacer(minLength: 4)
                trailing()
            }
            content()
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(EttColors.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }
}

/// Wraps any stat view in a tap-to-inspect popover displaying a title and explanation.
struct StatTooltipWrapper<Content: View>: View {
    /// Tooltip header title.
    let title: String
    /// Explanatory body text shown in the popover.
    let description: String
    /// Wrapped interactive content view.
    @ViewBuilder let content: () -> Content

    /// Controls visibility of the tooltip popover.
    @State private var isPresented = false

    /// Plain button presenting an explanatory popover when tapped.
    var body: some View {
        Button {
            isPresented.toggle()
        } label: {
            content()
        }
        .buttonStyle(.plain)
        .popover(isPresented: $isPresented) {
            VStack(alignment: .leading, spacing: 8) {
                Text(title)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.middle)
                Text(description)
                    .font(.caption)
                    .foregroundStyle(EttColors.textPrimary)
            }
            .padding(16)
            // Compact popovers measure ideal size with an unconstrained width proposal; setting idealWidth
            // ensures text wraps before height is computed rather than clipping at a single-line height.
            .frame(idealWidth: 280, maxWidth: 280, alignment: .leading)
            .fixedSize(horizontal: false, vertical: true)
            .background(EttColors.modalSurface)
            .presentationCompactAdaptation(.popover)
        }
    }
}

/// Tappable toolbar indicator dot reflecting live Quest HTTP connection state.
struct ConnectionStatusDot: View {
    /// Current connection state from ETTCounterStore.
    let state: ServerConnectionState
    /// Normalized `host:port` endpoint string, if configured.
    let endpointDisplay: String?
    /// Action invoked when the user taps the status dot (opens Settings).
    let onTap: () -> Void

    /// Endpoint string stripped of the default 8090 port for concise accessibility labels.
    private var shortHost: String? {
        guard let endpointDisplay else { return nil }
        let suffix = ":\(QuestEndpointFormatter.defaultEttPort)"
        if endpointDisplay.hasSuffix(suffix) {
            return String(endpointDisplay.dropLast(suffix.count))
        }
        return endpointDisplay
    }

    /// Accessibility label and semantic status color derived from `state`.
    private var statusInfo: (label: String, color: Color) {
        switch state {
        case .synced:
            if let shortHost {
                return (L10n.format("status_host_synced", shortHost), EttColors.forehand)
            }
            return (L10n.string("status_synced"), EttColors.forehand)
        case let .syncing(_, fileIndex, totalFiles):
            let label = totalFiles <= 1
                ? L10n.string("action_syncing")
                : L10n.format("status_sync_progress", Int64(fileIndex), Int64(totalFiles))
            return (label, EttColors.middle)
        case .noLogsFound:
            if let shortHost {
                return (L10n.format("status_host_empty", shortHost), EttColors.warning)
            }
            return (L10n.string("status_port_empty"), EttColors.warning)
        case .unreachable:
            if let shortHost {
                return (L10n.format("status_host_offline", shortHost), EttColors.error)
            }
            return (L10n.string("status_port_offline"), EttColors.error)
        case .localNetworkDenied:
            if let shortHost {
                return (L10n.format("status_host_local_network_denied", shortHost), EttColors.error)
            }
            return (L10n.string("status_local_network_denied"), EttColors.error)
        case .hostNotConfigured:
            return (L10n.string("status_set_ip"), EttColors.warning)
        case .idle:
            return (L10n.string("status_idle"), EttColors.textSecondary)
        }
    }

    /// Glowing circular indicator button with semantic accessibility label.
    var body: some View {
        Button(action: onTap) {
            ZStack {
                Circle()
                    .fill(statusInfo.color.opacity(0.22))
                    .frame(width: 20, height: 20)
                Circle()
                    .fill(statusInfo.color)
                    .frame(width: 10, height: 10)
            }
            .frame(width: 28, height: 28)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(statusInfo.label)
    }
}

/// Top-of-screen banner switching between IP setup, LAN permission warning, diagnostics, and sync progress.
struct ConnectionStatusBanner: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Container width forwarded to responsive diagnostic cards.
    let containerWidth: CGFloat
    /// Callback opening Settings when the user taps Edit IP.
    let onOpenSettings: () -> Void

    /// Returns true when a setup, diagnostic, or sync-progress banner should currently be rendered.
    static func isVisible(for store: ETTCounterStore) -> Bool {
        switch store.connectionState {
        case .hostNotConfigured:
            !store.ipSetupDismissed
        case .localNetworkDenied:
            !store.isSyncing && !store.localNetworkDeniedDismissed
        case .unreachable, .noLogsFound:
            !store.isSyncing && !store.diagnosticsDismissed
        case .syncing:
            true
        case .idle, .synced:
            false
        }
    }

    /// Renders the appropriate status card or progress pill for `store.connectionState`.
    var body: some View {
        switch store.connectionState {
        case .hostNotConfigured:
            if !store.ipSetupDismissed {
                QuestIpSetupCard(
                    initialHostInput: store.questHostInput,
                    containerWidth: containerWidth,
                    onSubmitHost: { store.saveQuestHost($0) },
                    onDismiss: { store.dismissIpSetupPanel() }
                )
            }
        case .localNetworkDenied:
            if !store.isSyncing, !store.localNetworkDeniedDismissed {
                LocalNetworkDeniedCard(
                    remoteEndpoint: store.resolvedEndpointDisplay,
                    containerWidth: containerWidth,
                    onRetry: { store.syncNow() },
                    onDismiss: { store.dismissLocalNetworkDeniedPanel() }
                )
            }
        case .unreachable, .noLogsFound:
            if !store.isSyncing, !store.diagnosticsDismissed {
                SetupDiagnosticsCard(
                    connectionState: store.connectionState,
                    remoteEndpoint: store.resolvedEndpointDisplay,
                    containerWidth: containerWidth,
                    onRetry: { store.syncNow() },
                    onEditIp: onOpenSettings,
                    onDismiss: { store.dismissDiagnosticsPanel() }
                )
            }
        case let .syncing(_, fileIndex, totalFiles):
            let syncingText = totalFiles <= 1
                ? L10n.string("action_syncing")
                : L10n.format("banner_syncing", Int64(fileIndex), Int64(totalFiles))
            HStack(spacing: 10) {
                ProgressView()
                    .tint(EttColors.middle)
                Text(syncingText)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(EttColors.middle)
                    .lineLimit(2)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(EttColors.middle.opacity(0.14))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(EttColors.middle.opacity(0.45), lineWidth: 1)
            )
        case .idle, .synced:
            EmptyView()
        }
    }
}

/// Informational pill highlighting a single Quest setup step and menu path.
struct StepPill: View {
    /// Step title label.
    let label: String
    /// Menu navigation path or instruction detail.
    let path: String

    /// Rounded bordered pill containing the step label and highlighted path.
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label)
                .font(.caption.weight(.bold))
                .foregroundStyle(EttColors.textPrimary)
            Text(path)
                .font(.caption)
                .foregroundStyle(EttColors.middle)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(EttColors.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }
}

/// Responsive row or stack of StepPills guiding Quest logging and file-share setup.
struct ConnectionStepPills: View {
    /// Whether to include the IP discovery instruction step.
    let includeIpStep: Bool
    /// Uses vertical stacking on compact screens and horizontal columns on wide screens.
    let isCompact: Bool

    /// Adaptive stack of Quest connection instruction pills.
    var body: some View {
        if isCompact {
            VStack(spacing: 8) {
                StepPill(
                    label: L10n.string("diag_step_logging_label"),
                    path: L10n.string("diag_step_logging_path")
                )
                StepPill(
                    label: L10n.string("diag_step_sharing_label"),
                    path: L10n.string("diag_step_sharing_path")
                )
                if includeIpStep {
                    StepPill(
                        label: L10n.string("diag_step_ip_label"),
                        path: L10n.string("diag_step_ip_path")
                    )
                }
            }
        } else {
            HStack(alignment: .top, spacing: 12) {
                StepPill(
                    label: L10n.string("diag_step_logging_label"),
                    path: L10n.string("diag_step_logging_path")
                )
                .frame(maxHeight: .infinity)
                StepPill(
                    label: L10n.string("diag_step_sharing_label"),
                    path: L10n.string("diag_step_sharing_path")
                )
                .frame(maxHeight: .infinity)
                if includeIpStep {
                    StepPill(
                        label: L10n.string("diag_step_ip_label"),
                        path: L10n.string("diag_step_ip_path")
                    )
                    .frame(maxHeight: .infinity)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// Validated text field for entering the Meta Quest IP address or hostname.
struct QuestIpInputField: View {
    /// Bound host/IP text value.
    @Binding var hostInput: String
    /// Highlights the border and helper text in red when invalid.
    let isError: Bool
    /// Callback fired whenever `hostInput` changes.
    let onUserEdit: () -> Void
    /// Callback fired when the user submits via the keyboard Done key.
    let onSubmit: () -> Void

    /// Dynamic helper text previewing the resolved HTTP URL or describing validation errors.
    private var helperInfo: (text: String, isError: Bool) {
        if isError {
            return (L10n.string("ip_input_error"), true)
        }
        if case let .valid(_, _, baseUrl) = QuestEndpointFormatter.parse(hostInput) {
            return (L10n.format("settings_quest_endpoint_preview", baseUrl), false)
        }
        return (L10n.string("ip_input_helper"), false)
    }

    /// Labeled URL-keyboard input field with live validation helper text.
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L10n.string("ip_input_label"))
                .font(.caption.weight(.semibold))
                .foregroundStyle(isError ? EttColors.error : EttColors.middle)

            TextField(L10n.string("ip_input_placeholder"), text: $hostInput)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .submitLabel(.done)
                .onSubmit(onSubmit)
                .onChange(of: hostInput) { _, _ in
                    onUserEdit()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 11)
                .foregroundStyle(EttColors.textPrimary)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(isError ? EttColors.error.opacity(0.10) : EttColors.background)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(isError ? EttColors.error : EttColors.border, lineWidth: isError ? 1.5 : 1)
                )

            Text(helperInfo.text)
                .font(.caption2)
                .foregroundStyle(helperInfo.isError ? EttColors.error : EttColors.textSecondary)
        }
    }
}

/// First-run onboarding card prompting the user to enter their Meta Quest IP and connect.
struct QuestIpSetupCard: View {
    /// Pre-existing host input or empty string on first launch.
    let initialHostInput: String
    /// Available container width for compact vs wide step pills.
    let containerWidth: CGFloat
    /// Callback persisting the validated host and starting sync.
    let onSubmitHost: (String) -> Bool
    /// Callback dismissing the onboarding setup card.
    let onDismiss: () -> Void

    /// Editable host/IP string in the setup field.
    @State private var hostInput: String = ""
    /// Baseline host string used to detect user edits.
    @State private var baselineInput: String = ""
    /// True once the user modifies `hostInput`.
    @State private var hasEdited: Bool = false
    /// True when host submission failed validation.
    @State private var submitFailed: Bool = false

    /// True on narrow screens requiring stacked step pills.
    private var isCompact: Bool { containerWidth < 520 }

    /// True when `hostInput` parses as a valid Quest endpoint.
    private var isValidInput: Bool {
        if case .valid = QuestEndpointFormatter.parse(hostInput) {
            return true
        }
        return false
    }

    /// True when validation error styling should appear.
    private var showError: Bool {
        submitFailed || (hasEdited && !isValidInput)
    }

    /// Onboarding card with header, step instructions, IP input field, and Connect & Sync button.
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 10) {
                ZStack {
                    Circle()
                        .fill(EttColors.middle.opacity(0.16))
                        .frame(width: 36, height: 36)
                    Circle()
                        .strokeBorder(EttColors.middle.opacity(0.4), lineWidth: 1)
                        .frame(width: 36, height: 36)
                    Image(systemName: "wifi")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(EttColors.middle)
                }

                Text(L10n.string("ip_setup_title"))
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.textPrimary)

                Spacer()

                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(Circle().fill(EttColors.surfaceVariant))
                }
                .accessibilityLabel(L10n.string("cd_close"))
            }

            Text(L10n.string("ip_setup_desc"))
                .font(.caption)
                .foregroundStyle(EttColors.textSecondary)
                .fixedSize(horizontal: false, vertical: true)

            ConnectionStepPills(
                includeIpStep: true,
                isCompact: isCompact
            )

            QuestIpInputField(
                hostInput: $hostInput,
                isError: showError,
                onUserEdit: {
                    if hostInput != baselineInput {
                        hasEdited = true
                    }
                    if submitFailed { submitFailed = false }
                },
                onSubmit: submit
            )

            Button(action: submit) {
                Text(L10n.string("action_connect_sync"))
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(Color(hex: 0x052E16))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(Capsule().fill(EttColors.forehand))
            }
            .disabled(!isValidInput)
            .opacity(isValidInput ? 1.0 : 0.45)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(EttColors.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(EttColors.middle.opacity(0.45), lineWidth: 1)
        )
        .onAppear {
            let initial = initialHostInput.isEmpty ? ETTCounterStore.defaultQuestIpPrefix : initialHostInput
            baselineInput = initial
            hostInput = initial
            hasEdited = false
            submitFailed = false
        }
        .onChange(of: initialHostInput) { _, newValue in
            let initial = newValue.isEmpty ? ETTCounterStore.defaultQuestIpPrefix : newValue
            baselineInput = initial
            hostInput = initial
            hasEdited = false
            submitFailed = false
        }
    }

    /// Validates and forwards the entered host string to `onSubmitHost`.
    private func submit() {
        guard isValidInput else {
            hasEdited = true
            submitFailed = true
            return
        }
        let ok = onSubmitHost(hostInput)
        submitFailed = !ok
    }
}

/// Warning card shown when the Quest host is unreachable or has no log files yet.
struct SetupDiagnosticsCard: View {
    /// Current failure state (`.unreachable` or `.noLogsFound`).
    let connectionState: ServerConnectionState
    /// Formatted `host:port` string for the configured endpoint.
    let remoteEndpoint: String?
    /// Available container width for responsive button and step placement.
    let containerWidth: CGFloat
    /// Callback retrying the sync immediately.
    let onRetry: () -> Void
    /// Callback opening Settings to edit the Quest IP.
    let onEditIp: () -> Void
    /// Callback dismissing this diagnostics banner.
    let onDismiss: () -> Void

    /// True if the server could not be reached over HTTP.
    private var isUnreachable: Bool {
        if case .unreachable = connectionState { return true }
        return false
    }

    /// True when the container is too narrow for inline header action buttons.
    private var isCompact: Bool { containerWidth < 520 }

    /// Localized warning headline tailored to unreachable vs empty-logs state.
    private var titleText: String {
        if let remoteEndpoint {
            return L10n.format(isUnreachable ? "diag_title_remote_unreachable" : "diag_title_remote_no_logs", remoteEndpoint)
        }
        return L10n.string(isUnreachable ? "diag_title_unreachable" : "diag_title_no_logs")
    }

    /// Localized troubleshooting explanation text.
    private var detailText: String {
        if let remoteEndpoint {
            return L10n.format(isUnreachable ? "diag_detail_remote_unreachable" : "diag_detail_remote_no_logs", remoteEndpoint)
        }
        return L10n.string(isUnreachable ? "diag_detail_unreachable" : "diag_detail_no_logs")
    }

    /// Warning card displaying failure message, Quest setup steps, and Edit IP / Retry buttons.
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(EttColors.warning)
                Text(titleText)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.warning)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)

                if !isCompact {
                    actionButtons
                }

                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.textSecondary)
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(EttColors.surfaceVariant))
                }
                .accessibilityLabel(L10n.string("cd_close"))
            }

            Text(detailText)
                .font(.caption)
                .foregroundStyle(EttColors.textPrimary)
                .fixedSize(horizontal: false, vertical: true)

            ConnectionStepPills(
                includeIpStep: remoteEndpoint != nil,
                isCompact: isCompact
            )
            if isCompact {
                actionButtons
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(EttColors.warning.opacity(0.12))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(EttColors.warning.opacity(0.55), lineWidth: 1)
        )
    }

    /// Edit IP and Retry action buttons shared between compact and wide layouts.
    private var actionButtons: some View {
        HStack(spacing: 8) {
            Button(action: onEditIp) {
                Text(L10n.string("action_edit_ip"))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(EttColors.textPrimary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(EttColors.surfaceVariant))
                    .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
            }

            Button(action: onRetry) {
                Label(L10n.string("action_retry"), systemImage: "arrow.clockwise")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color(hex: 0x1E293B))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(EttColors.warning))
            }
        }
    }
}

/// Error banner prompting the user to grant iOS Local Network permission in Settings.
struct LocalNetworkDeniedCard: View {
    /// Environment action used to open the system Settings app.
    @Environment(\.openURL) private var openURL

    /// Formatted `host:port` endpoint that failed local-network access.
    let remoteEndpoint: String?
    /// Available container width controlling compact vs inline button placement.
    let containerWidth: CGFloat
    /// Callback retrying the connection after permission is granted.
    let onRetry: () -> Void
    /// Callback dismissing the banner.
    let onDismiss: () -> Void

    /// True when the card width requires placing action buttons below the step pill.
    private var isCompact: Bool { containerWidth < 520 }

    /// Localized explanation naming the target endpoint when known.
    private var detailText: String {
        if let remoteEndpoint {
            return L10n.format("diag_detail_remote_local_network_denied", remoteEndpoint)
        }
        return L10n.string("diag_detail_local_network_denied")
    }

    /// Red alert card with iOS Settings deep-link step and Open Settings / Retry buttons.
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 8) {
                Image(systemName: "wifi.exclamationmark")
                    .foregroundStyle(EttColors.error)
                Text(L10n.string("diag_title_local_network_denied"))
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.error)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)

                if !isCompact {
                    actionButtons
                }

                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.textSecondary)
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(EttColors.surfaceVariant))
                }
                .accessibilityLabel(L10n.string("cd_close"))
            }

            Text(detailText)
                .font(.caption)
                .foregroundStyle(EttColors.textPrimary)
                .fixedSize(horizontal: false, vertical: true)

            StepPill(
                label: L10n.string("diag_step_local_network_label"),
                path: L10n.string("diag_step_local_network_path")
            )

            if isCompact {
                actionButtons
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .fill(EttColors.error.opacity(0.12))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(EttColors.error.opacity(0.55), lineWidth: 1)
        )
    }

    /// Open Settings and Retry action buttons.
    private var actionButtons: some View {
        HStack(spacing: 8) {
            Button(action: openAppSettings) {
                Label(L10n.string("action_open_settings"), systemImage: "gear")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color(hex: 0x0B1220))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(EttColors.middle))
            }

            Button(action: onRetry) {
                Label(L10n.string("action_retry"), systemImage: "arrow.clockwise")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(EttColors.textPrimary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(EttColors.surfaceVariant))
                    .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
            }
        }
    }

    /// Opens the app's iOS Settings screen where Local Network access can be toggled.
    private func openAppSettings() {
        #if canImport(UIKit)
            if let url = URL(string: UIApplication.openSettingsURLString) {
                openURL(url)
            }
        #endif
    }
}

/// Data model for a single slice inside StackedRatioBar.
struct RatioSegment: Identifiable {
    /// Stable unique identity for SwiftUI ForEach.
    let id = UUID()
    /// Segment label shown in the legend below the bar.
    let name: String
    /// Raw shot count for this category.
    let count: Int
    /// Segment fill color.
    let color: Color
    /// Optional tooltip explanation shown when tapping the legend item.
    let tooltip: String?
}

/// Horizontal proportional stacked bar paired with normalized percentage legend labels.
struct StackedRatioBar: View {
    /// Ordered segments to display proportionally.
    let segments: [RatioSegment]

    /// Safe non-zero sum of segment counts.
    private var total: Int {
        max(segments.reduce(0) { $0 + $1.count }, 1)
    }

    /// True if at least one segment has a non-zero count.
    private var hasData: Bool {
        segments.reduce(0) { $0 + $1.count } > 0
    }

    /// Proportional horizontal bar and wrapping legend items.
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            GeometryReader { geo in
                HStack(spacing: 0) {
                    if hasData {
                        ForEach(segments.filter { $0.count > 0 }) { seg in
                            let frac = CGFloat(seg.count) / CGFloat(total)
                            Rectangle()
                                .fill(seg.color)
                                .frame(width: max(geo.size.width * frac, 2))
                        }
                    } else {
                        Rectangle()
                            .fill(EttColors.surfaceVariant)
                    }
                }
            }
            .frame(height: 10)
            .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
            .background(
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(EttColors.surfaceVariant)
            )

            let normalizedPcts = computeNormalizedPercentages(segments.map(\.count))
            FlowLayout(horizontalSpacing: 12, verticalSpacing: 4) {
                ForEach(Array(segments.enumerated()), id: \.element.id) { idx, seg in
                    let pct = normalizedPcts.indices.contains(idx) ? normalizedPcts[idx] : 0
                    let labelView = HStack(spacing: 6) {
                        Circle()
                            .fill(seg.color)
                            .frame(width: 8, height: 8)
                        Text(L10n.format("ratio_segment_format", seg.name, Int64(seg.count), Int64(pct)))
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)
                    }

                    if let tooltip = seg.tooltip {
                        StatTooltipWrapper(title: seg.name, description: tooltip) {
                            labelView
                        }
                    } else {
                        labelView
                    }
                }
            }
        }
    }
}

/// Compact capsule bar visualizing forehand/middle/backhand proportions in list rows.
struct MiniZoneBar: View {
    /// Forehand shot count.
    let forehand: Int
    /// Middle-zone shot count.
    let middle: Int
    /// Backhand shot count.
    let backhand: Int
    /// Total bar width in points.
    var width: CGFloat = 52
    /// Total bar height in points.
    var height: CGFloat = 6

    /// Combined FH + Mid + BH shot count.
    private var total: Int {
        forehand + middle + backhand
    }

    /// Proportional three-color capsule bar.
    var body: some View {
        GeometryReader { geo in
            HStack(spacing: 0) {
                if total <= 0 {
                    Rectangle().fill(EttColors.surfaceVariant)
                } else {
                    if forehand > 0 {
                        Rectangle()
                            .fill(EttColors.forehand)
                            .frame(width: geo.size.width * CGFloat(forehand) / CGFloat(total))
                    }
                    if middle > 0 {
                        Rectangle()
                            .fill(EttColors.middle)
                            .frame(width: geo.size.width * CGFloat(middle) / CGFloat(total))
                    }
                    if backhand > 0 {
                        Rectangle()
                            .fill(EttColors.backhand)
                            .frame(width: geo.size.width * CGFloat(backhand) / CGFloat(total))
                    }
                }
            }
        }
        .frame(width: width, height: height)
        .clipShape(Capsule())
        .background(Capsule().fill(EttColors.surfaceVariant))
    }
}

/// Small bordered pill displaying a secondary metric label and bold value.
struct StatCountChip: View {
    /// Metric caption (e.g. "Serves", "Rallies", "Matches").
    let label: String
    /// Formatted numeric or W/L value string.
    let valueText: String

    /// Capsule badge pairing muted label and bright value text.
    var body: some View {
        HStack(spacing: 4) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(EttColors.textSecondary)
                .lineLimit(1)
            Text(valueText)
                .font(.caption2.weight(.bold))
                .foregroundStyle(EttColors.textPrimary)
                .lineLimit(1)
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 3)
        .background(Capsule().fill(EttColors.surfaceVariant.opacity(0.85)))
        .overlay(Capsule().strokeBorder(EttColors.border, lineWidth: 1))
    }
}

#if canImport(UIKit)
    /// Native segmented control that apportions segment widths by content and uses a compact font so labels do not truncate.
    struct CompactSegmentedControl<Option: Hashable>: UIViewRepresentable {
        /// Ordered segment options.
        let options: [Option]
        /// Two-way binding to the currently selected option.
        @Binding var selection: Option
        /// Closure mapping each option to its localized title string.
        let titleForOption: (Option) -> String

        /// Creates the UIKit target-action coordinator.
        func makeCoordinator() -> Coordinator {
            Coordinator(parent: self)
        }

        /// Builds and styles the underlying UISegmentedControl.
        func makeUIView(context: Context) -> UISegmentedControl {
            let control = UISegmentedControl(items: options.map(titleForOption))
            control.apportionsSegmentWidthsByContent = true
            let font = UIFont.systemFont(ofSize: 12, weight: .semibold)
            control.setTitleTextAttributes([
                .font: font,
                .foregroundColor: UIColor(EttColors.textSecondary),
            ], for: .normal)
            control.setTitleTextAttributes([
                .font: font,
                .foregroundColor: UIColor(EttColors.textPrimary),
            ], for: .selected)
            control.selectedSegmentIndex = options.firstIndex(of: selection) ?? UISegmentedControl.noSegment
            control.addTarget(context.coordinator, action: #selector(Coordinator.valueChanged(_:)), for: .valueChanged)
            return control
        }

        /// Synchronizes segment titles and active index when SwiftUI state updates.
        func updateUIView(_ uiView: UISegmentedControl, context: Context) {
            context.coordinator.parent = self
            let desiredTitles = options.map(titleForOption)
            if uiView.numberOfSegments != desiredTitles.count {
                uiView.removeAllSegments()
                for (index, title) in desiredTitles.enumerated() {
                    uiView.insertSegment(withTitle: title, at: index, animated: false)
                }
            } else {
                for (index, title) in desiredTitles.enumerated() where uiView.titleForSegment(at: index) != title {
                    uiView.setTitle(title, forSegmentAt: index)
                }
            }
            let targetIndex = options.firstIndex(of: selection) ?? UISegmentedControl.noSegment
            if uiView.selectedSegmentIndex != targetIndex {
                uiView.selectedSegmentIndex = targetIndex
            }
        }

        /// Returns the proposed width paired with the control's intrinsic height.
        func sizeThatFits(_ proposal: ProposedViewSize, uiView: UISegmentedControl, context _: Context) -> CGSize {
            let intrinsic = uiView.intrinsicContentSize
            return CGSize(width: proposal.width ?? intrinsic.width, height: intrinsic.height)
        }

        /// Bridges UISegmentedControl `.valueChanged` events back to the SwiftUI binding.
        final class Coordinator: NSObject {
            /// Reference to the parent representable struct.
            var parent: CompactSegmentedControl

            /// Stores the parent representable reference.
            init(parent: CompactSegmentedControl) {
                self.parent = parent
            }

            /// Updates `parent.selection` when the user taps a segment.
            @objc func valueChanged(_ sender: UISegmentedControl) {
                let index = sender.selectedSegmentIndex
                guard index >= 0, index < parent.options.count else { return }
                parent.selection = parent.options[index]
            }
        }
    }
#endif
