import XCTest

/// 1 Dec: tapping the Sleep alert while another tool had a sheet open left Manan on that tool. An alert's page must show
/// even when something is open on top of the app.
final class AlertOverSheetTests: XCTestCase {
    override func setUp() { continueAfterFailure = false }

    func testAlertForSleepSoundsShowsItsPageOverAnOpenSheet() {
        let app = XCUIApplication()
        app.launchArguments = ["-route", "paywall", "-uitest", "-openafter", "rest"]   // the paywall is a sheet
        app.launch()
        let marker = app.descendants(matching: .any)["current-page"].firstMatch
        XCTAssertTrue(marker.waitForExistence(timeout: 30), "page marker missing")
        let deadline = Date().addingTimeInterval(40)
        while Date() < deadline, marker.label != "rest" { sleep(1) }
        XCTAssertEqual(marker.label, "rest", "the alert's page didn't open")
        XCTAssertTrue(app.staticTexts["Sleep Sounds"].firstMatch.waitForExistence(timeout: 10), "Sleep Sounds isn't what's showing")
        XCTAssertFalse(app.buttons["paywall-close"].exists && app.buttons["paywall-close"].isHittable, "the sheet is still on top")
    }
}
