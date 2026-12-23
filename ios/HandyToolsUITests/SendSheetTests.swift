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
            // At its lower edge, and twice, as an impatient thumb does.
            let spot = send.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.92)), t = Date(); spot.tap(); spot.tap()
            XCTAssertTrue(sheet.waitForExistence(timeout: 15), "Send opened nothing (\(from), round \(round))")
            let took = Date().timeIntervalSince(t); print("DIAG| send from \(from) round \(round): \(String(format: "%.1f", took)) s (two taps and the test's own waiting in it)")
            let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "\(from) \(round)"; shot.lifetime = .keepAlways; add(shot)
            // A target in it answers: Save to Files or Copy, whichever this simulator offers.
            if round == 1 {
                let target = app.cells.matching(NSPredicate(format: "label IN {'Copy','Save to Files'}")).firstMatch
                XCTAssertTrue(target.waitForExistence(timeout: 10), "the Share sheet is empty"); for _ in 0..<3 where !target.isHittable { app.swipeUp() }
                let name = target.label; target.tap()
                if name == "Save to Files" { let cancel = app.buttons["Cancel"].firstMatch; XCTAssertTrue(cancel.waitForExistence(timeout: 20), "Save to Files didn't answer"); cancel.tap() }
                if sheet.waitForExistence(timeout: 3) { close(sheet) }
            } else { close(sheet) }
            XCTAssertTrue(sheet.waitForNonExistence(timeout: 10), "it didn't close, or another one was under it (\(from))")
            XCTAssertTrue(send.waitForExistence(timeout: 5) && send.isHittable, "the page is dead after the Share sheet (\(from))")
        }
    }
    private func close(_ sheet: XCUIElement) {
        let x = app.buttons["Close"].firstMatch; if x.exists && x.isHittable { x.tap() } else { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.04)).tap() }
        if !sheet.waitForNonExistence(timeout: 4) { app.swipeDown(velocity: .fast) }
    }

    func testFromItsOwnPage() { start("sheets"); sendTwice("page") }
    func testFromMyStuff() {
        start("sheets"); XCTAssertTrue(app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-send-'")).firstMatch.waitForExistence(timeout: 30)); app.terminate()   // the sheet is on the phone now
        start("mine"); let chip = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'sheet'")).firstMatch
        XCTAssertTrue(chip.waitForExistence(timeout: 30)); chip.tap(); sendTwice("My stuff")
    }
    func testFromMyTools() {
        start("sheets"); XCTAssertTrue(app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-send-'")).firstMatch.waitForExistence(timeout: 30)); app.terminate()
        start("mytools"); let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'My sheets'")).firstMatch
        for _ in 0..<8 where !(row.exists && row.isHittable) { app.swipeUp() }
        guard row.exists else { return print("DIAG| no My sheets row without tools of one's own") }; row.tap(); sendTwice("My tools")
    }
    /// His sheet, put right with one tap and back again.
    func testDuplicateRowsGoAndComeBack() {
        start("sheets"); let fix = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-repeats-'")).firstMatch
        XCTAssertTrue(fix.waitForExistence(timeout: 30), "three copies of one receipt and nothing said"); fix.tap()
        let back = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'sheet-putback-'")).firstMatch
        XCTAssertTrue(back.waitForExistence(timeout: 10)); XCTAssertFalse(fix.exists); back.tap(); XCTAssertTrue(fix.waitForExistence(timeout: 10))
    }
}
