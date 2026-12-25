import XCTest
import SwiftUI
@testable import HandyTools

/// 22 Dec, Manan's iPhone: Send in My sheets did nothing, and when the Share sheet did open, tapping a WhatsApp contact in it
/// did nothing either.
@MainActor final class ShareButtonTests: XCTestCase {
    private var window: UIWindow!
    override func setUp() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        window = UIWindow(windowScene: scene); window.rootViewController = UIHostingController(rootView: Color.white); window.makeKeyAndVisible()
        try await Task.sleep(for: .milliseconds(300))
    }
    override func tearDown() async throws {
        window.rootViewController?.dismiss(animated: false); try? await Task.sleep(for: .milliseconds(400)); window.isHidden = true; window = nil
    }
    private var open: [UIActivityViewController] {
        var out: [UIActivityViewController] = [], v = window.rootViewController
        while let n = v?.presentedViewController { if let a = n as? UIActivityViewController { out.append(a) }; v = n }
        return out
    }
    private func csv() throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("Expenses \(UUID().uuidString.prefix(4)).csv"); try "Date,Merchant,Total\n2026-12-20,Hotel,100.45\n".write(to: u, atomically: true, encoding: .utf8); return u
    }

    /// The button gave no sign it was pressed and the sheet took a moment, so he tapped again. Each tap opened one more sheet
    /// on top of the last: what's seen is not what's touched.
    func testTappingTwiceOpensOneSheet() async throws {
        let u = try csv()
        for gap in [0, 120, 500, 900] {
            SharePresenter.present([u]); try await Task.sleep(for: .milliseconds(gap)); SharePresenter.present([u]); SharePresenter.present([u])
            try await Task.sleep(for: .seconds(3)); XCTAssertEqual(open.count, 1, "\(open.count) share sheets on top of each other, taps \(gap) ms apart")
            window.rootViewController?.dismiss(animated: false); try await Task.sleep(for: .seconds(1))
        }
    }
    /// Tapped while a page or another sheet is still closing.
    func testTappingWhileASheetClosesStillOpensIt() async throws {
        let u = try csv(), page = UIHostingController(rootView: Color.gray)
        window.rootViewController?.present(page, animated: true); try await Task.sleep(for: .seconds(1)); page.dismiss(animated: true)
        try await Task.sleep(for: .milliseconds(60)); SharePresenter.present([u]); try await Task.sleep(for: .seconds(3)); XCTAssertEqual(open.count, 1, "the tap was lost")
    }

    // MARK: what the other app gets

    /// WhatsApp and the like take a file they can open, under its own name and kind, that is still there after the tool has moved on.
    func testAnotherAppGetsARealSpreadsheetFile() async throws {
        let file = "Share \(UUID().uuidString.prefix(6)).csv"; defer { RunningList.delete(file) }
        RunningList.write(file, "Date,Merchant,Total,Tax,Currency\n2026-12-20,Hotel,100.45,8.50,$")
        for thing in [SheetFile(file: file).shareThing, RunningList.url(file).shareThing] {
            SharePresenter.send([thing]); let from = Date(); while open.isEmpty, Date().timeIntervalSince(from) < 6 { try await Task.sleep(for: .milliseconds(50)) }   // the first sheet of a busy process can take longer than two seconds
            print("DIAG| share sheet up after \(String(format: "%.1f", Date().timeIntervalSince(from))) s"); try await Task.sleep(for: .milliseconds(600)); let sheet = try XCTUnwrap(open.first)
            let given = try XCTUnwrap(SharePresenter.handed.first as? SharedFile), url = try XCTUnwrap(given.activityViewController(sheet, itemForActivityType: .init("net.whatsapp.WhatsApp.ShareExtension")) as? URL)
            RunningList.write(file, "Date,Merchant,Total,Tax,Currency"); XCTAssertTrue(url.isFileURL); XCTAssertTrue(url.lastPathComponent.hasPrefix("Share "), url.lastPathComponent)
            // The way a share extension reads it: through the item provider, as a file.
            let p = try XCTUnwrap(NSItemProvider(contentsOf: url)), kind = try XCTUnwrap(p.registeredTypeIdentifiers.first)
            let got: Data = try await withCheckedThrowingContinuation { c in p.loadFileRepresentation(forTypeIdentifier: kind) { u, e in if let u, let d = try? Data(contentsOf: u) { c.resume(returning: d) } else { c.resume(throwing: e ?? CocoaError(.fileReadUnknown)) } } }
            if url.pathExtension == "xlsx" { XCTAssertEqual(got.prefix(2), Data("PK".utf8)); XCTAssertEqual(kind, "org.openxmlformats.spreadsheetml.sheet") } else { XCTAssertTrue(String(decoding: got, as: UTF8.self).contains("100.45"), "the live file went out: it changed after Send") }
            window.rootViewController?.dismiss(animated: false); try await Task.sleep(for: .seconds(1)); RunningList.write(file, "Date,Merchant,Total,Tax,Currency\n2026-12-20,Hotel,100.45,8.50,$")
        }
    }
    /// Closed, then tapped again: it opens again.
    func testItOpensAgainAfterClosing() async throws {
        for _ in 0..<3 { SharePresenter.send(["Hello".shareThing]); try await Task.sleep(for: .seconds(2)); XCTAssertEqual(open.count, 1); window.rootViewController?.dismiss(animated: true); try await Task.sleep(for: .seconds(1)); XCTAssertFalse(SharePresenter.isOpen) }
    }

    /// One Share button in the whole app. (A copy of this check runs in CI before the build.)
    func testThereIsOnlyOneKindOfShareButton() throws {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyTools"); var bad: [String] = [], seen = 0
        for case let u as URL in try XCTUnwrap(FileManager.default.enumerator(at: root, includingPropertiesForKeys: nil)) where u.pathExtension == "swift" {
            seen += 1; for (n, l) in try String(contentsOf: u, encoding: .utf8).components(separatedBy: "\n").enumerated() where !l.trimmingCharacters(in: .whitespaces).hasPrefix("//") {
                if l.contains("ShareLink(") || (l.contains("UIActivityViewController(") && u.lastPathComponent != "SharePresenter.swift") { bad.append("\(u.lastPathComponent):\(n + 1)") }
            }
        }
        XCTAssertGreaterThan(seen, 100); XCTAssertEqual(bad, [], "use ShareButton")
    }
}
