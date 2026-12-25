import Foundation
import Photos
import UIKit
import AVFoundation

/// 25 Dec (Manan): a tool someone built and set to run on its own gets what the built-in autoruns get — it runs in the
/// background at its time, only on what is new since its last successful run, joins the one "Today's sweep is done"
/// alert, and is Review (made and waiting for a look) or Auto (saved to the right place, and it says where). A tap
/// opens its result, or the Ready for you page when several finished together.
///
/// Only a tool that starts from a photo or a video can run on its own: those are the things Tenzy can pick up by itself
/// (new items in Photos). Any other tool keeps the plain reminder, and the editor says why.
///
/// What was handled is kept by what it is (the Photos item's id), never by time: an item is marked only once its
/// result is saved (Auto, or Save on the review page) or skipped by the person. Until then a waiting result stands for
/// it, so a second run never makes it twice.
// ChainOwnRun (Review or Auto) lives in ChainRunner.swift, with the tool itself, so the Share sheet reads saved tools too.

enum CustomRuns {
    /// What a tool can be handed by itself, or nil when it can't run on its own.
    static func media(_ c: Chain) -> PHAssetMediaType? {
        switch c.startsWith {
        case .image?, .photoFile?: return .image
        case .video?: return .video
        default: return nil
        }
    }
    static func canRun(_ c: Chain) -> Bool { media(c) != nil && c.problem(starting: c.startsWith ?? .image) == nil }
    static func isOn(_ c: Chain) -> Bool { c.ownRun != nil && c.schedule != nil && canRun(c) }

    /// No more than this many items in one run, so a phone that sat in a drawer doesn't spend the night on a month of photos.
    static let perRun = 24
    /// An item whose run failed this many times is set aside (never retried every night, never counted as done).
    static let tries = 2

    /// The next time a schedule comes due after `now`.
    static func nextDue(_ s: ChainSchedule, after now: Date, cal: Calendar = .current) -> Date? {
        s.triggers.compactMap { cal.nextDate(after: now, matching: $0, matchingPolicy: .nextTime) }.min()
    }
    /// A due time has passed since the last run (or, never run, since the start of today).
    static func isDue(_ s: ChainSchedule, lastRun: Date?, now: Date, cal: Calendar = .current) -> Bool {
        let since = lastRun ?? cal.startOfDay(for: now)
        guard let next = nextDue(s, after: since, cal: cal) else { return false }
        return next <= now
    }
    /// Photos looked at: since the last run, and on a first run (or a Test run) the last day.
    static func window(lastRun: Date?, now: Date) -> DateInterval {
        let start = max(lastRun.map { $0.addingTimeInterval(-3600) } ?? now.addingTimeInterval(-24 * 3600), now.addingTimeInterval(-7 * 86_400))
        return DateInterval(start: min(start, now), end: now)
    }

    /// What is new: not handled, not already waiting for a look, not set aside after failing — oldest first, at most `limit`.
    static func fresh(_ ids: [String], handled: Set<String>, waiting: Set<String>, failed: [String: Int], limit: Int = perRun) -> [String] {
        var seen = Set<String>(), out: [String] = []
        for id in ids where !handled.contains(id) && !waiting.contains(id) && (failed[id] ?? 0) < tries && seen.insert(id).inserted {
            out.append(id); if out.count == limit { break }
        }
        return out
    }

    /// Where an Auto result goes, in plain words: pictures and videos to Photos, everything else to Files.
    static func place(for url: URL, tool: String) -> String {
        KeepFiles.belongsInPhotos([url]) ? L("Photos") : LF("Files › On My iPhone › Tenzy › %@", folder(tool))
    }
    static func folder(_ tool: String) -> String {
        let t = tool.replacingOccurrences(of: "/", with: "-").trimmingCharacters(in: .whitespaces)
        return t.isEmpty ? "My tool" : t
    }

    /// One short line for what a run made, as the sweep says it.
    static func line(_ name: String, made: Int, saved: Int, place: String?) -> String {
        if saved > 0 {
            return saved == 1 ? LF("%@: 1 saved in %@", name, place ?? L("Photos")) : LF("%1$@: %2$d saved in %3$@", name, saved, place ?? L("Photos"))
        }
        return made == 1 ? LF("%@: 1 ready to look at", name) : LF("%1$@: %2$d ready to look at", name, made)
    }
    static func page(_ toolID: String) -> String { "customrun-" + toolID }
}

