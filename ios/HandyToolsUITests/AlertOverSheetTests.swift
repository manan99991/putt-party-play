import XCTest

/// 1 Dec: tapping the Sleep alert while another tool had a sheet open left Manan on that tool. An alert's page must show
/// even when something is open on top of the app.
final class AlertOverSheetTests: XCTestCase {
    override func setUp() { continueAfterFailure = false }

    func testAlertForSleepSoundsShowsItsPageOverAnOpenSheet() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "paywall", "-uitest", "-openafter", "rest"]   // the paywall is a sheet
        app.launch()
        // The alert's tap arrives at 6 s. Sleep Sounds' own Play button only exists once its page is the one showing.
        let play = app.descendants(matching: .any)["rest-play"].firstMatch
        XCTAssertTrue(play.waitForExistence(timeout: 60), "the alert's page (Sleep Sounds) never showed over the open sheet")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH 'Sleep Sounds'")).firstMatch.exists)
    }
}
