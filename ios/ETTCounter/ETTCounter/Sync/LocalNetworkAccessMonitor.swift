import Foundation
import Network
import os
#if canImport(UIKit)
    import UIKit
#endif

nonisolated enum SyncFetchError: Error, Equatable, Sendable {
    case localNetworkDenied
    case cancelled
    case unreachable(String)
}

nonisolated enum LocalNetworkDiagnostics {
    static func endpoint(for url: URL) -> NWEndpoint? {
        guard let host = url.host(percentEncoded: false), !host.isEmpty else { return nil }
        let rawPort = url.port ?? (url.scheme?.lowercased() == "https" ? 443 : 80)
        guard (1 ... 65535).contains(rawPort), let port = NWEndpoint.Port(rawValue: UInt16(rawPort)) else {
            return nil
        }
        return .hostPort(host: NWEndpoint.Host(host), port: port)
    }

    static func isLocalNetworkDeniedError(_ error: Error) -> Bool {
        var current: NSError? = error as NSError
        var depth = 0
        while let nsError = current, depth < 5 {
            if let nwPathObj = nsError.userInfo["_NSURLErrorNWPathKey"] {
                let desc = String(describing: nwPathObj).lowercased()
                if desc.contains("local network prohibited") || desc.contains("local network denied") {
                    return true
                }
            }
            current = nsError.userInfo[NSUnderlyingErrorKey] as? NSError
            depth += 1
        }
        return false
    }

    static func isPolicyDeniedError(_ error: NWError) -> Bool {
        if case let .dns(code) = error, code == -65570 {
            return true
        }
        return false
    }

    static func probeIsLocalNetworkDenied(for url: URL) async -> Bool {
        guard let endpoint = endpoint(for: url) else { return false }

        return await withCheckedContinuation { continuation in
            let connection = NWConnection(to: endpoint, using: .tcp)
            let queue = DispatchQueue(label: "com.ettcounter.localnetwork.fallback-probe")
            let settled = OSAllocatedUnfairLock(initialState: false)

            @Sendable func finish(_ denied: Bool) {
                let shouldResume = settled.withLock { alreadySettled -> Bool in
                    if alreadySettled { return false }
                    alreadySettled = true
                    return true
                }
                guard shouldResume else { return }
                connection.stateUpdateHandler = nil
                connection.cancel()
                continuation.resume(returning: denied)
            }

            connection.stateUpdateHandler = { state in
                switch state {
                case let .waiting(nwError):
                    let denied = connection.currentPath?.unsatisfiedReason == .localNetworkDenied ||
                        isPolicyDeniedError(nwError)
                    finish(denied)
                case .preparing, .ready, .failed, .cancelled:
                    finish(false)
                case .setup:
                    break
                @unknown default:
                    break
                }
            }

            connection.start(queue: queue)
            queue.asyncAfter(deadline: .now() + 0.4) {
                finish(false)
            }
        }
    }
}

nonisolated enum ConnectivityCancellationReason: Equatable, Sendable {
    case localNetworkDenied
    case networkUnavailable(String)
}

