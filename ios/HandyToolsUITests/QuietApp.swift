import XCTest

extension XCUIApplication {
    /// Tenzy, launched without Xcode's log mirroring.
    ///
    /// 5 Dec: the UI-test tool reads the screen from inside the app, on its main thread, and every attribute it reads
    /// writes a log line that Xcode copies to the console (`_os_log_impl_mirror_to_stderr`). On busy screens that copying
    /// made one screen read take over a minute: "Timed out while evaluating UI query" in the heavy-video, business-card
    /// and every-tool tests, which looked like the app freezing. Real phones never mirror logs, so turning it off makes
    /// the test see the app as a person would. Every test makes the app through this.
    static func tenzy() -> XCUIApplication {
        clearLeftover()
        let app = XCUIApplication()
        app.launchEnvironment["OS_ACTIVITY_DT_MODE"] = "NO"
        return app
    }

    /// 24 Dec: a unit test that puts a reminder back makes iPhone ask about notifications, and that box stays on the screen, over the app, into the
    /// next tests: the password question was behind it. One left from before is answered before the app is opened; one that comes up during a
    /// test stays, as it would for a person.
    static func clearLeftover() {
        let left = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch
        guard left.exists else { return }
        print("DIAG| alerts: left over from before: \(left.label)")
        // Two can lie on top of each other (24 Dec): each is answered.
        for _ in 0..<4 { let yes = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons.matching(NSPredicate(format: "label == 'Allow'")).firstMatch; guard yes.exists else { break }; yes.tap(); sleep(1) }
    }

    /// Closes the app between tools in the long real-file loops. 8 Dec: on a busy build machine the simulator
    /// sometimes can't stop the app in time ("Failed to terminate com.tenzy.toolkit"), after every tool had already
    /// passed (runs 47905138432, 47967958930). That is the machine, not the app, so it is noted, not counted, and the
    /// next launch decides: if the app then doesn't open, the loop still records it as a failure.
    func closeBetweenTools() {
        let options = XCTExpectedFailure.Options(); options.isStrict = false
        XCTExpectFailure("the simulator was slow to stop the app", options: options) { terminate() }
        if state != .notRunning {
            print("DIAG| app still \(state.rawValue) after terminate; waiting")
            _ = wait(for: .notRunning, timeout: 20)
        }
    }

    /// Launches for the next tool; a "Failed to terminate" left over from the last one is noted, not counted.
    func launchForNextTool() {
        let options = XCTExpectedFailure.Options(); options.isStrict = false
        XCTExpectFailure("the simulator was slow to stop the previous app", options: options) { launch() }
    }
}
