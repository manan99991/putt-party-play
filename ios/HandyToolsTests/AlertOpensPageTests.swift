import XCTest
@testable import HandyTools

/// 30 Nov: a tapped alert must open the page that made it, from closed or from open. The slow real-tap test needs a
/// simulated lock screen and is flaky there; this proves the same routing in milliseconds.
@MainActor
final class AlertOpensPageTests: XCTestCase {
    private let pages = ["medreminder", "planner", "results", "shrinkvideos", "sensors", "rest", "daydiary", "daydiary-record", "light", "gpsdash", "fileviewer"]

    /// Tenzy closed: the alert arrives before any screen exists, waits, then opens exactly that page once a screen listens.
    func testAlertFromClosedWaitsThenOpensItsPage() async {
        for page in pages {
            OpenFromAlert.resetForTests()
            var heard: [String] = []
            let t = NotificationCenter.default.addObserver(forName: .openTool, object: nil, queue: nil) { if let s = $0.object as? String { heard.append(s) } }
            OpenFromAlert.go(page)
            try? await Task.sleep(nanoseconds: 100_000_000)
            XCTAssertTrue(heard.isEmpty, "\(page): opened before any screen was listening")
            XCTAssertEqual(OpenFromAlert.pending, page, "\(page): the alert wasn't held for the first screen")
            OpenFromAlert.screenIsListening()
            XCTAssertEqual(heard, [page], "\(page): the first screen should be sent to its own page, once")
            NotificationCenter.default.removeObserver(t)
        }
    }

    /// Tenzy open: the page opens at once.
    func testAlertWhileOpenOpensItsPageAtOnce() async {
        for page in pages {
            OpenFromAlert.resetForTests(); OpenFromAlert.screenIsListening()
            var heard: [String] = []
            let t = NotificationCenter.default.addObserver(forName: .openTool, object: nil, queue: nil) { if let s = $0.object as? String { heard.append(s) } }
            OpenFromAlert.go(page)
            try? await Task.sleep(nanoseconds: 100_000_000)
            XCTAssertEqual(heard, [page], "\(page): didn't open at once")
            NotificationCenter.default.removeObserver(t)
        }
    }

    /// Every page an alert can name must be a page Tenzy really has.
    func testEveryAlertNamesARealPage() throws {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyTools")
        let app = try String(contentsOf: root.appendingPathComponent("App.swift"), encoding: .utf8)
        for page in pages { XCTAssertTrue(app.contains("case \"\(page)\""), "no page for \(page)") }
    }
}
