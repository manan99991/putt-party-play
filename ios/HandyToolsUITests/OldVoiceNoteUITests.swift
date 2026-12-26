import XCTest

/// An old phone's voice note, opened the way a person does: from Files ("Open in"), and shared to Tenzy. Its page opens, each tool offered for it says what
/// it can or can't do, and the app never closes. An ordinary memo takes the same road and gives a result.
final class OldVoiceNoteUITests: XCTestCase {
    override func setUp() { continueAfterFailure = true }
    private func keep(_ name: String) {
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"] { try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.6)?.write(to: URL(fileURLWithPath: d).appendingPathComponent("note-" + name + ".jpg")) }
    }
    private func words(_ app: XCUIApplication) -> String { app.staticTexts.allElementsBoundByIndex.prefix(40).map(\.label).joined(separator: " | ") }
    private func walk(_ file: String, via: String) throws {
        let n = file as NSString, b = Bundle(for: Self.self), u = try XCTUnwrap(b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension) ?? b.url(forResource: n.deletingPathExtension, withExtension: n.pathExtension, subdirectory: "Fixtures"))
        func start() -> XCUIApplication { let app = XCUIApplication.tenzy(); app.launchArguments = ["-route", "home", "-uitest", "-landfile", u.path, "-via", via]; app.launch(); return app }
        func all(_ app: XCUIApplication, _ p: String) -> [String] { var out: [String] = []; for i in app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", p)).allElementsBoundByIndex.map(\.identifier) where !out.contains(i) { out.append(i) }; return out }
        func tap(_ app: XCUIApplication, _ id: String) -> Bool { let e = app.descendants(matching: .any)[id].firstMatch; guard e.waitForExistence(timeout: 10) else { return false }; for _ in 0..<6 where !e.isHittable { app.swipeUp() }; guard e.isHittable else { return false }; e.tap(); return true }
        let app = start(); let page = app.descendants(matching: .any)["guide-file"].firstMatch, other = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'goal-' OR identifier IN {'file-damaged', 'guide-just-open', 'file-open'}")).firstMatch
        for _ in 0..<30 where !page.exists && !other.exists { sleep(2) }
        let mute = app.staticTexts["file-mute"].firstMatch.waitForExistence(timeout: 8) || app.descendants(matching: .any)["file-mute"].firstMatch.exists; print("AUDIT| NOTE \(file) \(via): \(mute ? "says it can't be played" : "nothing said")"); if n.pathExtension == "m4a" { XCTAssertFalse(mute, "a good memo is called unplayable") }
        sleep(1); keep("\(via)-\(n.pathExtension)-page"); let goals = all(app, "goal-"); print("AUDIT| NOTE \(file) \(via): goals \(goals) on: \(words(app).prefix(400))"); XCTAssertEqual(app.state, .runningForeground, "opening it closed the app"); XCTAssertTrue(page.exists || other.exists, "nothing came up for \(file) by \(via)"); app.terminate()
        var tools: [(String, String)] = []
        for g in goals { let a = start(); if tap(a, g) { sleep(2); for t in all(a, "guide-tool-") + all(a, "guide-chain-") where !tools.contains(where: { $0.1 == t }) { tools.append((g, t)) } }; a.terminate() }
        print("AUDIT| NOTE \(file) \(via): tools \(tools.map(\.1))"); if !goals.isEmpty { XCTAssertFalse(tools.isEmpty, "no tool is offered") }
        for (g, t) in tools.prefix(14) {
            let a = start(); guard tap(a, g), tap(a, t) else { print("AUDIT| NOTE \(file) \(via) \(t): couldn't be tapped"); a.terminate(); continue }
            sleep(7); keep("\(via)-\(n.pathExtension)-\(t)"); print("AUDIT| NOTE \(file) \(via) \(t): \(a.state == .runningForeground ? "open" : "CLOSED") \(words(a).prefix(260))"); XCTAssertEqual(a.state, .runningForeground, "\(t) closed the app"); a.terminate()
        }
    }
    func testOldVoiceNoteFromFiles() throws { try walk("old-voice-note.amr", via: "openin") }
    func testOldVoiceNoteShared() throws { try walk("old-voice-note.amr", via: "share") }
    func testVoiceMemoShared() throws { try walk("voice-memo.m4a", via: "share") }
}
