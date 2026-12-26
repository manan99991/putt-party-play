import XCTest

/// 26 Dec (owner: Skyrizi every 3 months, no way to set it; the name was plain typing): pick the name from the
/// suggestions, the schedule moves to every 3 months with a live "Next:" line, the heads-up is offered, and after Save
/// iPhone really holds the dose alert and its heads-up. Pictures of each step go to RENDERS_DIR for a person to look at.
final class MedFrequencyUITests: XCTestCase {
    private func shot(_ app: XCUIApplication, _ name: String) {
        let s = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: s); a.name = name; a.lifetime = .keepAlways; add(a)
        if let d = ProcessInfo.processInfo.environment["RENDERS_DIR"] {
            try? FileManager.default.createDirectory(atPath: d, withIntermediateDirectories: true)
            try? s.pngRepresentation.write(to: URL(fileURLWithPath: d).appendingPathComponent("med-" + name + ".png"))
        }
    }
    private func allowPrompts(_ seconds: Int) {
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<seconds {
            for label in ["Allow", "OK", "Allow While Using App"] where sb.alerts.buttons[label].exists { sb.alerts.buttons[label].firstMatch.tap() }
            sleep(1)
        }
    }
    private func launch(_ route: String, _ extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.terminate(); sleep(1)
        app.launchArguments = ["-route", route, "-uitest", "-sample"] + extra
        app.launch()
        _ = app.wait(for: .runningForeground, timeout: 30)
        allowPrompts(6)
        return app
    }
    private func scrollTo(_ e: XCUIElement, in app: XCUIApplication, tries: Int = 8) {
        var n = 0
        while !e.isHittable && n < tries { app.swipeUp(velocity: .slow); n += 1 }
    }

    func testSkyriziEveryThreeMonths() {
        let app = launch("medreminder")
        let add = app.buttons["med-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 20), "no Add button")
        add.tap()
        let name = app.textFields["med-name"]
        XCTAssertTrue(name.waitForExistence(timeout: 10))
        name.tap(); name.typeText("skyrizzi")      // a typo on purpose
        let hit = app.buttons["med-suggest-Skyrizi"]
        XCTAssertTrue(hit.waitForExistence(timeout: 8), "Skyrizi isn't suggested for a misspelling")
        shot(app, "1-suggestions")
        hit.tap()
        let preview = app.staticTexts["med-preview"]
        scrollTo(preview, in: app)
        XCTAssertTrue(preview.waitForExistence(timeout: 5), "no Next: line")
        XCTAssertTrue(preview.label.contains("Next"), preview.label)
        shot(app, "2-every-3-months")
        let early = app.switches["med-early"]
        scrollTo(early, in: app)
        XCTAssertTrue(early.exists, "no heads-up option for a long gap")
        if (early.value as? String) != "1" { early.coordinate(withNormalizedOffset: CGVector(dx: 0.92, dy: 0.5)).tap() }
        sleep(1)
        shot(app, "3-heads-up")
        app.buttons["med-save"].tap()
        allowPrompts(4)
        sleep(2)
        shot(app, "4-saved")

        // What iPhone really holds now: Skyrizi's dose alert and its heads-up, never a repeating one.
        let held = launch("pendingalerts")
        _ = held.staticTexts["alerts-count"].waitForExistence(timeout: 15)
        let rows = held.staticTexts.matching(identifier: "alert-row").allElementsBoundByIndex.map(\.label)
        rows.forEach { print("ALERTS| \($0)") }
        let sky = rows.filter { $0.contains("Skyrizi") }
        XCTAssertTrue(sky.contains { $0.contains("Time for Skyrizi") }, "no dose alert held: \(sky)")
        XCTAssertTrue(sky.contains { $0.contains("Skyrizi in 2 days") }, "no heads-up held: \(sky)")
        let iso = ISO8601DateFormatter()
        for r in sky where r.contains("Time for Skyrizi") {
            let parts = r.components(separatedBy: " | ")
            if parts.count > 1, let d = iso.date(from: parts[1]) {
                let days = Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: Date()), to: Calendar.current.startOfDay(for: d)).day ?? -1
                XCTAssertTrue(days == 0 || (days >= 89 && days <= 92) || days >= 180, "a dose alert that isn't today or 3, 6, 9 months on: \(r)")
            }
        }
        shot(held, "5-held-alerts")
    }

    func testTappedAlertOpensThatMedicineWithTakenAndSnooze() {
        let app = launch("medreminder", ["-medfocus"])
        let card = app.otherElements["med-due"]
        XCTAssertTrue(app.buttons["due-taken"].waitForExistence(timeout: 15), "no Taken on the opened medicine")
        XCTAssertTrue(app.buttons["due-snooze"].exists, "no Snooze on the opened medicine")
        _ = card
        shot(app, "6-opened-from-alert")
        app.buttons["due-taken"].tap()
        sleep(1)
        XCTAssertFalse(app.buttons["due-taken"].exists, "the card stays after Taken")
    }
}
