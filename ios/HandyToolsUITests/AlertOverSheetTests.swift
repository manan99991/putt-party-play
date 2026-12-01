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
        // The sheet hides the page marker behind it; it only shows once the alert has closed the sheet (fires at 6 s).
        let deadline = Date().addingTimeInterval(60)
        while Date() < deadline, !(marker.exists && marker.label == "rest") { sleep(1) }
        let seen = app.descendants(matching: .any).allElementsBoundByIndex.prefix(40).map { "\($0.elementType.rawValue):\($0.identifier)|\($0.label)" }.joined(separator: " ; ")
        XCTAssertTrue(marker.exists, "no page marker after the alert. On screen: \(seen)")
        XCTAssertEqual(marker.label, "rest", "the alert's page didn't open")
        XCTAssertTrue(app.staticTexts["Sleep Sounds"].firstMatch.waitForExistence(timeout: 10), "Sleep Sounds isn't what's showing")
        XCTAssertFalse(app.buttons["paywall-close"].exists && app.buttons["paywall-close"].isHittable, "the sheet is still on top")
    }
}
