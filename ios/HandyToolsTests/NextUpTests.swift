import XCTest
@testable import HandyTools

/// The "Next up" widget's list: what is next at any moment, and when the widget has to change.
final class NextUpTests: XCTestCase {
    private var cal: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/New_York")!; return c }
    private func day(_ d: Int, _ h: Int, _ m: Int = 0, month: Int = 12) -> Date { cal.date(from: DateComponents(year: 2026, month: month, day: d, hour: h, minute: m))! }
    private func board() -> NextUp {
        NextUp(items: [.init(id: "pill", title: "Medicine", every: DateComponents(hour: 8, minute: 0)),
                       .init(id: "bill", title: "Rent", at: day(23, 9)),
                       .init(id: "bins", title: "Bins out", every: DateComponents(hour: 19, minute: 30, weekday: 3))])     // Tuesdays
    }
    func testSoonestFirstAndPastOnesGo() {
        let b = board()                                                        // 22 Dec 2026 is a Tuesday
        XCTAssertEqual(b.rows(at: day(22, 7), calendar: cal).map(\.item.id), ["pill", "bins", "bill"])
        XCTAssertEqual(b.rows(at: day(22, 8, 1), calendar: cal).map(\.item.id), ["bins", "pill", "bill"])
        XCTAssertEqual(b.rows(at: day(23, 10), calendar: cal).map(\.item.id), ["pill", "bins"], "the rent has been and gone")
        XCTAssertEqual(b.rows(at: day(23, 10), calendar: cal).map(\.when), [day(24, 8), day(29, 19, 30)])
    }
    func testItChangesByItself() {
        let b = board(), m = b.moments(from: day(22, 7), calendar: cal)
        XCTAssertEqual(m.first, day(22, 7)); XCTAssertEqual(m, m.sorted()); XCTAssertEqual(Set(m).count, m.count); XCTAssertLessThanOrEqual(m.count, 30)
        // At every moment drawn, and all the time until the next one, the first line is still to come.
        for (i, t) in m.enumerated() {
            let until = i + 1 < m.count ? m[i + 1] : t
            guard let first = b.rows(at: t, limit: 1, calendar: cal).first else { return XCTFail("nothing at \(t)") }
            XCTAssertGreaterThanOrEqual(first.when.addingTimeInterval(1), until, "\(first.item.title) is over and still shown")
        }
        XCTAssertTrue(m.contains(day(23, 0)), "“Tomorrow” ends at midnight")
        XCTAssertTrue(m.contains { abs($0.timeIntervalSince(day(22, 18, 30))) < 2 }, "it starts counting down an hour before")
    }
    /// 1 Nov 2026: clocks go back in New York. Eight o'clock stays eight o'clock.
    func testClocksChanging() {
        let b = NextUp(items: [.init(id: "pill", title: "Medicine", every: DateComponents(hour: 8, minute: 0))])
        XCTAssertEqual(b.rows(at: day(31, 9, month: 10), calendar: cal).first?.when, day(1, 8, month: 11))
    }
    func testKeptAndRedrawnOnlyWhenChanged() throws {
        let d = try XCTUnwrap(UserDefaults(suiteName: "nextup-\(UUID().uuidString)"))
        XCTAssertEqual(NextUp.load(d), NextUp())
        XCTAssertTrue(NextUp.save(board(), d)); XCTAssertFalse(NextUp.save(board(), d)); XCTAssertEqual(NextUp.load(d), board())
        XCTAssertTrue(NextUp.save(NextUp(), d)); XCTAssertTrue(NextUp.load(d).items.isEmpty)
        XCTAssertTrue(NextUp().rows(at: Date()).isEmpty); XCTAssertEqual(NextUp().moments(from: day(22, 7), calendar: cal), [day(22, 7), day(23, 0)])
    }
}
