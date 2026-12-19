import XCTest

/// The permanent "no timer on instant" gate (Manan: "I do not want a timer counter on tools").
///
/// Opening a tool must be instant — the landing screen must never greet the user with a blocking "Opening…/
/// Converting…/Starting…/Preparing…" spinner before they've done anything. Real work that takes time may show a
/// determinate progress bar *after* the user starts it; this gate only catches the smell the owner hates: a timer
/// or stuck spinner the moment a tool opens.
///
/// It opens a focused set — every Phone-shelf tool, the file opener, and the heavy input tools where such a smell
/// would live — and fails if any forbidden label is on the bare landing. A fast predicate query (not a full-tree
/// snapshot) keeps it quick, so it adds little to the build-check budget.
final class NoInstantTimerTests: XCTestCase {

    /// Tools whose landing must be instant. Covers the owner's reported areas plus the tools most likely to fake a
    /// timer on open; the every-tool crash check (ToolSmokeTests) already opens all the rest.
    private static let tools = [
        "contacts", "findphone", "gpsdash", "vault", "cleaner", "shrinkvideos", "shrinkphotos",
        "fileviewer", "translate", "thinking", "textstudio", "menu", "seeread", "identify",
        "audiostudio", "speechnotes", "planner", "brief", "daydiary", "medreminder",
    ]

    override func setUp() { continueAfterFailure = true }

    func testOpeningAToolNeverShowsATimerOrStuckSpinner() {
        for id in Self.tools { XCTContext.runActivity(named: "NOTIMER \(id)") { _ in
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", id, "-uitest"]
            app.launch()
            guard app.wait(for: .runningForeground, timeout: 25) else { return XCTFail("\(id): did not open") }
            sleep(2)   // let the landing settle; any transient open-spinner has long cleared by now
            // A fast predicate query for the exact labels Tenzy's spinners use while working.
            let p = NSPredicate(format: "label CONTAINS 'Opening…' OR label CONTAINS 'Converting' OR label CONTAINS 'Starting…' OR label CONTAINS 'Preparing…'")
            let spinner = app.staticTexts.matching(p).firstMatch
            XCTAssertFalse(spinner.exists, "\(id): the landing shows a working spinner \"\(spinner.label)\" with no input — opening a tool must be instant")
            app.terminate()
        } }
    }
}
