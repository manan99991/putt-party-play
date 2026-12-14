import XCTest

/// Phone safety (14 Dec). Manan's iPhone heard his claps but rang without a sound: the media volume was at zero. With
/// `-fakevolume 0` the app starts with the phone's volume at zero (a simulator has no volume of its own); a ring must
/// play the alarm with the volume turned to full, show "Here I am!" only while it sounds, and put the volume back.
final class PhoneSafetyTests: XCTestCase {
    private func debug(_ app: XCUIApplication) -> String {
        let e = app.descendants(matching: .any)["findphone-debug"].firstMatch
        return e.exists ? e.label : "(no debug line)"
    }

    private func waitFor(_ app: XCUIApplication, _ seconds: Double, _ ok: (String) -> Bool) -> String {
        let end = Date().addingTimeInterval(seconds)
        var line = debug(app)
        while Date() < end, !ok(line) { usleep(200_000); line = debug(app) }
        return line
    }

    func testRingWithTheVolumeAtZeroIsLoudThenPutBack() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "findphone", "-uitest", "-fakevolume", "0"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["findphone-testring"].firstMatch.waitForExistence(timeout: 25), "Phone safety didn't open")
        let before = debug(app)
        print("PHONESAFETY| before: \(before)")
        XCTAssertTrue(before.contains("volume=0.00"), "the test didn't start at zero volume: \(before)")
        XCTAssertFalse(any["findphone-found"].exists, "Found it showed before anything rang")
        any["findphone-testring"].firstMatch.tap()
        let ringing = waitFor(app, 5) { $0.contains("playing=1") && $0.contains("volume=1.00") }
        print("PHONESAFETY| ringing: \(ringing)")
        XCTAssertTrue(ringing.contains("playing=1"), "the alarm isn't playing: \(ringing)")
        XCTAssertTrue(ringing.contains("player=1.00"), "the alarm isn't at full: \(ringing)")
        XCTAssertTrue(ringing.contains("volume=1.00"), "the phone's volume wasn't turned up: \(ringing)")
        XCTAssertTrue(ringing.contains("showing=1"), "Here I am isn't showing while it rings: \(ringing)")
        XCTAssertTrue(any["findphone-found"].firstMatch.waitForExistence(timeout: 3), "no Found it button while ringing")
        any["findphone-found"].firstMatch.tap()
        let after = waitFor(app, 5) { $0.contains("playing=0") && $0.contains("volume=0.00") }
        print("PHONESAFETY| after: \(after)")
        XCTAssertTrue(after.contains("playing=0"), "still playing after Found it: \(after)")
        XCTAssertTrue(after.contains("volume=0.00"), "the volume wasn't put back: \(after)")
        XCTAssertTrue(after.contains("showing=0"), "Here I am still showing: \(after)")
        XCTAssertFalse(any["findphone-found"].exists, "Found it still showing after the ring stopped")
    }

    /// Off Home (not in Most loved, no "clap" card), and an old tenzy://tool/findphone link lands on Phone safety.
    func testNotOnHomeAndTheOldLinkOpensPhoneSafety() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["describe-field"].firstMatch.waitForExistence(timeout: 25), "Home didn't open")
        XCTAssertFalse(any["try-findphone"].exists, "Phone safety is still a Home card")
        XCTAssertFalse(app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] 'clap'")).firstMatch.exists, "Home still says clap")
        app.open(URL(string: "tenzy://tool/findphone")!)
        XCTAssertTrue(any["findphone-on"].firstMatch.waitForExistence(timeout: 20), "the old Find My Phone link didn't open Phone safety")
        XCTAssertTrue(app.staticTexts["Phone safety"].firstMatch.exists, "the page isn't called Phone safety")
    }
}
