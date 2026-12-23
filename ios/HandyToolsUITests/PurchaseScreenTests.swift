import XCTest

/// The purchase screen, whole on the device it runs on (Apple looks at it on an iPad): both plans with their prices, the terms, the two
/// links and a buy button, upright and on its side.
final class PurchaseScreenTests: XCTestCase {
    override func setUp() { continueAfterFailure = true }
    override func tearDown() { XCUIDevice.shared.orientation = .portrait }

    private func snap(_ name: String) {
        guard let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] else { return }
        try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.8)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent(name + ".jpg"))
    }
    private func check(_ app: XCUIApplication, _ how: String) {
        let buy = app.buttons["paywall-buy"], year = app.buttons["paywall-yearly"], month = app.buttons["paywall-monthly"]
        XCTAssertTrue(buy.waitForExistence(timeout: 20), "\(how): no buy button"); snap("purchase-\(how)")
        for (n, b) in [("yearly", year), ("monthly", month), ("buy", buy)] {
            for _ in 0..<6 where !b.isHittable { app.swipeUp() }
            XCTAssertTrue(b.isHittable, "\(how): \(n) can't be reached"); XCTAssertTrue(app.windows.firstMatch.frame.contains(b.frame), "\(how): \(n) runs off the screen")
            XCTAssertGreaterThanOrEqual(b.frame.height, 44, "\(how): \(n)")
        }
        XCTAssertNotNil(year.label.range(of: #"\d"#, options: .regularExpression), "\(how): no yearly price: \(year.label)"); XCTAssertNotNil(month.label.range(of: #"\d"#, options: .regularExpression), "\(how): no monthly price: \(month.label)")
        func terms(_ w: String) -> Bool { app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS 'Renews automatically'", w)).firstMatch.waitForExistence(timeout: 5) }
        XCTAssertTrue(terms("a year"), "\(how): the yearly terms"); month.tap(); XCTAssertTrue(terms("a month"), "\(how): the monthly terms"); year.tap()
        for l in ["Terms of Use", "Privacy Policy"] {
            let x = app.links[l].exists ? app.links[l] : app.buttons[l]
            for _ in 0..<6 where !(x.exists && x.isHittable) { app.swipeUp() }
            XCTAssertTrue(x.exists && x.isHittable, "\(how): \(l) can't be reached")
        }
        XCTAssertTrue(app.buttons["Restore purchases"].exists, how)
    }
    func testThePurchaseScreenIsWholeUprightAndOnItsSide() {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "paywall", "-uitest"]; app.launch(); check(app, "upright")
        guard UIDevice.current.userInterfaceIdiom == .pad else { return }
        app.terminate(); XCUIDevice.shared.orientation = .landscapeLeft; app.launch(); check(app, "on-its-side")
    }
    /// The way the reviewer notes give: Settings, then Tenzy Pro.
    func testSettingsOpensThePurchaseScreen() {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "settings", "-uitest"]; app.launch()
        let row = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Tenzy Pro' AND (elementType == %d OR elementType == %d)", XCUIElement.ElementType.button.rawValue, XCUIElement.ElementType.cell.rawValue)).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 20), "no Tenzy Pro row"); snap("settings")
        for _ in 0..<5 where !row.isHittable { app.swipeUp() }
        row.tap(); XCTAssertTrue(app.buttons["paywall-buy"].waitForExistence(timeout: 10), "Settings › Tenzy Pro doesn't open the purchase screen")
    }
}
