import SwiftUI
#if canImport(UIKit)
    import UIKit
#endif

struct FlowLayout: Layout {
    var horizontalSpacing: CGFloat = 8
    var verticalSpacing: CGFloat = 6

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

struct SectionCard<TitleAccessory: View, Trailing: View, Content: View>: View {
    let title: String
    @ViewBuilder let titleAccessory: () -> TitleAccessory
    @ViewBuilder let trailing: () -> Trailing
    @ViewBuilder let content: () -> Content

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

struct StatTooltipWrapper<Content: View>: View {
    let title: String
    let description: String
    @ViewBuilder let content: () -> Content

    @State private var isPresented = false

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

struct ConnectionStatusDot: View {
    let state: ServerConnectionState
    let endpointDisplay: String?
    let onTap: () -> Void

    private var shortHost: String? {
        guard let endpointDisplay else { return nil }
        let suffix = ":\(QuestEndpointFormatter.defaultEttPort)"
        if endpointDisplay.hasSuffix(suffix) {
            return String(endpointDisplay.dropLast(suffix.count))
        }
        return endpointDisplay
    }

    private var statusInfo: (label: String, color: Color) {
        switch state {
        case .synced:
            if let shortHost {
                return (L10n.format("status_host_synced", shortHost), EttColors.forehand)
            }
            return (L10n.string("status_synced"), EttColors.forehand)
        case let .syncing(_, fileIndex, totalFiles):
            return (L10n.format("status_sync_progress", Int64(fileIndex), Int64(totalFiles)), EttColors.middle)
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

struct ConnectionStatusBanner: View {
    @Environment(ETTCounterStore.self) private var store
    let containerWidth: CGFloat
    let onOpenSettings: () -> Void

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
            HStack(spacing: 10) {
                ProgressView()
                    .tint(EttColors.middle)
                Text(L10n.format("banner_syncing", Int64(fileIndex), Int64(totalFiles)))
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

struct StepPill: View {
    let label: String
    let path: String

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

struct ConnectionStepPills: View {
    let includeIpStep: Bool
    let isCompact: Bool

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

struct QuestIpInputField: View {
    @Binding var hostInput: String
    let isError: Bool
    let onUserEdit: () -> Void
    let onSubmit: () -> Void

    private var helperInfo: (text: String, isError: Bool) {
        if isError {
            return (L10n.string("ip_input_error"), true)
        }
        if case let .valid(_, _, baseUrl) = QuestEndpointFormatter.parse(hostInput) {
            return (L10n.format("settings_quest_endpoint_preview", baseUrl), false)
        }
        return (L10n.string("ip_input_helper"), false)
    }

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

struct QuestIpSetupCard: View {
    let initialHostInput: String
    let containerWidth: CGFloat
    let onSubmitHost: (String) -> Bool
    let onDismiss: () -> Void

    @State private var hostInput: String = ""
    @State private var baselineInput: String = ""
    @State private var hasEdited: Bool = false
    @State private var submitFailed: Bool = false

    private var isCompact: Bool { containerWidth < 520 }

    private var isValidInput: Bool {
        if case .valid = QuestEndpointFormatter.parse(hostInput) {
            return true
        }
        return false
    }

    private var showError: Bool {
        submitFailed || (hasEdited && !isValidInput)
    }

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

struct SetupDiagnosticsCard: View {
    let connectionState: ServerConnectionState
    let remoteEndpoint: String?
    let containerWidth: CGFloat
    let onRetry: () -> Void
    let onEditIp: () -> Void
    let onDismiss: () -> Void

    private var isUnreachable: Bool {
        if case .unreachable = connectionState { return true }
        return false
    }

    private var isCompact: Bool { containerWidth < 520 }

    private var titleText: String {
        if let remoteEndpoint {
            return L10n.format(isUnreachable ? "diag_title_remote_unreachable" : "diag_title_remote_no_logs", remoteEndpoint)
        }
        return L10n.string(isUnreachable ? "diag_title_unreachable" : "diag_title_no_logs")
    }

    private var detailText: String {
        if let remoteEndpoint {
            return L10n.format(isUnreachable ? "diag_detail_remote_unreachable" : "diag_detail_remote_no_logs", remoteEndpoint)
        }
        return L10n.string(isUnreachable ? "diag_detail_unreachable" : "diag_detail_no_logs")
    }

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

struct LocalNetworkDeniedCard: View {
    @Environment(\.openURL) private var openURL

    let remoteEndpoint: String?
    let containerWidth: CGFloat
    let onRetry: () -> Void
    let onDismiss: () -> Void

    private var isCompact: Bool { containerWidth < 520 }

    private var detailText: String {
        if let remoteEndpoint {
            return L10n.format("diag_detail_remote_local_network_denied", remoteEndpoint)
        }
        return L10n.string("diag_detail_local_network_denied")
    }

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

    private func openAppSettings() {
        #if canImport(UIKit)
            if let url = URL(string: UIApplication.openSettingsURLString) {
                openURL(url)
            }
        #endif
    }
}

struct RatioSegment: Identifiable {
    let id = UUID()
    let name: String
    let count: Int
    let color: Color
    let tooltip: String?
}

struct StackedRatioBar: View {
    let segments: [RatioSegment]

    private var total: Int {
        max(segments.reduce(0) { $0 + $1.count }, 1)
    }

    private var hasData: Bool {
        segments.reduce(0) { $0 + $1.count } > 0
    }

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

struct MiniZoneBar: View {
    let forehand: Int
    let middle: Int
    let backhand: Int
    var width: CGFloat = 52
    var height: CGFloat = 6

    private var total: Int {
        forehand + middle + backhand
    }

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

struct StatCountChip: View {
    let label: String
    let valueText: String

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
        let options: [Option]
        @Binding var selection: Option
        let titleForOption: (Option) -> String

        func makeCoordinator() -> Coordinator {
            Coordinator(parent: self)
        }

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

        func sizeThatFits(_ proposal: ProposedViewSize, uiView: UISegmentedControl, context _: Context) -> CGSize {
            let intrinsic = uiView.intrinsicContentSize
            return CGSize(width: proposal.width ?? intrinsic.width, height: intrinsic.height)
        }

        final class Coordinator: NSObject {
            var parent: CompactSegmentedControl

            init(parent: CompactSegmentedControl) {
                self.parent = parent
            }

            @objc func valueChanged(_ sender: UISegmentedControl) {
                let index = sender.selectedSegmentIndex
                guard index >= 0, index < parent.options.count else { return }
                parent.selection = parent.options[index]
            }
        }
    }
#endif
