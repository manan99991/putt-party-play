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

    /// The work's result, or nil if it didn't finish in `seconds`. The caller carries on either way.
    static func run<T: Sendable>(_ seconds: Double, _ work: @escaping @Sendable () async -> T) async -> T? {
        await withCheckedContinuation { (cont: CheckedContinuation<T?, Never>) in
            let gate = Gate()
            gate.job = Task.detached {
                let r = await work()
                if gate.take() { cont.resume(returning: r) }
            }
            // The clock runs on GCD, not the Swift task pool: if the work blocks pool threads (the speech service
            // hanging inside AVSpeechSynthesizer did on 9 Dec), a Task.sleep timer can starve and the deadline never fires.
            DispatchQueue.global(qos: .userInitiated).asyncAfter(deadline: .now() + max(0.2, seconds)) {
                if gate.take() { gate.job?.cancel(); cont.resume(returning: nil) }
            }
        }
    }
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
