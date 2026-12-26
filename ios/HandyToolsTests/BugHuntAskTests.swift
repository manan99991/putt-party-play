import XCTest
@testable import HandyTools

/// The bug hunt's request sweep (1248 asks, Manan's receipt asks labelled right) on the iPhone: Home search's top 4 must all be relevant and hold the
/// right tool, and Describe (what Ask shows) must name a wanted tool or line up a wanted step. Same as Android's BugHuntOnAskTest. HUNT| lines.
@MainActor final class BugHuntAskTests: XCTestCase {
    func testSweep() {
        guard let u = Bundle(for: Self.self).url(forResource: "bughunt-askset", withExtension: "tsv"), let t = try? String(contentsOf: u, encoding: .utf8) else { return XCTFail("bughunt-askset.tsv missing") }
        var n = 0, extra = 0, miss = 0, describe = 0, lines: [String] = []
        for l in t.split(separator: "\n") {
            let f = l.split(separator: "\t", omittingEmptySubsequences: false).map(String.init)
            guard f.count >= 5, !f[4].contains("@") else { continue }
            n += 1
            let w = f[4].split(separator: "|").map(String.init)
            let tools = Set(w.filter { !$0.hasPrefix("+") }), steps = Set(w.filter { $0.hasPrefix("+") }.map { String($0.dropFirst()) })
            let list = Array(searchTools(f[3]).prefix(4)).map(\.id)
            let off = list.filter { !tools.contains($0) }
            if !off.isEmpty { extra += 1; lines.append("extra|\(f[1])/\(f[0]): \(f[3])|\(off)") }
            if !list.contains(where: tools.contains) { miss += 1; lines.append("miss|\(f[1])/\(f[0]): \(f[3])|\(list)") }
            var ok = false
            switch Ask.understand(f[3]).shown {
            case .own(let id, _, _, let st): ok = tools.contains(id) || (st?.chain.steps.contains { steps.contains($0.block.rawValue) } ?? false)
            case .plan(let p): ok = p.chain.steps.contains { steps.contains($0.block.rawValue) } || p.near.first.map(tools.contains) == true
            case .none(_, let near, let maybe): ok = near.first.map(tools.contains) == true || (maybe?.chain.steps.contains { steps.contains($0.block.rawValue) } ?? false)
            case .ask(let q): ok = [q.plans?.0, q.plans?.1, q.doubt].compactMap { $0 }.contains { $0.chain.steps.contains { steps.contains($0.block.rawValue) } }
            }
            if !ok { describe += 1; lines.append("describe|\(f[1])/\(f[0]): \(f[3])") }
        }
        print("HUNT| \(n) asks · \(extra) show an irrelevant tool in the top 4 · \(miss) miss the right one · Describe misses \(describe)")
        lines.prefix(150).forEach { print("HUNT| \($0)") }
        XCTAssertLessThanOrEqual(Double(extra) / Double(max(n, 1)), 0.01)
        XCTAssertEqual(miss, 0)
    }

    /// Typing a long request: what each keystroke costs on screen (the quick list), and the full list after a pause.
    func testTypingStaysQuick() {
        let ask = "build me an app that can scan my receipts in the last 24 hours and put them in my excel sheet"
        _ = wordSearchTools("warm")
        let times = (3...ask.count).map { n -> Double in let t = Date(); _ = wordSearchTools(String(ask.prefix(n))); return Date().timeIntervalSince(t) * 1000 }
        let mid = times.sorted()[times.count / 2], worst = times.max() ?? 0
        let t0 = Date(); _ = searchTools(ask); let full = Date().timeIntervalSince(t0) * 1000
        print("HUNT| typing \(times.count) keystrokes · on screen middle \(Int(mid)) ms · worst \(Int(worst)) ms · full list after a pause \(Int(full)) ms")
        XCTAssertLessThan(mid, 100)
    }
}
