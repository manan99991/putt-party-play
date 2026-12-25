import XCTest

/// The speeds as a person meets them: both rows whole on a small phone, the new length before anything is made, and the finished file at that speed.
final class SpeedUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent("speed-" + name + ".jpg")) }
    }
    private func el(_ app: XCUIApplication, _ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }
    private func reach(_ app: XCUIApplication, _ e: XCUIElement) { for _ in 0..<10 where !(e.exists && e.isHittable) { app.swipeUp() } }

    func testThePickedVideoShowsItsSpeedsAndItsNewLengthFirst() {
        for (name, more) in [("normal", [String]()), ("largest", ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"])] {
            let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "run-video-fast", "-uitest", "-sample", "-picked"] + more; app.launch()
            XCTAssertTrue(el(app, "speed-length").waitForExistence(timeout: 60), "\(name): no speeds"); keep("\(name)-1")
            let wide = app.windows.firstMatch.frame.width
            for way in ["faster", "slower"] { for n in ["1.5", "2", "3", "4", "5", "10"] { let b = app.buttons["speed-\(way)-\(n)"].firstMatch; reach(app, b); XCTAssertTrue(b.exists, "\(way) \(n)"); XCTAssertGreaterThanOrEqual(b.frame.minX, 0); XCTAssertLessThanOrEqual(b.frame.maxX, wide + 0.5, "\(way) \(n) runs off the side"); XCTAssertGreaterThanOrEqual(b.frame.height, 43.5) } }
            let three = app.buttons["speed-slower-3"].firstMatch; reach(app, three); three.tap(); sleep(1); keep("\(name)-2")
            XCTAssertTrue(el(app, "speed-length").label.contains("3× slower"), el(app, "speed-length").label); XCTAssertTrue(el(app, "speed-length").label.contains("→"))
            let go = app.buttons["speed-use"].firstMatch; reach(app, go); keep("\(name)-3"); go.tap()
            let check = el(app, "video-speed-check"); XCTAssertTrue(check.waitForExistence(timeout: 90), "\(name): nothing made"); XCTAssertTrue(check.label.contains("3.0× slower"), check.label); sleep(1); keep("\(name)-made")
            app.terminate()
        }
    }
    func testASpeedSaidInWordsIsOnThePlan() {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-uitest", "-route", "build"]; app.launch()
        let f = app.textFields["describe-field"].exists ? app.textFields["describe-field"].firstMatch : el(app, "describe-field"); XCTAssertTrue(f.waitForExistence(timeout: 40)); f.tap()
        if app.buttons["Continue"].waitForExistence(timeout: 1) { app.buttons["Continue"].tap() }
        f.typeText("make my video 3 times slower"); el(app, "describe-build").tap()
        XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12)); XCTAssertEqual(el(app, "plan-line-0").label, "1. Change the speed: 3× slower"); keep("plan")
        app.buttons["plan-change-0"].firstMatch.tap(); XCTAssertTrue(app.buttons["speed-faster-10"].firstMatch.waitForExistence(timeout: 5)); keep("plan-change")
        let ten = app.buttons["speed-faster-10"].firstMatch; reach(app, ten); ten.tap(); XCTAssertEqual(el(app, "plan-line-0").label, "1. Change the speed: 10× faster")
    }
}