/// One result a runner made: the item it came from, the file, and whether it's been saved (and where).
struct CustomRunResult: Codable, Identifiable, Equatable {
    var id = UUID().uuidString
    var toolID: String
    var source: String
    var file: String           // the file's name in the runner's folder
    var made = Date()
    var saved = false
    var savedTo: String?
    var text: String?          // a tool that ends in words: the words themselves
}

/// What each runner has handled, what failed, and when it last ran successfully. Kept on the phone; a test gives its own defaults.
final class CustomRunLedger: @unchecked Sendable {
    private let d: UserDefaults
    private let lock = NSLock()
    init(_ d: UserDefaults = .standard) { self.d = d }
    private func k(_ what: String, _ tool: String) -> String { "customrun.\(what).\(tool)" }

    func handled(_ tool: String) -> Set<String> { lock.lock(); defer { lock.unlock() }; return Set(d.stringArray(forKey: k("handled", tool)) ?? []) }
    func mark(_ tool: String, _ ids: [String]) {
        guard !ids.isEmpty else { return }
        lock.lock(); defer { lock.unlock() }
        var all = d.stringArray(forKey: k("handled", tool)) ?? []
        let have = Set(all); all += ids.filter { !have.contains($0) }
        d.set(Array(all.suffix(5000)), forKey: k("handled", tool))   // an item older than 5000 handled ones is far outside any window
    }
    func failed(_ tool: String) -> [String: Int] { lock.lock(); defer { lock.unlock() }; return (d.dictionary(forKey: k("failed", tool)) as? [String: Int]) ?? [:] }
    func fail(_ tool: String, _ id: String) {
        lock.lock(); defer { lock.unlock() }
        var f = (d.dictionary(forKey: k("failed", tool)) as? [String: Int]) ?? [:]; f[id, default: 0] += 1
        d.set(f, forKey: k("failed", tool))
    }
    func lastRun(_ tool: String) -> Date? { lock.lock(); defer { lock.unlock() }; return d.object(forKey: k("last", tool)) as? Date }
    func setLastRun(_ tool: String, _ when: Date) { lock.lock(); defer { lock.unlock() }; d.set(when, forKey: k("last", tool)) }
    func forget(_ tool: String) {
        lock.lock(); defer { lock.unlock() }
        for w in ["handled", "failed", "last"] { d.removeObject(forKey: k(w, tool)) }
    }
}

/// The run itself, apart from Photos and the screen, so a test hands it real items and checks real files.
enum CustomRunCore {
    struct Item { let id: String; let load: () async -> ChainPayload? }
    struct Outcome { var made: [CustomRunResult] = []; var saved = 0; var place: String?; var failed = 0; var noAccess = false }

