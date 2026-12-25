import Foundation

/// Loads the safety rule's three word lists from the app, once, the first time Describe needs them.
enum SafetyRules {
    /// Off in 1.2.71 (25 Dec): in the full check the question came up on everyday requests that today's rules already
    /// plan right ("keep the first 3 pages of my pdf", "rotate my video, don't change anything else") and 5 of the plan
    /// tests failed. The rule and its 4826-line parity test stay in; it is switched on in the next update with those tests.
    static let on = false
    private static var loaded = false
    private static let lock = NSLock()
    static func ready() {
        lock.lock(); defer { lock.unlock() }
        guard !loaded else { return }
        loaded = true
        func text(_ n: String, _ e: String) -> String { Bundle.main.url(forResource: n, withExtension: e).flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? "" }
        SafetyGate.load(text("safety-negations", "txt"))
        SafetyGate.loadSame(text("safety-same", "tsv"))
        SafetyGate.loadWords(text("safety-step-words", "txt"))
    }
    /// Tests: were the lists found in the app?
    static var found: Bool { ready(); return !SafetyGate.own.isEmpty && SafetyGate.same != nil && !SafetyGate.words.isEmpty }
}
