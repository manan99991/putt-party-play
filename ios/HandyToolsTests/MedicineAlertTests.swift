import XCTest
@testable import HandyTools

/// 24 Dec: every medicine always has its next dose put in, however far off and however many there are, and a dose that fell while the phone was off is told about.
final class MedicineAlertTests: XCTestCase {
    private var cal: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "America/Chicago")!; return c }
    private var now: Date { cal.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 9))! }
    private func med(_ n: String, _ hours: [Int], from: Int = 0, days: Int? = nil, weekdays: Set<Int>? = nil, minute: Int = 0) -> Med {
        var m = Med(); m.name = n; m.dose = "1 tablet"; m.times = hours.map { TimeOfDay(hour: $0, minute: minute) }; m.start = cal.date(byAdding: .day, value: from, to: cal.startOfDay(for: now))!
        if let days { m.end = cal.date(byAdding: .day, value: days - 1, to: m.start) }; if let w = weekdays { m.pattern = .weekdays; m.weekdays = w }; return m
    }
    private func fires(_ p: MedSchedule.Plan) -> Date { p.at ?? cal.nextDate(after: now, matching: p.components, matchingPolicy: .nextTime)! }
    /// Each medicine's first alert is its true next dose, and nothing goes over iPhone's limit.
    private func check(_ meds: [Med], _ what: String, early: TimeInterval = 0, line: UInt = #line) {
        let r = MedSchedule.plans(meds, now: now, cal: cal); XCTAssertLessThanOrEqual(r.plans.count, MedSchedule.budget, what, line: line); XCTAssertEqual(Set(r.plans.map(\.id)).count, r.plans.count, "\(what): two alerts under one name", line: line)
        for m in meds {
            var d = now, want: Date?; while want == nil, d < now.addingTimeInterval(500 * 86_400) { want = MedSchedule.doses(m, on: d, cal: cal).first { $0 > now }; d = cal.date(byAdding: .day, value: 1, to: d)! }
            let got = r.plans.filter { $0.id != "med-more" && ($0.medID == m.id || $0.also.contains(m.id)) }.map(fires).min(); if early == 0 { XCTAssertEqual(got, want, "\(what): \(m.name)", line: line) } else if let got, let want { XCTAssertTrue(got <= want && want.timeIntervalSince(got) < early, "\(what): \(m.name) \(got) for \(want)", line: line) } else { XCTFail("\(what): \(m.name) has no alert", line: line) }
        }
        print("AUDIT| MEDS \(what): \(r.plans.count) alerts for \(meds.count) medicines, \(r.dropped) later")
    }
    func testTheNextDoseIsAlwaysIn() {
        check([med("weekly", [8], weekdays: [3])], "one a week"); check([med("later", [8], from: 40)], "starts in forty days"); check([med("far", [8], from: 200, days: 5)], "starts in two hundred days"); check([med("far weekly", [8], from: 90, weekdays: [1])], "weekly, from March")
        check([med("course", [8, 20], days: 90)], "a ninety-day course"); check((0..<30).map { med("m\($0)", [7, 12, 18, 22], minute: $0) }, "thirty medicines, four times a day, all at other minutes", early: 3600)
        check((0..<30).map { med("c\($0)", [7, 12, 18, 22], days: 10 + $0) }, "thirty courses"); check((0..<12).map { med("w\($0)", [8, 20], weekdays: [2, 4, 6]) } + [med("late", [9], from: 100)] + (0..<10).map { med("d\($0)", [8, 14, 20], days: 30) }, "all kinds together")
    }
    func testAGapIsNeverSilent() throws {
        let m = med("course", [8, 14, 20], days: 90), r = MedSchedule.plans([m], now: now, cal: cal), more = try XCTUnwrap(r.plans.first { $0.id == "med-more" }), last = try XCTUnwrap(r.plans.filter { $0.id != "med-more" }.compactMap(\.at).max())
        XCTAssertEqual(try XCTUnwrap(more.at).timeIntervalSince(last), 60, accuracy: 1); XCTAssertNil(MedSchedule.plans([med("short", [8], days: 7)], now: now, cal: cal).plans.first { $0.id == "med-more" }); XCTAssertNil(MedSchedule.plans([med("daily", [8])], now: now, cal: cal).plans.first { $0.id == "med-more" })
    }
    func testADoseWhileThePhoneWasOffIsTold() {
        var m = med("Metformin", [7, 20], from: -10); m.added = m.start; let on = cal.date(bySettingHour: 8, minute: 30, second: 0, of: now)!, slept = on.addingTimeInterval(-14 * 3600)      // off from half past six in the evening
        XCTAssertEqual(MedSchedule.whileOff([m], taken: { _, _ in false }, on: on, lastLook: slept, now: now, cal: cal).map { cal.component(.hour, from: $0.at) }, [20, 7])
        XCTAssertEqual(MedSchedule.whileOff([m], taken: { cal.component(.hour, from: $1) == 7 && $0.id == m.id }, on: on, lastLook: slept, now: now, cal: cal).count, 1, "one was marked taken")
        XCTAssertTrue(MedSchedule.whileOff([m], taken: { _, _ in false }, on: slept.addingTimeInterval(-60), lastLook: slept, now: now, cal: cal).isEmpty, "the phone was on"); XCTAssertLessThan(MedSchedule.switchedOn, Date()); XCTAssertGreaterThan(MedSchedule.switchedOn, Date(timeIntervalSince1970: 1_600_000_000))
    }
}
