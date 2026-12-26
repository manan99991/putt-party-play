import Foundation

/// Tenzy's own reader (OwnReader, the safety owner's from-zero model on tenzy-safety-next) in the app, for one narrow job: the learned "these words limit
/// or forbid something" check in front of every plan (OwnPlan.ask = word lists OR this). It loads once on a background queue at low priority when the app
/// starts; until it's there, or if it can't load, the word lists alone decide, as in 1.2.71. It asks only when what it says is limited touches the plan
/// (or it can't name what is limited), and when it fires at all nothing on the question page is highlighted. Same as Android's SafetyReader.kt.
enum SafetyReader {
    nonisolated(unsafe) private(set) static var reader: OwnReader?
    /// How long the load took, for the test and diagnostics; -1 until loaded.
    nonisolated(unsafe) private(set) static var loadMs = -1.0
    private static let lock = NSLock()
    nonisolated(unsafe) private static var started = false

    static func start() {
        lock.lock(); defer { lock.unlock() }
        if started { return }; started = true
        DispatchQueue.global(qos: .utility).async { _ = load() }
    }

    @discardableResult static func load(_ bundle: Bundle = .main) -> OwnReader? {
        lock.lock(); defer { lock.unlock() }
        if let r = reader { return r }
        let t0 = Date()
        guard let r = OwnReader(folder: bundle), let l = bundle.url(forResource: "limits", withExtension: "txt").flatMap({ try? String(contentsOf: $0, encoding: .utf8) }) else { return nil }
        r.loadLimits(l)
        reader = r; loadMs = Date().timeIntervalSince(t0) * 1000
        SafetyLimits.check = { words, steps in !limitedIn(r, words, steps).isEmpty }
        SafetyLimits.any = { words in heard(r, words).limits >= r.limitsAt }
        return r
    }

    /// The last few sentences read: the gate asks twice about the same words (touches the plan? fired at all?).
    nonisolated(unsafe) private static var seen: [(String, OwnReader.Heard)] = []
    private static let seenLock = NSLock()
    static func heard(_ r: OwnReader, _ words: String) -> OwnReader.Heard {
        seenLock.lock(); if let h = seen.first(where: { $0.0 == words })?.1 { seenLock.unlock(); return h }; seenLock.unlock()
        let low = words.lowercased(), h = r.read(low.count == words.count ? low : words)
        seenLock.lock(); seen.append((words, h)); if seen.count > 8 { seen.removeFirst() }; seenLock.unlock()
        return h
    }

    /// OwnPlan.limitedIn (tenzy-safety-next): what the learned check says is limited in this plan. Empty unless it fired and a limited step, or one
    /// sharing its topic, is planned; when it can't name what is limited, the topics the words mention name it, and with none the whole plan counts.
    static func limitedIn(_ r: OwnReader, _ words: String, _ steps: [String]) -> [String] {
        let h = heard(r, words)
        if h.limits < r.limitsAt { return [] }
        if h.limited.isEmpty { let tp = SafetyGate.topicSteps(words); return tp.isEmpty ? steps : steps.filter { tp.contains($0) } }
        let hot = SafetyGate.siblings(h.limited); return steps.filter { hot.contains($0) }
    }
}
