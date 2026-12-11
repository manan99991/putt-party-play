import XCTest
@testable import HandyTools

/// 11 Dec deep pass: Sticker Maker offered only an empty "Add words" box. The words it suggests fit the photo.
final class StickerWordsTests: XCTestCase {
    func testWordsFitWhatsInThePhoto() {
        XCTAssertEqual(StickerWords.ideas(labels: ["food", "seafood"], faces: 0).first, "Yum!")
        XCTAssertEqual(StickerWords.ideas(labels: ["dog", "animal"], faces: 0).first, "Good boy!")
        XCTAssertEqual(StickerWords.ideas(labels: ["cat"], faces: 0).first, "Nope.")
        XCTAssertEqual(StickerWords.ideas(labels: [], faces: 3).first, "Squad")
        XCTAssertEqual(StickerWords.ideas(labels: [], faces: 0).count, 4)
        for w in StickerWords.ideas(labels: ["beach"], faces: 0) { XCTAssertLessThanOrEqual(w.count, 24, "fits the sticker's word box") }
    }
}
