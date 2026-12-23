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
}
