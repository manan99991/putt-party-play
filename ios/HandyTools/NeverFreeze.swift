import SwiftUI
import PhotosUI

/// Nothing in Tenzy may wait forever (Manan, 30 Nov: a Chinese menu sat on "Opening…" for two minutes and then
/// "Working…" for three — "we should never ever have this bug anywhere on the app").
///
/// `Deadline.run` hands back whatever the work returns, or nil the moment the time is up — even when the work
/// itself can't be stopped (Vision, a photo coming down from iCloud, Apple's translator). The old task-group
/// version waited for the stuck work to finish before it would return, so it never actually rescued anything.
enum Deadline {
    private final class Gate: @unchecked Sendable {
        private let lock = NSLock()
        private var used = false
        var job: Task<Void, Never>?
        func take() -> Bool { lock.lock(); defer { lock.unlock() }; if used { return false }; used = true; return true }
    }

    /// The work's result, or nil if it didn't finish in `seconds`. The caller carries on either way, and at once when it is
    /// stopped itself (23 Dec: Stop waited for the deadline).
    static func run<T: Sendable>(_ seconds: Double, _ work: @escaping @Sendable () async -> T) async -> T? {
        let gate = Gate(), answer = Answer<T>()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { (cont: CheckedContinuation<T?, Never>) in
                answer.set { cont.resume(returning: $0) }
                gate.job = Task.detached {
                    let r = await work()
                    if gate.take() { answer.give(r) }
                }
                if Task.isCancelled, gate.take() { gate.job?.cancel(); answer.give(nil); return }
                // The clock runs on GCD, not the Swift task pool: if the work blocks pool threads (the speech service
                // hanging inside AVSpeechSynthesizer did on 9 Dec), a Task.sleep timer can starve and the deadline never fires.
                DispatchQueue.global(qos: .userInitiated).asyncAfter(deadline: .now() + max(0.2, seconds)) {
                    if gate.take() { gate.job?.cancel(); answer.give(nil) }
                }
            }
        } onCancel: { if answer.isSet, gate.take() { gate.job?.cancel(); answer.give(nil) } }
    }
    private final class Answer<T>: @unchecked Sendable {
        private let lock = NSLock(); private var reply: ((T?) -> Void)?
        var isSet: Bool { lock.lock(); defer { lock.unlock() }; return reply != nil }
        func set(_ f: @escaping (T?) -> Void) { lock.lock(); reply = f; lock.unlock() }
        func give(_ v: T?) { lock.lock(); let f = reply; reply = nil; lock.unlock(); f?(v) }
    }

    /// What Tenzy waits on that it doesn't control, and the longest it ever waits for one answer. Every such wait in a tool
    /// goes through `wait(for:)`, so a test can make any of them hang and see that the tool still finishes.
    enum Slow: String, CaseIterable, Sendable {
        case photos, icloud, network, vision, speech, intelligence, export, contacts, notifications
        var limit: Double {
            switch self {
            case .photos: return 4
            case .icloud: return 8
            case .network: return 15
            case .vision: return 8
            case .speech: return 30
            case .intelligence: return 12
            case .export: return 60
            case .contacts, .notifications: return 5
            }
        }
    }
    /// Tests only: these never answer.
    nonisolated(unsafe) static var hanging: Set<Slow> = []

    /// One answer from something that might never give one: nil when its time is up.
    static func wait<T: Sendable>(for what: Slow, _ seconds: Double? = nil, _ work: @escaping @Sendable () async -> T) async -> T? {
        let hang = hanging.contains(what)
        return await run(seconds ?? what.limit) { () -> T? in
            if hang { try? await Task.sleep(for: .seconds(3600)); return nil }
            return await work()
        } ?? nil
    }
}

