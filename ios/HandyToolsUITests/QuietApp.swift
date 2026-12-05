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
        let app = XCUIApplication()
        app.launchEnvironment["OS_ACTIVITY_DT_MODE"] = "NO"
        return app
    }
}
