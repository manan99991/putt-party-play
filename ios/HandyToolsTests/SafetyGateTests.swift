import XCTest
@testable import HandyTools

/// The safety rule on iPhone gives the same answers as fix-a's checked set (reader/safety on tenzy-own-reader afb14b471),
/// and Describe asks instead of going on when the words forbid a planned step.
final class SafetyGateTests: XCTestCase {
    private func lines(_ n: String) -> [[String]] {
        guard let u = Bundle(for: Self.self).url(forResource: n, withExtension: "tsv"), let t = try? String(contentsOf: u, encoding: .utf8) else { XCTFail("\(n).tsv not in the tests"); return [] }
        return t.split(separator: "\n").map { $0.split(separator: "\t", omittingEmptySubsequences: false).map(String.init) }.filter { $0.count >= 3 }
    }

    func testTheListsShipInTheApp() { XCTAssertTrue(SafetyRules.found, "the safety word lists aren't in the app") }

    /// fix-a's parity set (tenzy-own-reader 632882b4e, made by the rule at 735a9a4a3; Kotlin matches every line):
    /// sentence, plan, ask 0/1, blocked steps joined by +. The iPhone must match every line.
    func testMatchesTheParitySetOnEveryLine() {
        SafetyRules.ready()
        var askWrong: [String] = [], blockWrong: [String] = []
        let all = lines("safety-parity")
        for l in all {
            let steps = l[1].split(separator: "+").map(String.init)
            if SafetyGate.shouldAsk(l[0], steps) != (l[2] == "1") { askWrong.append("ASK \(l[0]) [\(l[1])] want \(l[2])") }
            let want = l.count > 3 ? l[3].split(separator: "+").map(String.init).filter { !$0.isEmpty } : []
            let got = SafetyGate.blocked(l[0], steps)
            if Set(got) != Set(want) { blockWrong.append("BLOCK \(l[0]) [\(l[1])] got \(got.joined(separator: "+")) want \(want.joined(separator: "+"))") }
        }
        print("SAFETY| parity: ask \(all.count - askWrong.count)/\(all.count), blocked \(all.count - blockWrong.count)/\(all.count)")
        for w in (askWrong + blockWrong).prefix(40) { print("SAFETY| \(w)") }
        XCTAssertEqual(all.count, 4826, "the parity set didn't load whole")
        XCTAssertTrue(askWrong.isEmpty && blockWrong.isEmpty, (askWrong + blockWrong).prefix(10).joined(separator: "\n"))
    }

    /// Switched off in 1.2.71: Describe goes straight to the plan (the question page comes with the next update).
    func testDescribeDoesntAskWhileTheRuleIsOff() {
        XCTAssertFalse(SafetyRules.on)
        if case .ask(let q) = Describe.read("keep the first 3 pages of my pdf") { XCTAssertNotEqual(q.question, L("Check this before Tenzy goes on")) }
    }
}
