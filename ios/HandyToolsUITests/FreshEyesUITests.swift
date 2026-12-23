import XCTest

/// What a person trying the app for the first time ran into (23 Dec): a PDF with a password, an empty file.
final class FreshEyesUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func open(_ file: String, via: String = "openin") throws -> XCUIApplication {
        let b = Bundle(for: Self.self), n = file as NSString
        let u = try XCTUnwrap(b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension) ?? b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension, subdirectory: "Fixtures"))
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "home", "-uitest", "-landfile", u.path, "-via", via]; app.launch()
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
    func testShareAPasswordPDF() throws { try unlock(via: "share") }
    func testAnEmptyFileSaysItsEmpty() throws {
        let app = try open("empty-note.pdf")
        XCTAssertTrue(app.descendants(matching: .any)["file-empty"].firstMatch.waitForExistence(timeout: 60), "nothing says the file is empty"); keep("empty file")
    }
}
