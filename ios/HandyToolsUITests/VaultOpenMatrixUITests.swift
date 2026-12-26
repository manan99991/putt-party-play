import XCTest

/// 26 Dec (Manan, 1.2.71/1.2.72): opening a video kept in the Vault showed a blank sheet with only "Couldn't open this item.".
/// The vault matrix on the real screen: one of every kind of file is locked into a test Vault (never the real one), the app is
/// closed and opened again, and every item must open in a real viewer — a video or a song playing, a photo, a PDF or text in
/// Quick Look — or, for a file nothing can show, say why with Export and Tell the developer. Every viewer closes with its Close button.
final class VaultOpenMatrixUITests: XCTestCase {
    override func setUp() { continueAfterFailure = true }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); a.name = name; a.lifetime = .keepAlways; add(a)
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] {
            try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: d).appendingPathComponent("vault-" + name.replacingOccurrences(of: " ", with: "-") + ".png"))
        }
    }

    private func launch(seed: Bool) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "vault", "-uitest", "-vaulttest"] + (seed ? ["-vaultseed"] : [])
        app.launch()
        let unlock = app.buttons["Unlock"].firstMatch
        XCTAssertTrue(unlock.waitForExistence(timeout: 30), "no Unlock button")
        unlock.tap()
        return app
    }

    private func row(_ app: XCUIApplication, _ title: String) -> XCUIElement {
        let t = app.staticTexts[title].firstMatch
        for _ in 0..<12 where !(t.exists && t.isHittable) { app.swipeUp() }
        return t
    }

    func testEveryFormatOpensAfterARelaunch() {
        // 1) Add one of everything.
        var app = launch(seed: true)
        XCTAssertTrue(app.staticTexts["Seed MOV video"].waitForExistence(timeout: 90), "the test Vault was not filled")
        shot("00-list-after-adding")
        app.terminate()

        // 2) A fresh launch: everything must still be there and open.
        app = launch(seed: false)
        XCTAssertTrue(app.staticTexts["Seed MOV video"].waitForExistence(timeout: 30), "items gone after a relaunch")
        shot("01-list-after-relaunch")

        let players = ["Seed MOV video", "Seed MP4 video", "Seed M4V video", "Seed HEVC video", "Seed video named wrong", "Seed video no ending", "Seed WAV audio"]
        let pictures = ["Seed JPG photo", "Seed HEIC photo"]
        let docs = ["Seed PDF", "Seed text file"]
        var n = 2
        for title in players + pictures + docs + ["Seed broken file"] {
            let r = row(app, title)
            guard r.exists else {
                // The HEVC sample needs a simulator that can encode HEVC; a missing one is noted, not hidden.
                if title == "Seed HEVC video" { print("DIAG| vault \(title): not made on this simulator"); continue }
                XCTFail("\(title): not in the list"); continue
            }
            r.tap()
            XCTAssertFalse(app.staticTexts["Couldn't open this item."].waitForExistence(timeout: 2), "\(title): the bare blank sheet is back")
            if players.contains(title) {
                XCTAssertTrue(app.descendants(matching: .any)["vault-viewer-player"].waitForExistence(timeout: 20), "\(title): no player")
                let time = app.descendants(matching: .any)["vault-viewer-time"]
                let deadline = Date().addingTimeInterval(8)
                var played = 0.0
                while Date() < deadline { played = Double(time.value as? String ?? "") ?? 0; if played >= 0.8 { break }; usleep(250_000) }
                XCTAssertGreaterThanOrEqual(played, 0.8, "\(title): the player didn't play")
                print("DIAG| vault \(title): playing at \(played) s")
            } else if pictures.contains(title) {
                XCTAssertTrue(app.images["vault-viewer-picture"].waitForExistence(timeout: 20), "\(title): no picture")
            } else if docs.contains(title) {
                XCTAssertTrue(app.descendants(matching: .any)["vault-viewer-doc"].waitForExistence(timeout: 20), "\(title): no document viewer")
                sleep(2)   // Quick Look draws the page
            } else {
                XCTAssertTrue(app.staticTexts["vault-viewer-why"].waitForExistence(timeout: 20), "\(title): no reason shown")
                XCTAssertTrue(app.buttons["vault-viewer-export"].exists, "\(title): no Export")
                XCTAssertTrue(app.buttons["vault-viewer-tell"].exists, "\(title): no Tell the developer")
            }
            shot(String(format: "%02d-", n) + title); n += 1
            let close = app.buttons["vault-viewer-close"].firstMatch
            XCTAssertTrue(close.waitForExistence(timeout: 5), "\(title): no Close button")
            close.tap()
            XCTAssertTrue(close.waitForNonExistence(timeout: 8), "\(title): Close didn't close")
        }
        app.terminate()
    }
}
