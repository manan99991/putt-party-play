import Foundation

/// Loads the safety rule's three word lists from the app, once, the first time Describe needs them.
enum SafetyRules {
    /// On in 1.2.71 (main, 25 Dec): it may ask where today's rules already plan right, but the plan is always offered first.
    static let on = true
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
