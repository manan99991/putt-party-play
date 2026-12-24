import XCTest

/// Every page that holds something can be started over, and really is; and four pages looked at: Data Grabber's receipt, a plan without Pro, a social
/// video that's ready, and screenshots still there after the page was closed. (24 Dec)
final class FinishedPagesUITests: XCTestCase {
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent(name + ".jpg")) }
    }
    private func start(_ route: String, _ more: [String] = ["-sample"]) -> XCUIApplication { let app = XCUIApplication.tenzy(); app.launchArguments = ["-uitest", "-route", route] + more; app.launch(); return app }
    private func el(_ app: XCUIApplication, _ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }
    private func startOver(_ tools: [String]) {
        for t in tools {
            let app = start(t), over = app.buttons["page-start-over"].firstMatch
            guard over.waitForExistence(timeout: 25) else { keep("over-missing-\(t)"); XCTFail("\(t): no Start over"); app.terminate(); continue }
            for _ in 0..<12 where !over.isHittable { app.swipeUp() }
            over.tap(); let sure = app.alerts.buttons["Leave"].firstMatch; if sure.waitForExistence(timeout: 2) { sure.tap() }
            XCTAssertTrue(over.waitForNonExistence(timeout: 8), "\(t): something is still there"); keep("over-\(t)"); app.terminate()
        }
    }
    func testStartOverOnPhotoAndVideoPages() { startOver(["studio", "video", "fitit", "formatfix", "scrub", "identify"]) }
    func testStartOverOnPaperPages() { startOver(["pdfconvert", "pdfpages", "pdfannotate", "pdfredact", "pdfsign"]) }
    func testStartOverOnMadeThings() { startOver(["beatreel", "trailer", "OTHERS"].filter { $0 != "OTHERS" }) }

    func testDataGrabbersReceiptWithNoDate() throws {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "mesa-tacos", withExtension: "png") ?? Bundle(for: Self.self).url(forResource: "mesa-tacos", withExtension: "png", subdirectory: "Fixtures"))
        let app = start("datagrab", ["-grabphoto", u.path]), over = app.buttons["Start over"].firstMatch; XCTAssertTrue(over.waitForExistence(timeout: 60)); sleep(2)
        keep("grab-receipt-1"); app.swipeUp(); keep("grab-receipt-2"); app.swipeUp(); keep("grab-receipt-3"); for _ in 0..<8 where !over.isHittable { app.swipeUp() }
        over.tap(); XCTAssertTrue(over.waitForNonExistence(timeout: 8)); keep("grab-started-over")
        app.buttons["page-back"].firstMatch.tap(); XCTAssertFalse(app.alerts.firstMatch.waitForExistence(timeout: 3), "it asks about a receipt that was started over")
    }
    func testAPlanMarksProStepsForAFreeAccount() {
        let app = start("home", ["-freeaccount"]), f = app.textFields["describe-field"].firstMatch; XCTAssertTrue(f.waitForExistence(timeout: 40)); f.tap(); if app.buttons["Continue"].waitForExistence(timeout: 1) { app.buttons["Continue"].tap() }
        f.typeText("read the text in my photo and make it a pdf"); sleep(1); keep("plan-free-typed"); let go = el(app, "describe-build"); XCTAssertTrue(go.isHittable); go.tap(); keep("plan-free-reading"); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12)); keep("plan-free")
        XCTAssertEqual(app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Pro step'")).count, 1, "one of the two steps needs Pro")
        let b = app.buttons["plan-build"].firstMatch; for _ in 0..<6 where !b.isHittable { app.swipeUp() }; b.tap(); sleep(3); keep("plan-free-build"); XCTAssertTrue(el(app, "plan-page").exists, "the plan is gone behind the Pro page")
    }
    func testASocialVideoSaysItsReadyWithoutScrolling() {
        let app = start("post"), ready = el(app, "post-is-ready"); XCTAssertTrue(ready.waitForExistence(timeout: 120)); sleep(1); keep("social-ready")
        XCTAssertTrue(app.frame.contains(ready.frame), "Ready is off the screen: \(ready.frame)")
    }
    func testScreenshotsAreStillThereAfterClosing() {
        let app = start("stitch"), over = app.buttons["Start over"].firstMatch; sleep(6); keep("stitch-before"); app.buttons["page-back"].firstMatch.tap(); sleep(1); keep("stitch-closing")
        // Closed: nothing may be lost. Either it asks first, or the work is there when the tool is opened again.
        if app.alerts.firstMatch.exists { return }
        XCUIDevice.shared.system.open(URL(string: "tenzy://tool/stitch")!); let ask = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Open"]; if ask.waitForExistence(timeout: 3) { ask.tap() }
        XCTAssertTrue(app.staticTexts["Where you left off"].firstMatch.waitForExistence(timeout: 10) || over.exists, "the screenshots are gone"); keep("stitch-back")
    }
}
