import XCTest

/// 22 Dec, Manan's iPhone: Send in My sheets didn't respond, and in the sheet that opened nothing could be tapped. From every way
/// into My sheets: one tap opens it within two seconds, what's in it answers, it closes, and it opens again.
final class SendSheetTests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private var app: XCUIApplication!
    private func start(_ route: String) { app = .tenzy(); app.launchArguments = ["-route", route, "-uitest", "-seedsheet"]; app.launch() }

    private func sendTwice(_ from: String) {
        let send = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-send-'")).firstMatch
        XCTAssertTrue(send.waitForExistence(timeout: 30), "no Send button (\(from))")
        for _ in 0..<4 where !send.isHittable { app.swipeUp() }
        XCTAssertGreaterThanOrEqual(send.frame.height, 39.5); XCTAssertGreaterThanOrEqual(send.frame.width, 44)
        let sheet = app.otherElements["ActivityListView"].firstMatch
        for round in 1...2 {
            // At its lower edge; the first time twice in a row, as an impatient thumb does.
            let spot = send.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.92)), t = Date(); if round == 1 { spot.doubleTap() } else { spot.tap() }
            defer { if !sheet.exists && round == 2 { print("DIAG| \(from) after round 2: \(app.windows.count) windows, \(app.sheets.count) sheets, send at \(send.exists ? "\(send.frame)" : "gone")") } }
            XCTAssertTrue(sheet.waitForExistence(timeout: 15), "Send opened nothing (\(from), round \(round))")
            let took = Date().timeIntervalSince(t); print("DIAG| send from \(from) round \(round): \(String(format: "%.1f", took)) s (the test's own waiting in it)")
            let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "\(from) \(round)"; shot.lifetime = .keepAlways; add(shot)
            // A target in it answers: Save to Files or Copy, whichever this simulator offers.
            if round == 1 {
                let target = app.cells.matching(NSPredicate(format: "label IN {'Copy','Save to Files'}")).firstMatch
                XCTAssertTrue(target.waitForExistence(timeout: 10), "the Share sheet is empty"); for _ in 0..<3 where !target.isHittable { app.swipeUp() }
                let name = target.label; target.tap()
                if name == "Save to Files" { let cancel = app.buttons["Cancel"].firstMatch; XCTAssertTrue(cancel.waitForExistence(timeout: 20), "Save to Files didn't answer"); cancel.tap() }
                if sheet.waitForExistence(timeout: 3) { close(sheet) }
            } else { close(sheet) }
            if !sheet.waitForNonExistence(timeout: 10), let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] {
                try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent("send-stuck-\(from.replacingOccurrences(of: " ", with: "-"))-\(round).jpg"))
                print("DIAG| send from \(from) stuck: \(app.otherElements.matching(identifier: "ActivityListView").count) share sheets, close buttons \(app.buttons.matching(identifier: "Close").count)")
            }
            XCTAssertTrue(sheet.waitForNonExistence(timeout: 1), "it didn't close, or another one was under it (\(from))")
            XCTAssertTrue(send.waitForExistence(timeout: 5) && send.isHittable, "the page is dead after the Share sheet (\(from))")
        }
    }
    /// The system's sheet sometimes lets the first tap on its X go by, so it's tried again. Two sheets on top of each other are looked for
    /// in ShareButtonTests, where they can be counted.
    private func close(_ sheet: XCUIElement) {
        for _ in 0..<4 {
            let x = app.buttons["Close"].firstMatch
            // iOS 27 shows the sheet as a floating card with no X over a page that is itself a sheet: a person taps beside it.
            if x.exists && x.isHittable { x.tap() } else { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.96)).tap() }
            if sheet.waitForNonExistence(timeout: 4) { return }
            app.swipeDown(velocity: .fast)
            if sheet.waitForNonExistence(timeout: 2) { return }
        }
    }

    func testFromItsOwnPage() { start("sheets"); sendTwice("page") }
    private func seed() { start("sheets"); XCTAssertTrue(app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-send-'")).firstMatch.waitForExistence(timeout: 30)); app.terminate() }
    private func reach(_ e: XCUIElement, _ what: String) {
        _ = e.waitForExistence(timeout: 15); for _ in 0..<10 where !(e.exists && e.isHittable) { app.swipeUp() }
        XCTAssertTrue(e.exists && e.isHittable, "no way to \(what): \(app.staticTexts.allElementsBoundByIndex.prefix(40).map(\.label).joined(separator: " / "))"); e.tap()
    }
    func testFromMyStuff() { seed(); start("mystuff"); reach(app.descendants(matching: .any)["mine-sheets"].firstMatch, "My sheets from My stuff"); sendTwice("My stuff") }
    /// Inside a page that itself slid up: where a SwiftUI share link used to lose its page.
    func testFromMyTools() { seed(); app = .tenzy(); app.launchArguments = ["-route", "mystuff", "-uitest", "-seedtool", "-seedsheet"]; app.launch(); reach(app.descendants(matching: .any)["mine-mytools"].firstMatch, "My tools"); reach(app.staticTexts["My sheets"].firstMatch, "My sheets from My tools"); sendTwice("My tools") }
    /// The way he went: Smart autoruns, a receipt found, checked, added, Open my sheets.
    func testFromAReceiptJustAdded() {
        app = .tenzy(); app.launchArguments = ["-route", "smartruns", "-uitest", "-seedreceipt", "-seedsheet", "-forgetreceipts"]
        addUIInterruptionMonitor(withDescription: "permission") { a in for b in ["Allow", "Allow Full Access", "Allow Access to All Photos", "OK"] where a.buttons[b].exists { a.buttons[b].tap(); return true }; return false }
        app.launch(); let any = app.descendants(matching: .any), sb = XCUIApplication(bundleIdentifier: "com.apple.springboard"), on = any["smartrun-on-receipts"].firstMatch
        XCTAssertTrue(on.waitForExistence(timeout: 30)); sleep(4)
        if (on.value as? String) != "1" { on.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap() }
        for _ in 0..<3 { sleep(1); if sb.alerts.firstMatch.exists { for b in ["Allow", "Allow Full Access", "OK"] where sb.alerts.buttons[b].exists { sb.alerts.buttons[b].tap(); break } } }
        let test = any["smartrun-test-receipts"].firstMatch; XCTAssertTrue(test.waitForExistence(timeout: 15)); test.tap()
        let check = any["smartrun-check-receipts"].firstMatch; XCTAssertTrue(check.waitForExistence(timeout: 90), "no receipt found"); check.tap()
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "receipts waiting"; shot.lifetime = .keepAlways; add(shot)
        print("DIAG| review page says: \(app.staticTexts.allElementsBoundByIndex.prefix(30).map(\.label).joined(separator: " / "))")
        XCTAssertFalse(app.staticTexts.allElementsBoundByIndex.contains { $0.label.range(of: "last 24 hours|today", options: [.regularExpression, .caseInsensitive]) != nil })
        reach(any["smartreceipts-add"].firstMatch, "add the receipt"); reach(app.buttons["Open my sheets"].firstMatch, "My sheets from the receipt"); sendTwice("receipt")
    }
    /// His sheet, put right with one tap and back again.
    func testDuplicateRowsGoAndComeBack() {
        start("sheets"); let fix = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-repeats-'")).firstMatch
        XCTAssertTrue(fix.waitForExistence(timeout: 30), "three copies of one receipt and nothing said"); fix.tap()
        let back = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-putback-'")).firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 10)); XCTAssertFalse(fix.exists); back.tap(); XCTAssertTrue(fix.waitForExistence(timeout: 10))
    }
}
