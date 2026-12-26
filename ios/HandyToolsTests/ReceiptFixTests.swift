import XCTest
import UIKit
@testable import HandyTools

/// 26 Dec, owner's screenshot: "Receipt to one expense row" stopped on "items add up to $176.13 but total says $123.06"
/// with the raw camera text under it ("$12.0šł") and no way to fix it or reach the sheet. These hold the reading rules,
/// the two-number choice, the sheet's name, place and row, and the review in place of the dead end.
@MainActor final class ReceiptFixTests: XCTestCase {
    override func tearDown() { RunningList.chosenExpenseSheet = nil; super.tearDown() }

    // MARK: camera junk

    func testJunkAfterAPriceIsTakenOffAndTheCentCompleted() {
        XCTAssertEqual(ReceiptFix.cleanLine("Lorem ipsum  $12.0šł"), "Lorem ipsum  $12.00")
        XCTAssertEqual(ReceiptFix.cleanLine("Taco al pastor  3.5O"), "Taco al pastor  3.50")
        XCTAssertEqual(ReceiptFix.cleanLine("Bagel  3.2S"), "Bagel  3.25")
    }
    func testLinesWithoutAPriceKeepEveryDigit() {
        for l in ["1234 Main St", "12/20/2026 14:05", "Tel 555.123.4567", "1.Soup of the day", "Location : Lorem Ip 123 567", "Receipt #1234567"] {
            XCTAssertEqual(ReceiptFix.cleanLine(l), l, l)
        }
        XCTAssertEqual(ReceiptFix.cleanLine("Apples 2.5kg  4.12"), "Apples 2.5kg  4.12", "a unit after a number is a word, not junk")
    }
    func testItemCodesBarcodesAndTaxFlagsAreNotPartOfTheName() {
        XCTAssertEqual(ReceiptFix.cleanLine("1234  1  Lorem ipsum  $12.00"), "1  Lorem ipsum  $12.00")
        XCTAssertEqual(ReceiptFix.cleanLine("2345  Euod tempor  $3.40"), "Euod tempor  $3.40")
        XCTAssertEqual(ReceiptFix.cleanLine("071234567890 CEREAL  4.29 F"), "CEREAL  4.29")
        XCTAssertEqual(ReceiptFix.cleanLine("MILK 2%  071234567890  3.49"), "MILK 2%  3.49")
        XCTAssertEqual(ReceiptFix.cleanLine("SKU-48213 Cat food  1.75"), "Cat food  1.75")
        XCTAssertEqual(ReceiptFix.cleanLine("2 Wood screws  4.50"), "2 Wood screws  4.50", "a quantity stays")
    }

    // MARK: quantity × price

    func testAtPrices() {
        XCTAssertEqual(ReceiptFix.atPrice("2 @ 3.49")?.qty, 2); XCTAssertEqual(ReceiptFix.atPrice("2 @ 3.49")?.unit, 3.49)
        XCTAssertEqual(ReceiptFix.atPrice("3 x Pens blue 1.99  5.97")?.qty, nil, "x before words is not a price")
        XCTAssertEqual(ReceiptFix.atPrice("3 x $1.99")?.unit, 1.99)
        XCTAssertEqual(ReceiptFix.atPrice("  2.31 lb @ 0.59 /lb")?.qty, 2.31)
        XCTAssertNil(ReceiptFix.atPrice("Total 12.00"))
    }
    func testAQuantityLineUnderAnItemSetsItsQuantityAndAmount() {
        let r = DataGrab.receipt("GREEN LEAF MARKET\n12/19/2026\nAVOCADO  5.00\n  4 @ 1.25\nMILK  3.49\nTOTAL  8.49")
        XCTAssertEqual(r.lines.first?.qty, 4); XCTAssertEqual(r.lines.first?.unit, 1.25); XCTAssertEqual(r.lines.count, 2)
        XCTAssertNil(DataGrab.check(r))
    }
    func testOnePricePerLineIsThePriceOfOneWhenOnlyThatAddsUp() {
        let r = DataGrab.receipt("NORTH BAY HARDWARE\n12/18/2026\n2  Wood screws box  4.50\n5  Hinge brass  5.60\n1  Paint roller  7.25\nSubtotal  44.25\nTax 8%  3.54\nTOTAL  47.79")
        XCTAssertEqual(r.lines.map(\.amount), [9.00, 28.00, 7.25]); XCTAssertNil(DataGrab.check(r)); XCTAssertNil(ReceiptFix.mismatch(r))
        // Already agreeing as printed: nothing is multiplied.
        let as_is = DataGrab.receipt("SHOP\n2  Screws  9.00\n1  Roller  7.25\nTOTAL  16.25")
        XCTAssertEqual(as_is.lines.map(\.amount), [9.00, 7.25])
    }

