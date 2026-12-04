import XCTest
@testable import HandyTools

@MainActor final class ShareCheckTests: XCTestCase {
    func testWhatsAppTextLinkKeepsEveryCharacter() throws {
        let words = "Summary & plan: a=b + c #1? Ünï — done"
        let url = try XCTUnwrap(ShareCheck.whatsAppTextURL(words))
        XCTAssertEqual(url.scheme, "whatsapp")
        let q = try XCTUnwrap(URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "text" }?.value)
        XCTAssertEqual(q, words, "WhatsApp reads back exactly the words that were shared")
        XCTAssertNil(ShareCheck.whatsAppTextURL(""))
    }
}

/// 4 Dec: a shared file must outlive the tool tidying its own result, so the receiving app can finish sending it.
@MainActor final class OutboxTests: XCTestCase {
    func testSharedCopySurvivesTheOriginalBeingRemoved() throws {
        let src = FileManager.default.temporaryDirectory.appendingPathComponent("clip-\(UUID().uuidString.prefix(6)).mp4")
        try Data(repeating: 7, count: 4096).write(to: src)
        let kept = ShareCopies.keep(src)
        XCTAssertNotEqual(kept, src, "a steady copy is made")
        XCTAssertEqual(kept.lastPathComponent, src.lastPathComponent, "the name the other person sees is unchanged")
        try FileManager.default.removeItem(at: src)
        XCTAssertEqual(try Data(contentsOf: kept).count, 4096, "the copy is still whole after the original is gone")
        XCTAssertEqual(ShareCopies.keep(kept), kept, "sharing a kept copy again doesn't copy it twice")
        ShareCopies.tidy(now: Date().addingTimeInterval(3 * 86_400))
        XCTAssertFalse(FileManager.default.fileExists(atPath: kept.path), "copies are tidied after two days")
    }
}
