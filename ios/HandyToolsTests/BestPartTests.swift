import XCTest
@testable import HandyTools

/// Trim's "Best part": the window where the picture moves most and the sound is loudest.
final class BestPartTests: XCTestCase {
    func testPicksTheBusyStretch() {
        var motion = [Double](repeating: 0.1, count: 60), loud = [Double](repeating: 0.1, count: 60)
        for i in 30..<42 { motion[i] = 1; loud[i] = 0.9 }          // 15 s … 21 s at 0.5 s steps
        XCTAssertEqual(BestPart.bestStart(motion: motion, loud: loud, step: 0.5, length: 6), 15, accuracy: 0.01)
    }
    func testQuietClipStartsAtTheTop() {
        XCTAssertEqual(BestPart.bestStart(motion: [Double](repeating: 0, count: 40), loud: [], step: 0.5, length: 6), 0)
    }
    func testNormalised() {
        XCTAssertEqual(BestPart.normalised([2, 4, 6]), [0, 0.5, 1])
        XCTAssertEqual(BestPart.normalised([3, 3]), [0, 0])
    }
}
