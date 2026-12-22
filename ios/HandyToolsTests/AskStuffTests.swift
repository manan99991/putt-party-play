import XCTest
@testable import HandyTools

/// 22 Dec: "Ask your stuff" answers with the person's own items or says nothing matches. It must never answer with something else.
final class AskStuffTests: XCTestCase {
    private typealias Item = AskStuff.Item
    private let cal: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/Chicago")!; c.locale = Locale(identifier: "en_US"); return c }()
    private func day(_ y: Int, _ m: Int, _ d: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: d, hour: 12))! }
    private var now: Date { day(2026, 12, 22) }
    private var all: [Item] { [
        Item(id: "r1", source: .receipt, title: "Home Depot", detail: "Ryobi cordless drill, screws", date: day(2026, 11, 9), amount: "$129.99", more: "HOME DEPOT 18V DRILL KIT TOTAL 129.99"),
        Item(id: "r2", source: .receipt, title: "Blue Bottle Coffee", detail: "Cappuccino", date: day(2026, 11, 20), amount: "$10.00", more: "BLUE BOTTLE COFFEE"),
        Item(id: "r3", source: .receipt, title: "Blue Bottle Coffee", detail: "Croissant", date: day(2026, 12, 21), amount: "$5.25", more: "BLUE BOTTLE COFFEE"),
        Item(id: "r4", source: .receipt, title: "Monoprix", detail: "Vin", date: day(2025, 7, 2), amount: "12,50 \u{20AC}"),
        Item(id: "h1", source: .inventory, title: "Sony camera", detail: "Office \u{B7} SN 88213", date: day(2026, 3, 3), amount: "900"),
        Item(id: "p1", source: .planner, title: "Pay the rent", detail: "Home", date: day(2027, 1, 1)),
        Item(id: "p2", source: .planner, title: "Book the venue", detail: "Work \u{B7} Jo", date: day(2026, 12, 23)),
        Item(id: "i1", source: .invoice, title: "INV-7 Northwind", detail: "Logo design", date: day(2026, 12, 1), amount: "$1,250.00", more: "Northwind unpaid"),
        Item(id: "i2", source: .invoice, title: "INV-6 Fabrikam", detail: "Website", date: day(2026, 10, 1), amount: "$400.00", more: "Fabrikam paid"),
        Item(id: "t1", source: .trip, title: "Home \u{2192} Airport", detail: "Client visit", date: day(2026, 12, 3), amount: "31.4 mi", miles: 31.4),
        Item(id: "t2", source: .trip, title: "Office \u{2192} Northwind", detail: "Meeting", date: day(2026, 12, 9), amount: "12 mi", miles: 12),
        Item(id: "t3", source: .trip, title: "Office \u{2192} Bank", detail: "", date: day(2026, 11, 9), amount: "4 mi", miles: 4),
        Item(id: "m1", source: .medicine, title: "Lisinopril", detail: "1 tablet \u{B7} with food"),
        Item(id: "k1", source: .result, title: "Meeting email", detail: "We agreed to move the launch to March", date: day(2026, 12, 18), more: "We agreed to move the launch to March. Sam will tell the printer."),
    ] }
    private func ask(_ q: String) -> AskStuff.Answer { AskStuff.answer(q, in: all, now: now, cal: cal, language: "en") }

    func testEachQuestionFindsItsOwnItems() {
        let asked: [(String, [String])] = [
            ("What did the drill cost?", ["r1"]), ("drills", ["r1"]), ("When did I buy the camera?", ["h1"]), ("receipts from last month", ["r2", "r1"]),
            ("what did I buy yesterday", ["r3"]), ("Blue Bottle receipts", ["r3", "r2"]), ("unpaid invoices", ["i1"]), ("when is the rent due", ["p1"]), ("what do I have to do tomorrow", ["p2"]),
            ("how many miles did I drive this month", ["t2", "t1"]), ("trips in November", ["t3"]), ("receipts in July 2025", ["r4"]), ("receipts 2025", ["r4"]), ("lisinopril", ["m1"]),
            ("serial number of the Sony camera", ["h1"]), ("when does the launch move", ["k1"]), ("Northwind", ["i1", "t2"]),
        ]
        for (q, want) in asked { XCTAssertEqual(ask(q).items.map(\.id), want, q) }
    }

    func testSaysNothingWhenNothingMatches() {
        for q in ["what did the lawnmower cost", "receipts from last year in Paris for the bicycle", "helicopter", "invoices for Contoso", "what did I buy today", "", "   ", "what is the", "how much"] {
            let a = ask(q)
            XCTAssertTrue(a.items.isEmpty, "\(q): \(a.items.map(\.title))"); XCTAssertNil(a.line, q)
        }
        XCTAssertTrue(AskStuff.answer("drill", in: [], now: now, cal: cal).items.isEmpty)
    }

    func testTheLineSaysOnlyWhatTheItemsSay() throws {
        XCTAssertTrue(try XCTUnwrap(ask("What did the drill cost?").line).contains("$129.99"))
        XCTAssertTrue(try XCTUnwrap(ask("how much did I spend at Blue Bottle").line).contains("$15.25"))
        XCTAssertTrue(try XCTUnwrap(ask("how many miles did I drive this month").line).contains("43.4") )
        XCTAssertTrue(try XCTUnwrap(ask("when is the rent due").line).contains("2027"))
        XCTAssertNil(ask("how much did I spend").line, "Dollars and euros don't add up")
        XCTAssertNil(ask("Blue Bottle receipts").line, "Nobody asked for a sum")
    }

    /// Asked in the person's own language about their own words, accents or not.
    func testOtherLanguagesFindTheirOwnWords() {
        let own = [Item(id: "1", source: .receipt, title: "Ferreter\u{ED}a L\u{F3}pez", detail: "Taladro", date: now, amount: "80 \u{20AC}"), Item(id: "2", source: .planner, title: "\u{5BB6}\u{8CC3}\u{3092}\u{6255}\u{3046}", date: now)]
        XCTAssertEqual(AskStuff.answer("taladro", in: own, now: now, cal: cal).items.map(\.id), ["1"])
        XCTAssertEqual(AskStuff.answer("ferreteria lopez", in: own, now: now, cal: cal).items.map(\.id), ["1"])
        XCTAssertEqual(AskStuff.answer("\u{5BB6}\u{8CC3}", in: own, now: now, cal: cal).items.map(\.id), ["2"])
    }

    /// The questions offered on the page, as each language shows them, have to find what the English ones do.
    @MainActor func testTheOfferedQuestionsWorkInEveryLanguage() {
        let before = Localizer.chosen; defer { Localizer.shared.use(before) }
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
            Localizer.shared.use(code)
            for q in AskStuffView.tries {
                let said = L(q)
                XCTAssertNotEqual(said, q, "\(code): not translated")
                XCTAssertEqual(AskStuff.answer(said, in: all, now: now, cal: cal, language: code).items.map(\.id), ask(q).items.map(\.id), "\(code): \(said) became \(AskStuff.inEnglish(said, code))")
                XCTAssertFalse(ask(q).items.isEmpty, q)
            }
        }
    }

    func testStaysQuickWithALotOfStuff() {
        let many = (0..<5_000).map { Item(id: "\($0)", source: .receipt, title: "Shop \($0)", detail: "Item \($0 % 97), bread, milk", date: now, amount: "$1.00", more: String(repeating: "line of text ", count: 40)) } + all
        let at = Date()
        XCTAssertEqual(AskStuff.answer("drill", in: many, now: now, cal: cal).items.map(\.id), ["r1"])
        XCTAssertLessThan(Date().timeIntervalSince(at), 6)
    }

    /// What's locked stays out: neither the Vault nor the diary is a source.
    func testTheVaultAndTheDiaryAreNotSources() {
        XCTAssertFalse(AskStuff.Source.allCases.contains { ["vault", "daydiary"].contains($0.page) })
    }
}
