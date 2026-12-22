import XCTest
@testable import HandyTools

/// 30 Nov: a tapped alert must open the page that made it, from closed or from open. The slow real-tap test needs a
/// simulated lock screen and is flaky there; this proves the same routing in milliseconds.
@MainActor
final class AlertOpensPageTests: XCTestCase {
    private let pages = ["medreminder", "planner", "results", "shrinkvideos", "sensors", "rest", "daydiary", "daydiary-record", "light", "gpsdash", "fileviewer", UntangleCheckIns.page]

    override func tearDown() async throws { OpenFromAlert.open = OpenFromAlert.toScreen }

    /// The app's own way of opening a page is the message every screen listens for, carrying the page.
    func testTheScreenIsToldWhichPage() async {
        OpenFromAlert.resetForTests(); OpenFromAlert.screenIsListening()
        var heard: [String] = []
        let t = NotificationCenter.default.addObserver(forName: .openTool, object: nil, queue: nil) { if let s = $0.object as? String { heard.append(s) } }
        OpenFromAlert.go("settings")
        try? await Task.sleep(nanoseconds: 100_000_000)
        XCTAssertEqual(heard, ["settings"])
        NotificationCenter.default.removeObserver(t)
    }

    /// Tenzy closed: the alert arrives before any screen exists, waits, then opens exactly that page once a screen listens.
    func testAlertFromClosedWaitsThenOpensItsPage() async {
        for page in pages {
            OpenFromAlert.resetForTests()
            var heard: [String] = []
            OpenFromAlert.open = { heard.append($0) }
            OpenFromAlert.go(page)
            try? await Task.sleep(nanoseconds: 100_000_000)
            XCTAssertTrue(heard.isEmpty, "\(page): opened before any screen was listening")
            XCTAssertEqual(OpenFromAlert.pending, page, "\(page): the alert wasn't held for the first screen")
            OpenFromAlert.screenIsListening()
            XCTAssertEqual(heard, [page], "\(page): the first screen should be sent to its own page, once")
        }
    }

    /// Tenzy open: the page opens at once.
    func testAlertWhileOpenOpensItsPageAtOnce() async {
        for page in pages {
            OpenFromAlert.resetForTests(); OpenFromAlert.screenIsListening()
            var heard: [String] = []
            OpenFromAlert.open = { heard.append($0) }
            OpenFromAlert.go(page)
            try? await Task.sleep(nanoseconds: 100_000_000)
            XCTAssertEqual(heard, [page], "\(page): didn't open at once")
        }
    }

    /// A Plan My Day step alert opens the plan, not Think it through.
    func testAPlanStepOpensThePlan() { XCTAssertEqual(UntangleCheckIns.page, "untangle") }

    /// Every page an alert can name must be a page Tenzy really has.
    func testEveryAlertNamesARealPage() throws {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyTools")
        let appURL = root.appendingPathComponent("App.swift")
        // #filePath is the absolute path baked at COMPILE time; it doesn't resolve when the test shard
        // runs on a different machine than the build. This is a dev-time coverage lint — skip (don't
        // fail the deploy) when the source tree isn't present; still run fully where the checkout is.
        try XCTSkipUnless(FileManager.default.fileExists(atPath: appURL.path), "source tree not present on this test runner — coverage lint only runs where the checkout is")
        let app = try String(contentsOf: appURL, encoding: .utf8)
        for page in pages { XCTAssertTrue(app.contains("case \"\(page)\""), "no page for \(page)") }
    }
}
