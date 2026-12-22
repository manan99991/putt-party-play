import XCTest
@testable import HandyTools

/// Real-output test for the bulk "Free up space" core (Part A / SpaceRecover): picks the N largest, computes the
/// reclaimed bytes correctly, and never counts a result that lost visible quality or got bigger. Asserts the actual
/// numbers the person sees, not that a screen opened. Mirror of the Android `ReclaimEngineTest`.
final class SpaceRecoverTests: XCTestCase {
    private let photos = [
        Reclaim.Pick(id: "p1", bytes: 2_000_000, isVideo: false),
        Reclaim.Pick(id: "p2", bytes: 5_000_000, isVideo: false),
        Reclaim.Pick(id: "p3", bytes: 900_000, isVideo: false),
    ]
    private let videos = [
        Reclaim.Pick(id: "v1", bytes: 40_000_000, isVideo: true),
        Reclaim.Pick(id: "v2", bytes: 1_500_000, isVideo: true),
        Reclaim.Pick(id: "v3", bytes: 120_000_000, isVideo: true),
    ]

    func testBiggestPicksTheNLargestAcrossBothLists() {
        XCTAssertEqual(Reclaim.biggest(photos: photos, videos: videos, n: 3).map { $0.id }, ["v3", "v1", "p2"])
    }

    func testBiggestIsSortedBiggestFirst() {
        XCTAssertEqual(Reclaim.biggest(photos: photos, videos: videos, n: 3).map { $0.bytes },
                       [120_000_000, 40_000_000, 5_000_000])
    }

    func testBiggestClampsCount() {
        XCTAssertEqual(Reclaim.biggest(photos: photos, videos: videos, n: 2).count, 2)
        XCTAssertEqual(Reclaim.biggest(photos: photos, videos: videos, n: 99).count, 6)
        XCTAssertTrue(Reclaim.biggest(photos: photos, videos: videos, n: 0).isEmpty)
    }

    private let outcomes = [
        Reclaim.Outcome(id: "a", before: 100_000_000, after: 40_000_000, qualityDb: 42.0), // keep
        Reclaim.Outcome(id: "b", before: 50_000_000, after: 20_000_000, qualityDb: 39.0),  // keep
        Reclaim.Outcome(id: "c", before: 30_000_000, after: 25_000_000, qualityDb: 31.0),  // drop: below floor
        Reclaim.Outcome(id: "d", before: 10_000_000, after: 12_000_000, qualityDb: 50.0),  // drop: got bigger
        Reclaim.Outcome(id: "e", before: 8_000_000, after: 0, qualityDb: 99.0),            // drop: zero bytes
    ]

    func testKeptExcludesLowQualityBiggerAndZero() {
        XCTAssertEqual(Reclaim.kept(outcomes).map { $0.id }, ["a", "b"])
        XCTAssertFalse(outcomes[2].worthKeeping)
        XCTAssertFalse(outcomes[3].worthKeeping)
        XCTAssertFalse(outcomes[4].worthKeeping)
    }

    func testSummaryTotalsOverKeptOnly() {
        let s = Reclaim.summary(outcomes)
        XCTAssertEqual(s.count, 2)
        XCTAssertEqual(s.before, 150_000_000)
        XCTAssertEqual(s.after, 60_000_000)
        XCTAssertEqual(s.reclaimed, 90_000_000)
    }

    func testReclaimedIsNeverNegative() {
        XCTAssertEqual(Reclaim.summary([outcomes[3]]).reclaimed, 0)
    }

    func testOriginalsToTrashAreOnlyTheKeptOnes() {
        XCTAssertEqual(Reclaim.originalsToTrash(outcomes), ["a", "b"])
    }

    func testSavingIsClampedToZeroWhenBigger() {
        XCTAssertEqual(outcomes[0].saving, 60_000_000)
        XCTAssertEqual(outcomes[3].saving, 0)
    }

    func testHumanFormatsBytes() {
        XCTAssertEqual(Reclaim.human(90_000_000), "90 MB")
        XCTAssertEqual(Reclaim.human(1_500_000_000), "1.5 GB")
        XCTAssertEqual(Reclaim.human(512), "512 B")
    }

    /// 21 Dec: a shrunk video is offered from 30 dB, so it has to be counted from 30 dB too (photos stay at 38).
    func testAnOfferedVideoIsCounted() {
        let video = Reclaim.Outcome(id: "v", before: 90_000_000, after: 50_000_000, qualityDb: 33, isVideo: true)
        let photo = Reclaim.Outcome(id: "p", before: 9_000_000, after: 5_000_000, qualityDb: 33)
        let bad = Reclaim.Outcome(id: "b", before: 90_000_000, after: 50_000_000, qualityDb: 29, isVideo: true)
        XCTAssertEqual(Reclaim.summary([video, photo, bad]), Reclaim.Summary(count: 1, before: 90_000_000, after: 50_000_000))
    }
}
