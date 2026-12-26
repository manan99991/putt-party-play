import XCTest
@testable import HandyTools

/// Clues, what was taught, and the on-phone model's merge: none of them may make an answer "sure" on their own (26 Dec).
final class WhatIsItHintsTests: XCTestCase {
    private func unsure(_ likely: [WhatIsIt.Subject]) -> WhatIsIt.Answer {
        var a = WhatIsIt.Answer(type: .photo); a.subject = likely.first; a.likely = likely; a.maybe = Array(likely.prefix(2)); a.chance = 0.5; return a
    }

    func testNames() {
        XCTAssertEqual(WhatIsItHints.fromName("Receipt_0412.jpg"), .receipt)
        XCTAssertEqual(WhatIsItHints.fromName("boarding-pass.pdf"), .ticket)
        XCTAssertEqual(WhatIsItHints.fromName("Rx label.png"), .medicineLabel)
        XCTAssertNil(WhatIsItHints.fromName("IMG_2041.HEIC"))
        XCTAssertNil(WhatIsItHints.fromName("Screenshot 2026-12-26 at 09.41.png"))
        XCTAssertNil(WhatIsItHints.fromName("PXL_20261226.jpg"))
    }

    func testNameReordersButNeverSure() {
        var a = unsure([.poster, .priceTag, .ticket])
        WhatIsItHints.apply(&a, name: "ticket.jpg", taught: [:])
        XCTAssertEqual(a.maybe.first, .ticket); XCTAssertFalse(a.sure)
        // A name for something the engine never considered changes nothing.
        var b = unsure([.poster, .priceTag, .ticket])
        WhatIsItHints.apply(&b, name: "contract.jpg", taught: [:])
        XCTAssertEqual(b.maybe.first, .poster)
        // A sure answer is left alone.
        var c = unsure([.receipt, .invoice]); c.sure = true
        WhatIsItHints.apply(&c, name: "ticket.jpg", taught: [:]); XCTAssertEqual(c.subject, .receipt)
    }

    func testTaughtNeedsTwoAndNoReverse() {
        var a = unsure([.poster, .ticket, .priceTag])
        WhatIsItHints.apply(&a, name: nil, taught: ["poster>ticket": 1]); XCTAssertEqual(a.maybe.first, .poster)
        WhatIsItHints.apply(&a, name: nil, taught: ["poster>ticket": 2]); XCTAssertEqual(a.maybe.first, .ticket); XCTAssertFalse(a.sure)
        var b = unsure([.poster, .ticket, .priceTag])
        WhatIsItHints.apply(&b, name: nil, taught: ["poster>ticket": 3, "ticket>poster": 1]); XCTAssertEqual(b.maybe.first, .poster)
    }

    func testModelMerge() {
        let a = unsure([.priceTag, .ticket, .menu, .poster])
        // Agrees with the engine's first or second, and says sure: settled.
        let s = WhatIsItAI.merge(a, pick: .ticket, sure: true); XCTAssertTrue(s.sure); XCTAssertEqual(s.subject, .ticket)
        // Third, or not sure, or outside the engine's guesses: only asked about, never stated.
        XCTAssertFalse(WhatIsItAI.merge(a, pick: .menu, sure: true).sure)
        XCTAssertFalse(WhatIsItAI.merge(a, pick: .ticket, sure: false).sure)
        let out = WhatIsItAI.merge(a, pick: .medicineLabel, sure: true); XCTAssertFalse(out.sure); XCTAssertEqual(out.maybe.first, .medicineLabel)
        // Never a sure chat on a phone screen, and never a loose kind.
        var shot = unsure([.chat, .ticket]); shot.marks = [.screenshot]
        XCTAssertFalse(WhatIsItAI.merge(shot, pick: .chat, sure: true).sure)
        XCTAssertFalse(WhatIsItAI.merge(unsure([.poster, .ticket]), pick: .poster, sure: true).sure)
    }
}

final class PictureOriginTests: XCTestCase {
    func testOrigins() {
        XCTAssertEqual(PictureOrigin.of(["{Exif}": ["UserComment": "Screenshot"]], png: true), .screenshot)
        XCTAssertEqual(PictureOrigin.of(["{TIFF}": ["Make": "Apple"], "{Exif}": ["FNumber": 1.8]], png: false), .camera)
        XCTAssertEqual(PictureOrigin.of([:], png: false), .other)
    }
}
