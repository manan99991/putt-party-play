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
