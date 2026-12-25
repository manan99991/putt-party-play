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
        let table = app.descendants(matching: .any)["excel-table"].firstMatch
        XCTAssertTrue(table.waitForExistence(timeout: 10), "the Excel file isn't shown before it's sent")
        for w in ["HARBOUR CAFE", "PINE HARDWARE", "LAKESIDE BOOKS", "CORNER MARKET", "66.96"] { XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", w)).firstMatch.exists, "\(w) isn't in the table") }
        app.buttons["excel-share"].tap()
        XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 10), "the Share sheet didn't come up with the Excel file")
    }
    /// The whole journey, a picture of each step, for a person to look at. Only when a folder is given.
    func testPicturesOfTheJourney() throws {
        guard let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] else { throw XCTSkip("only when pictures are wanted") }
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        var n = 0
        let app = open("share")
        func snap(_ name: String) { n += 1; usleep(700_000); try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.8)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent(String(format: "receipts-%02d-%@.jpg", n, name))) }
        let looking = app.descendants(matching: .any)["receipts-looking"].firstMatch
        if looking.waitForExistence(timeout: 30) { snap("looking") }
        let row = app.buttons["receipts-read"]; XCTAssertTrue(row.waitForExistence(timeout: 60)); snap("first-one-seen")
        row.tap(); snap("reading")
        let add = app.buttons["receipts-add"]; XCTAssertTrue(add.waitForExistence(timeout: 60))
        wait(for: [expectation(for: NSPredicate(format: "label CONTAINS '4' AND enabled == true"), evaluatedWith: add)], timeout: 60); snap("list")
        // A row put right by hand.
        let shop = app.textFields.element(boundBy: 0); let was = (shop.value as? String) ?? ""
        shop.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5)).tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 8), "the shop's name can't be typed into")
        shop.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: was.count) + "Harbour Cafe, Pier Road"); snap("correcting")
        app.swipeUp(); snap("list-end")
        for _ in 0..<8 where !app.buttons["receipts-excel"].isHittable { app.swipeUp() }
        snap("buttons"); app.buttons["receipts-excel"].tap(); XCTAssertTrue(app.buttons["excel-share"].waitForExistence(timeout: 10)); snap("excel-table")
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Pier Road'")).firstMatch.exists, "the correction isn't in the Excel table")
        app.buttons["excel-share"].tap(); _ = app.otherElements["ActivityListView"].waitForExistence(timeout: 10); snap("share-sheet")
        let close = app.buttons["Close"].firstMatch; if close.exists { close.tap() } else { app.swipeDown(velocity: .fast) }
        usleep(1_200_000); app.navigationBars.buttons.element(boundBy: 0).tap(); usleep(900_000)
        for _ in 0..<8 where !add.isHittable { app.swipeUp() }
        add.tap(); snap("added"); app.buttons["receipts-open-sheet"].tap(); usleep(900_000); snap("sheet")
    }
    func testDrop() { _ = readFour("drop") }
    func testAlert() { _ = readFour("alert") }
}
