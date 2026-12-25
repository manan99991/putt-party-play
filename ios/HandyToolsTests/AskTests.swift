import XCTest
@testable import HandyTools

/// Realistic requests (terse, polite, rambling, spoken, typos, eight other languages) checked against the one understanding path (Ask):
/// the right tool, or steps that do the job. Search and Describe must name the same tool first. Accuracy is printed (ASK| lines) per style
/// and language. The same list as Android's AskTest.kt.
struct AskCases {
    /// held: never tuned on (the honest number). The list itself is qa/ask/cases.tsv -> AskCasesData.swift (python3 qa/ask/gen.py).
    struct Case { let held: Bool; let style: String; let lang: String; let ask: String; let want: String }
}

@MainActor final class AskTests: XCTestCase {
    private func chain(_ s: Describe.Said) -> Chain? {
        switch s {
        case .plan(let p): return p.chain
        case .ask(let q): return (q.doubt ?? q.plans?.0)?.chain
        case .own(_, _, _, let steps): return steps?.chain
        case .none(_, _, let maybe): return maybe?.chain
        }
    }
    /// Right when the first answer is one of the wanted tools, or the steps lined up hold a wanted step.
    private func right(_ c: AskCases.Case) -> (Bool, String) {
        let a = Ask.understand(c.ask)
        let wants = c.want.split(separator: "|").map(String.init)
        let tools = Set(wants.filter { !$0.hasPrefix("+") }), steps = Set(wants.filter { $0.hasPrefix("+") }.map { String($0.dropFirst()) })
        let got = chain(a.said)?.steps.map(\.block.rawValue) ?? []
        let ok: Bool
        switch a.best?.kind {
        case .steps?: ok = !steps.isDisjoint(with: got) || (a.topTool.map(tools.contains) ?? false)
        case .tool?: ok = tools.contains(a.best!.id) || (!steps.isEmpty && !steps.isDisjoint(with: got) && a.others.contains { $0.kind == .steps })
        default: ok = false
        }
        return (ok, "\(a.best?.id ?? "-") steps=\(got) others=\(a.others.map(\.id))")
    }

    /// What kind of miss: nothing offered, the wrong tool, or steps without the part that was asked for.
    private func missKind(_ c: AskCases.Case) -> String {
        let a = Ask.understand(c.ask)
        switch a.best?.kind { case nil: return "nothing"; case .steps?: return "steps-miss"; case .flow?: return "flow"; default: return "wrong-tool" }
    }

    func testRightToolOrSteps() {
        var by: [String: (Int, Int)] = [:], wrong: [String] = []
        for c in AskCases.all {
            let (ok, got) = right(c)
            let set = c.held ? "held" : "train"
            for k in ["style:" + c.style, "lang:" + c.lang, "all", set, set + "/lang:" + c.lang, set + "/style:" + c.style] {
                var v = by[k] ?? (0, 0); v.1 += 1; if ok { v.0 += 1 }; by[k] = v
            }
            if !ok { let m = missKind(c); var v = by["miss:" + m] ?? (0, 0); v.0 += 1; v.1 += 1; by["miss:" + m] = v; wrong.append("[\(set)/\(c.style)/\(c.lang)/\(m)] \(c.ask) -> \(got), wanted \(c.want)") }
        }
        for (k, v) in by.sorted(by: { $0.key < $1.key }) { print("ASK| \(k): \(v.0)/\(v.1) = \(Int((Double(v.0) / Double(v.1) * 100).rounded()))%") }
        wrong.forEach { print("ASK| wrong: \($0)") }
        // The gate stays where the engine was tuned (the first 110, all train); the held-out number is reported, the 95% bar is the goal.
        let first = AskCases.all.prefix(110), en = first.filter { $0.lang == "en" }
        let enRight = en.filter { right($0).0 }.count, allRight = first.filter { right($0).0 }.count
        XCTAssertGreaterThanOrEqual(Double(enRight) / Double(en.count), 0.85, "English: \(enRight)/\(en.count)")
        XCTAssertGreaterThanOrEqual(Double(allRight) / Double(first.count), 0.75, "All: \(allRight)/\(first.count)")
    }

    /// Search and Describe name the same tool first, for every request where Describe's first answer is a tool.
    func testSearchAndDescribeAgree() {
        var differ: [String] = [], n = 0
        for c in AskCases.all where MeaningSearch.core(PlanReader.english(c.ask)).count >= 2 {
            guard let t = Ask.understand(c.ask).topTool else { continue }
            n += 1
            let s = searchTools(c.ask).first?.id
            if s != t { differ.append("\(c.ask): search \(s ?? "-"), describe \(t)") }
        }
        print("ASK| agree: \(n - differ.count)/\(n)")
        differ.forEach { print("ASK| differ: \($0)") }
        XCTAssertEqual(differ, [])
    }

    func testTellDeveloperMail() {
        let u = Ask.tellDeveloper("You asked: order a pizza", missing: ["order food"], version: "1.2.72")
        XCTAssertEqual(u?.scheme, "mailto")
        XCTAssertTrue(u?.absoluteString.contains("order%20food") ?? false)
    }
}
