import XCTest
@testable import HandyTools

/// Mood Diary elevation (rebuild-wow): looking back used to give nothing but a wall of colour. The Review now
/// surfaces a gentle pattern — a streak, how many days were good, and the weekday that tends to go best or worst.
/// This proves the pure engine behind that insight on seeded days, with a fixed calendar so weekdays never drift.
final class MoodTrendTests: XCTestCase {
    /// Gregorian + UTC so "2026-01-03" is always a Saturday, on any machine.
    private var cal: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        return c
    }()

    private func day(_ key: String, _ mood: DayDiary.Mood) -> DayDiary.Day {
        DayDiary.Day(key: key, mood: mood, updated: Date())
    }

    func testFindsTheBrightAndHardWeekday() {
        // Three Saturdays, all good; three Mondays, all hard; one stray good Wednesday (one sample, ignored).
        let days = [
            day("2026-01-03", .good), day("2026-01-10", .good), day("2026-01-17", .good), // Saturdays (weekday 7)
            day("2026-01-05", .bad),  day("2026-01-12", .bad),  day("2026-01-19", .bad),  // Mondays (weekday 2)
            day("2026-01-07", .good),                                                       // a Wednesday
        ]
        let ins = DayDiary.insight(days, today: cal.date(from: DateComponents(year: 2026, month: 2, day: 1))!, cal: cal)
        XCTAssertEqual(ins.brightWeekday, 7, "Saturday should read as the bright day")
        XCTAssertEqual(ins.hardWeekday, 2, "Monday should read as the hardest day")
        XCTAssertEqual(ins.total, 7)
        XCTAssertEqual(ins.good, 4)
        XCTAssertEqual(ins.goodPct, 57, "4 of 7 good rounds to 57%")
    }

    func testStreakCountsConsecutiveLoggedDaysEndingYesterday() {
        // Logged the 7th, 8th, 9th; today is the 10th and not yet logged — still a 3-day streak.
        let days = [day("2026-03-07", .good), day("2026-03-08", .bad), day("2026-03-09", .good)]
        let today = cal.date(from: DateComponents(year: 2026, month: 3, day: 10))!
        XCTAssertEqual(DayDiary.insight(days, today: today, cal: cal).streak, 3)
    }

    func testStaysQuietUntilThereIsEnoughToSay() {
        // Fewer than five days: no weekday claim, but the counts are still right.
        let days = [day("2026-01-03", .good), day("2026-01-05", .bad), day("2026-01-07", .good)]
        let ins = DayDiary.insight(days, today: cal.date(from: DateComponents(year: 2026, month: 1, day: 8))!, cal: cal)
        XCTAssertNil(ins.brightWeekday)
        XCTAssertNil(ins.hardWeekday)
        XCTAssertEqual(ins.total, 3)
        XCTAssertEqual(ins.good, 2)
    }

    func testNoFalsePatternWhenEveryDayIsMixed() {
        // Each weekday seen twice, one good one bad — nothing stands out, so it says nothing.
        let days = [
            day("2026-01-05", .good), day("2026-01-12", .bad),   // Mondays: 1/2
            day("2026-01-06", .good), day("2026-01-13", .bad),   // Tuesdays: 1/2
            day("2026-01-07", .good), day("2026-01-14", .bad),   // Wednesdays: 1/2
        ]
        let ins = DayDiary.insight(days, today: cal.date(from: DateComponents(year: 2026, month: 2, day: 1))!, cal: cal)
        XCTAssertNil(ins.brightWeekday, "a 50/50 day is not a bright day")
        XCTAssertNil(ins.hardWeekday, "a 50/50 day is not a hard day")
    }

    func testParseKeyIsTheInverseOfKey() {
        let d = cal.date(from: DateComponents(year: 2026, month: 1, day: 3))!
        XCTAssertEqual(DayDiary.key(d, cal: cal), "2026-01-03")
        let back = try! XCTUnwrap(DayDiary.parseKey("2026-01-03", cal: cal))
        XCTAssertEqual(cal.component(.weekday, from: back), 7, "2026-01-03 is a Saturday")
        XCTAssertNil(DayDiary.parseKey("not-a-date", cal: cal))
    }
}
