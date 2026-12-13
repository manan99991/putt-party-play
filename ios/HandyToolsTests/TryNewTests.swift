import XCTest
@testable import HandyTools

/// Home's "Try something new" (Manan, 12 Dec) and the Figma Home's Most loved.
@MainActor
final class TryNewTests: XCTestCase {
    func testNeverSuggestsAToolAlreadyUsed() {
        let used: Set<String> = ["rest", "scan"]
        for d in 0..<30 { XCTAssertFalse(used.contains(TryNew.suggestion(used: used, day: d)!.id)) }
    }
    func testChangesFromDayToDay() {
        XCTAssertNotEqual(TryNew.suggestion(used: [], day: 1)?.id, TryNew.suggestion(used: [], day: 2)?.id)
    }
    func testNothingLeftMeansNoCard() {
        XCTAssertNil(TryNew.suggestion(used: Set(TryNew.list.map(\.id)), day: 5))
    }
    func testNeverWhatHomeAlreadyShows() {
        for d in 0..<30 {
            let id = TryNew.suggestion(used: [], day: d)!.id
            XCTAssertFalse(HomeLoved.picks.contains { $0.id == id }, "\(id) is already in Most loved")
            XCTAssertFalse(["medreminder", "gpsdash"].contains(id), "\(id) is already in Today for you")
        }
    }
    func testEveryPickIsARealToolWithArt() {
        for p in TryNew.list {
            XCTAssertTrue(TOOLS.contains { $0.id == p.id }, "\(p.id) isn't a tool")
            XCTAssertNotNil(UIImage(named: "art-\(p.art)"), "\(p.id) has no picture")
        }
        for p in HomeLoved.picks {
            XCTAssertTrue(TOOLS.contains { $0.id == p.id }, "\(p.id) isn't a tool")
            XCTAssertNotNil(ToolArt.image(p.id), "\(p.id) has no picture")
        }
        XCTAssertEqual(Set(TryNew.list.map(\.id)).count, TryNew.list.count)
    }
}
