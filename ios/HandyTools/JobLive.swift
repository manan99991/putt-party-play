import Foundation
import UIKit
import ActivityKit

/// Puts a job that is taking a while on the Lock Screen. Started from the same places that already keep a job alive when the
/// person leaves (`Completion.run` and `.finishes`), so every tool gets it. iOS only lets it start while Tenzy is on screen,
/// so it starts a few seconds into the job; quick jobs never show one. The finished alert stays the one that says "Done".
@MainActor enum JobLive {
    /// Jobs shorter than this never reach the Lock Screen.
    static let after: TimeInterval = 4
    /// With no news for this long, iOS has paused Tenzy: the Lock Screen says so instead of showing an old figure as live.
    static let staleAfter: TimeInterval = 20

    private static var holders: [UUID] = []
    private static var loop: Task<Void, Never>?
    private static var told: Double?

    static var running: Bool { !holders.isEmpty }

    /// Returns a ticket to hand back to `end`. A page and its engine may both hold one; the activity goes with the last.
    /// `gpu`: the job is drawn by the graphics chip, which iOS takes away in the background (see JobKeeper).
    static func begin(_ tool: String, gpu: Bool = false) -> UUID {
        let ticket = UUID()
        holders.append(ticket)
        if loop == nil {
            told = nil
            loop = Task { await follow(tool, gpu: gpu) }
        }
        return ticket
    }

    static func end(_ ticket: UUID?) {
        guard let ticket, let i = holders.firstIndex(of: ticket) else { return }
        holders.remove(at: i)
        if holders.isEmpty { loop?.cancel(); loop = nil; told = nil }
    }

    /// For tools that keep their own progress figure.
    static func report(_ f: Double) { if running { told = max(told ?? 0, min(1, f)) } }

    /// Anything left from a run that iOS or a crash ended: there is no job behind it any more.
    static func clearLeftovers() async {
        // Not while the app is opening: asking the system for its activities holds the thread that asks, and on the main one
        // that added to the time before Home could be touched (22 Dec, 2.1 s on the build Mac).
        try? await Task.sleep(for: .seconds(4))
        guard !running else { return }
        await Task.detached(priority: .utility) {
            for a in Activity<JobAttributes>.activities { await a.end(nil, dismissalPolicy: .immediate) }
        }.value
    }

    private static func fraction() -> Double? {
        let f = told ?? RunProgress.shared.fraction ?? JobBus.shared.states.values.filter(\.working).map(\.progress).max()
        return f.flatMap { $0 > 0.01 ? $0 : nil }
    }

    /// What the Lock Screen says. The time left waits for some progress, so it doesn't jump about.
    static func state(fraction f: Double?, elapsed: TimeInterval) -> JobAttributes.ContentState {
        guard let f, f > 0.02 else { return .init(fraction: nil, line: L("Working on it…")) }
        let whole = (min(f, 1) * 100).rounded(.down) / 100
        if f >= 0.99 { return .init(fraction: whole, line: L("Finishing up…")) }
        let left = elapsed * (1 - f) / f
        // In steps, so the line isn't rewritten every second for nothing.
        let line = left < 5 ? L("Almost done")
            : left < 60 ? String(format: L("About %d seconds left"), Int((left / 10).rounded(.up)) * 10)
            : String(format: L("About %d min left"), Int((left / 60).rounded(.up)))
        return .init(fraction: whole, line: line)
    }

    private static func follow(_ tool: String, gpu: Bool) async {
        let started = Date()
        try? await Task.sleep(for: .seconds(after))
        guard !Task.isCancelled else { return }
        // iOS 26: kept going after the person leaves, with iOS's own progress on the Lock Screen in place of ours.
        let first = state(fraction: fraction(), elapsed: Date().timeIntervalSince(started))
        if await JobKeeper.begin(title: L(tool), line: first.line, gpu: gpu) {
            while !Task.isCancelled, JobKeeper.holding {
                let gone = Date().timeIntervalSince(started), now = state(fraction: fraction(), elapsed: gone)
                JobKeeper.report(title: L(tool), line: now.line, fraction: now.fraction, elapsed: gone)
                try? await Task.sleep(for: .seconds(1))
            }
            if Task.isCancelled { JobKeeper.end(); return }   // finished; stopped by iOS or the person: on with our own below
            // iOS ended the background time while the job goes on: when Tenzy is opened again, ask once more ("Continuing").
            while !Task.isCancelled, JobKeeper.paused {
                try? await Task.sleep(for: .seconds(1))
                if UIApplication.shared.applicationState == .active {
                    JobKeeper.paused = false
                    let gone = Date().timeIntervalSince(started)
                    if await JobKeeper.begin(title: L(tool), line: L("Continuing"), gpu: gpu) {
                        while !Task.isCancelled, JobKeeper.holding {
                            let g = Date().timeIntervalSince(started), now = state(fraction: fraction(), elapsed: g)
                            JobKeeper.report(title: L(tool), line: now.line, fraction: now.fraction, elapsed: g)
                            try? await Task.sleep(for: .seconds(1))
                        }
                        if Task.isCancelled { JobKeeper.end(); return }
                    }
                    _ = gone
                }
            }
        }
        guard !Task.isCancelled, ActivityAuthorizationInfo().areActivitiesEnabled,
              UIApplication.shared.applicationState != .background else { return }
        let about = JobAttributes(title: L(tool), paused: L("Paused by iOS. Open Tenzy to finish it."), startedAt: started)
        var last = state(fraction: fraction(), elapsed: Date().timeIntervalSince(started))
        guard let live = try? Activity.request(attributes: about, content: content(last), pushType: nil) else { return }
        var sent = Date()
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled { break }
            let now = state(fraction: fraction(), elapsed: Date().timeIntervalSince(started))
            // Sent when it says something new, and often enough that a slow job isn't called paused.
            if now != last || Date().timeIntervalSince(sent) > staleAfter / 2 {
                await live.update(content(now)); last = now; sent = Date()
            }
        }
        await live.end(nil, dismissalPolicy: .immediate)
    }

    private static func content(_ s: JobAttributes.ContentState) -> ActivityContent<JobAttributes.ContentState> {
        ActivityContent(state: s, staleDate: Date().addingTimeInterval(staleAfter))
    }
}
