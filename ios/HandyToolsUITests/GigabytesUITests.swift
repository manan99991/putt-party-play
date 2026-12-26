import XCTest

/// 25 Dec batch, on a real file: a heavy clip goes into Photos, Free up gigabytes finds it, shows the phone's free space,
/// a time left, the result as soon as it lands, the side-by-side compare, Keep (iPhone's own delete prompt), then free
/// space before and after with the honest Recently Deleted line. Pictures go to LOOKS_DIR when the looks workflow runs it.
final class GigabytesUITests: XCTestCase {
    private var dir: String? { ProcessInfo.processInfo.environment["LOOKS_DIR"] }
    private var n = 0
    private func shot(_ app: XCUIApplication, _ name: String) {
        n += 1
        let a = XCTAttachment(screenshot: app.screenshot()); a.name = name; a.lifetime = .keepAlways; add(a)
        if let dir { try? app.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent(String(format: "g%02d-%@.png", n, name))) }
    }

    func testFreeUpGigabytesOnARealVideo() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "reclaim", "-uitest", "-seedheavyvideo", "-seedfileclip"]
        addUIInterruptionMonitor(withDescription: "photos") { alert in
            for b in ["Delete", "Allow Full Access", "Allow", "OK"] where alert.buttons[b].exists { alert.buttons[b].tap(); return true }
            return false
        }
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["reclaim-free"].firstMatch.waitForExistence(timeout: 60), "free space isn't shown before the run")
        shot(app, "start")
        any["reclaim-find"].firstMatch.tap()
        let run = app.buttons["reclaim-run"].firstMatch
        XCTAssertTrue(run.waitForExistence(timeout: 240), "the scan found nothing to shrink")
        for _ in 0..<4 where !run.isHittable { app.swipeUp(velocity: .slow) }
        shot(app, "picked")
        // Files join the same batch: the clip saved in Tenzy's own files is listed with the Photos.
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Big clip'")).firstMatch.exists || app.buttons.matching(NSPredicate(format: "label CONTAINS 'Big clip'")).firstMatch.exists,
                      "the big file isn't in the batch")
        run.tap()
        XCTAssertTrue(any["reclaim-eta"].firstMatch.waitForExistence(timeout: 30), "no time left while working")
        shot(app, "working")
        // The result shows as soon as it's made (live while others run, or on the results card when it was the only one).
        let preview = any["reclaim-preview"].firstMatch
        XCTAssertTrue(preview.waitForExistence(timeout: 900), "no result was shown")
        shot(app, "result")
        for _ in 0..<4 where !preview.isHittable { app.swipeUp(velocity: .slow) }
        // Videos open side by side (original | new, playing together); photos open the New / Original look. A video row
        // is looked for first, since the simulator's library also holds big photos.
        let rows = any.matching(identifier: "reclaim-preview")
        var sawVideo = false
        for i in 0..<min(rows.count, 8) {
            let r = rows.element(boundBy: i)
            for _ in 0..<4 where !r.isHittable { app.swipeUp(velocity: .slow) }
            guard r.isHittable else { continue }
            r.tap()
            if any["compare-original"].firstMatch.waitForExistence(timeout: 8) {
                XCTAssertTrue(any["compare-new"].firstMatch.exists, "the new copy isn't beside the original")
                sleep(3); shot(app, "compare-video"); sawVideo = true
                any["compare-done"].firstMatch.tap()
                break
            }
            if i == 0 { shot(app, "compare-photo") }
            app.buttons["Done"].firstMatch.tap()
            sleep(1)
        }
        XCTAssertTrue(sawVideo, "the heavy clip's side-by-side compare never opened")
        let keep = app.buttons.matching(NSPredicate(format: "identifier IN %@", ["reclaim-keep-all", "reclaim-keep-now"])).firstMatch
        XCTAssertTrue(keep.waitForExistence(timeout: 900), "Keep isn't offered")
        for _ in 0..<4 where !keep.isHittable { app.swipeUp(velocity: .slow) }
        keep.tap()
        // iPhone's own "Allow Tenzy to delete N items?" is drawn by the system: answer it there.
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<3 {
            let del = sb.buttons["Delete"].firstMatch
            if del.waitForExistence(timeout: 15) { shot(app, "delete-prompt"); del.tap(); break }
            let inApp = app.alerts.buttons["Delete"].firstMatch
            if inApp.exists { inApp.tap(); break }
        }
        let ok = any["deleted-ok"].firstMatch
        if ok.waitForExistence(timeout: 20) { shot(app, "recoverable-notice"); ok.tap() }
        let ba = any["reclaim-before-after"].firstMatch
        XCTAssertTrue(ba.waitForExistence(timeout: 60), "free space before and after isn't shown")
        XCTAssertTrue(any["reclaim-honest"].firstMatch.exists, "the Recently Deleted line is missing")
        shot(app, "done")
    }

    func testCrashReportsInHelp() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "settings", "-uitest"]
        app.launch()
        let row = app.descendants(matching: .any)["settings-crashes"].firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 60))
        for _ in 0..<6 where !row.isHittable { app.swipeUp(velocity: .slow) }
        row.tap()
        XCTAssertTrue(app.descendants(matching: .any)["crash-summary"].firstMatch.waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["crash-send"].firstMatch.exists, "no Send to developer")
        shot(app, "crashes")
    }

    func testMostLovedStartsWithTheThreeDefaults() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-uitest"]
        app.launch()
        let first = app.descendants(matching: .any)["home-browse"].firstMatch
        XCTAssertTrue(first.waitForExistence(timeout: 60), "Home didn't open")
        for t in ["Audio to transcript", "Free up gigabytes", "Contacts clean-up"] {
            XCTAssertTrue(app.staticTexts[t].firstMatch.waitForExistence(timeout: 5), "\(t) isn't in Most loved")
        }
        shot(app, "home")
    }

    /// Owner rule (26 Dec): a long job runs at the same pace with Tenzy in the background as in front (within 10%) and runs
    /// to the end. The same batch is run twice: once watched, once with Tenzy sent to the Home Screen the moment it starts.
    func testSamePaceInTheBackground() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "reclaim", "-uitest", "-seedheavyvideo"]
        app.launch()
        let any = app.descendants(matching: .any)
        var front = 0.0
        func runOnce(background: Bool) -> Double {
            let find = app.buttons["reclaim-find"].firstMatch
            XCTAssertTrue(find.waitForExistence(timeout: 60)); find.tap()
            let run = app.buttons["reclaim-run"].firstMatch
            XCTAssertTrue(run.waitForExistence(timeout: 240))
            for _ in 0..<4 where !run.isHittable { app.swipeUp(velocity: .slow) }
            run.tap()
            if background { XCUIDevice.shared.press(.home) }
            let took = any["reclaim-took"].firstMatch
            if background {
                // Away for as long as it can take, then back to read the run's own clock (set when it ended).
                sleep(UInt32(max(30, front * 1.5 + 10)))
                app.activate()
            }
            XCTAssertTrue(took.waitForExistence(timeout: 900), "the run didn't end")
            return Double(took.label) ?? Double((took.value as? String) ?? "") ?? -1
        }
        front = runOnce(background: false)
        let again = app.buttons["Start over"].firstMatch
        for _ in 0..<6 where !again.isHittable { app.swipeUp(velocity: .slow) }
        again.tap()
        let back = runOnce(background: true)
        print("PACE| front \(front) s, back \(back) s")
        XCTAssertGreaterThan(front, 0)
        XCTAssertLessThanOrEqual(back, front * 1.10 + 2, "in the background it took \(back) s against \(front) s in front")
        shot(app, "pace")
    }
}
