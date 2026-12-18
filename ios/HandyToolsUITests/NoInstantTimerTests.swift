import XCTest

/// The permanent "no timer on instant" gate (Manan: "I do not want a timer counter on tools").
///
/// Opening a tool must be instant — the landing screen must never greet the user with a countdown clock or a
/// blocking "Opening…/Converting…/Starting…" spinner before they've done anything. Real work that takes time is
/// allowed to show a determinate progress bar with a time estimate *after* the user starts it — this gate only
/// catches the smell the owner hates: a tool that puts a timer or a stuck spinner up the moment it opens.
///
/// It opens every tool the way the smoke suite does, lets it settle, and fails if any of these appear on the bare
/// landing:
///   • "Opening…", "Converting", "Starting…", "Preparing…" — the labels Tenzy's spinners use while working;
///   • a mm:ss countdown clock (e.g. "0:30", "2:00 left").
/// These never belong on a landing with no input, so matching one is a real bug, not CI jitter.
final class NoInstantTimerTests: XCTestCase {

    private static let forbiddenLabels = ["Opening…", "Converting", "Starting…", "Preparing…"]
    private static let clock = try! NSRegularExpression(pattern: #"\b\d{1,2}:\d{2}\b"#)

    override func setUp() { continueAfterFailure = true }

    private func check(_ range: Range<Int>) {
        let ids = Array(ToolSmokeTests.toolIDs[min(range.lowerBound, ToolSmokeTests.toolIDs.count)..<min(range.upperBound, ToolSmokeTests.toolIDs.count)])
        for id in ids { XCTContext.runActivity(named: "NOTIMER \(id)") { _ in
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", id, "-uitest"]
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25), "\(id): did not open")
            sleep(2)   // let the landing settle; any transient open-spinner has long cleared by now
            // Read every on-screen label once.
            let labels = app.staticTexts.allElementsBoundByIndex.compactMap { $0.exists ? $0.label : nil }
            for l in labels {
                for bad in Self.forbiddenLabels where l.contains(bad) {
                    XCTFail("\(id): the landing shows a working spinner \"\(l)\" with no input — opening a tool must be instant")
                }
                let r = NSRange(l.startIndex..., in: l)
                if l.lowercased().contains("left"), Self.clock.firstMatch(in: l, range: r) != nil {
                    XCTFail("\(id): the landing shows a countdown clock \"\(l)\" with no input — no timer on a tool that just opened")
                }
            }
            app.terminate()
        } }
    }

    func testNoInstantTimerPart1() { check(0..<18) }
    func testNoInstantTimerPart2() { check(18..<36) }
    func testNoInstantTimerPart3() { check(36..<54) }
    func testNoInstantTimerPart4() { check(54..<72) }
    func testNoInstantTimerPart5() { check(72..<95) }
}
