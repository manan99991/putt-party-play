import XCTest

/// 25 Dec, Manan on TestFlight 1798233240: after the microphone filled Home's say-it box, every font and icon got smaller
/// ("Tools that do this" made Home taller and the fit shrank it). Dictation fills the box the same way typing does, so the
/// box is filled here and Home must keep exactly the size it had. And for receipts, only receipt and expense jobs show.
final class HomeSizeUITests: XCTestCase {
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent(name + ".jpg")) }
    }
    func testWordsInTheBoxNeverShrinkHome() {
        let app = XCUIApplication.tenzy(); app.launchArguments = ["-uitest", "-route", "home"]; app.launch()
        let f = app.textFields["describe-field"].firstMatch; XCTAssertTrue(f.waitForExistence(timeout: 40)); sleep(2)
        let title = app.staticTexts["Tenzy"].firstMatch, start = app.staticTexts["Start with what you have"].firstMatch
        XCTAssertTrue(title.exists)
        let before = (title.frame.height, f.frame.height, start.exists ? start.frame.height : 0)
        keep("home-size-before")
        f.tap(); if app.buttons["Continue"].waitForExistence(timeout: 1) { app.buttons["Continue"].tap() }
        f.typeText("Build me an app that can scan my receipts in the last 24 hours, identify the expense and put them in my Excel sheet.")
        // The box closes its keyboard the way a person does after the microphone stops: a tap on empty space.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.13)).tap(); sleep(2)
        keep("home-size-after")
        let after = (title.frame.height, f.frame.height)
        XCTAssertEqual(after.0, before.0, accuracy: 0.6, "the title got smaller after words came into the box")
        XCTAssertGreaterThanOrEqual(after.1, before.1 - 0.6, "the box got smaller")
        if start.exists { XCTAssertEqual(start.frame.height, before.2, accuracy: 0.6, "headings got smaller") }
        // Receipts: the daily receipts runner first, and nothing that isn't about receipts or expenses.
        let runner = app.buttons["ready-runner-receipts"].firstMatch
        XCTAssertTrue(runner.waitForExistence(timeout: 5), "no receipts runner offered")
        let offered = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'ready-tool-' OR identifier BEGINSWITH 'ready-flow-'")).allElementsBoundByIndex
        for b in offered { XCTAssertNil(b.label.range(of: #"(?i)watermark|hear the words"#, options: .regularExpression), "offered for receipts: \(b.label)") }
        if let first = offered.first { XCTAssertLessThan(runner.frame.minY, first.frame.minY, "the runner isn't first") }
    }
}
