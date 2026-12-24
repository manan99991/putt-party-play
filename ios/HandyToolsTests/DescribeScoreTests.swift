import XCTest
@testable import HandyTools

/// Everyday requests nobody wrote a rule for, in seven sets (Fixtures/describe-sentences.txt, by the Android check's tester), through the same doors
/// the box on Home uses. This prints what a person would get; whether it's right is judged by reading it.
@MainActor final class DescribeScoreTests: XCTestCase {
    func testWhatEachSentenceGets() async throws {
        try await score("describe-sentences", 280)
    }
    func testWhatSetsEightAndNineGet() async throws { try await score("describe-sentences-8-9", 80) }
    private func score(_ file: String, _ count: Int) async throws {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: file, withExtension: "txt")), all = try String(contentsOf: u, encoding: .utf8).split(separator: "\n")
        XCTAssertEqual(all.count, count)
        for (n, l) in all.enumerated() {
            let p = l.split(separator: "\t", maxSplits: 1).map(String.init), ask = p[1]
            let tool = PlanCheck.builtIn(ask), plan = await ChainPlanner.plan(ask)
            var got: [String] = []
            if let t = tool { got.append("offers @\(t.id) \(t.name)\(t.offerBuild ? " (can build too)" : "")\(t.cannot.map { " SAYS \($0)" } ?? "")") }
            if let c = plan?.chain {
                let steps = c.steps.map { s in s.block.rawValue + (s.settings.filter { !$0.value.isEmpty }.isEmpty ? "" : "(" + s.settings.filter { !$0.value.isEmpty }.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: ",") + ")") + (s.each == true ? " each" : "") + (s.only != nil ? " if" : "") }
                let one = [c.combine == true ? "ONE-PDF" : nil, c.collage == true ? "COLLAGE" : nil, c.gif == true ? "GIF" : nil, c.versus == true ? "VERSUS" : nil, c.flipbook == true ? "FLIPBOOK" : nil].compactMap { $0 }
                got.append("builds \((steps + one).joined(separator: "+"))\(c.finish.map { " then \($0.kind.rawValue)" } ?? "")\(c.schedule != nil ? " scheduled" : "") named “\(c.name)”\(plan?.guessed == true ? " GUESS" : "")")
                let r = PlanCheck.report(ask, c), gaps = r.gaps + (plan?.cannotDo ?? []); if !gaps.isEmpty { got.append("CAN'T: " + gaps.joined(separator: "; ")) }
            } else if tool == nil { got.append("nothing; says: \(PlanCheck.cantBuild(ask) ?? "general words")") }
            print("AUDIT| describe \(p[0]).\(n + 1) \(ask) → \(got.joined(separator: " | "))")
        }
    }
}
