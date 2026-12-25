import XCTest
import UserNotifications
@testable import HandyTools

/// 22 Dec: a job that finished while the person was away. Its alert goes back to the page that did it, as it was left, and
/// never says "Done" for something that may have failed.
@MainActor
final class FinishedAlertTests: XCTestCase {
    func testTheAlertGoesBackToTheOpenPageWithItsResult() {
        for t in TOOLS {
            let named = OpenFromAlert.finished(t.id)
            XCTAssertEqual(OpenFromAlert.page(named), t.id)
            XCTAssertEqual(OpenFromAlert.back(to: named, in: [t.id]), [t.id], "\(t.id): still open, so nothing changes")
            XCTAssertEqual(OpenFromAlert.back(to: named, in: ["category-pdf", t.id, "settings-page"]), ["category-pdf", t.id], "\(t.id): only what's on top goes")
            XCTAssertNil(OpenFromAlert.back(to: named, in: ["somewhere"]), "\(t.id): closed since, so its page opens fresh")
            XCTAssertNil(OpenFromAlert.back(to: t.id, in: [t.id]), "\(t.id): a reminder is not a finished job")
        }
        XCTAssertEqual(OpenFromAlert.page("medreminder"), "medreminder")
    }

    /// What is really handed to iPhone, for a tool whose page and list names differ (they did for eight tools).
    func testTheAlertNamesTheToolThatFinished() async throws {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        try XCTSkipUnless([.authorized, .provisional].contains(settings.authorizationStatus), "notifications aren't allowed on this simulator")
        let before = Set(await center.deliveredNotifications().map(\.request.identifier))
        Completion.notifyDone("Redact PDF", ok: nil, open: "pdfredact")
        var got: UNNotificationContent?
        for _ in 0..<40 where got == nil {
            try await Task.sleep(for: .milliseconds(100))
            got = await center.deliveredNotifications().first { !before.contains($0.request.identifier) && $0.request.identifier.hasPrefix("done-") }?.request.content
        }
        let c = try XCTUnwrap(got)
        XCTAssertEqual(c.userInfo["open"] as? String, "pdfredact"); XCTAssertEqual(c.userInfo["finished"] as? Bool, true)
        XCTAssertFalse(c.title.contains(L("Done")), "Nobody told it whether the job worked")
    }

    /// A lint on the checkout, like the one for alert pages: the shared page already sends the alert, so a tool that adds
    /// `.finishes` as well sends two and shows two on the Lock Screen (twelve did).
    func testNoToolSendsItsAlertTwice() throws {
        let tools = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyTools/Tools")
        try XCTSkipUnless(FileManager.default.fileExists(atPath: tools.path), "source tree not present on this test runner")
        for f in try FileManager.default.contentsOfDirectory(at: tools, includingPropertiesForKeys: nil) where f.pathExtension == "swift" {
            let s = try String(contentsOf: f, encoding: .utf8)
            if s.contains("ToolPage(title:") { XCTAssertFalse(s.contains(".finishes("), "\(f.lastPathComponent) reports its job twice") }
        }
    }
}