final nonisolated class ConnectivityWaitDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    private struct State {
        weak var task: URLSessionTask?
        var monitorTask: Task<Void, Never>?
        var connection: NWConnection?
        var latestUnsatisfiedReason: NWPath.UnsatisfiedReason?
        var sawLocalNetworkDenied: Bool = false
        var connectionLeftWaiting: Bool = false
        var cancellationReason: ConnectivityCancellationReason?
        var isFinished: Bool = false
    }

    private let lock = OSAllocatedUnfairLock(initialState: State())

    var cancellationReason: ConnectivityCancellationReason? {
        lock.withLock { $0.cancellationReason }
    }

    var sawLocalNetworkDenied: Bool {
        lock.withLock { $0.sawLocalNetworkDenied }
    }

    func urlSession(_: URLSession, taskIsWaitingForConnectivity task: URLSessionTask) {
        guard let url = task.originalRequest?.url ?? task.currentRequest?.url,
              let endpoint = LocalNetworkDiagnostics.endpoint(for: url)
        else {
            return
        }

        let probeConnection = NWConnection(to: endpoint, using: .tcp)
        let shouldStart = lock.withLock { state -> Bool in
            if state.isFinished || state.monitorTask != nil {
                return false
            }
            state.task = task
            state.connection = probeConnection
            return true
        }
        guard shouldStart else { return }

        probeConnection.stateUpdateHandler = { [weak self, weak probeConnection] nwState in
            guard let self, let probeConnection else { return }
            let shouldCancelProbe = lock.withLock { state -> Bool in
                guard !state.isFinished else { return false }
                switch nwState {
                case let .waiting(nwError):
                    let reason = probeConnection.currentPath?.unsatisfiedReason
                    let resolvedReason: NWPath.UnsatisfiedReason? = if reason == .localNetworkDenied ||
                        LocalNetworkDiagnostics.isPolicyDeniedError(nwError)
                    {
                        .localNetworkDenied
                    } else {
                        reason
                    }
                    state.latestUnsatisfiedReason = resolvedReason
                    state.connectionLeftWaiting = false
                    if resolvedReason == .localNetworkDenied {
                        state.sawLocalNetworkDenied = true
                    }
                    return false
                case .preparing:
                    state.connectionLeftWaiting = true
                    state.latestUnsatisfiedReason = nil
                    return false
                case .ready, .failed:
                    state.connectionLeftWaiting = true
                    state.latestUnsatisfiedReason = nil
                    return true
                case .setup, .cancelled:
                    return false
                @unknown default:
                    return false
                }
            }
            if shouldCancelProbe {
                probeConnection.stateUpdateHandler = nil
                probeConnection.cancel()
            }
        }

        let probeQueue = DispatchQueue(label: "com.ettcounter.localnetwork.wait-probe")
        probeConnection.start(queue: probeQueue)

        let taskHandle = Task.detached { [weak self] in
            guard let self else { return }
            await monitorWaitingTask()
        }
        let cancelledEarly = lock.withLock { state -> Bool in
            if state.isFinished {
                return true
            }
            state.monitorTask = taskHandle
            return false
        }
        if cancelledEarly {
            taskHandle.cancel()
        }
    }

    func urlSession(_: URLSession, task _: URLSessionTask, didCompleteWithError _: (any Error)?) {
        cleanup()
    }

    func cleanup() {
        let resources = lock.withLock { state -> (Task<Void, Never>?, NWConnection?) in
            state.isFinished = true
            state.task = nil
            let monitor = state.monitorTask
            let conn = state.connection
            state.monitorTask = nil
            state.connection = nil
            return (monitor, conn)
        }
        resources.0?.cancel()
        resources.1?.stateUpdateHandler = nil
        resources.1?.cancel()
    }

    private func monitorWaitingTask() async {
        var sawInactive = false
        var deniedActiveSeconds: TimeInterval = 0
        var unavailableSeconds: TimeInterval = 0
        var unknownSeconds: TimeInterval = 0
        let pollInterval: TimeInterval = 0.15

        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(150))
            if Task.isCancelled { return }

            let snapshot = lock.withLock { state in
                (state.isFinished, state.connectionLeftWaiting, state.latestUnsatisfiedReason)
            }
            if snapshot.0 || snapshot.1 {
                return
            }

            switch snapshot.2 {
            case .localNetworkDenied:
                unavailableSeconds = 0
                unknownSeconds = 0
                let active = await isAppActive()
                if active {
                    deniedActiveSeconds += pollInterval
                    let threshold = sawInactive ? 0.5 : 1.2
                    if deniedActiveSeconds >= threshold {
                        cancelWaitingTask(with: .localNetworkDenied)
                        return
                    }
                } else {
                    sawInactive = true
                    deniedActiveSeconds = 0
                }
            case .wifiDenied, .cellularDenied, .notAvailable:
                deniedActiveSeconds = 0
                unknownSeconds = 0
                unavailableSeconds += pollInterval
                if unavailableSeconds >= 0.6 {
                    cancelWaitingTask(with: .networkUnavailable(URLError(.notConnectedToInternet).localizedDescription))
                    return
                }
            default:
                deniedActiveSeconds = 0
                unavailableSeconds = 0
                unknownSeconds += pollInterval
                if unknownSeconds >= 5.0 {
                    return
                }
            }
        }
    }

    private func cancelWaitingTask(with reason: ConnectivityCancellationReason) {
        let target = lock.withLock { state -> (URLSessionTask?, NWConnection?) in
            guard !state.isFinished else { return (nil, nil) }
            state.isFinished = true
            state.cancellationReason = reason
            let task = state.task
            let conn = state.connection
            state.task = nil
            state.connection = nil
            state.monitorTask = nil
            return (task, conn)
        }
        target.1?.stateUpdateHandler = nil
        target.1?.cancel()
        target.0?.cancel()
    }

    private func isAppActive() async -> Bool {
        #if canImport(UIKit)
            await MainActor.run {
                UIApplication.shared.applicationState == .active
            }
        #else
            true
        #endif
    }
}
