import XCTest
@testable import HandyTools

/// Can I park here? on real sign wording. Times are checked in one fixed time zone so the answers don't move.
final class ParkSignTests: XCTestCase {
    private var cal: Calendar = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/Chicago")!; return c }()
    /// 2026-12-14 is a Monday.
    private func at(_ weekday: String, _ h: Int, _ m: Int = 0) -> Date {
        let offset = ["Mon": 0, "Tue": 1, "Wed": 2, "Thu": 3, "Fri": 4, "Sat": 5, "Sun": 6][weekday]!
        return cal.date(from: DateComponents(year: 2026, month: 12, day: 14 + offset, hour: h, minute: m))!
    }

    func testTimesAndDaysAreRead() {
        XCTAssertEqual(ParkSign.hours(in: "7AM-9AM")?.0, 420)
        XCTAssertEqual(ParkSign.hours(in: "STREET CLEANING TUES 12-3PM").map { [$0.0, $0.1] }, [720, 900])
        XCTAssertEqual(ParkSign.hours(in: "9:30AM-5:30PM").map { [$0.0, $0.1] }, [570, 1050])
        XCTAssertEqual(ParkSign.hours(in: "10PM-6AM").map { [$0.0, $0.1] }, [1320, 360])
        XCTAssertEqual(ParkSign.days(in: "MON-FRI"), Set(2...6))
        XCTAssertEqual(ParkSign.days(in: "MONDAY THRU FRIDAY"), Set(2...6))
        XCTAssertEqual(ParkSign.days(in: "EXCEPT SUNDAY"), Set(2...7))
        XCTAssertEqual(ParkSign.days(in: "SAT & SUN"), [1, 7])
        XCTAssertEqual(ParkSign.days(in: "SCHOOL DAYS"), Set(2...6))
    }

    func testNoParkingDuringItsHours() {
        let sign = "NO PARKING\n7AM-9AM\nMON-FRI"
        let a = ParkSign.answer(sign, now: at("Tue", 8), cal: cal)
        XCTAssertEqual(a.verdict, .no)
        XCTAssertEqual(ParkSign.answer(sign, now: at("Sat", 8), cal: cal).verdict, .yes, "weekend")
        if case .yesUntil(let d) = ParkSign.answer(sign, now: at("Mon", 6), cal: cal).verdict {
            XCTAssertEqual(cal.component(.hour, from: d), 7, "allowed until the ban starts")
        } else { XCTFail("6 AM Monday: yes until 7") }
    }

    func testTimeLimitGivesUntil() {
        let sign = "2 HOUR PARKING\n8AM - 6PM\nEXCEPT SUNDAY"
        let a = ParkSign.answer(sign, now: at("Wed", 10), cal: cal)
        XCTAssertEqual(a.limitMinutes, 120)
        if case .yesUntil(let d) = a.verdict { XCTAssertEqual(cal.component(.hour, from: d), 12) } else { XCTFail("\(a.verdict)") }
        XCTAssertEqual(ParkSign.answer(sign, now: at("Sun", 10), cal: cal).verdict, .yes, "no limit on Sunday")
    }

    func testStackedSignsTheStrictestWins() {
        let sign = "TOW-AWAY\nNO STOPPING\n4PM-7PM\nMON-FRI\n1 HR PARKING\n9AM-4PM\nMON-SAT"
        XCTAssertEqual(ParkSign.rules(in: sign).count, 2, "tow-away and no stopping are one rule")
        XCTAssertEqual(ParkSign.answer(sign, now: at("Thu", 17), cal: cal).verdict, .no)
        let morning = ParkSign.answer(sign, now: at("Thu", 10), cal: cal)
        XCTAssertEqual(morning.limitMinutes, 60)
        XCTAssertEqual(ParkSign.answer(sign, now: at("Thu", 2), cal: cal).headline.hasPrefix("Yes"), true)
    }

    func testOvernightBanReachesIntoTheMorning() {
        let sign = "NO PARKING 10PM-6AM"
        XCTAssertEqual(ParkSign.answer(sign, now: at("Mon", 23), cal: cal).verdict, .no)
        XCTAssertEqual(ParkSign.answer(sign, now: at("Tue", 3), cal: cal).verdict, .no, "after midnight")
        XCTAssertNotEqual(ParkSign.answer(sign, now: at("Tue", 12), cal: cal).verdict, .no)
    }

    func testPermitAndLoading() {
        XCTAssertEqual(ParkSign.answer("PERMIT PARKING ONLY ZONE 3 8AM-6PM MON-FRI", now: at("Mon", 9), cal: cal).verdict, .permitOnly)
        XCTAssertEqual(ParkSign.answer("LOADING ZONE 7AM-4PM", now: at("Mon", 9), cal: cal).verdict, .loadingOnly)
    }

    func testStreetCleaningOnItsDayOnly() {
        let sign = "STREET CLEANING TUES 12-3PM"
        XCTAssertEqual(ParkSign.answer(sign, now: at("Tue", 13), cal: cal).verdict, .no)
        XCTAssertNotEqual(ParkSign.answer(sign, now: at("Wed", 13), cal: cal).verdict, .no)
    }

    func testNoSignWordsSaySo() {
        XCTAssertEqual(ParkSign.answer("WELCOME TO MAPLE STREET", now: at("Mon", 9), cal: cal).verdict, .unknown)
    }
}
