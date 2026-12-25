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
    /// 25 Dec (Manan: "Task failed" on the Lock Screen while the job was still going in Tenzy): iOS ending the background
    /// time isn't a failure. It says "Paused, open Tenzy to continue" first; the job carries on when Tenzy is opened, and
    /// iOS's progress comes back then (JobLive asks again).
    private static func lost() {
        task?.updateTitle(pausedTitle, subtitle: L("Paused. Open Tenzy to continue."))
        task?.setTaskCompleted(success: false); task = nil; wanted = false
        paused = true
    }
    static var pausedTitle = "Tenzy"
    /// Set when iOS stopped the background time while the job went on.
    static var paused = false

    private static var lastFraction: Double = -1
    private static var since = Date()
    static func report(title: String, line: String, fraction: Double?, elapsed: TimeInterval) {
        guard let task else { return }
        pausedTitle = title
        // A long item (one big video of 50) leaves the job's own figure standing for a minute or more, and standing still is
        // what makes iOS end the task. Between real steps the bar creeps on by itself, never past the next step.
        var f = shown(fraction, elapsed: elapsed)
        if let fr = fraction {
            if fr != lastFraction { lastFraction = fr; since = Date() }
            f = min(0.99, fr + 0.004 * (1 - exp(-Date().timeIntervalSince(since) / 60)))
        }
        task.progress.completedUnitCount = max(task.progress.completedUnitCount, Int64(f * 1_000))
        task.updateTitle(title, subtitle: line)
    }

    static func end() { wanted = false; paused = false; task?.setTaskCompleted(success: true); task = nil }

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
