import XCTest
import UIKit

/// The same list typed into Home by hand, as a person would, each plan built.
final class UiPassUITests: XCTestCase {
    private func el(_ a: XCUIApplication, _ id: String) -> XCUIElement { a.descendants(matching: .any)[id].firstMatch }
    private func words(_ a: XCUIApplication) -> String {
        guard let s = try? a.snapshot() else { return "?" }
        var o: [String] = []; func go(_ e: XCUIElementSnapshot) { if [.staticText, .button].contains(e.elementType), !e.label.isEmpty, o.last != e.label { o.append(e.label) }; e.children.forEach(go) }
        go(s); return o.joined(separator: " | ")
    }
    func testFirstPart() throws { try go(0..<27) }
    func testSecondPart() throws { try go(27..<54) }
    func testThirdPart() throws { try go(54..<80) }
    private func go(_ part: Range<Int>) throws {
        continueAfterFailure = true; executionTimeAllowance = 2400
        let dir = URL(fileURLWithPath: ProcessInfo.processInfo.environment["SHOTS_DIR"] ?? NSTemporaryDirectory())
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "up-listu", withExtension: "txt"))
        let all = String(decoding: try XCTUnwrap(Data(base64Encoded: String(contentsOf: u, encoding: .utf8), options: .ignoreUnknownCharacters)), as: UTF8.self).split(separator: "\n").map(String.init)
        var r = ""
        for n in part {
            let a = XCUIApplication.tenzy(); a.launchArguments = ["-uitest", "-route", "home"]; a.launch()
            let f = a.textFields["describe-field"].exists ? a.textFields["describe-field"].firstMatch : el(a, "describe-field")
            guard f.waitForExistence(timeout: 40) else { r += "## \(n + 1) NO BOX\n"; continue }
            f.tap(); if a.buttons["Continue"].waitForExistence(timeout: 1) { a.buttons["Continue"].tap() }
            f.typeText(all[n]); let b = el(a, "describe-build"); guard b.waitForExistence(timeout: 6) else { r += "## \(n + 1) NO BUTTON\n"; continue }
            b.tap(); let asked = el(a, "plan-asked"); let came = asked.waitForExistence(timeout: 20)
            r += "## \(n + 1) \(came ? asked.label : "NO PAGE") => \(words(a))\n"
            if let j = Optional(XCUIScreen.main.screenshot().image), let d = j.jpegData(compressionQuality: 0.3) { try? d.base64EncodedData().write(to: dir.appendingPathComponent("s\(n + 1).dat")) }
            let build = a.buttons["plan-build"].firstMatch
            if build.exists, build.isEnabled { for _ in 0..<6 where !build.isHittable { a.swipeUp() }; build.tap(); _ = build.waitForNonExistence(timeout: 10); sleep(2); r += "   BUILT => \(words(a).prefix(700))\n" }
            try? Data(r.utf8).base64EncodedData().write(to: dir.appendingPathComponent("typed\(part.lowerBound).dat")); a.terminate()
        }
    }
}
