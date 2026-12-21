import XCTest
@testable import HandyTools

/// Many files at once: two really run together, the measure only climbs and follows size, and order is kept.
final class BatchRunTests: XCTestCase {
    private final class Box: @unchecked Sendable {
        private let lock = NSLock(); private(set) var now = 0, most = 0, shares: [Double] = []
        func enter() { lock.lock(); now += 1; most = max(most, now); lock.unlock() }
        func leave() { lock.lock(); now -= 1; lock.unlock() }
        func add(_ p: Double) { lock.lock(); shares.append(p); lock.unlock() }
    }

    func testTwoAtATimeInOrderAndNeverBackwards() async {
        let box = Box(), sizes = [900.0, 30, 30, 200, 40]
        let out = await BatchRun.run(sizes, weight: { $0 }, report: { p, _ in box.add(p) }) { (s: Double, part) -> Double? in
            box.enter(); defer { box.leave() }
            for f in [0.3, 0.2, 0.7, 1.0] { try? await Task.sleep(nanoseconds: UInt64(s * 20_000)); part(f) }   // a part that slips back
            return s == 200 ? nil : s * 2
        }
        XCTAssertEqual(out, [1800, 60, 60, nil, 80]); XCTAssertEqual(box.most, 2)
        XCTAssertEqual(box.shares, box.shares.sorted(), "the time left would climb"); XCTAssertEqual(box.shares.last ?? 0, 1, accuracy: 1e-9)
    }

    func testABigFileCountsForItsSize() async {
        let box = Box()
        _ = await BatchRun.run([10.0, 990], atOnce: 1, weight: { $0 }, report: { p, n in if n == 1 { box.add(p) } }) { (s: Double, _) -> Int? in 1 }
        XCTAssertEqual(box.shares.first ?? 0, 0.01, accuracy: 1e-6, "one small file of two isn't half the work")
    }

    func testStopKeepsWhatIsFinished() async {
        let t = Task { await BatchRun.run(Array(0..<50), atOnce: 1, weight: { _ in 1 }, report: { _, _ in }) { (i: Int, _) -> Int? in
            try? await Task.sleep(nanoseconds: 30_000_000); return i } }
        try? await Task.sleep(nanoseconds: 200_000_000); t.cancel()
        let n = await t.value.compactMap { $0 }.count
        XCTAssertGreaterThan(n, 0); XCTAssertLessThan(n, 50)
    }
}
