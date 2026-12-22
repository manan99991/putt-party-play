import XCTest
@testable import HandyTools

/// Long jobs going on after the person leaves. What iOS then does with them needs a phone; this is what Tenzy tells it.
@MainActor
final class JobKeeperTests: XCTestCase {
    func testTheBarFollowsTheJobAndNeverStandsStillOrClaimsToBeDone() {
        XCTAssertEqual(JobKeeper.shown(0.42, elapsed: 5), 0.42); XCTAssertEqual(JobKeeper.shown(1, elapsed: 5), 0.99, "Done is said by finishing"); XCTAssertEqual(JobKeeper.shown(-1, elapsed: 5), 0)
        var last = -1.0
        for s in stride(from: 0.0, through: 1_200, by: 10) { let v = JobKeeper.shown(nil, elapsed: s); XCTAssertGreaterThan(v, last, "stood still at \(s) s"); XCTAssertLessThan(v, 0.61); last = v }
    }

    /// Effects drawn by the graphics chip would break off halfway in the background, so they have to be known as such.
    func testEveryToolThatDrawsIsKnown() {
        for id in JobKeeper.drawn { XCTAssertTrue(TOOLS.contains { $0.id == id }, "\(id) is no tool any more") }
        for id in ["celebrate", "animate", "beatreel", "trailer", "funny", "scenes", "comicstrip"] { XCTAssertTrue(JobKeeper.drawn.contains(id), id) }
        for id in ["shrinkvideos", "audioconvert", "meetingnotes", "scan"] { XCTAssertFalse(JobKeeper.drawn.contains(id), "\(id) can go on in the background") }
        func tool(_ b: Block...) -> Chain { Chain(id: "x", name: "x", steps: b.map { ChainStep(block: $0) }) }
        XCTAssertTrue(JobKeeper.needsGPU(tool(.videoShrink, .videoCelebrate))); XCTAssertFalse(JobKeeper.needsGPU(tool(.speechText, .summarize))); XCTAssertFalse(JobKeeper.needsGPU(tool(.videoShrink)))
    }

    /// Without the project setting nothing is asked for and the job runs as before; with it, iOS decides. Either way it ends clean.
    func testAJobEndsCleanWhateverIOSSays() async {
        let kept = await JobKeeper.begin(title: "Test", line: "Working on it", gpu: false)
        if !JobKeeper.allowed { XCTAssertFalse(kept) }
        XCTAssertEqual(kept, JobKeeper.holding)
        JobKeeper.report(title: "Test", line: "About 10 seconds left", fraction: 0.5, elapsed: 5)
        JobKeeper.end(); XCTAssertFalse(JobKeeper.holding)
        JobKeeper.end()
    }
}
