import XCTest

/// Launch blocker (14 Dec, build 1797245400): the Vault's Unlock button showed a countdown and could
/// hang, and "instant" tools showed a ticking clock on open. The rule (gold book C3 / defect-patterns
/// #16): a timer or progress belongs ONLY on genuine long work — never on opening a tool or unlocking.
///
/// These checks open the Vault and a set of instant tools and assert:
///   1. the screen reaches the foreground and STAYS responsive (no freeze/hang),
///   2. the Vault's Unlock (Face ID) action is present and carries no countdown text,
///   3. no instant screen shows a working clock / progress ("Working…", "… left", "Finishing up",
///      "Almost done") — those strings come only from ToolProgressBar, which belongs on real work.
final class VaultNoTimerTests: XCTestCase {

    /// Any text produced by ToolProgressBar's status line — none of it may appear on an instant screen.
    private static let progressPhrases = ["Working", "left ·", "left", "Finishing up", "Almost done"]

    override func setUp() { continueAfterFailure = true }

    /// The Vault opens on its locked screen with an instant Face ID Unlock — no countdown, no hang.
    func testVaultUnlockOpensInstantWithNoTimer() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "vault", "-uitest"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "Vault did not reach foreground")

        // The locked screen shows an Unlock action. (Face ID itself is modal + not meaningfully
        // exercisable on a CI simulator; this asserts the button and that nothing counts down.)
        let unlock = app.buttons["Unlock"].firstMatch
        XCTAssertTrue(unlock.waitForExistence(timeout: 12), "Vault locked screen has no Unlock button")

        // No countdown anywhere on the Unlock screen: no static text is a bare clock (m:ss / mm:ss) and
        // no progress phrase is present. The screen must simply sit, ready, until Face ID is tapped.
        for t in app.staticTexts.allElementsBoundByIndex where t.exists {
            let s = t.label
            XCTAssertFalse(isClock(s), "Vault Unlock screen shows a countdown/clock: \"\(s)\"")
            for p in Self.progressPhrases {
                XCTAssertFalse(s.contains(p), "Vault Unlock screen shows a working timer: \"\(s)\"")
            }
        }

        // Dwell, then confirm it is still alive and still interactive — the hang (main-thread decrypt
        // of the index after Face ID) must never reach the UI. The locked screen never decrypts, so it
        // must stay responsive the whole time.
        Thread.sleep(forTimeInterval: 3)
        XCTAssertEqual(app.state, .runningForeground, "Vault froze/crashed on its locked screen")
        XCTAssertTrue(unlock.isHittable, "Vault Unlock button went unresponsive (freeze)")
        app.terminate()
    }

    /// Instant tools (open with no work) must never show a ticking clock / progress bar on open.
    func testInstantToolsShowNoClockOnOpen() {
        // Flashlight, QR & Wi-Fi scanner, and the Vault locked screen all open immediately.
        for id in ["light", "qrwifi", "vault"] {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", id, "-uitest"]
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "\(id): did not reach foreground")
            // Give any (wrongly-shown) working clock time to tick past its "appear" and 3-second marks.
            Thread.sleep(forTimeInterval: 4)
            XCTAssertEqual(app.state, .runningForeground, "\(id): froze on open")
            for t in app.staticTexts.allElementsBoundByIndex where t.exists {
                for p in Self.progressPhrases {
                    XCTAssertFalse(t.label.contains(p), "\(id): shows a working timer on open: \"\(t.label)\"")
                }
            }
            app.terminate()
        }
    }

    /// A string that is only a clock, e.g. "0:03", "1:20", "00:30" — a countdown has no business here.
    private func isClock(_ s: String) -> Bool {
        let trimmed = s.trimmingCharacters(in: .whitespaces)
        return trimmed.range(of: "^\\d{1,2}:\\d{2}$", options: .regularExpression) != nil
    }
}
