import XCTest

/// Back never throws work away: the boxes drawn in Redact, and a job still going or just finished, are there when the tool is opened again.
final class KeptWorkUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func open(_ tool: String) -> XCUIApplication {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", tool, "-uitest", "-sample"]; app.launch(); return app
    }
    private func leaveAndComeBack(_ app: XCUIApplication, _ tool: String, wait secs: UInt32 = 1) {
        app.buttons["page-back"].firstMatch.tap()
        XCTAssertTrue(app.textFields["describe-field"].firstMatch.waitForExistence(timeout: 10) || app.textViews["describe-field"].firstMatch.exists, "Home didn't come back")
        sleep(secs)
        // Through the phone, as a widget does: app.open() starts Tenzy afresh, and this is about closing a page and not the app.
        XCUIDevice.shared.system.open(URL(string: "tenzy://tool/\(tool)")!)
        let ask = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Open"]; if ask.waitForExistence(timeout: 3) { ask.tap() }
    }

    func testRedactBoxesAreStillThereAfterBack() {
        let app = open("pdfredact")
        let page = app.descendants(matching: .any)["redact-page"].firstMatch; XCTAssertTrue(page.waitForExistence(timeout: 20))
        page.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.3)).press(forDuration: 0.15, thenDragTo: page.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.4)))
        XCTAssertTrue(app.staticTexts["1 region"].waitForExistence(timeout: 5), "no box was drawn")
        leaveAndComeBack(app, "pdfredact")
        XCTAssertTrue(app.staticTexts["1 region"].waitForExistence(timeout: 10), "the box drawn before Back is gone")
        let over = app.buttons["kept-start-over"]; XCTAssertTrue(over.waitForExistence(timeout: 5), "nothing says this is earlier work"); over.tap()
        XCTAssertFalse(app.staticTexts["1 region"].waitForExistence(timeout: 2), "Start over kept the box")
    }
    func testAPDFTurnedIntoPhotosIsThereAfterBack() {
        let app = open("pdfconvert")
        let go = app.buttons["convert-run"].firstMatch; XCTAssertTrue(go.waitForExistence(timeout: 20))
        for _ in 0..<5 where !go.isHittable { app.swipeUp() }
        go.tap()
        leaveAndComeBack(app, "pdfconvert", wait: 4)
        XCTAssertTrue(app.descendants(matching: .any)["convert-result"].firstMatch.waitForExistence(timeout: 30), "the result is gone after Back")
    }
    func testAPhotoFixedIsThereAfterBack() {
        let app = open("studio")
        let go = app.buttons["studio-job-2"].firstMatch; XCTAssertTrue(go.waitForExistence(timeout: 20))
        for _ in 0..<5 where !go.isHittable { app.swipeUp() }
        go.tap()
        leaveAndComeBack(app, "studio", wait: 6)
        XCTAssertTrue(app.descendants(matching: .any)["studio-result"].firstMatch.waitForExistence(timeout: 30), "the finished photo is gone after Back")
    }
    /// A finder that never answers: the page says so, offers another try and hiding by hand, and never calls the photo clean.
    func testAPhotoThatCouldntBeCheckedIsNeverCalledClean() {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "scrub", "-uitest", "-sample", "-silentfinder"]; app.launch()
        XCTAssertTrue(app.descendants(matching: .any)["scrub-missed"].firstMatch.waitForExistence(timeout: 30), "nothing says it couldn't look")
        XCTAssertTrue(app.buttons["scrub-look-again"].exists)
        let run = app.buttons["scrub-run"].firstMatch; XCTAssertTrue(run.exists); XCTAssertFalse(run.isEnabled, "a copy can be made without a look or a mark")
        let page = app.descendants(matching: .any)["scrub-page"].firstMatch
        // Scrolled by the cards above it: a finger on the photo draws.
        for _ in 0..<5 where page.frame.maxY > app.frame.maxY - 150 {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.32)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12))); usleep(500_000)
        }
        page.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.3)).press(forDuration: 0.15, thenDragTo: page.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.5)))
        XCTAssertTrue(run.waitForExistence(timeout: 3) && run.isEnabled); XCTAssertEqual(run.label, "Cover what I marked"); run.tap()
        XCTAssertTrue(app.descendants(matching: .any)["scrub-by-hand"].firstMatch.waitForExistence(timeout: 20), "the copy doesn't say what wasn't checked")
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'clean copy ready'")).firstMatch.exists)
    }
}
