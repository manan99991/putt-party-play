import XCTest

/// 29 Nov (Manan: "a parking spot not shown up"): the real app, the real catch-up, the case that failed him — a pin at
/// the mall from five days ago, Tenzy closed during the drive home, the drive ending in a garage. Find my car must
/// show the car at home (the garage entrance), saved by itself — never the mall.
final class AutoParkRealTests: XCTestCase {
    func testAfterTenzyWasClosedTheDriveHomeIsCaughtUp() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "gpsdash", "-uitest", "-autoparkfake"]
        app.launch()
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let pin = app.descendants(matching: .any)["gps-pin"]
        let deadline = Date().addingTimeInterval(40)
        while Date() < deadline, !(pin.exists && (pin.value as? String ?? "").contains("auto")) {
            for l in ["Allow", "Allow While Using App", "OK"] where sb.alerts.buttons[l].exists { sb.alerts.buttons[l].firstMatch.tap() }
            sleep(1)
        }
        let v = pin.value as? String ?? "(no pin)"
        print("AUTOPARK| pin after catch-up: \(v)")
        XCTAssertTrue(v.hasPrefix("41.7012,-88.1425"), "the pin isn't near the garage: \(v)")
        XCTAssertTrue(v.contains("auto"), "the pin wasn't saved by itself: \(v)")
        XCTAssertTrue(v.contains("near") && app.staticTexts["Parked near here"].exists, "a rough spot may not look like a precise pin: \(v)")
        XCTAssertFalse(v.hasPrefix("41.7230"), "the pin is still at the mall")
        XCTAssertFalse(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'km'")).firstMatch.exists, "distances in km on a US phone")
    }
}
