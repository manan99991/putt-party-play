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
        let app = XCUIApplication.tenzy()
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

    /// 25 Dec (Manan: no diary and no bedtime alert, though both were on): with 30 medicines, every autorun, the diary,
    /// bedtime and the monthly review all on, every one of them is still held, within iPhone's 64.
    func testEverySwitchedOnAlertKeepsItsPlace() {
        open("medreminder", extra: ["-everythingon"], wait: 12)
        sleep(4)
        open("medreminder", wait: 6)     // the next launch books everything again, as on the phone
        let app = open("pendingalerts", wait: 3)
        let idsText = app.staticTexts["alerts-ids"]
        _ = idsText.waitForExistence(timeout: 15); sleep(2)
        let a = idsText.label.split(separator: ",").map { (id: String($0), next: "", title: "") }
        let meds = a.filter { $0.id.hasPrefix("med-") }.count
        print("ALERTS| everything on: \(a.count) held, \(meds) medicine, others: \(a.map(\.id).filter { !$0.hasPrefix("med-") })")
        XCTAssertLessThanOrEqual(a.count, 64, "past 64 iPhone quietly drops some")
        XCTAssertTrue(a.contains { $0.id == "daydiary-evening" }, "the diary alert lost its place")
        XCTAssertTrue(a.contains { $0.id == "rest-bedtime" }, "the bedtime alert lost its place")
        XCTAssertTrue(a.contains { $0.id == "daydiary-month-review" }, "the monthly review lost its place")
        XCTAssertFalse(a.contains { $0.id.hasPrefix("smartrun.") }, "an autorun booked a 'Tap and Tenzy…' alert ahead")
        XCTAssertGreaterThan(meds, 20, "medicines got too little room")
    }

    /// iPhone keeps only the 64 soonest notifications an app asks for and silently drops the rest. After the reminder
    /// tools are set up, Tenzy must be within that, so nothing set is quietly lost.
    func testEverythingFitsInIPhonesLimit() {
        open("medreminder", wait: 8)
        let a = held()
        XCTAssertLessThanOrEqual(a.count, 64, "Tenzy asks iPhone to hold \(a.count) reminders; past 64 the rest are silently dropped")
    }

    /// 30 Nov (Manan: "when someone opens a notification, the app should go to the page that made it"): with Tenzy
    /// closed, an alert is tapped on the Lock Screen / banner, and Tenzy must open on that alert's own page — never
    /// Home. One page of each kind: a reminder, a finished job, a smart alert, a schedule.
    func testTappingAnAlertOpensItsOwnPage() {
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for page in ["medreminder", "planner", "results", "shrinkvideos", "sensors", "autorun-dayCollage", "autorun-receipts", "autorun-heavyVideos", "autorunresults"] {
            // The system starts Tenzy itself after a tap, which this test's own app object doesn't follow: stop whatever copy
            // is running through a fresh one, so the next alert fires while Tenzy is really closed.
            XCUIApplication(bundleIdentifier: "com.tenzy.toolkit").terminate(); sleep(1)
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-uitest", "-sendalert", page]
            app.launch()
            _ = app.wait(for: .runningForeground, timeout: 30)
            // The alert is asked for only after the permission prompt is answered, so wait for that (a slow runner took
            // longer than two seconds, the alert was never asked for, and no banner could ever show).
            // Slow runners show the permission prompt late: wait for it (up to 25 s), answer it, give the alert a moment to be
            // asked for, then close Tenzy. With permission already given there's no prompt, so 6 quiet seconds is enough.
            var answered = false
            for i in 0..<25 {
                for label in ["Allow", "OK", "Allow While Using App"] where sb.alerts.buttons[label].exists { sb.alerts.buttons[label].firstMatch.tap(); answered = true }
                if answered { sleep(2); break }
                if i >= 6 { break }
                sleep(1)
            }
            print("ALERTS| \(page): prompt answered=\(answered)")
            app.terminate()                       // closed, the hard case: the tap arrives before any screen
            XCUIDevice.shared.press(.home)
            let banner = sb.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", "Opens \(page)")).firstMatch
            var seen = banner.waitForExistence(timeout: 25)
            if !seen {                             // missed the banner: open Notification Centre and find it there
                for dx in [0.3, 0.5] where !seen {
                    let top = sb.coordinate(withNormalizedOffset: CGVector(dx: dx, dy: 0.0))
                    top.press(forDuration: 0.05, thenDragTo: sb.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.8)))
                    seen = banner.waitForExistence(timeout: 8)
                }
            }
            print("ALERTS| \(page): alert shown=\(seen)")
            if !seen { print("ALERTS| springboard sees: " + sb.descendants(matching: .any).allElementsBoundByIndex.prefix(60).map { "\($0.elementType.rawValue):\($0.label)" }.joined(separator: " / ")) }
            XCTAssertTrue(seen, "the test alert for \(page) never showed")
            guard seen else { continue }
            banner.tap()
            // Tenzy was started by the system, not by the test: look at it through a new handle.
            let live = XCUIApplication(bundleIdentifier: "com.tenzy.toolkit")
            XCTAssertTrue(live.wait(for: .runningForeground, timeout: 20), "tapping the alert didn't open Tenzy")
            // What each alert must open: the heading that page shows. (The tap starts Tenzy fresh, where the page marker isn't
            // exposed to the test, so the page itself is read.)
            // Tool pages are titled by their job, as on the tile (10 Dec).
            let heading = ["medreminder": "Medicine reminders", "planner": "Photo to checklist", "results": "Recent results",
                           "shrinkvideos": "Shrink big videos", "sensors": "Instruments",
                           // 24 Dec (Manan): an autorun's alert opens what it made, never the autoruns page.
                           "autorun-dayCollage": "Your collage", "autorun-receipts": "Receipts waiting", "autorun-heavyVideos": "Smaller videos", "autorunresults": "Ready for you"][page] ?? page
            let onIt = live.staticTexts[heading].firstMatch
            let landed = onIt.waitForExistence(timeout: 25) || live.navigationBars[heading].firstMatch.exists
            print("ALERTS| \(page): opened on its page=\(landed)")
            if !landed {
                let texts = live.staticTexts.allElementsBoundByIndex.prefix(25).map(\.label).joined(separator: " / ")
                print("ALERTS| \(page): state=\(live.state.rawValue) texts=\(texts)")
            }
            XCTAssertTrue(landed, "tapping the \(page) alert didn't open \(heading)")
        }
    }
}
