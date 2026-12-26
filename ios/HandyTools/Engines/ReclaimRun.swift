import Foundation

/// Free up gigabytes, the parts that keep a long run honest (25 Dec, Manan: "40+ minutes, a rising estimate, and no
/// results until the end"). Pure where it can be, so it's unit-tested off the phone.
///
/// - Order: biggest first, so the most space comes back in the first minutes.
/// - Time left: from bytes, not from item count. A 4 GB video and a 30 MB one are not "one item each".
/// - Saved after every item: what's finished and what's still to do, so a run the phone stopped (or the person closed)
///   carries on where it stopped, and nothing finished is lost.
enum ReclaimRun {
    /// One finished item, as saved on the phone. `file` sits in Tenzy's own Application Support folder, which survives a restart.
    struct Done: Codable, Equatable {
        let id: String
        let file: String
        let before: Int
        let after: Int
        let worstDB: Double
        let isVideo: Bool
    }
    /// The whole run, as saved after each item.
    struct State: Codable, Equatable {
        var todo: [String]          // ids still to do, biggest first
        var bytes: [String: Int]    // each id's size, for the time estimate
        var done: [Done]
        var skipped: [String]
        var strength: String
        var started: Date
        var kept: [String] = []     // ids already put in Photos with Keep
    }

    /// Biggest first; equal sizes keep their order.
    static func order<T>(_ items: [T], bytes: (T) -> Int) -> [T] {
        items.enumerated().sorted { a, b in bytes(a.element) != bytes(b.element) ? bytes(a.element) > bytes(b.element) : a.offset < b.offset }.map(\.element)
    }

    /// How many at once: three on a cool phone that's plugged in or well charged, two normally, one when hot or saving power.
    static func atOnce(lowPower: Bool, thermal: ProcessInfo.ThermalState, cores: Int) -> Int {
        if lowPower || thermal == .serious || thermal == .critical { return 1 }
        if thermal == .nominal && cores >= 6 { return 3 }
        return 2
    }

    /// Seconds left from bytes. `doneBytes` counts finished items in full and running ones by their share; nil until there's
    /// enough to go on (8 s and 2% of the bytes), so the first guess isn't wild. Rate is what's really been done per second,
    /// so it can't keep rising the way a per-item guess does when the biggest items come first.
    static func secondsLeft(doneBytes: Double, totalBytes: Double, elapsed: TimeInterval) -> TimeInterval? {
        guard totalBytes > 0, elapsed >= 8, doneBytes >= totalBytes * 0.02 else { return nil }
        let rate = doneBytes / elapsed
        guard rate > 0 else { return nil }
        return max(0, (totalBytes - doneBytes) / rate)
    }

    /// "About 6 min left" / "Under a minute left".
    static func leftLine(_ s: TimeInterval?) -> String {
        guard let s else { return L("Working out the time left…") }
        if s < 60 { return L("Under a minute left") }
        let m = Int((s / 60).rounded(.up))
        if m < 60 { return String(format: L("About %d min left"), m) }
        return String(format: L("About %d h %d min left"), m / 60, m % 60)
    }

    /// After one item: moves it from to-do to done (or skipped). Pure.
    static func finish(_ s: State, id: String, made: Done?) -> State {
        var s = s
        s.todo.removeAll { $0 == id }
        if let made { s.done.removeAll { $0.id == id }; s.done.append(made) } else if !s.skipped.contains(id) { s.skipped.append(id) }
        return s
    }

    // MARK: On the phone

    static var url: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("SmartRuns", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent("reclaim-run.json")
    }
    private static let lock = NSLock()
    static func save(_ s: State) {
        lock.lock(); defer { lock.unlock() }
        if let d = try? JSONEncoder().encode(s) { try? d.write(to: url, options: .atomic) }
    }
    /// Updates the saved run under a lock (items finish two or three at a time).
    static func update(_ change: (State) -> State) {
        lock.lock(); defer { lock.unlock() }
        guard let d = try? Data(contentsOf: url), let s = try? JSONDecoder().decode(State.self, from: d),
              let out = try? JSONEncoder().encode(change(s)) else { return }
        try? out.write(to: url, options: .atomic)
    }
    static func load() -> State? {
        guard let d = try? Data(contentsOf: url), let s = try? JSONDecoder().decode(State.self, from: d) else { return nil }
        return s
    }
    /// A run that didn't finish, or finished with results nobody has looked at yet.
    static var unfinished: State? {
        guard let s = load(), !s.todo.isEmpty || s.done.contains(where: { !s.kept.contains($0.id) }) else { return nil }
        return s
    }
    static func clear() { try? FileManager.default.removeItem(at: url) }

    /// The phone's free space, as Settings › General › iPhone Storage counts it.
    static func freeBytes() -> Int64 {
        let home = URL(fileURLWithPath: NSHomeDirectory())
        let v = try? home.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey, .volumeAvailableCapacityKey])
        return v?.volumeAvailableCapacityForImportantUsage ?? Int64(v?.volumeAvailableCapacity ?? 0)
    }
}