    /// Runs the tool on each new item. Review: each result waits. Auto: each is saved with `save` (which says where, or nil
    /// when it couldn't — then it waits instead, never lost and never marked). An item is marked handled only once saved.
    static func run(_ chain: Chain, items: [Item], ledger: CustomRunLedger, waiting: Set<String>, auto: Bool, dir: URL,
                    save: (URL) async -> (place: String, made: String?)?, progress: ((Double) -> Void)? = nil) async -> Outcome {
        var out = Outcome()
        let todo = CustomRuns.fresh(items.map(\.id), handled: ledger.handled(chain.id), waiting: waiting, failed: ledger.failed(chain.id))
        let byID = Dictionary(items.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        for (n, id) in todo.enumerated() {
            if Task.isCancelled { break }
            progress?(Double(n) / Double(max(1, todo.count)))
            guard let item = byID[id], let input = await item.load() else { ledger.fail(chain.id, id); out.failed += 1; continue }
            guard case .success(let made) = await ChainRunner.run(chain, input: input) else { ledger.fail(chain.id, id); out.failed += 1; continue }
            let b = BatchItem.make(n: n + 1, payload: made, in: dir, named: chain.fileName, tool: chain.name)
            var url = b.url
            if url == nil, let t = b.text {   // words: kept as a text file, so they can be saved and opened
                let u = dir.appendingPathComponent(ChainName.file(pattern: chain.fileName, tool: chain.name, index: n + 1, ext: "txt"))
                if (try? t.data(using: .utf8)?.write(to: u)) != nil { url = u }
            }
            guard var url else { ledger.fail(chain.id, id); out.failed += 1; continue }
            if case .video(let v) = made, v.deletingLastPathComponent() != dir {   // a video result lives where the step left it: into the runner's folder
                let to = dir.appendingPathComponent(String(UUID().uuidString.prefix(8)) + "-" + v.lastPathComponent)
                if (try? FileManager.default.copyItem(at: v, to: to)) != nil { url = to }
            }
            var r = CustomRunResult(toolID: chain.id, source: id, file: url.lastPathComponent, text: b.text)
            if auto, let s = await save(url) {
                r.saved = true; r.savedTo = s.place; out.saved += 1; out.place = s.place
                ledger.mark(chain.id, [id] + (s.made.map { [$0] } ?? []))   // what it saved into Photos is never run again either
            }
            out.made.append(r)
        }
        progress?(1)
        return out
    }
}

/// The runners on this phone: their results, and the work. One at a time, on the main actor like the autoruns.
@MainActor final class CustomRunStore: ObservableObject {
    static let shared = CustomRunStore()
    @Published private(set) var results: [CustomRunResult] = []
    @Published private(set) var working: String?
    /// What finished since the last alert: tool id → (made, saved, where).
    private(set) var finished: [String: (made: Int, saved: Int, place: String?)] = [:]
    let ledger: CustomRunLedger
    private let root: URL
    private var listURL: URL { root.appendingPathComponent("results.json") }

    init(ledger: CustomRunLedger = CustomRunLedger(), root: URL? = nil) {
        self.ledger = ledger
        self.root = root ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("CustomRuns", isDirectory: true)
        try? FileManager.default.createDirectory(at: self.root, withIntermediateDirectories: true)
        if let d = try? Data(contentsOf: listURL), let r = try? JSONDecoder().decode([CustomRunResult].self, from: d) { results = r }
    }

    func dir(_ tool: String) -> URL { root.appendingPathComponent(tool, isDirectory: true) }
    func url(_ r: CustomRunResult) -> URL { dir(r.toolID).appendingPathComponent(r.file) }
    func waiting(_ tool: String) -> [CustomRunResult] { results.filter { $0.toolID == tool && !$0.saved } }
    func recent(_ tool: String) -> [CustomRunResult] { results.filter { $0.toolID == tool }.sorted { $0.made > $1.made } }
    func waitingCount(_ tool: String) -> Int { waiting(tool).count }

    /// Runs one tool now, on what is new in Photos (`test`: the last day, and nothing is marked or saved by it).
    @discardableResult func run(_ chain: Chain, test: Bool = false) async -> CustomRunCore.Outcome {
        guard let type = CustomRuns.media(chain) else { return .init() }
        var status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        if test, status == .notDetermined { status = await PHPhotoLibrary.requestAuthorization(for: .readWrite) }
        guard status == .authorized || status == .limited else { var o = CustomRunCore.Outcome(); o.noAccess = true; return o }
        working = chain.id; defer { working = nil }
        let now = Date()
        let window = CustomRuns.window(lastRun: test ? nil : ledger.lastRun(chain.id), now: now)
        let assets = WindowPhotos.fetch(type, in: window)
        let items = assets.map { a in CustomRunCore.Item(id: a.localIdentifier) { await Self.load(a, type) } }
        let auto = !test && chain.ownRun?.auto == true
        let ledger = test ? CustomRunLedger(UserDefaults(suiteName: "customrun.test") ?? .standard) : self.ledger
        if test { ledger.forget(chain.id) }
        let out = await CustomRunCore.run(chain, items: items, ledger: ledger, waiting: Set(waiting(chain.id).map(\.source)), auto: auto, dir: dir(chain.id)) { u in
            await Self.save(u, tool: chain.name)
        }
        results += out.made; persist()
        if !test {
            ledger.setLastRun(chain.id, now)
            if !out.made.isEmpty { finished[chain.id] = (out.made.count, out.saved, out.place) }
        }
        return out
    }

