import XCTest
@testable import HandyTools

/// ask-cases.tsv (made by .github/ask-lab/intents.py, the same file as Android's AskTest): 1243 realistic requests in nine languages, terse / polite /
/// rambling / spoken / typos / saved tools' names, 30% held out. Right = the first answer is a wanted tool, the steps lined up hold a wanted step,
/// or the saved tool named. Search and Describe must name the same first tool. Numbers print as ASK| lines.
@MainActor final class AskTests: XCTestCase {
    struct Case { let style: String, lang: String, held: Bool, ask: String, want: String }
    private lazy var all: [Case] = {
        guard let u = Bundle(for: Self.self).url(forResource: "ask-cases", withExtension: "tsv"), let t = try? String(contentsOf: u, encoding: .utf8) else { XCTFail("ask-cases.tsv not in the tests"); return [] }
        return t.split(separator: "\n").map { $0.split(separator: "\t", omittingEmptySubsequences: false).map(String.init) }.filter { $0.count >= 5 }
            .map { Case(style: $0[0], lang: $0[1], held: $0[2] == "held", ask: $0[3], want: $0[4]) }
    }()
    private lazy var custom: [Chain] = all.filter { $0.style == "custom" }.enumerated().map { i, c in Chain(id: "mine-\(i)", name: String(c.want.dropFirst()), steps: [ChainStep(block: .readText)]) }
    private func chain(_ s: Describe.Said) -> Chain? {
        switch s {
        case .plan(let p): return p.chain
        case .ask: return nil
        case .own(_, _, _, let steps): return steps?.chain
        case .none(_, _, let maybe): return maybe?.chain
        }
    }
    private func miss(_ c: Case) -> (String?, String) {
        let a = Ask.understand(c.ask, flows: custom)
        let got = chain(a.said)?.steps.map(\.block.rawValue) ?? []
        let what = "\(a.best.map { "\($0.kind):\($0.id)" } ?? "-") steps=\(got) others=\(a.others.map(\.id))"
        if c.want.hasPrefix("@") { let id = custom.first { $0.name == String(c.want.dropFirst()) }?.id; return (a.best?.id == id ? nil : "custom tool not first", what) }
        let w = c.want.split(separator: "|").map(String.init)
        let tools = Set(w.filter { !$0.hasPrefix("+") }), steps = Set(w.filter { $0.hasPrefix("+") }.map { String($0.dropFirst()) })
        guard let best = a.best else { return ("no answer", what) }
        let ok: Bool
        switch best.kind {
        case .steps: ok = !steps.isDisjoint(with: got) || a.topTool.map { tools.contains($0) } == true
        case .tool: ok = tools.contains(best.id)
        case .flow: ok = false
        }
        if ok { return (nil, what) }
        return (best.kind == .steps ? "wrong steps" : best.kind == .flow ? "saved tool not asked for" : tools.isEmpty ? "tool, steps wanted" : "wrong tool", what)
    }

    func testRightToolOrSteps() {
        var by: [String: (Int, Int)] = [:], kinds: [String: Int] = [:], lines: [String] = []
        for c in all {
            let (m, what) = miss(c)
            for k in ["all", "split:" + (c.held ? "held" : "open"), "style:" + c.style, "lang:" + c.lang] { var v = by[k] ?? (0, 0); v.1 += 1; if m == nil { v.0 += 1 }; by[k] = v }
            if let m { kinds[m, default: 0] += 1; lines.append("miss [\(m)] [\(c.style)/\(c.lang)\(c.held ? "/held" : "")] \(c.ask) -> \(what), wanted \(c.want)") }
        }
        for (k, v) in by.sorted(by: { $0.key < $1.key }) { print("ASK| \(k): \(v.0)/\(v.1) = \(String(format: "%.1f", Double(v.0) * 100 / Double(v.1)))%") }
        for (k, n) in kinds.sorted(by: { $0.key < $1.key }) { print("ASK| misses of kind '\(k)': \(n)") }
        lines.prefix(300).forEach { print("ASK| \($0)") }
        let a = by["all"] ?? (0, 1)
        XCTAssertGreaterThanOrEqual(Double(a.0) / Double(a.1), 0.95, "all \(a.0)/\(a.1)")
    }

    func testSearchAndDescribeAgree() {
        var differ: [String] = [], n = 0
        for c in all where c.style != "custom" && MeaningSearch.core(PlanReader.english(c.ask)).count >= 2 {
            // The tool the Describe page puts first: its own tool, or the first of the closest ones.
            let shown = Ask.understand(c.ask).shown
            var first: String?
            switch shown { case .own(let id, _, _, _): first = id; case .none(_, let near, _): first = near.first; default: first = nil }
            guard let t = first else { continue }
            n += 1
            let s = searchTools(c.ask).first?.id
            if s != t { differ.append("\(c.ask): search \(s ?? "-"), describe \(t)") }
        }
        print("ASK| agree: \(n - differ.count)/\(n)")
        differ.prefix(100).forEach { print("ASK| differ: \($0)") }
        XCTAssertEqual(differ, [])
    }

    /// Manan's own words (25 Dec; 1.2.71 listed "Watermark my ID" and "Hear the words in a photo"): a receipts-to-expense-sheet runner first, and only
    /// receipt / expense / table jobs in Build your own's list.
    func testReceiptsFromTheLastDayIntoMyExcelSheet() {
        let ask = "Build me an app that can scan my receipts in the last 24 hours, identify the expense and put them in my Excel sheet"
        let flows = ChainTemplates.listed
        let a = Ask.understand(ask, flows: flows)
        XCTAssertTrue(["receipt-run", "receipt-to-row"].contains(a.best?.id ?? ""), "first: \(String(describing: a.best))")
        let list = BuilderView.meaningHits(ask, flows: flows).map(\.id)
        print("ASK| manan: \(list)")
        XCTAssertTrue(["receipt-run", "receipt-to-row"].contains(list.first ?? ""), "list \(list)")
        let ok = ["receipt", "expense", "datagrab", "table", "sheet", "warranty"]
        XCTAssertTrue(list.allSatisfy { id in ok.contains { id.contains($0) } }, "list \(list)")
    }

    /// The phone's model only reorders the few tools found, never adds one, and the rules' own tool stays first.
    func testTheModelOnlyReorders() async {
        Ask.standIn = { _, names in names.count > 1 ? 1 : nil }
        defer { Ask.standIn = nil }
        let r = await Ask.judge("x", ["video", "studio", "scan"])
        XCTAssertEqual(r, ["studio", "video", "scan"])
        Ask.standIn = { _, _ in 7 }
        let same = await Ask.judge("x", ["video", "studio"])
        XCTAssertEqual(same, ["video", "studio"])
        Ask.standIn = { _, _ in 1 }
        if case .own(let id, _, let near, _) = await Ask.judged("x", .own("video", not: [], near: ["studio", "scan"], steps: nil)) {
            XCTAssertEqual(id, "video"); XCTAssertEqual(near, ["scan", "studio"])
        } else { XCTFail("not a tool") }
    }

    func testTellDeveloperMail() {
        let u = Ask.tellDeveloper("You asked: order a pizza", missing: ["order food"], version: "1.2.72")
        XCTAssertEqual(u?.scheme, "mailto")
        XCTAssertTrue(u?.absoluteString.contains("order%20food") ?? false)
    }
}
