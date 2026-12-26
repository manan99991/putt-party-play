import XCTest

/// "When I slide my fingers on here, why are multiple files not selected?" (Manan, 26 Dec, on Apple's picker): Tenzy's own grid is
/// what opens wherever several photos or videos can be picked, and one slide of a finger across six of them picks all six.
final class MediaGridUITests: XCTestCase {
    private func shot(_ app: XCUIApplication, _ name: String) {
        let s = app.screenshot()
        let a = XCTAttachment(screenshot: s); a.name = name; a.lifetime = .keepAlways; add(a)
        if let dir = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? s.pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent("\(name).png")) }
    }

    func testSlideAcrossSixPicksSix() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "zipmaker", "-uitest", "-seedmany"]
        app.launch()
        let open = app.buttons["zip-photos"]
        XCTAssertTrue(open.waitForExistence(timeout: 25), "Zip's Add photos is missing")
        open.tap()
        let cells = app.buttons.matching(identifier: "media-cell")
        XCTAssertTrue(cells.firstMatch.waitForExistence(timeout: 25), "Tenzy's grid didn't open (Apple's picker may still be used)")
        sleep(2)
        shot(app, "media-grid-open")
        // The cells in reading order, by where they are on screen.
        let shown = (0..<min(cells.count, 24)).map { cells.element(boundBy: $0) }.filter { $0.isHittable }
        let ordered = shown.sorted { ($0.frame.midY, $0.frame.midX) < ($1.frame.midY, $1.frame.midX) }
        let rows = Dictionary(grouping: ordered) { Int(($0.frame.midY / 10).rounded()) }.sorted { $0.key < $1.key }.map { $0.value.sorted { $0.frame.minX < $1.frame.minX } }
        XCTAssertGreaterThanOrEqual(rows.count, 2, "fewer than two rows of photos"); guard rows.count >= 2, rows[0].count >= 4 else { return }
        // From the first photo across the row and down to the second of the next row: six in reading order.
        let from = rows[0][0].coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.5))
        let to = rows[1][1].coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5))
        from.press(forDuration: 0.05, thenDragTo: to)
        sleep(1)
        shot(app, "media-grid-six-picked")
        let count = app.staticTexts["media-count"]
        XCTAssertTrue(count.waitForExistence(timeout: 5))
        XCTAssertEqual(count.value as? String, "6", "one slide across six picked: \(count.label) — \(app.buttons["media-use"].value as? String ?? "")")
        // Sliding back over the last two unpicks them.
        let back = rows[1][1].coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5))
        back.press(forDuration: 0.05, thenDragTo: rows[1][0].coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.5)))
        sleep(1)
        XCTAssertEqual(count.value as? String, "4", "sliding back didn't unpick: \(count.label)")
        shot(app, "media-grid-slide-back")
    }
}
