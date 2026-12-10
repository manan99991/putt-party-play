import XCTest
@testable import HandyTools

/// The model chooses the kind of paper; the rules still write that kind's summary from the text (10 Dec).
final class PaperAITests: XCTestCase {
    private func lines(_ texts: [String]) -> [DocEngine.OCRLine] {
        texts.enumerated().map { i, t in
            DocEngine.OCRLine(text: t, box: CGRect(x: 0.05, y: 0.03 + Double(i) * 0.04, width: min(0.9, 0.04 * Double(t.count) + 0.1), height: 0.03))
        }
    }

    func testReadsTheModelsAnswer() {
        XCTAssertEqual(PaperAI.kind(in: "receipt"), .receipt)
        XCTAssertEqual(PaperAI.kind(in: "It's a menu."), .menu)
        XCTAssertEqual(PaperAI.kind(in: "lists"), .lists)
        XCTAssertEqual(PaperAI.kind(in: "A business card"), .card)
        XCTAssertEqual(PaperAI.kind(in: "schedule — a rota"), .schedule)
        XCTAssertNil(PaperAI.kind(in: "I'm not sure"))
    }

    func testTheModelsKindGetsTheRulesSummary() {
        // A farm to-do board the rules called a bill ("From Build-Fix."): as a list it's counted, not "From …".
        let board = lines(["BUILD-FIX", "install road sign", "plant chicks", "seed grain amaranth", "update seed tracking",
                           "screen door", "set up irr. pump", "mow grass mulch", "email CSA", "turn compost", "seed radish"])
        let rules = Paper.classify(board)!
        let picked = PaperAI.pick(rules: rules, model: .lists, lines: board, now: Date())
        XCTAssertEqual(picked.kind, .lists)
        XCTAssertTrue(picked.gist.contains("items") || picked.gist.contains("lines"), picked.gist)
        // "page" says nothing, so the rules' answer stands.
        XCTAssertEqual(PaperAI.pick(rules: rules, model: .page, lines: board, now: Date()).kind, rules.kind)
        // A receipt chosen by the model still gets its total from the text.
        let r = lines(["East Repair Inc.", "1912 Harvest Lane", "RECEIPT", "Front and rear brake cables 100.00", "New set of pedal arms 30.00",
                       "Labor 3hrs 15.00", "Subtotal 145.00", "Sales Tax 6.25% 9.06", "TOTAL $154.06"])
        let asReceipt = Paper.classify(r, as: .receipt)
        XCTAssertEqual(asReceipt?.kind, .receipt)
        XCTAssertTrue(asReceipt?.gist.contains("154.06") == true, asReceipt?.gist ?? "")
    }
}
