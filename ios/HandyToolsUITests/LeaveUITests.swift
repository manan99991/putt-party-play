import XCTest

/// Work nobody saved isn't lost by closing its page, a broken file is named and gets no tools, and Start over really starts over. (24 Dec)
final class LeaveUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func path(_ file: String) throws -> String {
        let b = Bundle(for: Self.self), n = file as NSString
        return try XCTUnwrap(b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension) ?? b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension, subdirectory: "Fixtures")).path
    }
    private func start(_ args: [String]) -> XCUIApplication { let app = XCUIApplication.tenzy(); app.launchArguments = ["-uitest"] + args; app.launch(); return app }
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent(name.replacingOccurrences(of: " ", with: "-") + ".jpg")) }
    }
    private func asks(_ app: XCUIApplication, _ how: String, then: String) {
        let q = app.alerts["Leave without saving?"]; if !q.waitForExistence(timeout: 8) { keep("no question \(how)"); XCTFail("\(how): nothing was asked") }
        keep("asks \(how)"); q.buttons[then].tap(); XCTAssertTrue(q.waitForNonExistence(timeout: 5))
    }
    private func swipeDown(_ app: XCUIApplication) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.115)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.95)), withVelocity: .fast, thenHoldForDuration: 0)
    }

    func testAPhotographedReceiptIsAskedAbout() throws {
        let app = start(["-route", "warranty", "-draftphoto", try path("prairie-diner.png")])
        let save = app.buttons["Save"].firstMatch; XCTAssertTrue(save.waitForExistence(timeout: 90)); sleep(1)
        swipeDown(app); asks(app, "receipt swiped down", then: "Stay"); XCTAssertTrue(save.exists, "it went away anyway")
        app.buttons["Cancel"].firstMatch.tap(); asks(app, "receipt cancelled", then: "Leave"); XCTAssertTrue(save.waitForNonExistence(timeout: 8))
    }
    func testReadReceiptsAreAskedAbout() throws {
        let app = start(["-route", "home", "-landfile", "\(try path("prairie-diner.png"))|\(try path("mesa-tacos.png"))", "-via", "openin"])
        let read = app.buttons["receipts-read"].firstMatch; XCTAssertTrue(read.waitForExistence(timeout: 90)); read.tap()
        let add = app.buttons["receipts-add"].firstMatch; XCTAssertTrue(add.waitForExistence(timeout: 60)); wait(for: [expectation(for: NSPredicate(format: "enabled == true"), evaluatedWith: add)], timeout: 60)
        app.navigationBars.buttons.element(boundBy: 0).tap(); XCTAssertTrue(read.waitForExistence(timeout: 8), "Back lost the receipts"); sleep(1)
        swipeDown(app); asks(app, "receipts swiped down", then: "Stay")
        app.buttons["Close"].firstMatch.tap(); asks(app, "receipts closed", then: "Stay")
        read.tap(); XCTAssertTrue(add.waitForExistence(timeout: 10)); for _ in 0..<6 where !add.isHittable { app.swipeUp() }; add.tap()
        XCTAssertTrue(app.descendants(matching: .any)["receipts-done"].firstMatch.waitForExistence(timeout: 10))
        app.navigationBars.buttons.element(boundBy: 0).tap(); app.buttons["Close"].firstMatch.tap()
        XCTAssertFalse(app.alerts.firstMatch.waitForExistence(timeout: 3), "it asks about receipts that are in the sheet")
    }
    func testAToolWithWorkInItAsks() {
        for tool in ["beatreel", "datagrab", "trailer"] {
            let app = start(["-route", tool, "-sample"]), x = app.buttons["page-back"].firstMatch; XCTAssertTrue(x.waitForExistence(timeout: 30), tool); sleep(8)
            x.tap(); asks(app, tool, then: "Stay"); XCTAssertTrue(x.exists); app.terminate()
        }
    }
    func testABrokenFileIsNamedAndGetsNoTools() throws {
        for (file, id) in [("broken-letter.pdf", "file-damaged"), ("empty-note.pdf", "file-empty")] {
            for via in ["openin", "share"] {
                let app = start(["-route", "home", "-landfile", try path(file), "-via", via])
                XCTAssertTrue(app.descendants(matching: .any)[id].firstMatch.waitForExistence(timeout: 60), "\(file) \(via): nothing says it's broken"); keep("broken \(file) \(via)")
                XCTAssertFalse(app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'job-' OR identifier == 'all-tools' OR identifier == 'file-open'")).firstMatch.exists, "\(file): tools are offered that can't work"); app.terminate()
            }
        }
    }
    func testStartOverReallyStartsOver() {
        let app = start(["-route", "pdfprotect", "-sample"]), run = app.buttons["protect-run"].firstMatch; XCTAssertTrue(run.waitForExistence(timeout: 30))
        let make = app.buttons["protect-make"].firstMatch; for _ in 0..<6 where !make.isHittable { app.swipeUp() }; make.tap(); sleep(1)
        for _ in 0..<6 where !run.isHittable { app.swipeUp() }; XCTAssertTrue(run.isEnabled); run.tap()
        let over = app.buttons["protect-start-over"].firstMatch; XCTAssertTrue(over.waitForExistence(timeout: 40)); for _ in 0..<8 where !over.isHittable { app.swipeUp() }; over.tap()
        XCTAssertTrue(over.waitForNonExistence(timeout: 8)); XCTAssertTrue(app.buttons["Choose a PDF"].firstMatch.waitForExistence(timeout: 10), "the first page isn't back"); keep("protect started over")
        // Nothing of the last one is left: no PDF, no password, nothing to press.
        XCTAssertFalse(run.exists, "the PDF from before is still there"); XCTAssertEqual(app.secureTextFields.count, 0, "the password from before is still there")
    }
}
