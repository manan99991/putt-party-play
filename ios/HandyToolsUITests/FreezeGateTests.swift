import XCTest

/// The permanent "no freeze" gate (Manan's one standing demand: the app must never freeze — not for minutes on a
/// menu, not for a second on a tool, not ever). It drives the heaviest screens the way a user would and reads
/// `FreezeWatch.maxStallMs` — the longest the main thread was ever busy — straight off the running app. If any
/// screen blocks the main thread past the bar, the build fails and names the screen.
///
/// The bar is 1800 ms — the exact threshold the on-device watchdog (`Diagnostics`) uses to call the UI "unresponsive"
/// on a real phone. A stall that long is unambiguously a freeze (the owner's complaints were multi-second and
/// multi-minute), and keeping clear of the normal cost of a cold launch plus a heavy first layout on a busy CI Mac
/// means a smooth app stays green — this gate must catch real freezes, never break a healthy build.
final class FreezeGateTests: XCTestCase {

    private let barMs = 1800

    override func setUp() { continueAfterFailure = true }

    /// Open `route`, let it settle, scroll it both ways (where heavy work tends to hide), then read the worst stall.
    private func drive(_ route: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", route, "-uitest"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25), "\(route): did not reach foreground", file: file, line: line)
        sleep(1)                                   // let first layout and any .task / onAppear work land
        app.swipeUp(); app.swipeDown()             // force list/grid layout, where a sync decode or scan would stall
        _ = app.debugDescription
        XCTAssertEqual(app.state, .runningForeground, "\(route): left the foreground (crash)", file: file, line: line)

        let readout = app.descendants(matching: .any).matching(identifier: "freeze.maxms").firstMatch
        XCTAssertTrue(readout.waitForExistence(timeout: 5), "\(route): no freeze readout — FreezeWatch not wired", file: file, line: line)
        let ms = Int(readout.label) ?? -1
        let trail = readout.value as? String ?? "", load = Self.load
        print("FREEZE| \(route) maxStallMs=\(ms) (\(trail)); \(load)")
        XCTAssertGreaterThanOrEqual(ms, 0, "\(route): freeze readout unreadable (got '\(readout.label)')", file: file, line: line)
        XCTAssertLessThan(ms, barMs, "\(route): the main thread was blocked \(ms) ms (bar \(barMs) ms) — a freeze; stalls: \(trail); \(load)", file: file, line: line)
        app.terminate()
    }

    /// How busy the Mac was, so a slow app and a busy Mac can be told apart.
    private static var load: String {
        var l = [Double](repeating: 0, count: 3); getloadavg(&l, 3)
        return String(format: "Mac load %.1f, %.1f, %.1f", l[0], l[1], l[2])
    }

    func testHomeNeverFreezes() { drive("home") }

    /// The Phone hub screen itself (the shelf the owner reported a freeze on), then every tool on it.
    func testPhoneHubNeverFreezes() { drive("category-phone") }

    func testPhoneShelfToolsNeverFreeze() {
        for r in ["contacts", "findphone", "gpsdash", "vault"] { drive(r) }
    }

    /// Free up space — Cleaner and the two Shrink tools scan storage, the classic place a sync scan locks the UI.
    func testFreeUpSpaceNeverFreezes() {
        for r in ["cleaner", "shrinkvideos", "shrinkphotos"] { drive(r) }
    }

    /// File options / File opener — opening a handed-over file must never stall (the .vob report).
    func testFileOptionsNeverFreezes() { drive("fileviewer") }

    /// Startup itself: a cold launch must reach the first interactive paint without ever blocking the main thread
    /// (the branded launch screen the shell worker is adding must not hide a startup hang). Launches to Home with no
    /// deep-link route, waits for an interactive element (the search field) to be hittable, then checks the worst
    /// main-thread stall since the very first line of app init stayed under the bar.
    func testColdLaunchToFirstPaintNeverHangs() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25), "cold launch did not reach the foreground")
        // First interactive paint: an element the user can act on is on screen and hittable.
        let search = app.textFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 20), "cold launch never reached an interactive Home — a startup hang")
        let readout = app.descendants(matching: .any).matching(identifier: "freeze.maxms").firstMatch
        XCTAssertTrue(readout.waitForExistence(timeout: 5), "startup: no freeze readout — FreezeWatch not wired")
        let ms = Int(readout.label) ?? -1
        let trail = readout.value as? String ?? "", load = Self.load
        print("FREEZE| coldlaunch maxStallMs=\(ms) (\(trail)); \(load)")
        XCTAssertGreaterThanOrEqual(ms, 0, "startup: freeze readout unreadable (got '\(readout.label)')")
        XCTAssertLessThan(ms, barMs, "startup: the main thread was blocked \(ms) ms (bar \(barMs) ms) during launch — a startup freeze; stalls: \(trail); \(load)")
        app.terminate()
    }
}
