import BackgroundTasks
import UIKit

/// Lets a job the person started go on after they leave Tenzy, for as long as it takes: iOS 26's continued processing task.
/// iOS shows its progress on the Lock Screen and in the Dynamic Island, with a way to stop it. When iOS says no, nothing is
/// lost: the job goes on as before (about half a minute in the background, and the rest when Tenzy is opened again).
///
/// From Apple's documentation (read 22 Dec 2026): submitted from the foreground, only for something the person started; progress
/// must move, or iOS stops the task first when it is short of room; the handler for this kind of task may be registered at any
/// time, once per identifier; `fail` starts it now or not at all, so it can never start after the job is over.
@MainActor enum JobKeeper {
    /// Must be listed under BGTaskSchedulerPermittedIdentifiers in project.yml. Without it nothing here runs.
    nonisolated static let id = "com.tenzy.toolkit.job"
    static var allowed: Bool { (Bundle.main.object(forInfoDictionaryKey: "BGTaskSchedulerPermittedIdentifiers") as? [String])?.contains(id) == true }

    private static var registered = false
    private static var wanted = false
    private static var task: BGContinuedProcessingTask?
    static var holding: Bool { task != nil }

    /// Asks iOS to keep the job going. True once it really has started.
    static func begin(title: String, line: String, gpu: Bool) async -> Bool {
        guard allowed, task == nil, UIApplication.shared.applicationState == .active else { return false }
        if !registered {
            registered = BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: .main) { t in MainActor.assumeIsolated { started(t) } }
            guard registered else { return false }
        }
        let r = BGContinuedProcessingTaskRequest(identifier: id, title: title, subtitle: line)
        r.strategy = .fail
        if gpu {
            // Effects are drawn by the graphics chip, which iOS takes away in the background unless the app may keep it. Without
            // that they'd fail halfway, so such a job is left to pause and go on later.
            guard BGTaskScheduler.supportedResources.contains(.gpu) else { return false }
            r.requiredResources = .gpu
        }
        wanted = true
        do { try BGTaskScheduler.shared.submit(r) } catch { wanted = false; print("JOB| not kept going: \(error)"); return false }
        for _ in 0..<20 where task == nil && !Task.isCancelled { try? await Task.sleep(for: .milliseconds(100)) }
        if task == nil { wanted = false; BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: id) }
        return task != nil
    }

    private static func started(_ t: BGTask) {
        guard let c = t as? BGContinuedProcessingTask, wanted else { t.setTaskCompleted(success: true); return }   // the job was over first
        task = c
        c.progress.totalUnitCount = 1_000
        c.expirationHandler = { Task { @MainActor in lost() } }
    }

    /// Stopped by the person or by iOS (it doesn't say which). The work itself pauses with the app and goes on when it's opened.
    private static func lost() { task?.setTaskCompleted(success: false); task = nil; wanted = false }

    static func report(title: String, line: String, fraction: Double?, elapsed: TimeInterval) {
        guard let task else { return }
        task.progress.completedUnitCount = max(task.progress.completedUnitCount, Int64(shown(fraction, elapsed: elapsed) * 1_000))
        task.updateTitle(title, subtitle: line)
    }

    static func end() { wanted = false; task?.setTaskCompleted(success: true); task = nil }

    /// What the bar shows. The job's own figure when it has one. A job that can't know moves slower and slower and never claims
    /// to be nearly there: standing still is what makes iOS stop it.
    nonisolated static func shown(_ fraction: Double?, elapsed: TimeInterval) -> Double {
        if let fraction { return min(0.99, max(0, fraction)) }
        return 0.6 * (1 - exp(-max(0, elapsed) / 90))
    }

    /// Tools whose work is drawn by the graphics chip.
    nonisolated static let drawn: Set<String> = ["celebrate", "animate", "beatreel", "trailer", "funny", "studio", "comicstrip", "scenes", "post", "scrub", "collage", "sticker", "faceemoji", "meme"]
    nonisolated static func needsGPU(_ c: Chain) -> Bool {
        c.steps.contains { [.videoCelebrate, .videoCaptions, .videoVertical, .videoGif, .videoSpeed, .videoLoop, .postTo, .artFilter, .emojiFaces, .emojiMosaic, .enhance, .cutout, .sticker, .hideSensitive, .passportPhoto].contains($0.block) }
    }
}
