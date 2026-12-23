import XCTest

/// Four receipt photos through each way into Tenzy, tapped through as a person would: "Read 4 receipts" is the first thing offered, all
/// four are on cards, and they go into the expense sheet or out as Excel.
final class ManyReceiptsUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }

    private func open(_ via: String) -> XCUIApplication {
        let b = Bundle(for: ManyReceiptsUITests.self)
        let paths = ["harbour-cafe.jpg", "pine-hardware.png", "lakeside-books.webp", "corner-market.webp"].compactMap { n -> String? in
            let p = n as NSString
            return (b.url(forResource: p.deletingPathExtension, withExtension: p.pathExtension) ?? b.url(forResource: p.deletingPathExtension, withExtension: p.pathExtension, subdirectory: "Fixtures"))?.path
        }
        XCTAssertEqual(paths.count, 4)
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-landfile", paths.joined(separator: "|"), "-via", via]
        app.launch()
        return app
    }
    private func readFour(_ via: String) -> XCUIApplication {
        let app = open(via)
        let row = app.buttons["receipts-read"]
        XCTAssertTrue(row.waitForExistence(timeout: 60), "\(via): receipts weren't offered")
        let four = expectation(for: NSPredicate(format: "label CONTAINS 'Read 4 receipts'"), evaluatedWith: row); wait(for: [four], timeout: 90)
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "receipts offered \(via)"; shot.lifetime = .keepAlways; add(shot)
        // Nothing else stands above it but the file card and Open's own row below.
        XCTAssertLessThan(row.frame.minY, app.buttons["file-open"].firstMatch.frame.minY + 1, "\(via): something came before the receipts")
        row.tap()
        XCTAssertTrue(app.buttons["receipts-add"].waitForExistence(timeout: 20), via)
        XCTAssertTrue(app.buttons["receipts-add"].label.contains("4"), app.buttons["receipts-add"].label)
        XCTAssertTrue(app.buttons["receipts-excel"].label.contains("4"))
        return app
    }
    func testOpenIn() {
        let app = readFour("openin")
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "receipts list"; shot.lifetime = .keepAlways; add(shot)
        for _ in 0..<8 where !app.buttons["receipts-add"].isHittable { app.swipeUp() }
        app.buttons["receipts-add"].tap()
        let done = app.descendants(matching: .any)["receipts-done"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 10)); XCTAssertTrue(done.label.contains("4"), done.label)
        app.buttons["receipts-open-sheet"].tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Expenses'")).firstMatch.waitForExistence(timeout: 10))
    }
    func testShareSheet() {
        let app = readFour("share")
        for _ in 0..<8 where !app.buttons["receipts-excel"].isHittable { app.swipeUp() }
        app.buttons["receipts-excel"].tap()
        XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 10), "the Share sheet didn't come up with the Excel file")
    }
    func testDrop() { _ = readFour("drop") }
    func testAlert() { _ = readFour("alert") }
}
