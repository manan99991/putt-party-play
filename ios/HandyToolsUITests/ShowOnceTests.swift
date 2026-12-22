import XCTest

/// Build > Show it once, from the tile to the steps in the editor.
final class ShowOnceTests: XCTestCase {
    private func file(_ name: String, _ words: String) throws -> String {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(name); try words.write(to: u, atomically: true, encoding: .utf8); return u.path
    }
    private func open(_ before: String, _ after: String) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-oncebefore", before, "-onceafter", after]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["tab-build"].firstMatch.waitForExistence(timeout: 30), "no Build tab"); any["tab-build"].firstMatch.tap()
        XCTAssertTrue(any["build-show-once"].firstMatch.waitForExistence(timeout: 15), "Show it once isn't on the Build page"); any["build-show-once"].firstMatch.tap()
        return app
    }
    func testAnExampleBecomesStepsInTheEditor() throws {
        let app = open(try file("once-a.txt", "See https://shop.example.com/lamp?utm_source=mail&fbclid=abc today"), try file("once-b.txt", "See https://shop.example.com/lamp today"))
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["once-use"].firstMatch.waitForExistence(timeout: 60), "no steps came")
        XCTAssertTrue(app.staticTexts["1. Clean tracking from links"].exists); XCTAssertTrue(any["once-agrees"].firstMatch.exists)
        any["once-use"].firstMatch.tap()
        XCTAssertTrue(any["tool-name"].firstMatch.waitForExistence(timeout: 20), "the editor didn't open")
        XCTAssertTrue(app.staticTexts["1. Clean tracking from links"].waitForExistence(timeout: 10), "the steps didn't arrive in the editor")
    }
    func testTheSameThingTwiceIsSaidAndThePageCloses() throws {
        let a = try file("once-c.txt", "Nothing changed in these words at all"), app = open(a, a), any = app.descendants(matching: .any)
        XCTAssertTrue(any["once-none"].firstMatch.waitForExistence(timeout: 60), "nothing was said")
        XCTAssertFalse(any["once-use"].firstMatch.exists)
        any["once-close"].firstMatch.tap()
        XCTAssertTrue(any["build-show-once"].firstMatch.waitForExistence(timeout: 10), "the page didn't close")
    }
}
