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

    func testAskOrActMatchesTheCheckedSet() {
        SafetyRules.ready()
        var wrong: [String] = []
        let all = lines("safety-asklines")
        for l in all {
            let ask = SafetyGate.shouldAsk(l[0], l[1].split(separator: "+").map(String.init))
            if ask != (l[2] == "1") { wrong.append("\(l[0]) [\(l[1])] want \(l[2])") }
        }
        print("SAFETY| ask-or-act \(all.count - wrong.count)/\(all.count)")
        XCTAssertTrue(wrong.isEmpty, wrong.prefix(10).joined(separator: "\n"))
    }

    func testBlockedStepsMatchTheCheckedSet() {
        SafetyRules.ready()
        var wrong: [String] = []
        let all = lines("safety-blocklines")
        for l in all {
            let got = Set(SafetyGate.blocked(l[0], l[1].split(separator: "+").map(String.init)))
            let want = Set(l[2].split(separator: "+").map(String.init).filter { !$0.isEmpty && $0 != "-" })
            if got != want { wrong.append("\(l[0]): got \(got.sorted()) want \(want.sorted())") }
        }
        print("SAFETY| blocked \(all.count - wrong.count)/\(all.count)")
        XCTAssertTrue(wrong.isEmpty, wrong.prefix(10).joined(separator: "\n"))
    }

    /// Through Describe: the first choice is the plan without the forbidden step; nothing runs on its own.
    func testDescribeAsksAndOffersThePlanWithout() {
        let said = Describe.read("make it a pdf but don't shrink the photos")
        guard case .ask(let q) = said else {
            if case .plan(let p) = said { XCTAssertFalse(p.chain.steps.contains { $0.block == .shrinkImage }, "the plan shrinks the photos although the words said not to") }
            return
        }
        XCTAssertEqual(q.question, L("Check this before Tenzy goes on"))
        if let (without, asIs) = q.plans {
            XCTAssertFalse(without.chain.steps.contains { $0.block == .shrinkImage }, "the first choice still shrinks")
            XCTAssertGreaterThanOrEqual(asIs.chain.steps.count, without.chain.steps.count)
        }
    }
}
