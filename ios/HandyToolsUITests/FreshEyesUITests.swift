import XCTest

/// What a person trying the app for the first time ran into (23 Dec): a PDF with a password, an empty file.
final class FreshEyesUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func open(_ file: String..., via: String = "openin", more: [String] = []) throws -> XCUIApplication {
        let b = Bundle(for: Self.self)
        let u = try file.map { f in let n = f as NSString; return try XCTUnwrap(b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension) ?? b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension, subdirectory: "Fixtures")).path }
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "home", "-uitest", "-landfile", u.joined(separator: "|"), "-via", via] + more; app.launch()
        return app
    }
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent(name.replacingOccurrences(of: " ", with: "-") + ".jpg")) }
        let s = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); s.name = name; s.lifetime = .keepAlways; add(s) }

    private func unlock(via: String) throws {
        let app = try open("locked-letter.pdf", via: via), ask = app.alerts.firstMatch
        if !ask.waitForExistence(timeout: 60) { keep("not asked \(via) \(Int(Date().timeIntervalSince1970) % 100000)"); print("DIAG| alerts: none; on screen: \(app.staticTexts.allElementsBoundByIndex.prefix(30).map(\.label))"); XCTFail("\(via): the password wasn't asked for") }
        XCTAssertTrue(ask.label.contains("This PDF is locked"), ask.label)
        let box = ask.secureTextFields.firstMatch; box.tap(); box.typeText("wrong"); sleep(1); keep("before Open \(via)"); print("DIAG| alerts: buttons \(ask.buttons.allElementsBoundByIndex.map { "\($0.label) \($0.frame) \($0.isHittable)" })"); ask.buttons["Open"].tap(); sleep(1); keep("after Open \(via)")
        let again = app.alerts["That password didn't open it"]; if !again.waitForExistence(timeout: 20) { keep("stuck \(via)"); print("DIAG| alerts: \(app.alerts.allElementsBoundByIndex.map(\.label)); on screen: \(app.staticTexts.allElementsBoundByIndex.prefix(30).map(\.label))"); XCTFail("a wrong password wasn't answered") }; keep("wrong password \(via)")
        let second = again.secureTextFields.firstMatch; second.tap(); second.typeText("plum42"); again.buttons["Open"].tap()
        let row = app.buttons["file-open"].firstMatch; XCTAssertTrue(row.waitForExistence(timeout: 45), "\(via): its page didn't open"); keep("unlocked \(via)")
        XCTAssertFalse(app.alerts.firstMatch.exists)
        XCTAssertFalse(app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'is locked' OR label CONTAINS[c] 'couldn’t open' OR label CONTAINS[c] \"couldn't open\"")).firstMatch.exists)
    }
    func testOpenWithAPasswordPDF() throws { try unlock(via: "openin") }
    /// One of iPhone's own questions is on top when the PDF comes in: the password question waits for it and is there after it.
    func testThePasswordQuestionWaitsForIPhonesOwn() throws {
        let app = try open("locked-letter.pdf", more: ["-asknotify"]), box = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch
        guard box.waitForExistence(timeout: 15) else { print("DIAG| alerts: notifications were answered before; nothing to wait behind"); throw XCTSkip("already answered on this iPhone") }
        sleep(15); keep("iPhone asks first"); box.buttons["Allow"].tap()
        XCTAssertTrue(app.alerts.firstMatch.waitForExistence(timeout: 20), "the password question was lost behind iPhone's own"); keep("the password after it")
        XCTAssertTrue(app.alerts.firstMatch.label.contains("This PDF is locked"), app.alerts.firstMatch.label)
    }
    func testShareAPasswordPDF() throws { try unlock(via: "share") }
    /// A receipt with no date on it: its card and Warranty both ask for the date, neither puts today there.
    func testAReceiptWithoutADateIsAsked() throws {
        let app = try open("prairie-diner.png", "harbour-cafe.jpg"), read = app.buttons["receipts-read"].firstMatch
        XCTAssertTrue(read.waitForExistence(timeout: 90), "the receipt wasn't offered"); read.tap()
        let ask = app.buttons["receipt-date-check"].firstMatch
        if !ask.waitForExistence(timeout: 60) { keep("date not asked"); XCTFail("the card doesn't ask for the date") }
        keep("date asked on the card"); XCTAssertFalse(app.datePickers.firstMatch.exists)
        for _ in 0..<6 where !ask.isHittable { app.swipeUp() }
        ask.tap(); XCTAssertTrue(app.datePickers["receipt-date"].firstMatch.waitForExistence(timeout: 10)); sleep(1); keep("date being picked")
    }
    func testWarrantyAsksForAMissingDate() throws {
        let b = Bundle(for: Self.self), u = try XCTUnwrap(b.url(forResource: "prairie-diner", withExtension: "png") ?? b.url(forResource: "prairie-diner", withExtension: "png", subdirectory: "Fixtures"))
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "warranty", "-uitest", "-draftphoto", u.path]; app.launch()
        let ask = app.buttons["receipt-date-check"].firstMatch
        if !ask.waitForExistence(timeout: 90) { keep("warranty date not asked"); XCTFail("Warranty doesn't ask for the date") }
        keep("warranty asks for the date"); XCTAssertFalse(app.buttons["Save"].firstMatch.isEnabled, "a return day was counted from a day nobody read")
        ask.tap(); sleep(1); keep("warranty date picked"); XCTAssertTrue(app.buttons["Save"].firstMatch.isEnabled)
    }
    func testAnEmptyFileSaysItsEmpty() throws {
        let app = try open("empty-note.pdf")
        XCTAssertTrue(app.descendants(matching: .any)["file-empty"].firstMatch.waitForExistence(timeout: 60), "nothing says the file is empty"); keep("empty file")
    }
}
