import XCTest
@testable import HandyTools

/// 10 Dec, Manan's iPhone: Meme Maker offered "TOP / BOTTOM" three times for a food photo.
final class MemeWriterTests: XCTestCase {
    func testCopiedPlaceholdersAreRejected() {
        XCTAssertTrue(MemeWriter.isPlaceholder(.init(top: "TOP", bottom: "BOTTOM")))
        XCTAssertTrue(MemeWriter.isPlaceholder(.init(top: "TOP.", bottom: "SOMETHING")))
        XCTAssertFalse(MemeWriter.isPlaceholder(.init(top: "ME AT 9 AM MEETINGS", bottom: "TECHNICALLY PRESENT")))
    }
    func testReadyMemesFitThePhoto() {
        XCTAssertEqual(MemeWriter.cannedFor(["food", "seafood"]), MemeWriter.food)
        XCTAssertEqual(MemeWriter.cannedFor(["dog"]), MemeWriter.pets)
        XCTAssertEqual(MemeWriter.cannedFor([]), MemeWriter.canned)
        for l in MemeWriter.food + MemeWriter.pets + MemeWriter.outdoors + MemeWriter.canned { XCTAssertFalse(MemeWriter.isPlaceholder(l), l.top) }
    }
}