    // MARK: the owner's receipt

    func testTheOwnersReceiptIsHeldForALookWithBothNumbers() async {
        let text = "Order\nReceipt #1234567\nLorem Ipsum Shop Name\n12/20/2026 00:00:00\nAddress\nClient  : Lorem Ipsum\nITEM QTY  DESCRIPTION  COST\n1234  1  Lorem ipsum  $12.0šł\n2345  Euod tempor  $3.40\n3456  5  Duis aute irure  $5.60\n5678  7  Ut enim ad  $2.95\n6789  Nacididuntei  $13.65\nTOTAL  $123.06"
        let r = DataGrab.receipt(text)
        XCTAssertEqual(r.total ?? 0, 123.06, accuracy: 0.001)
        XCTAssertEqual(r.lines.first?.name, "Lorem ipsum", "no item code in the name, no junk")
        XCTAssertEqual(r.lines.first?.amount ?? 0, 12.00, accuracy: 0.001)
        let m = ReceiptFix.mismatch(r)
        XCTAssertNotNil(m); XCTAssertEqual(m?.printed ?? 0, 123.06, accuracy: 0.001)
        guard case .failure(.review(let key)) = await ChainRunner.apply(ChainStep(block: .expenseRow, settings: [:]), to: .text(text)) else { return XCTFail("not held for a look") }
        XCTAssertEqual(DataGrab.recalled(key)?.total ?? 0, 123.06, accuracy: 0.001)
        XCTAssertFalse(ChainRunView.words(.review(key)).contains("Read receipts"), "no sending the person somewhere else")
        XCTAssertTrue(ChainRunView.words(.review(key)).contains("Add to sheet"))
    }
    func testMismatchSaysWhenTheSubtotalBacksThePrintedTotal() {
        let r = DataGrab.receipt("HARBOR CAFE\n12/16/2026\nLatte  4.75\nBagel  3.25\nSoup of day  9.50\nSubtotal  12.00\nTax  0.96\nTotal  12.96")
        let m = ReceiptFix.mismatch(r)
        XCTAssertEqual(m?.subtotalBacksPrinted, true); XCTAssertEqual(m?.fromLines ?? 0, 18.46, accuracy: 0.001)
        XCTAssertNil(ReceiptFix.mismatch(DataGrab.receipt("PRAIRIE DINER\nPancakes  9.00\nCoffee  3.00\nSubtotal  12.00\nTax  0.96\nTip  2.00\nTotal  14.96")))
    }

    // MARK: the sheet

