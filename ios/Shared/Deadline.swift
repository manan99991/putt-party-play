import AVFoundation
import CoreML
import Foundation
import Vision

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
        // The clock runs on GCD, not the Swift task pool: if the work blocks pool threads (the speech service
        // hanging inside AVSpeechSynthesizer did on 9 Dec), a Task.sleep timer can starve and the deadline never fires.
        await race(work) { expire in
            let t = DispatchSource.makeTimerSource(queue: .global(qos: .userInitiated))
            t.schedule(deadline: .now() + max(0.2, seconds)); t.setEventHandler(handler: expire); return t
        }
    }

    /// A sign of life from work that may rightly take long (a big video coming from iCloud, an export).
    final class Beat: @unchecked Sendable {
        private let lock = NSLock(); private var ticks = 0, value = -1.0
        func mark() { lock.lock(); ticks = 0; lock.unlock() }
        /// Counts only when the number has really moved.
        func at(_ v: Double) { lock.lock(); if v > value + 0.0001 { value = v; ticks = 0 }; lock.unlock() }
        /// Counted in ticks, not by the clock: while iOS holds the app still, nothing is ticking and nothing is late.
        fileprivate func tick() -> Int { lock.lock(); defer { lock.unlock() }; ticks += 1; return ticks }
    }
    /// The work's result, however long it takes, as long as it keeps moving. nil once nothing has moved for `still` seconds, or when
    /// the caller is stopped. The work is told to stop then, but never waited for.
    static func moving<T: Sendable>(for what: Slow, still: Double? = nil, _ work: @escaping @Sendable (Beat) async -> T) async -> T? {
        let beat = Beat(), hang = hanging.contains(what), limit = (still ?? what.still) * scale
        return await race({ () -> T? in
            if hang { try? await Task.sleep(for: .seconds(3600)); return nil }
            return await work(beat)
        }) { expire in
            let t = DispatchSource.makeTimerSource(queue: .global(qos: .userInitiated))
            t.schedule(deadline: .now() + 0.5, repeating: 0.5); t.setEventHandler { if Double(beat.tick()) * 0.5 >= limit { expire() } }; return t
        } ?? nil
    }

    /// Work that blocks its thread (Vision), called from code that isn't async. Left behind when its time is up; never on the main thread for long.
    /// When it has failed to answer twice running, it isn't asked again for half a minute: a film of a thousand frames doesn't wait a thousand times.
    /// `kind`: what sort of question it is. One sort going silent says nothing about the others: they're still asked.
    static func blocking<T>(for what: Slow, _ seconds: Double? = nil, kind: String = "", _ work: @escaping () -> T) -> T? {
        let turn = Pause.shared.turn(what, kind)
        guard turn != .wait else { return nil }
        let hang = hanging.contains(what), box = Held<T>(), done = DispatchSemaphore(value: 0)
        let q = DispatchQoS(qosClass: DispatchQoS.QoSClass(rawValue: qos_class_self()) ?? .userInitiated, relativePriority: 0)
        if !hang { DispatchQueue.global(qos: q.qosClass == .unspecified ? .userInitiated : q.qosClass).async { let r = autoreleasepool { work() }; box.set(r); done.signal() } }
        let limit = seconds ?? what.limit
        let ok = done.wait(timeout: .now() + (turn == .probe ? min(3, limit) : limit) * scale) == .success
        Pause.shared.note(what, kind, answered: ok)
        return ok ? box.get() : nil
    }
    private final class Held<T>: @unchecked Sendable {
        private let lock = NSLock(); private var v: T?
        func set(_ x: T) { lock.lock(); v = x; lock.unlock() }
        func get() -> T? { lock.lock(); defer { lock.unlock() }; return v }
    }
    /// What has stopped answering, and until when it's left alone. Kept for each kind of question apart, and over at the first good answer:
    /// while it lasts, one question every few seconds is let through, briefly, to find out.
    final class Pause: @unchecked Sendable {
        static let shared = Pause()
        enum Turn { case go, probe, wait }
        private struct State { var missed = 0; var until = Date.distantPast; var probe = Date.distantPast }
        private let lock = NSLock(); private var all: [String: State] = [:]
        private func key(_ w: Slow, _ k: String) -> String { w.rawValue + "|" + k }
        func turn(_ w: Slow, _ k: String = "", now: Date = Date()) -> Turn {
            lock.lock(); defer { lock.unlock() }
            guard var s = all[key(w, k)], now < s.until else { return .go }
            guard now >= s.probe else { return .wait }
            s.probe = now.addingTimeInterval(5); all[key(w, k)] = s; return .probe
        }
        /// For long questions (a model, a transcript), which aren't tried out in between.
        func open(_ w: Slow, _ k: String = "") -> Bool { lock.lock(); defer { lock.unlock() }; return Date() >= all[key(w, k)]?.until ?? .distantPast }
        func note(_ w: Slow, _ k: String = "", answered: Bool, now: Date = Date()) {
            lock.lock(); defer { lock.unlock() }
            if answered { all[key(w, k)] = nil; return }
            var s = all[key(w, k)] ?? State(); s.missed += 1
            if s.missed >= 2 { s.until = now.addingTimeInterval(30); s.probe = now.addingTimeInterval(5) }
            all[key(w, k)] = s
        }
        func clear() { lock.lock(); all = [:]; lock.unlock() }
    }

    private static func race<T: Sendable>(_ work: @escaping @Sendable () async -> T, clock: (@escaping @Sendable () -> Void) -> DispatchSourceTimer) async -> T? {
        let gate = Gate(), answer = Answer<T>()
        let timer = clock { if gate.take() { gate.job?.cancel(); answer.give(nil) } }
        defer { timer.cancel() }
        return await withTaskCancellationHandler {
            await withCheckedContinuation { (cont: CheckedContinuation<T?, Never>) in
                answer.set { cont.resume(returning: $0) }
                gate.job = Task.detached {
                    let r = await work()
                    if gate.take() { answer.give(r) }
                }
                timer.resume()
                if Task.isCancelled, gate.take() { gate.job?.cancel(); answer.give(nil) }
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
        /// How long something that reports its progress may stand still.
        var still: Double {
            switch self {
            case .export: return 60
            case .speech: return 45
            case .intelligence: return 45
            default: return 20
            }
        }
    }
    /// Tests only: these never answer.
    nonisolated(unsafe) static var hanging: Set<Slow> = [] { didSet { Pause.shared.clear() } }
    /// Tests only: shorter limits, so a test of forty waits doesn't take ten minutes.
    nonisolated(unsafe) static var scale = 1.0

    /// One answer from something that might never give one: nil when its time is up.
    static func wait<T: Sendable>(for what: Slow, _ seconds: Double? = nil, _ work: @escaping @Sendable () async -> T) async -> T? {
        let hang = hanging.contains(what)
        return await run((seconds ?? what.limit) * scale) { () -> T? in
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

/// How long is left, from how the bar has really moved: the pace since the start and the pace of the last quarter minute count half each,
/// so a job that speeds up or slows down is caught within seconds and the number doesn't jump about. While nothing moves the number
/// doesn't run down to nothing: it stays, and slowly grows.
final class TimeLeft {
    private var seen: [(v: Double, t: Double)] = []
    func saw(_ v: Double, at t: Double) {
        if let l = seen.last, v < l.v - 0.02 { seen = [] }          // another job on the same bar
        if let l = seen.last, v <= l.v { return }
        seen.append((v, t)); if seen.count > 400 { seen.remove(at: 1) }
    }
    /// nil until there's enough to go on: two seconds and three percent.
    func seconds(at t: Double) -> Double? {
        guard let first = seen.first, let last = seen.last, t > 2, last.v >= 0.03 else { return nil }
        if last.v >= 1 { return 0 }
        let whole = last.v / max(0.1, max(last.t, t - 3))           // a pause of a few seconds isn't a change of pace
        let from = seen.last { $0.t <= last.t - 15 } ?? first
        let lately = last.t - from.t > 4 ? (last.v - from.v) / (max(last.t, t - 3) - from.t) : whole
        let left = (1 - last.v) / max(0.000_01, 0.5 * whole + 0.5 * lately)
        return max(0, left - min(3, t - last.t))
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

/// A value handed between tasks that nothing else touches meanwhile.
struct Carried<T>: @unchecked Sendable { let v: T }

extension VNImageRequestHandler {
    struct NoAnswer: Error {}
    static func kind(_ rs: [VNRequest]) -> String {
        rs.map { r in "\(type(of: r))" + ((r as? VNRecognizeTextRequest).map { " \($0.recognitionLevel.rawValue).\($0.revision)" } ?? "") }.joined(separator: "+")
    }
    /// `perform`, with a limit. Every look at a picture in Tenzy goes through here (a CI check sees to it).
    func look(_ requests: [VNRequest], seconds: Double? = nil) throws {
        nonisolated(unsafe) let me = self, asked = requests
        guard let r = Deadline.blocking(for: .vision, seconds, kind: Self.kind(requests), { () -> Error? in do { try me.perform(asked); return nil } catch { return error } }) else { throw NoAnswer() }
        if let r { throw r }
    }
    /// For a look whose failure would be mistaken for "nothing there": Vision can refuse, for a moment when much else is using it, or
    /// because its newest model can't start. So it's asked again on the plain processor, then with the older model. False: it didn't look.
    func surely(_ r: VNRequest) -> Bool {
        let first = r.revision
        defer { r.revision = first }
        for go in 0..<3 {
            if go == 1 { r.usePlainProcessor() }
            if go == 2 {
                guard let older = type(of: r).supportedRevisions.filter({ $0 < first }).max() else { return false }
                r.revision = older
            }
            do { try look([r]); if r.results != nil { return true }; print("DIAG| \(type(of: r)) gave no answer, way \(go + 1)") }
            catch is NoAnswer { return false }
            catch { print("DIAG| \(type(of: r)) failed, way \(go + 1): \((error as NSError).localizedDescription)") }
        }
        return false
    }
}

extension VNRequest {
    /// Runs on the phone's ordinary processor: slower, but it works when the graphics or neural part has stopped answering.
    func usePlainProcessor() {
        guard let all = try? supportedComputeStageDevices else { return }
        for (stage, devices) in all { if let cpu = devices.first(where: { if case .cpu = $0 { return true }; return false }) { setComputeDevice(cpu, for: stage) } }
    }
}

/// Every export of a video or a sound. It may take as long as it needs while it moves; when its percentage has stood still for a
/// minute it's stopped and false comes back, so the tool can say so and offer it again. Stop ends it at once.
enum ExportGuard {
    static func run(_ s: AVAssetExportSession, still: Double? = nil, progress: ((Double) -> Void)? = nil) async -> Bool {
        nonisolated(unsafe) let session = s, tell = progress
        let from = StuckFile.source(s.asset, part: 0); if StuckFile.spent(from) { return false }
        let ok = await Deadline.moving(for: .export, still: still) { beat -> Bool in
            let poll = Task.detached { while !Task.isCancelled { let p = Double(session.progress); beat.at(p); tell?(p); try? await Task.sleep(nanoseconds: 300_000_000) } }
            defer { poll.cancel() }
            await session.export()
            return session.status == .completed
        }
        // Stood still, or the file itself couldn't be read: it's named. Stopped by the person: nothing to say.
        if ok == true { StuckFile.clear() }
        else if !Task.isCancelled, ok == nil || StuckFile.unreadable(session.error) { StuckFile.say(StuckFile.source(session.asset, part: Double(session.progress))) }
        if ok == nil { session.cancelExport(); StuckFile.stalled(from) }
        if ok != true, let out = session.outputURL { try? FileManager.default.removeItem(at: out) }
        // Nothing asked to be kept: then nothing the camera wrote is left. Otherwise at least not where and with what it was made.
        if ok == true, let out = session.outputURL { FilmTrace.wipe(out, all: session.metadata?.isEmpty ?? true) }
        return ok ?? false
    }
}

/// The recording or video that stopped partway, by name: the page it was opened on says so (`StuckNote`). 24 Dec: a video damaged in the middle was
/// given up on after a minute, and the page only said "try again".
enum StuckFile {
    static let changed = Notification.Name("tenzy.stuckfile")
    private static let lock = NSLock()
    nonisolated(unsafe) private static var names: [String: String] = [:]
    /// What a copy was called where it came from ("IMG_0412.MOV").
    static func remember(_ copy: URL, as name: String) { lock.lock(); names[copy.lastPathComponent] = name; lock.unlock() }
    /// The name a person would know it by; nil for one of Tenzy's own working copies.
    static func name(_ u: URL?) -> String? {
        guard let u else { return nil }
        lock.lock(); let known = names[u.lastPathComponent]; lock.unlock()
        let n = known ?? u.lastPathComponent
        return n.range(of: "[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}", options: .regularExpression) == nil ? n : nil
    }
    static func say(_ u: URL?) { NotificationCenter.default.post(name: changed, object: nil, userInfo: ["name": name(u) ?? ""]) }
    /// It worked after all, another way.
    static func clear() { lock.lock(); stalls = [:]; lock.unlock(); NotificationCenter.default.post(name: changed, object: nil) }
    nonisolated(unsafe) private static var stalls: [String: [Date]] = [:]
    static func stalled(_ u: URL?) { guard let u else { return }; lock.lock(); stalls[u.lastPathComponent, default: []].append(Date()); lock.unlock() }
    /// It gave nothing for a minute, twice, just now: a third way of reading it would keep the person waiting over three minutes for the same. Trying
    /// again by hand starts afresh.
    /// This file stood still in the last few minutes: a tool doesn't try it a second and third way (25 Dec: Trim tried three ways,
    /// a minute each, and made the person wait 3.4 minutes on a file that gives nothing).
    static func stuckLately(_ u: URL?) -> Bool {
        guard let u else { return false }
        lock.lock(); defer { lock.unlock() }
        return (stalls[u.lastPathComponent] ?? []).contains { Date().timeIntervalSince($0) < 200 * Deadline.scale }
    }
    static func spent(_ u: URL?) -> Bool {
        guard let u else { return false }
        lock.lock(); defer { lock.unlock() }
        let now = Date(), last = (stalls[u.lastPathComponent] ?? []).filter { now.timeIntervalSince($0) < 200 * Deadline.scale }
        return last.count >= 2 && now.timeIntervalSince(last.last!) < 2
    }
    /// The file an export was reading `part` of the way through: of several joined clips, the one it had got to.
    static func source(_ a: AVAsset, part: Double) -> URL? {
        if let u = a as? AVURLAsset { return u.url }
        guard let c = a as? AVComposition else { return nil }
        let at = CMTimeMultiplyByFloat64(c.duration, multiplier: min(0.999, max(0, part)))
        for t in c.tracks { if let s = t.segment(forTrackTime: at), let u = s.sourceURL { return u } }
        for t in c.tracks { for s in t.segments ?? [] { if let u = s.sourceURL { return u } } }
        return nil
    }
    /// Did reading the file itself go wrong, and not the writing?
    static func unreadable(_ e: Error?) -> Bool {
        guard let e = e as NSError?, e.domain == AVFoundationErrorDomain else { return false }
        return [-11821, -11828, -11829, -11853].contains(e.code)      // can't decode, unknown format, can't be parsed (the file, the media)
    }
}

extension AVAssetReaderOutput {
    private final class Held: @unchecked Sendable { var v: CMSampleBuffer? }
    /// The next piece, or nil at the end, and also when the file gives nothing for a minute: reading a damaged one can wait for ever.
    func next(of asset: AVAsset? = nil, still: Double = 60) -> CMSampleBuffer? {
        let held = Held(), done = DispatchSemaphore(value: 0); nonisolated(unsafe) let me = self
        let hang = Deadline.hanging.contains(.export), from = asset.flatMap { StuckFile.source($0, part: 0) }; if StuckFile.spent(from) { return nil }
        DispatchQueue.global(qos: .userInitiated).async { if !hang { held.v = me.copyNextSampleBuffer(); done.signal() } }
        guard done.wait(timeout: .now() + still * Deadline.scale) == .success else { StuckFile.stalled(from); StuckFile.say(from); return nil }   // waits: a minute, never on the main thread
        return held.v
    }
}

extension AVAssetImageGenerator {
    /// One picture from a video, or nil when it can't be had or doesn't come: a damaged stretch never holds a page up.
    func grab(_ seconds: Double) -> CGImage? {
        nonisolated(unsafe) let me = self
        return Deadline.blocking(for: .export, 20, kind: "frame") { try? me.copyCGImage(at: CMTime(seconds: seconds, preferredTimescale: 600), actualTime: nil) } ?? nil
    }
}
