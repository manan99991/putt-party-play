import XCTest
@testable import HandyTools

/// Sets 1 to 9 against one answer key (Fixtures/describe-key.txt): the rules alone, Apple's model with our checks, and what a person would be shown, with
/// the time per answer. Only a comparison: the rules have seen these sentences before, so the real score is the tester's own new ones. Run by name.
@MainActor final class DescribeMeasureTests: XCTestCase {
    private typealias Verdict = DescribeCheck.Verdict
    func testRulesAgainstTheModelSets1To3() async throws { try await measure(1...3) }
    func testRulesAgainstTheModelSets4To6() async throws { try await measure(4...6) }
    func testRulesAgainstTheModelSets7To9() async throws { try await measure(7...9) }
    /// "en" for a sentence in English, else its language, as the planner tells it.
    private func tongue(_ s: String) -> String { PlanReader.english(s) == s ? "English" : "other languages" }

    private func measure(_ sets: ClosedRange<Int>) async throws {
        executionTimeAllowance = 2_400
        let all = DescribeCheck.sentences
        XCTAssertEqual(all.count, 360); let some = all.filter { sets.contains(Int($0[0]) ?? 0) }; var byTongue: [String: Int] = [:], tongues: [String: Int] = [:]; var why: [String: Int] = [:], right: [String: [String: Int]] = [:], asks = 0, times: [Double] = [], none = 0, refused = 0
        func note(_ who: String, _ set: String, _ v: Verdict, _ s: String) {
            switch v { case .right: right[who, default: [:]][set, default: 0] += 1; byTongue["\(who), \(tongue(s))", default: 0] += 1; case .wrong(let w): print("AUDIT| MEASURE \(who) \(set) wrong: \(s) → \(w)"); case .asks: print("AUDIT| MEASURE \(who) \(set) asks: \(s)") }
        }
        // On the Mac mini the simulator's model never answers; the Mac's own does, through a folder (.github/tools/answerer.swift), with the app's instructions and form.
        let box = ProcessInfo.processInfo.environment["MODEL_BOX"].map { URL(fileURLWithPath: $0) }; var asked = sets.lowerBound * 1_000, inside: [Double] = []
        if let box {
            func leave(_ s: String, _ n: String) throws { try s.write(to: box.appendingPathComponent(n), atomically: true, encoding: .utf8) }
            try leave(PlanModel.instructions, "instructions"); try leave(PlanModel.ids.joined(separator: "\n"), "ids"); try leave(PlanModel.starts.joined(separator: "\n"), "starts"); try leave("", "ready")
            PlanModel.standIn = (phone: { ask in
                let n = asked; asked += 1; try? leave(ask, "q-\(n)"); try? leave("\(n)", "next"); let a = box.appendingPathComponent("a-\(n)")
                while !Task.isCancelled {
                    if let d = try? Data(contentsOf: a), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                        inside.append(o["seconds"] as? Double ?? 0); PlanModel.lastProblem = o["problem"] as? String; print("AUDIT| FORM \(n) \(String(data: d, encoding: .utf8) ?? "")"); guard let st = o["steps"] as? [[String]] else { return nil }
                        return .init(start: o["start"] as? String ?? "", steps: st.map { .init(step: $0[0], value: $0[1]) }, missing: o["missing"] as? [String] ?? [], ending: o["ending"] as? String ?? "none")
                    }
                    try? await Task.sleep(nanoseconds: 5_000_000)
                }
                return nil
            }, cloud: nil)
        }
        defer { PlanModel.standIn = nil }
        let model = box != nil || AIEngine.isAvailable; print("AUDIT| MEASURE Apple's model on this Mac: \(model ? "ready" : "not there, so only the rules are scored")"); PlanModel.seconds = (30, 0); defer { PlanModel.seconds = (6, 8) }
        for r in some {
            tongues[tongue(r[1]), default: 0] += 1; let set = r[0], ask = r[1], key = r[2], rules = Describe.read(ask); note("rules", set, DescribeCheck.judge(rules, key), ask)
            guard model, !(none >= 15 && none == times.count) else { continue }
            Deadline.Pause.shared.clear(); let t = Date(), m = await PlanModel.plan(ask, by: .phone); times.append(Date().timeIntervalSince(t))
            if m == nil { none += 1; why[String((PlanModel.lastProblem ?? "in time, but the steps didn't fit").prefix(400)), default: 0] += 1 }
            let faults = m.map { PlanKeep.faults(ask, $0) } ?? ["no answer"]; if !faults.isEmpty { refused += 1; print("AUDIT| MEASURE check stops it: \(ask) → \(m.map { Describe.lines($0.chain).map(\.text).joined(separator: ", ") } ?? "nothing"): \(faults)") }
            if let m, faults.isEmpty { note("model", set, DescribeCheck.judge(.plan(m), key), ask) } else { note("model", set, .wrong("stopped"), ask) }
            let shown: Describe.Said
            switch PlanModel.choose(ask, rules, m) { case .settled(let x), .open(let x): shown = x; case .between(let a, let b): shown = .ask(.init(question: "", first: ("", ""), second: ("", ""), plans: (a, b))); asks += 1 }
            note("together", set, DescribeCheck.judge(shown, key), ask)
        }
        for (w, n) in why.sorted(by: { $0.value > $1.value }).prefix(8) { print("AUDIT| MEASURE no answer \(n) times: \(w.replacingOccurrences(of: "\n", with: " "))") }
        for who in ["rules", "model", "together"] { let r = right[who] ?? [:]; print("AUDIT| MEASURE \(who): \(r.values.reduce(0, +)) of \(some.count) right; by set \(sets.map { "\($0): \(r[String($0)] ?? 0)" }.joined(separator: ", "))") }
        print("AUDIT| MEASURE sentences: \(tongues.sorted { $0.key < $1.key }.map { "\($0.key) \($0.value)" }.joined(separator: ", ")); right: \(byTongue.sorted { $0.key < $1.key }.map { "\($0.key) \($0.value)" }.joined(separator: "; "))")
        if box != nil { times = inside }      // the model's own time, without the folder
        if model, !times.isEmpty { let t = times.sorted(); print("AUDIT| MEASURE time per answer: half within \(String(format: "%.1f", t[t.count / 2])) s, nine in ten within \(String(format: "%.1f", t[t.count * 9 / 10])) s, longest \(String(format: "%.1f", t.last ?? 0)) s, \(t.filter { $0 > 6 }.count) over 6 s; no answer \(none), stopped by the checks \(refused), asked about \(asks)") }
    }

    /// The page that measures on a phone is for TestFlight only: a store install never has it.
    func testTheCheckIsOnlyInTestBuilds() {
        XCTAssertFalse(AppEnv.isTest(receipt: "receipt", debug: false)); XCTAssertFalse(AppEnv.isTest(receipt: nil, debug: false)); XCTAssertTrue(AppEnv.isTest(receipt: "sandboxReceipt", debug: false))
        XCTAssertFalse(DescribeCheck.shown(test: false)); XCTAssertTrue(DescribeCheck.shown(test: true)); XCTAssertEqual(DescribeCheck.sentences.count, 360)
        // Made-up sentences only: no address, number or name of anybody.
        for r in DescribeCheck.sentences { XCTAssertFalse(r[1].contains("@"), r[1]); XCTAssertNil(r[1].range(of: #"\d{7,}"#, options: .regularExpression), r[1]) }
        let t = DescribeCheck.table([.init(who: "Rules", right: 300, of: 360, english: 280, seconds: 0), .init(who: "Cloud", right: 0, of: 0, english: 0, seconds: 0)]); XCTAssertTrue(t.contains("Rules: 300 of 360")); XCTAssertTrue(t.contains("Cloud: not there"))
    }
}