    func testThePlaceIsSaidTheWayFilesShowsIt() {
        XCTAssertEqual(ExpenseSheet.place(folderPath: nil, name: "Expenses.xlsx"), "Tenzy › My sheets › Expenses.xlsx")
        XCTAssertEqual(ExpenseSheet.place(folderPath: "/private/var/mobile/Library/Mobile Documents/com~apple~CloudDocs/Tenzy", name: "Expenses.xlsx"), "Files › iCloud Drive › Tenzy › Expenses.xlsx")
        XCTAssertEqual(ExpenseSheet.place(folderPath: "/private/var/mobile/Containers/Shared/AppGroup/X/File Provider Storage/Tenzy", name: "Expenses.xlsx"), "Files › On My iPhone › Tenzy › Expenses.xlsx")
        XCTAssertEqual(ExpenseSheet.shownName("Expenses.csv"), "Expenses.xlsx")
        XCTAssertEqual(ExpenseSheet.freshName("Expenses", taken: []), "Expenses.csv")
        XCTAssertEqual(ExpenseSheet.freshName("Expenses", taken: ["Expenses.csv"]), "Expenses (2).csv")
    }
    func testAddingSaysTheRowAndNeverAddsTheSameReceiptTwice() {
        let file = "Expenses test \(UUID().uuidString.prefix(6)).csv"
        defer { RunningList.delete(file) }
        ExpenseSheet.choose(file)
        XCTAssertEqual(ExpenseSheet.file, file, "every receipt helper now fills the picked sheet")
        XCTAssertEqual(RunningList.target(pattern: RunningList.defaultName), file)
        XCTAssertEqual(RunningList.target(pattern: "Mileage {month}"), ChainName.file(pattern: "Mileage {month}", tool: "List", day: Date(), ext: "csv"), "other sheets keep their own")
        var r = DataGrab.receipt("PRAIRIE DINER\n12/15/2026\nPancakes  9.00\nCoffee  3.00\nSubtotal  12.00\nTax  0.96\nTip  2.00\nTotal  14.96")
        XCTAssertEqual(ExpenseSheet.add(r, category: "Meals", to: file), .row(2))
        XCTAssertEqual(ExpenseSheet.add(r, category: "Meals", to: file), .already, "same shop, day and total")
        r.total = 20.00
        XCTAssertEqual(ExpenseSheet.add(r, category: "Meals", to: file), .row(3))
        let rows = RunningList.table(file)
        XCTAssertEqual(rows.first, RunningList.fields(SmartReceipts.header))
        XCTAssertEqual(rows[1][1], "PRAIRIE DINER"); XCTAssertEqual(rows[1][2], "14.96"); XCTAssertEqual(rows[1][6], "Meals")
        let preview = ExpenseSheet.row(r, category: "Meals", header: SmartReceipts.header)
        XCTAssertEqual(preview[2], "20.00", "the preview is the row that is written")
        XCTAssertNotNil(ExpenseSheet.excelFile(file), "Open in Excel / Numbers always has a file")
    }

    // MARK: our own receipt photos

    private struct Answer: Decodable { let file: String; let shop: String; let total: Double; let held: Bool }
    /// 16 receipts made for this (codes, quantities, @-lines, barcodes, junk, mismatches), read by the phone's own reader.
    /// A total is right and ready, or held for a look; it's never put in the sheet wrong without a word.
    func testOurReceiptPhotos() throws {
        let b = Bundle(for: Self.self)
        let all = try JSONDecoder().decode([Answer].self, from: Data(contentsOf: XCTUnwrap(b.url(forResource: "expense-receipts", withExtension: "json"))))
        XCTAssertGreaterThanOrEqual(all.count, 15)
        var wrong: [String] = []
        for a in all {
            let name = (a.file as NSString).deletingPathExtension
            let img = try XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(b.url(forResource: name, withExtension: "jpg")).path))
            let text = PaperSplit.read(img, of: .receipt).first?.text ?? ""
            let r = DataGrab.receipt(text), held = DataGrab.entryProblems(r).block != nil
            print("EXPENSE| \(name): \(r.merchant) | \(r.total ?? -1) of \(a.total) | \(held ? "held" : "ready") | lines \(r.lines.map { "\($0.qty.map { "\($0)x" } ?? "")\($0.name)=\($0.amount)" }) | \(text.replacingOccurrences(of: "\n", with: " / "))")
            let right = abs((r.total ?? 0) - a.total) < 0.005
            if !right, !held { wrong.append("\(name): \(r.total ?? 0) would be saved for \(a.total)") }
            if a.held, !held { wrong.append("\(name): should be held for a look") }
            if !a.held, !right || held { wrong.append("\(name): should be ready at \(a.total), got \(r.total ?? 0) \(held ? "held: \(DataGrab.entryProblems(r).block ?? "")" : "")") }
            if a.held, held, r.lines.isEmpty == false, ReceiptFix.mismatch(r) == nil, !r.added, !r.doubt { wrong.append("\(name): held but without the two numbers to pick") }
        }
        XCTAssertEqual(wrong, [])
    }
}