/// A bar that is never still and never untrue. Work that has started counts for the part of its time that has passed (never
/// all of it), so the bar moves while something slow is awaited; it goes on only when it's done. The words change too.
final class LiveBar: @unchecked Sendable {
    private struct Going { let from: Date; let limit: Double; let worth: Double }
    private let lock = NSLock(), report: (Double, String) -> Void
    private var total: Double, done = 0.0, going: [String: Going] = [:], words = "", shown = 0.0, ticker: DispatchSourceTimer?
    private var last = "", changed = Date()
    init(total: Double, _ report: @escaping (Double, String) -> Void) {
        self.total = max(1, total); self.report = report
        let t = DispatchSource.makeTimerSource(queue: .global(qos: .userInitiated))
        t.schedule(deadline: .now(), repeating: 0.4); t.setEventHandler { [weak self] in self?.tick() }
        ticker = t; t.resume()
    }
    deinit { ticker?.cancel() }
    private func value(_ now: Date) -> Double {
        let part = going.values.reduce(0.0) { $0 + $1.worth * min(0.9, now.timeIntervalSince($1.from) / max(0.1, $1.limit) * 0.9) }
        shown = max(shown, min(0.99, (done + part) / total)); return shown
    }
    /// One slow thing (a model that takes its time) can hold the percentage: after two seconds and a half the seconds are counted beside the words.
    private func tick() {
        lock.lock(); let now = Date(), v = value(now); var w = words
        let key = "\(Int(v * 100)) \(w)"; if key != last { last = key; changed = now }
        let still = now.timeIntervalSince(changed); if still > 2.5, !w.isEmpty { w += " · \(Int(still)) s" }
        lock.unlock(); report(max(0.01, v), w)
    }
    func say(_ w: String) { lock.lock(); words = w; lock.unlock(); tick() }
    func begin(_ id: String, limit: Double, worth: Double = 1) { lock.lock(); going[id] = Going(from: Date(), limit: limit, worth: worth); lock.unlock() }
    /// Put off till later: what it had moved stays on the bar, but it no longer moves it.
    func pause(_ id: String) { lock.lock(); going[id] = nil; lock.unlock() }
    func end(_ id: String) { lock.lock(); if let g = going.removeValue(forKey: id) { done += g.worth }; lock.unlock(); tick() }
    func finish(_ w: String = "Done") { lock.lock(); ticker?.cancel(); ticker = nil; lock.unlock(); report(1, w) }
}

/// Work that blocks its thread while others do the job (Apple's Vision, PhotoKit's synchronous reads), kept off Swift's few
/// shared threads: several of those at once there can leave none to finish on, and the app waits for good.
enum OffPool {
    private static let queue = DispatchQueue(label: "tenzy.offpool", qos: .userInitiated, attributes: .concurrent)
    static func run<T>(_ work: @escaping () -> T) async -> T {
        await withCheckedContinuation { done in queue.async { let r = autoreleasepool { work() }; done.resume(returning: r) } }
    }
}

extension PhotosPickerItem {
    static let photoFailed = "That photo didn't open. If it's in iCloud, check your connection and try again."
    static let videoFailed = "That video didn't open. If it's in iCloud, check your connection and try again."

    /// A picked photo's bytes — or nil, with a plain-words notice, if it can't be opened in time (a photo that
    /// is still coming down from iCloud, say). Never leaves a tool spinning.
    func loadData(seconds: Double = 90) async -> Data? {
        let item = self
        let r = await Deadline.run(seconds) { try? await item.loadTransferable(type: Data.self) }
        if let inner = r {
            // 21 Dec: only "too slow" was explained; a photo that can't be loaded at all (in iCloud with no connection) just did nothing.
            if inner == nil, !Task.isCancelled { await MainActor.run { CopyToast.shared.notice(L(Self.photoFailed), icon: "exclamationmark.icloud") } }
            return inner
        }
        await MainActor.run { CopyToast.shared.notice(L("That photo is taking too long to open. It may still be downloading from iCloud — try again in a moment."), icon: "icloud.and.arrow.down") }
        return nil
    }

    /// A picked video copied into a temp file, with the same promise. (Tools that show a percentage use
    /// `MovieImport.load`, which reports real progress and can be stopped.)
    func loadMovie(seconds: Double = 300) async -> MovieImport? {
        let item = self
        let r = await Deadline.run(seconds) { try? await item.loadTransferable(type: MovieImport.self) }
        if let inner = r {
            if inner == nil, !Task.isCancelled { await MainActor.run { CopyToast.shared.notice(L(Self.videoFailed), icon: "exclamationmark.icloud") } }
            return inner
        }
        await MainActor.run { CopyToast.shared.notice(L("That video is taking too long to open. It may still be downloading from iCloud — try again in a moment."), icon: "icloud.and.arrow.down") }
        return nil
    }
}
