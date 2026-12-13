import XCTest

/// Screenshots for the visual check, taken by the test runner (which always installs the app — the plain
/// `simctl install` timed out on cold simulators and every "screenshot" was the home screen). Runs only when the
/// screenshot workflow passes SHOTS_DIR and SHOTS_ROUTES; skipped in the normal test gate.
final class ScreenshotTests: XCTestCase {
    func testScreenshotEachRoute() throws {
        let env = ProcessInfo.processInfo.environment
        guard let dir = env["SHOTS_DIR"], let routes = env["SHOTS_ROUTES"], !routes.isEmpty else { throw XCTSkip("screenshots only in the screenshot workflow") }
        let mode = env["SHOTS_MODE"] ?? "light"
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        func save(_ name: String) {
            let png = XCUIScreen.main.screenshot().pngRepresentation
            try? png.write(to: URL(fileURLWithPath: dir).appendingPathComponent("\(mode)-\(name).png"))
        }
        for r in routes.split(separator: " ").map(String.init) {
            let app = XCUIApplication.tenzy()
            // Store shots of Video Studio with effects on (11 Dec): "fx-faces" etc. open the studio with a preset.
            let fx = ["fx-faces": "funny=bighead,sparkle=confetti,tab=funny",
                      "fx-era": "era=vhs,tab=era",
                      "fx-bg": "background=night,funny=sunglasses,tab=background",
                      "fx-stack": "funny=crown,look=golden,light=leak,sparkle=hearts,tab=look"][r]
            app.launchArguments = ["-screenshots", "-uitest", "-sample", "-route", fx == nil ? r : "celebrate"] + (fx.map { ["-fx", $0] } ?? [])
            // "home-lived" (12 Dec): Home the way a real phone has it — a parked car and today's cards up — not the
            // empty first-visit Home the store shots use (a card up once left a gap that no shot caught).
            if r == "home-lived" { app.launchArguments = ["-uitest", "-seedcar", "-sample", "-route", "home"] }
            app.launch()
            guard app.wait(for: .runningForeground, timeout: 30) else { continue }
            // A system prompt (speech, photos…) is answered with Allow first, so it doesn't sit over every picture.
            let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            func allow() { for l in ["Allow", "OK", "Allow Full Access", "Allow While Using App"] where sb.alerts.buttons[l].exists { sb.alerts.buttons[l].firstMatch.tap(); break } }
            sleep(1); allow()
            if r.hasPrefix("run-") {
                // A ready-made tool works on its sample: the working card first, then the finished screen.
                sleep(2); allow(); save(r + "-a-working")
                sleep(10); allow(); save(r + "-b-done")
                // Then the end of the finished screen, where Save and Share are.
                let keep = app.descendants(matching: .any)["keep-save"]
                for _ in 0..<6 where !(keep.exists && keep.isHittable) { app.swipeUp(); usleep(400_000) }
                save(r + "-c-end")
            } else if fx != nil {
                _ = app.descendants(matching: .any)["celebrate-applied"].waitForExistence(timeout: 90)
                sleep(12); allow(); save(r)
            } else if let ready = ["guidevideo": "video-header", "celebrate": "fx-vibe-cinematic", "post": "post-pick", "contacts": "contacts-finder"][r] {
                // Pages that first make a sample video: wait for it, then let the pictures fill in.
                _ = app.descendants(matching: .any)[ready].waitForExistence(timeout: 60)
                sleep(4); allow(); save(r)
                if r == "celebrate" {
                    // The other tabs too, so every part of the studio is seen.
                    for tab in ["look", "light", "celebrate"] {
                        let b = app.buttons["fx-tab-\(tab)"]
                        if b.exists { b.tap(); sleep(4); save("celebrate-\(tab)") }
                    }
                }
            } else {
                sleep(6); allow(); save(r)
            }
            app.terminate()
        }
    }
}