    /// Runs whichever tools are due — with the autoruns, from opening Tenzy and from the background task.
    func runDue(_ chains: [Chain] = ChainStore.load(), now: Date = Date()) async {
        for c in chains where CustomRuns.isOn(c) {
            guard let s = c.schedule, CustomRuns.isDue(s, lastRun: ledger.lastRun(c.id), now: now) else { continue }
            await run(c)
        }
    }
    static func nextDue(_ chains: [Chain] = ChainStore.load(), after now: Date = Date()) -> Date? {
        chains.filter(CustomRuns.isOn).compactMap { $0.schedule.flatMap { CustomRuns.nextDue($0, after: now) } }.min()
    }

    /// Save from the review page: to the right place, and only then marked as handled.
    func save(_ id: String) async -> String? {
        guard let i = results.firstIndex(where: { $0.id == id }) else { return nil }
        let r = results[i], name = ChainStore.load().first { $0.id == r.toolID }?.name ?? ""
        guard let s = await Self.save(url(r), tool: name) else { return nil }
        if let j = results.firstIndex(where: { $0.id == id }) { results[j].saved = true; results[j].savedTo = s.place }
        ledger.mark(r.toolID, [r.source] + (s.made.map { [$0] } ?? [])); persist()
        return s.place
    }
    /// Not wanted: the result goes, and the item is handled (it never comes back).
    func skip(_ id: String) {
        guard let r = results.first(where: { $0.id == id }) else { return }
        try? FileManager.default.removeItem(at: url(r))
        results.removeAll { $0.id == id }; ledger.mark(r.toolID, [r.source]); persist()
    }
    /// A tool deleted, or its runner switched off for good: its results go with it.
    func forget(_ tool: String) {
        results.removeAll { $0.toolID == tool }; try? FileManager.default.removeItem(at: dir(tool)); ledger.forget(tool); persist()
    }
    func takeFinished() -> [String: (made: Int, saved: Int, place: String?)] { let f = finished; finished = [:]; return f }

    /// The sweep's lines for what runners made: name and line, plus the page to open.
    func lines(_ chains: [Chain] = ChainStore.load(), done: [String: (made: Int, saved: Int, place: String?)]) -> [(page: String, title: String, line: String)] {
        chains.compactMap { c in
            guard let f = done[c.id] else { return nil }
            return (CustomRuns.page(c.id), c.name, CustomRuns.line(c.name, made: f.made, saved: f.saved, place: f.place))
        }
    }

    private func persist() {
        results = Array(results.sorted { $0.made > $1.made }.prefix(400))
        if let d = try? JSONEncoder().encode(results) { try? d.write(to: listURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    nonisolated private static func load(_ a: PHAsset, _ type: PHAssetMediaType) async -> ChainPayload? {
        if type == .video {
            guard let v = await PhotoFetch.video(a, still: 60) as? AVURLAsset else { return nil }
            return .video(v.url)
        }
        return await PhotoFinder.image(a, side: 3000, wait: 30).map { .image($0) }
    }

    /// Pictures and videos into Photos, anything else into the tool's folder in Files. nil: it couldn't be saved.
    /// `made`: the new Photos item, so the runner never picks up its own result as something new.
    nonisolated static func save(_ u: URL, tool: String) async -> (place: String, made: String?)? {
        if KeepFiles.belongsInPhotos([u]) {
            let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
            guard status == .authorized || status == .limited else { return nil }
            final class Made: @unchecked Sendable { var id: String? }
            let made = Made(), video = KeepFiles.isVideo(u)
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    let r = PHAssetCreationRequest.forAsset()
                    r.addResource(with: video ? .video : .photo, fileURL: u, options: nil)
                    made.id = r.placeholderForCreatedAsset?.localIdentifier
                }
            } catch { return nil }
            return (CustomRuns.place(for: u, tool: tool), made.id)
        }
        let folder = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent(CustomRuns.folder(tool), isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var to = folder.appendingPathComponent(u.lastPathComponent)
        if FileManager.default.fileExists(atPath: to.path) { to = folder.appendingPathComponent(String(UUID().uuidString.prefix(6)) + "-" + u.lastPathComponent) }
        guard (try? FileManager.default.copyItem(at: u, to: to)) != nil else { return nil }
        return (CustomRuns.place(for: u, tool: tool), nil)
    }
}
