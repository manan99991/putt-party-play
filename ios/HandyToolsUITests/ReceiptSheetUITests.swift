import XCTest

/// 26 Dec, owner: "how do the expenses get sent to the excel sheet?" A receipt whose numbers disagree is fixed and added on the
/// spot (never a dead end), the row is seen before it's saved, the sheet's name, place and row are said, and Excel/Numbers opens it.
final class ReceiptSheetUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }

    private func path(_ name: String) -> String {
        let b = Bundle(for: ReceiptSheetUITests.self)
        return (b.url(forResource: name, withExtension: "jpg") ?? b.url(forResource: name, withExtension: "jpg", subdirectory: "Fixtures"))!.path
    }
    private func launch(_ route: String, _ file: String, extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", route, "-uitest", "-sample", "-samplefile", path(file)] + extra
        app.launch()
        return app
    }
    private func snap(_ app: XCUIApplication, _ name: String) {
        let a = XCTAttachment(screenshot: app.screenshot()); a.name = name; a.lifetime = .keepAlways; add(a)
        if let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] {
            try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            try? app.screenshot().image.jpegData(compressionQuality: 0.8)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent("receipt-sheet-\(name).jpg"))
        }
    }
    private func any(_ app: XCUIApplication, _ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }
    private func reach(_ app: XCUIApplication, _ e: XCUIElement) { for _ in 0..<8 where !e.isHittable { app.swipeUp() } }

    /// The owner's receipt: held with both totals, one tap picks the printed one, the row is shown, Add to sheet, "row N".
    func testAHeldReceiptIsFixedAndAddedInPlace() {
        let app = launch("run-receipt-run", "exp_owner_codes")
        let off = any(app, "receipt-mismatch")
        XCTAssertTrue(off.waitForExistence(timeout: 90), "the receipt wasn't shown to fix")
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Read receipts'")).firstMatch.exists, "still sends the person elsewhere")
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'š'")).firstMatch.exists, "raw camera text is shown")
        snap(app, "1-held")
        XCTAssertFalse(app.buttons["receipt-add-expenses"].isEnabled, "added before a total was picked")
        let printed = app.buttons["receipt-use-printed"]; reach(app, printed)
        XCTAssertTrue(printed.label.contains("123.06"), printed.label)
        printed.tap()
        let preview = any(app, "receipt-row-preview"); reach(app, preview)
        XCTAssertTrue(preview.label.contains("123.06"), "the row to be written: \(preview.label)")
        snap(app, "2-picked")
        let add = app.buttons["receipt-add-expenses"]; reach(app, add)
        XCTAssertTrue(add.isEnabled); add.tap()
        let done = any(app, "receipt-added")
        XCTAssertTrue(done.waitForExistence(timeout: 10))
        XCTAssertTrue(done.label.contains(".xlsx") && done.label.contains("row"), done.label)
        XCTAssertTrue(any(app, "receipt-sheet-place").label.contains("›"), "where the sheet is isn't said")
        snap(app, "3-added")
        let excel = app.buttons["receipt-open-excel"]; reach(app, excel)
        XCTAssertTrue(excel.exists); excel.tap()
        XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 15), "Open in Excel / Numbers didn't offer the file")
        snap(app, "4-open-in")
    }

    /// The first receipt ever: pick or make the sheet, then the run goes on and says the row and the place.
    func testTheFirstTimeTheSheetIsMadeAndNamed() {
        let app = launch("run-receipt-run", "exp_diner_tip", extra: ["-askSheet"])
        let make = app.buttons["sheet-make"]
        XCTAssertTrue(make.waitForExistence(timeout: 30), "the first time didn't ask where expenses go")
        snap(app, "5-first-time")
        make.tap()
        let row = any(app, "sheet-added-row")
        XCTAssertTrue(row.waitForExistence(timeout: 90), "no 'Added to …, row N'")
        XCTAssertTrue(row.label.contains("Expenses") && row.label.contains(".xlsx") && row.label.contains("row"), row.label)
        XCTAssertTrue(any(app, "sheet-place").label.contains("Expenses.xlsx"), any(app, "sheet-place").label)
        snap(app, "6-sheet")
    }

    /// The ready-made "Read a receipt into your expenses" ends on the same card: both numbers and Add to sheet.
    func testTheReadyMadeToolHasTheSameCard() {
        let app = launch("run-receipt-to-row", "exp_owner_codes")
        XCTAssertTrue(any(app, "receipt-mismatch").waitForExistence(timeout: 90))
        XCTAssertTrue(app.buttons["receipt-use-lines"].exists && app.buttons["receipt-use-printed"].exists)
        snap(app, "7-ready-made")
    }
}
