import XCTest
@testable import HandyTools

final class HomeStartersTests: XCTestCase {
    private let cal = Calendar(identifier: .gregorian)
    private func day(_ d: Int) -> Date { cal.date(from: DateComponents(year: 2026, month: 12, day: d, hour: 9))! }

    func testThreeDifferentEachDay() {
        let a = HomeStarters.today(day(4), calendar: cal).map(\.id)
        XCTAssertEqual(a.count, 3)
        XCTAssertEqual(Set(a).count, 3, "a starter shown twice")
        XCTAssertNotEqual(a, HomeStarters.today(day(5), calendar: cal).map(\.id), "Home shows the same starters two days running")
    }
    func testSameAllDay() {
        let morning = HomeStarters.today(day(4), calendar: cal).map(\.id)
        let night = HomeStarters.today(cal.date(byAdding: .hour, value: 13, to: day(4))!, calendar: cal).map(\.id)
        XCTAssertEqual(morning, night)
    }
    func testSkipsWhatIsAlreadyShownAndUnknownTools() {
        let t = HomeStarters.today(day(4), skip: ["cleaner", "scan"], known: { $0 != "gpsdash" }, calendar: cal).map(\.id)
        XCTAssertFalse(t.contains("cleaner") || t.contains("scan") || t.contains("gpsdash"))
    }
    func testEveryStarterIsARealTool() {
        let ids = Set(TOOLS.map(\.id))
        XCTAssertEqual(HomeStarters.pool.filter { !ids.contains($0.id) }.map(\.id), [])
        XCTAssertEqual(Set(HomeStarters.pool.map(\.id)).count, HomeStarters.pool.count, "a tool in the list twice")
    }
    func testRecentlyUsedNewestFirstNoRepeats() {
        var r: [String] = []
        for id in ["scan", "cleaner", "scan", "post"] { r = HomePicks.remember(id, in: r, limit: 3) }
        XCTAssertEqual(r, ["post", "scan", "cleaner"])
        r = HomePicks.remember("vault", in: r, limit: 3)
        XCTAssertEqual(r, ["vault", "post", "scan"])
    }
}
