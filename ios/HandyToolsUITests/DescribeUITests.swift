import XCTest

/// "Describe it" on the phone: the plan before anything exists, one question when it's unclear, the nearest tools instead of a refusal, and what is
/// built is what was shown. The same page from Home and from Build your own. (24 Dec)
final class DescribeUITests: XCTestCase {
    override func setUp() { continueAfterFailure = false }
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent("plan-" + name.replacingOccurrences(of: " ", with: "-") + ".jpg")) }
    }
    private func start(_ route: String, _ more: [String] = []) -> XCUIApplication { let app = XCUIApplication.tenzy(); app.launchArguments = ["-uitest", "-route", route] + more; app.launch(); return app }
    private func el(_ app: XCUIApplication, _ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }
    private func say(_ app: XCUIApplication, _ words: String) {
        let f = app.textFields["describe-field"].exists ? app.textFields["describe-field"].firstMatch : el(app, "describe-field"); XCTAssertTrue(f.waitForExistence(timeout: 40)); f.tap()
        if app.buttons["Continue"].waitForExistence(timeout: 1) { app.buttons["Continue"].tap() }
        if let old = f.value as? String, !old.isEmpty, old != f.placeholderValue { f.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: old.count)) }
        f.typeText(words); let go = el(app, "describe-build"); XCTAssertTrue(go.waitForExistence(timeout: 5)); go.tap()
    }
    private func reach(_ app: XCUIApplication, _ e: XCUIElement) { for _ in 0..<8 where !e.isHittable { app.swipeUp() } }

    func testThePlanIsShownFirstAndWhatIsBuiltIsThePlan() {
        for route in ["home", "build"] {
            let app = start(route); say(app, "mute my video and get it under 8 MB")
            XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12), "\(route): no plan"); keep("two steps \(route)")
            XCTAssertEqual(el(app, "plan-line-0").label, "1. Take the sound out of the video"); XCTAssertEqual(el(app, "plan-line-1").label, "2. Make the video smaller than 8 MB")
            let build = app.buttons["plan-build"].firstMatch; reach(app, build); build.tap()
            XCTAssertTrue(build.waitForNonExistence(timeout: 8)); sleep(2); keep("built \(route)"); app.terminate()
        }
    }
    func testTheWordsToWriteAreAskedFor() {
        let app = start("home"); say(app, "add a watermark to my photo"); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12))
        let build = app.buttons["plan-build"].firstMatch; XCTAssertFalse(build.isEnabled); keep("words needed")
        let words = app.textFields["Words to write across it"].firstMatch; XCTAssertTrue(words.exists); words.tap(); words.typeText("SOLD\n")
        XCTAssertEqual(el(app, "plan-line-0").label, "1. Write “SOLD” across it"); XCTAssertTrue(build.isEnabled); keep("words given")
    }
    func testAnUnclearRequestGetsOneQuestion() {
        let app = start("home"); say(app, "split pdf pages 3-5"); let first = app.buttons["which-first"].firstMatch; XCTAssertTrue(first.waitForExistence(timeout: 12)); keep("which way")
        first.tap(); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 6)); XCTAssertEqual(el(app, "plan-line-0").label, "1. Keep only these pages: 3-5"); keep("which way answered")
    }
    func testWhatIsntIncludedIsSaidAndCanBeAdded() {
        let app = start("build"); say(app, "shrink my video under 10 mb and add music"); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12)); XCTAssertTrue(el(app, "plan-not").exists); keep("not included"); app.swipeUp(); keep("not included lower")
    }
    func testItsOwnToolAndTheNearestOnes() {
        var app = start("home"); say(app, "take the password off my pdf"); XCTAssertTrue(app.buttons["builtin-open"].firstMatch.waitForExistence(timeout: 12)); keep("own tool")
        app.buttons["builtin-open"].firstMatch.tap(); XCTAssertTrue(app.staticTexts["Choose a PDF to watermark, lock with a password, block printing and copying — all at once — or unlock."].firstMatch.waitForExistence(timeout: 12)); keep("own tool opened"); app.terminate()
        app = start("home"); say(app, "crop this pdf"); XCTAssertTrue(app.buttons["builder-near-0"].firstMatch.waitForExistence(timeout: 12)); keep("nearest tools"); app.terminate()
        app = start("home"); say(app, "order me a pizza"); XCTAssertTrue(el(app, "plan-none").waitForExistence(timeout: 12)); XCTAssertFalse(app.buttons["builder-near-0"].exists); keep("nothing close")
    }
    func testALineCanBeChangedOrRemovedAndTheEditorGetsThePlan() {
        let app = start("build"); say(app, "remove the location from my photo and make it smaller than 2 mb"); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 12)); keep("before")
        let n = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'plan-line-'")).count; XCTAssertEqual(n, 2)
        app.buttons["plan-change-1"].firstMatch.tap(); sleep(1); keep("a step opened"); app.buttons["plan-remove-0"].firstMatch.tap(); sleep(1)
        XCTAssertFalse(el(app, "plan-line-1").exists); keep("one left")
        XCTAssertFalse(app.buttons["plan-edit"].exists, "the other ways wait behind No"); let no = app.buttons["plan-no"].firstMatch; reach(app, no); no.tap()
        let edit = app.buttons["plan-edit"].firstMatch; XCTAssertTrue(edit.waitForExistence(timeout: 5)); edit.tap(); XCTAssertTrue(app.textFields["tool-name"].firstMatch.waitForExistence(timeout: 10)); keep("in the editor")
    }
    /// Two buttons under the plan. "No, something else" makes room for the rest, each once, and the way back finds the plan as it was left.
    func testNoSomethingElseReplacesThePlanAndComesBack() {
        for (name, more) in [("normal", [String]()), ("largest", ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"])] {
            let app = start("build", more); let go = el(app, "describe-field"); for _ in 0..<6 where !(go.exists && go.isHittable) { app.swipeUp() }
            say(app, "shrink my video under 10 mb and add music"); XCTAssertTrue(el(app, "plan-page").waitForExistence(timeout: 15)); sleep(1); keep("page \(name) 1")
            let no = app.buttons["plan-no"].firstMatch
            for i in 2..<8 where !no.isHittable { app.swipeUp(); sleep(1); keep("page \(name) \(i)") }
            for id in ["plan-edit", "plan-back", "builder-near-0"] { XCTAssertFalse(app.buttons[id].exists, id) }
            app.swipeUp(); sleep(1); keep("page \(name) end"); no.tap(); XCTAssertTrue(app.buttons["plan-edit"].firstMatch.waitForExistence(timeout: 5)); sleep(1); keep("no \(name) 1")
            XCTAssertFalse(app.buttons["plan-build"].exists); XCTAssertTrue(app.buttons["plan-back"].firstMatch.exists)
            let labels = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'builder-near-' OR identifier IN {'plan-edit','plan-back','plan-return'}")).allElementsBoundByIndex.map(\.label)
            XCTAssertEqual(labels.count, Set(labels).count, "\(labels)")
            let back = app.buttons["plan-return"].firstMatch; for i in 2..<6 where !back.isHittable { app.swipeUp(); sleep(1); keep("no \(name) \(i)") }
            back.tap(); XCTAssertTrue(el(app, "plan-line-0").waitForExistence(timeout: 5)); app.terminate()
        }
    }
}
