import XCTest
@testable import HandyTools

/// 11 Dec: "Ready for you" — what Tenzy has waiting on Home from photos just taken.
final class ReadyForYouTests: XCTestCase {
    private func seen(_ text: String, shot: Bool = true, faces: Int = 0, labels: [String] = []) -> PhotoFinder.Seen {
        PhotoFinder.Seen(modified: 0, labels: labels, text: text, faces: faces, codes: 0, screenshot: shot)
    }

    func testItKnowsWhatAPhotoIsReadyFor() {
        let scam = "Apple Pay Transaction\nA recent payment made through Apple Pay was recorded for $749.99 at Walmart. If you did not authorize this transaction, please call (202) 460-6971 immediately to cancel."
        XCTAssertEqual(ReadyForYou.kind(seen(scam)), .scam)
        XCTAssertEqual(ReadyForYou.kind(seen("CORNER MARKET\n11/25/2026 12:41 PM\nSUBTOTAL 11.64\nTAX 0.73\nTOTAL 12.37\nVISA", shot: false)), .receipt)
        XCTAssertEqual(ReadyForYou.kind(seen("Spring Bake Sale\nSaturday, April 12\n10:00 am - 2 pm\nLincoln Elementary Gym\nEveryone welcome", shot: false)), .event)
        XCTAssertEqual(ReadyForYou.kind(seen("Priya Natarajan\npriya@lumen.com\n+1 415 555 0142", shot: false)), .card)
        XCTAssertNil(ReadyForYou.kind(seen("lol ok see you there tonight, bring the cake")), "an ordinary chat is not news")
        XCTAssertNil(ReadyForYou.kind(seen("", shot: false, faces: 2)), "a photo of people is just a photo")
    }

    func testScamsComeFirstAndHandledOnesStayGone() {
        let now = Date()
        let items = [ReadyForYou.Item(id: "r", kind: .receipt, taken: now),
                     ReadyForYou.Item(id: "s", kind: .scam, taken: now.addingTimeInterval(-3600)),
                     ReadyForYou.Item(id: "m", kind: .menu, taken: now.addingTimeInterval(-60))]
        XCTAssertEqual(ReadyForYou.ordered(items, done: []).map(\.id), ["s", "r", "m"])
        XCTAssertEqual(ReadyForYou.ordered(items, done: ["s"]).map(\.id), ["r", "m"])
        XCTAssertEqual(ReadyForYou.tool(.scam), "shield")
        XCTAssertNil(ReadyForYou.tool(.receipt), "a receipt opens the photo's choices with Add to expenses first")
    }
}
