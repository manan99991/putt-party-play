import XCTest

/// 29 Nov audit (Manan: "a reminder not sending a reminder… we cannot allow those kind of things"): a reminder set up
/// in a tool must really be held by iPhone — the right words, for the right time — not just shown as "on" in the app.
/// Each test sets one up the way a person does, then reads what iPhone is holding (the -uitest "pendingalerts" page).
final class ReminderRealTests: XCTestCase {
    private func allowPrompts(for seconds: Int) {
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<seconds {
            for label in ["Allow", "OK", "Allow While Using App"] where sb.alerts.buttons[label].exists { sb.alerts.buttons[label].firstMatch.tap() }
            sleep(1)
        }
    }

    /// Opens a page the way a test does and answers any permission prompt with Allow.
    @discardableResult
    private func open(_ route: String, extra: [String] = [], wait: Int = 8) -> XCUIApplication {
        let app = XCUIApplication()
        app.terminate(); sleep(1)   // 29 Nov: a launch straight after the last one had "no process ID"
        app.launchArguments = ["-route", route, "-uitest", "-sample"] + extra
        app.launch()
        _ = app.wait(for: .runningForeground, timeout: 30)
        allowPrompts(for: wait)
        return app
    }

    /// What iPhone is holding for Tenzy: (id, next fire date ISO8601, title).
    private func held() -> [(id: String, next: String, title: String)] {
        let app = open("pendingalerts", wait: 3)
        _ = app.staticTexts["alerts-count"].waitForExistence(timeout: 15)
        let rows = app.staticTexts.matching(identifier: "alert-row").allElementsBoundByIndex.map(\.label)
        print("ALERTS| \(app.staticTexts["alerts-count"].label)")
        rows.forEach { print("ALERTS| \($0)") }
        return rows.map { r in
            let p = r.components(separatedBy: " | ")
            return (p.first ?? "", p.count > 1 ? p[1] : "", p.count > 2 ? p[2] : "")
        }
    }

    private func hour(_ iso: String) -> Int? {
        guard let d = ISO8601DateFormatter().date(from: iso) else { return nil }
        return Calendar.current.component(.hour, from: d)
    }

    /// Medicines: the two sample medicines (Vitamin D at 8 AM, Magnesium at 9 PM) are both held, at those hours.
    func testMedicineRemindersAreReallyScheduled() {
        open("medreminder", wait: 10)
        let a = held()
        let vitD = a.filter { $0.title.contains("Vitamin D") }
        let mag = a.filter { $0.title.contains("Magnesium") }
        XCTAssertFalse(vitD.isEmpty, "no reminder held for Vitamin D")
        XCTAssertFalse(mag.isEmpty, "no reminder held for Magnesium")
        XCTAssertTrue(vitD.contains { hour($0.next) == 8 }, "Vitamin D isn't set for 8 AM: \(vitD.map(\.next))")
        XCTAssertTrue(mag.contains { hour($0.next) == 21 }, "Magnesium isn't set for 9 PM: \(mag.map(\.next))")
    }

    /// iPhone keeps only the 64 soonest notifications an app asks for and silently drops the rest. After the reminder
    /// tools are set up, Tenzy must be within that, so nothing set is quietly lost.
    func testEverythingFitsInIPhonesLimit() {
        open("medreminder", wait: 8)
        let a = held()
        XCTAssertLessThanOrEqual(a.count, 64, "Tenzy asks iPhone to hold \(a.count) reminders; past 64 the rest are silently dropped")
    }
}
