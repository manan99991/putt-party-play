import XCTest
@testable import HandyTools

/// 10 Dec, 11:21 PM on Manan's iPhone: "Dentist at 2pm, groceries, finish report, call mom, gym, tired today" made
/// a plan running to 3:03 AM with the dentist placed by type. Now a written time pins its step and the rest fit around.
final class UntangleFixedTimeTests: XCTestCase {
    private func at(_ day: Int, _ h: Int, _ m: Int = 0) -> Date {
        Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: day, hour: h, minute: m))!
    }

    func testReadsTimes() {
        let now = at(10, 23, 21)
        XCTAssertEqual(UntanglePlan.clock(in: "Dentist at 2pm", after: now), at(11, 14))
        XCTAssertEqual(UntanglePlan.clock(in: "standup 9:15am", after: at(11, 8)), at(11, 9, 15))
        XCTAssertEqual(UntanglePlan.clock(in: "meet at 14:30", after: at(11, 8)), at(11, 14, 30))
        XCTAssertEqual(UntanglePlan.clock(in: "lunch at noon", after: at(11, 8)), at(11, 12))
        XCTAssertNil(UntanglePlan.clock(in: "pick up kid at 3", after: now))
        XCTAssertNil(UntanglePlan.clock(in: "groceries", after: now))
    }

    func testTheDentistIsAtTwo() throws {
        let p = UntanglePlan.make(from: "Dentist at 2pm, groceries, finish report, call mom, gym, tired today", start: at(11, 8))
        let dentist = try XCTUnwrap(p.steps.first { $0.title.lowercased().contains("dentist") })
        // Leaves early enough to arrive at 2.
        XCTAssertEqual(dentist.start.addingTimeInterval(TimeInterval(dentist.tripMinutes / 2 * 60)), at(11, 14))
        // Nothing overlaps, and the steps are listed in time order.
        for (a, b) in zip(p.steps, p.steps.dropFirst()) { XCTAssertLessThanOrEqual(a.end, b.start, "\(a.title) runs into \(b.title)") }
        // No two rests in a row.
        for (a, b) in zip(p.steps, p.steps.dropFirst()) { XCTAssertFalse(a.isRest && b.isRest) }
    }

    func testATimeIsNotAListColon() {
        let p = UntanglePlan.make(from: "call bank at 1:30 pm, laundry, email Sam", start: at(11, 13))
        XCTAssertEqual(p.steps.filter { !$0.isRest }.count, 3)
    }
}
