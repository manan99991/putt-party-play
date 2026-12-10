import XCTest
@testable import HandyTools

/// 9 Dec (Manan): ask after the 1st, 10th, 20th, 30th… successful result, once per milestone.
final class RatingAskTests: XCTestCase {
    func testAsksOnFirstResult() {
        XCTAssertTrue(RatingAsk.shouldAsk(made: 1, lastAskedAt: 0))
    }

    func testAsksEveryTenth() {
        for m in [10, 20, 30, 40, 100] { XCTAssertTrue(RatingAsk.shouldAsk(made: m, lastAskedAt: m - 10 == 0 ? 1 : m - 10), "\(m)") }
    }

    func testQuietBetweenMilestones() {
        for m in [2, 3, 9, 11, 15, 19, 21, 29, 31] { XCTAssertFalse(RatingAsk.shouldAsk(made: m, lastAskedAt: 1), "\(m)") }
    }

    func testNeverTwiceForTheSameMilestone() {
        XCTAssertFalse(RatingAsk.shouldAsk(made: 10, lastAskedAt: 10))
        XCTAssertFalse(RatingAsk.shouldAsk(made: 1, lastAskedAt: 1))
    }
}
