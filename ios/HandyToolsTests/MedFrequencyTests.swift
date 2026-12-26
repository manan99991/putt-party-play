import XCTest
import EventKit
@testable import HandyTools

/// 26 Dec (owner: "I take a medicine every 3 months, how would I set that up?"): every frequency in plain words, the
/// next-dose maths across month ends, leap years and clock changes, the alerts booked for long gaps (with a heads-up
/// days before), and the on-phone medicine name search. Android's MedFrequencyTest holds the same cases.
final class MedFrequencyTests: XCTestCase {
    private func cal(_ zone: String = "America/Chicago") -> Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: zone)!; return c }
    private func day(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 0, _ min: Int = 0, _ c: Calendar) -> Date { c.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))! }
    private func med(_ p: Med.Pattern, from start: Date, at hour: Int = 9, every: Int? = nil, dayOfMonth: Int? = nil, on: Int? = nil, off: Int? = nil, early: Int? = nil, _ c: Calendar) -> Med {
        var m = Med(); m.name = "Skyrizi"; m.dose = "1 injection"; m.pattern = p; m.times = [TimeOfDay(hour: hour, minute: 0)]
        m.start = c.startOfDay(for: start); m.every = every; m.dayOfMonth = dayOfMonth; m.daysOn = on; m.daysOff = off; m.earlyDays = early
        return m
    }
    private func ymd(_ d: Date, _ c: Calendar) -> String { let x = c.dateComponents([.year, .month, .day, .hour, .minute], from: d); return String(format: "%04d-%02d-%02d %02d:%02d", x.year!, x.month!, x.day!, x.hour!, x.minute!) }
    private func next(_ m: Med, after: Date, _ n: Int, _ c: Calendar) -> [String] { MedSchedule.next(m, after: after, count: n, cal: c).map { ymd($0, c) } }

    // MARK: next-dose maths

    func testEveryThreeMonthsFromChristmas() {
        let c = cal(); let m = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, c)
        XCTAssertEqual(next(m, after: day(2026, 12, 25, 10, 0, c), 3, c), ["2027-03-25 09:00", "2027-06-25 09:00", "2027-09-25 09:00"])
        // The first dose itself, when it's still ahead today.
        XCTAssertEqual(next(m, after: day(2026, 12, 25, 8, 0, c), 1, c), ["2026-12-25 09:00"])
    }

    func testEveryThreeMonthsFromThe31stKeepsThe31st() {
        let c = cal(); let m = med(.everyMonths, from: day(2027, 1, 31, 0, 0, c), every: 3, c)
        // Apr and Nov have no 31st: their last day. Jul and Oct keep the 31st (counted from the start, never from the last dose).
        XCTAssertEqual(next(m, after: day(2027, 1, 31, 10, 0, c), 5, c), ["2027-04-30 09:00", "2027-07-31 09:00", "2027-10-31 09:00", "2028-01-31 09:00", "2028-04-30 09:00"])
    }

    func testEveryMonthThroughLeapAndNonLeapFebruary() {
        let c = cal()
        let leap = med(.everyMonths, from: day(2028, 1, 31, 0, 0, c), every: 1, c)
        XCTAssertEqual(next(leap, after: day(2028, 1, 31, 10, 0, c), 3, c), ["2028-02-29 09:00", "2028-03-31 09:00", "2028-04-30 09:00"])
        let plain = med(.everyMonths, from: day(2027, 1, 30, 0, 0, c), every: 1, c)
        XCTAssertEqual(next(plain, after: day(2027, 1, 30, 10, 0, c), 2, c), ["2027-02-28 09:00", "2027-03-30 09:00"])
        let feb29 = med(.everyMonths, from: day(2028, 2, 29, 0, 0, c), every: 12, c)
        XCTAssertEqual(next(feb29, after: day(2028, 2, 29, 10, 0, c), 2, c), ["2029-02-28 09:00", "2030-02-28 09:00"])
    }

    func testSameDateEachMonthUsesTheLastDayWhenShort() {
        let c = cal(); let m = med(.monthDay, from: day(2027, 1, 1, 0, 0, c), dayOfMonth: 31, c)
        XCTAssertEqual(next(m, after: day(2027, 1, 1, 0, 0, c), 4, c), ["2027-01-31 09:00", "2027-02-28 09:00", "2027-03-31 09:00", "2027-04-30 09:00"])
        let leap = med(.monthDay, from: day(2028, 2, 1, 0, 0, c), dayOfMonth: 30, c)
        XCTAssertEqual(next(leap, after: day(2028, 2, 1, 0, 0, c), 2, c), ["2028-02-29 09:00", "2028-03-30 09:00"])
    }

    func testEveryEightWeeksAcrossTheClockChange() {
        // Chicago springs forward on 14 Mar 2027 and falls back on 7 Nov 2027: the dose stays at 9:00 on the clock.
        let c = cal(); let m = med(.everyWeeks, from: day(2027, 1, 17, 0, 0, c), every: 8, c)
        let got = MedSchedule.next(m, after: day(2027, 1, 16, 0, 0, c), count: 7, cal: c)
        XCTAssertEqual(got.map { ymd($0, c) }, ["2027-01-17 09:00", "2027-03-14 09:00", "2027-05-09 09:00", "2027-07-04 09:00", "2027-08-29 09:00", "2027-10-24 09:00", "2027-12-19 09:00"])
        for (a, b) in zip(got, got.dropFirst()) { XCTAssertEqual(MedSchedule.daysBetween(a, b, c), 56) }
    }

    func testEveryFewDaysAndDailyAcrossFallBack() {
        let c = cal(); let m = med(.everyDays, from: day(2027, 11, 5, 0, 0, c), every: 2, c)
        XCTAssertEqual(next(m, after: day(2027, 11, 5, 0, 0, c), 4, c), ["2027-11-05 09:00", "2027-11-07 09:00", "2027-11-09 09:00", "2027-11-11 09:00"])
        let d = med(.daily, from: day(2027, 11, 6, 0, 0, c), at: 1, c)
        // 1:00 AM happens twice on 7 Nov; the dose is booked once.
        XCTAssertEqual(next(d, after: day(2027, 11, 6, 2, 0, c), 2, c), ["2027-11-07 01:00", "2027-11-08 01:00"])
    }

    func testSameScheduleInAnotherTimeZone() {
        // Kolkata has no clock change and a half-hour offset: the rules are about the calendar, so the answers match.
        for zone in ["Asia/Kolkata", "Europe/London", "Australia/Sydney", "Pacific/Auckland"] {
            let c = cal(zone); let m = med(.everyMonths, from: day(2027, 1, 31, 0, 0, c), every: 3, c)
            XCTAssertEqual(next(m, after: day(2027, 1, 31, 10, 0, c), 2, c), ["2027-04-30 09:00", "2027-07-31 09:00"], zone)
        }
    }

    func testCyclesOnAndOff() {
        let c = cal(); let m = med(.cycle, from: day(2027, 3, 1, 0, 0, c), on: 21, off: 7, c)
        let start = day(2027, 3, 1, 12, 0, c)
        func due(_ k: Int) -> Bool { MedSchedule.isDue(m, on: c.date(byAdding: .day, value: k, to: start)!, cal: c) }
        XCTAssertTrue(due(0)); XCTAssertTrue(due(20)); XCTAssertFalse(due(21)); XCTAssertFalse(due(27)); XCTAssertTrue(due(28)); XCTAssertTrue(due(48)); XCTAssertFalse(due(49))
        XCTAssertEqual(MedSchedule.dosesPerDay(m), 0.75, accuracy: 0.001)
    }

    func testJustOnceIsOneDose() {
        let c = cal(); let m = med(.once, from: day(2027, 2, 10, 0, 0, c), at: 14, c)
        XCTAssertEqual(next(m, after: day(2027, 1, 1, 0, 0, c), 3, c), ["2027-02-10 14:00"])
        let r = MedSchedule.plans([m], now: day(2027, 1, 1, 0, 0, c), cal: c)
        XCTAssertEqual(r.plans.map(\.id).filter { $0 != "med-more" }.count, 1)
        XCTAssertFalse(r.plans.contains { $0.id == "med-more" }, "nothing comes after a one-time dose")
        XCTAssertTrue(MedSchedule.plans([m], now: day(2027, 2, 11, 0, 0, c), cal: c).plans.isEmpty, "a dose that's gone never rings")
    }

    func testOldSavedListsStillLoad() throws {
        let old = #"{"meds":[{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","name":"Metformin","dose":"1 tablet","note":"","pattern":"daily","times":[{"hour":8,"minute":0}],"weekdays":[2],"everyHours":8,"firstHour":8,"lastHour":22,"start":788918400,"followUpNote":"x","paused":false}],"log":[]}"#
        let (meds, _) = MedStore.read(Data(old.utf8), aside: nil)
        XCTAssertEqual(meds.first?.name, "Metformin"); XCTAssertNil(meds.first?.every); XCTAssertEqual(meds.first?.pattern, .daily)
        var m = meds[0]; m.pattern = .everyMonths; m.every = 3; m.earlyDays = 2; m.strength = "150 mg/mL"
        let back = try JSONDecoder().decode(Med.self, from: JSONEncoder().encode(m))
        XCTAssertEqual(back, m)
    }

    // MARK: alerts

    func testEveryThreeMonthsBooksDosesAndHeadsUps() {
        let c = cal(); let now = day(2026, 12, 26, 10, 0, c)
        let m = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, early: 2, c)
        let r = MedSchedule.plans([m], now: now, cal: c)
        let doses = r.plans.filter { !$0.early && $0.id != "med-more" }, soon = r.plans.filter(\.early)
        XCTAssertEqual(doses.compactMap(\.at).map { ymd($0, c) }, ["2027-03-25 09:00", "2027-06-25 09:00", "2027-09-25 09:00"], "the next three, even months away")
        XCTAssertTrue(doses.allSatisfy { !$0.repeats }, "never a repeating alert: iPhone can't repeat every third month")
        XCTAssertEqual(soon.compactMap(\.at).map { ymd($0, c) }, ["2027-03-23 09:00", "2027-06-23 09:00", "2027-09-23 09:00"])
        XCTAssertEqual(soon.compactMap(\.dose).map { ymd($0, c) }, ["2027-03-25 09:00", "2027-06-25 09:00", "2027-09-25 09:00"], "each heads-up names its dose")
        XCTAssertEqual(soon.first?.title, MedSchedule.earlyTitle(m, days: 2))
        // After the last one booked: "open Tenzy" so the chain never just stops.
        let more = r.plans.first { $0.id == "med-more" }
        XCTAssertNotNil(more); XCTAssertGreaterThan(more!.at!, doses.last!.at!)
    }

    func testHeadsUpAlreadyPastIsNotBooked() {
        let c = cal(); let now = day(2027, 3, 24, 10, 0, c)
        let m = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, early: 2, c)
        let r = MedSchedule.plans([m], now: now, cal: c)
        XCTAssertEqual(r.plans.filter(\.early).compactMap(\.at).first.map { ymd($0, c) }, "2027-06-23 09:00", "the 23 Mar heads-up has gone; the dose on the 25th still rings")
        XCTAssertEqual(r.plans.filter { !$0.early && $0.id != "med-more" }.compactMap(\.at).first.map { ymd($0, c) }, "2027-03-25 09:00")
    }

    func testLongGapsSitAlongsideDailyMedicines() {
        let c = cal(); let now = day(2026, 12, 26, 10, 0, c)
        var daily = med(.daily, from: day(2026, 12, 1, 0, 0, c), at: 8, c); daily.name = "Metformin"
        let q = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, early: 7, c)
        let w = med(.everyWeeks, from: day(2026, 12, 20, 0, 0, c), every: 8, c)
        let r = MedSchedule.plans([daily, q, w], now: now, cal: c)
        XCTAssertTrue(r.plans.contains { $0.medID == daily.id && $0.repeats }, "a daily medicine keeps its repeating alert")
        XCTAssertEqual(r.plans.filter { $0.medID == w.id && !$0.early && $0.id != "med-more" }.compactMap(\.at).map { ymd($0, c) }.first, "2027-02-14 09:00")
        XCTAssertEqual(r.plans.filter { $0.medID == q.id && $0.early }.compactMap(\.at).map { ymd($0, c) }.first, "2027-03-18 09:00")
        XCTAssertLessThanOrEqual(r.plans.count, MedSchedule.budget)
    }

    func testPreviewLine() {
        let c = cal(); let m = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, c)
        let line = MedSchedule.preview(m, now: day(2026, 12, 26, 10, 0, c), cal: c) ?? ""
        XCTAssertTrue(line.contains("2027"), line); XCTAssertFalse(line.contains(","+" then"), line)
        XCTAssertEqual(MedSchedule.previewThen(m, now: day(2027, 1, 2, 10, 0, c), cal: c)?.contains("2027"), false, "no year when it's this year")
        XCTAssertEqual(MedSchedule.previewThen(m, now: day(2026, 12, 26, 10, 0, c), cal: c)?.contains("2027"), true, "a year when it isn't"); XCTAssertTrue(line.hasPrefix(LF("Next: %@", "").trimmingCharacters(in: .whitespaces)), line)
        var gone = m; gone.end = day(2027, 1, 1, 0, 0, c)
        XCTAssertNil(MedSchedule.preview(gone, now: day(2026, 12, 26, 10, 0, c), cal: c), "no dose ahead: the page says so instead of a wrong date")
    }

    func testSummaryWordsForEveryPattern() {
        let c = cal(); let s = day(2027, 1, 31, 0, 0, c)
        for (p, extra) in [(Med.Pattern.everyDays, 2), (.everyWeeks, 8), (.everyMonths, 3), (.monthDay, 31), (.cycle, 21), (.once, 0)] {
            let m = med(p, from: s, every: extra, dayOfMonth: extra, on: 21, off: 7, c)
            XCTAssertFalse(MedSchedule.summary(m).isEmpty, "\(p)")
        }
        XCTAssertTrue(MedSchedule.summary(med(.everyMonths, from: s, every: 3, c)).contains("3"))
    }

    func testPillsLastTheRightNumberOfDays() {
        let c = cal(); var m = med(.everyMonths, from: day(2027, 1, 1, 0, 0, c), every: 3, c); m.supply = 4; m.perDose = 1
        XCTAssertEqual(MedSchedule.daysLeft(m) ?? 0, 365, accuracy: 3)
    }

    func testCalendarRepeatsTheSameWay() {
        let c = cal()
        let q = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, c)
        let r = MedCalendar.rule(q, first: day(2027, 3, 25, 9, 0, c), cal: c)!
        XCTAssertEqual(r.frequency, .monthly); XCTAssertEqual(r.interval, 3); XCTAssertEqual(r.daysOfTheMonth, [25])
        let end = med(.everyMonths, from: day(2027, 1, 31, 0, 0, c), every: 3, c)
        XCTAssertEqual(MedCalendar.rule(end, first: day(2027, 1, 31, 9, 0, c), cal: c)?.daysOfTheMonth, [-1], "the 31st is the last day in Calendar too")
        XCTAssertEqual(MedCalendar.rule(med(.everyWeeks, from: day(2027, 1, 1, 0, 0, c), every: 8, c), first: day(2027, 1, 1, 9, 0, c), cal: c)?.interval, 8)
        XCTAssertNil(MedCalendar.rule(med(.cycle, from: day(2027, 1, 1, 0, 0, c), on: 21, off: 7, c), first: day(2027, 1, 1, 9, 0, c), cal: c), "Calendar can't say 21 on, 7 off")
    }

    // MARK: name search

    private func top(_ q: String) -> String? { MedNames.search(q).first?.n }

    func testTheListIsOnThePhone() {
        XCTAssertGreaterThan(MedNames.all.count, 1000)
        let s = MedNames.entry("skyrizi")
        XCTAssertEqual(s?.o, ["risankizumab"]); XCTAssertTrue(s?.f.contains("auto-injector") ?? false); XCTAssertTrue(s?.s.contains("150 mg/mL") ?? false)
        XCTAssertEqual(MedNames.entry("risankizumab")?.o, ["Skyrizi"])
    }

    func testSuggestionsAsYouType() {
        XCTAssertEqual(top("sky"), "Skyrizi"); XCTAssertEqual(top("Skyr"), "Skyrizi"); XCTAssertEqual(top("risank"), "risankizumab")
        XCTAssertEqual(top("metf"), "metformin"); XCTAssertEqual(top("lipi"), "Lipitor"); XCTAssertEqual(top("ozem"), "Ozempic")
        XCTAssertTrue(MedNames.search("glargine").contains { $0.n == "insulin glargine" }, "a word inside the name counts")
        XCTAssertTrue(MedNames.search("s").isEmpty, "one letter is too few")
    }

    func testTyposStillFindIt() {
        XCTAssertEqual(top("skyrizzi"), "Skyrizi"); XCTAssertEqual(top("skirizi"), "Skyrizi"); XCTAssertEqual(top("metfromin"), "metformin")
        XCTAssertEqual(top("lisinipril"), "lisinopril"); XCTAssertEqual(top("humra"), "Humira"); XCTAssertEqual(top("atorvastatn"), "atorvastatin")
        XCTAssertTrue(MedNames.search("qqqqzz").isEmpty, "nonsense finds nothing rather than something wrong")
    }

    func testFormsGiveTheDoseUnit() {
        XCTAssertEqual(MedNames.unit(forForm: "auto-injector"), "injection"); XCTAssertEqual(MedNames.unit(forForm: "prefilled syringe"), "injection")
        XCTAssertEqual(MedNames.unit(forForm: "inhaler"), "puff"); XCTAssertEqual(MedNames.unit(forForm: "oral solution"), "mL")
        XCTAssertEqual(MedNames.unit(forForm: "insulin pen"), "units"); XCTAssertEqual(MedNames.unit(forForm: "eye drops"), "drop")
        XCTAssertEqual(MedNames.unit(forForm: "ER tablet"), "tablet"); XCTAssertEqual(MedNames.unit(forForm: "patch"), "patch")
        for e in MedNames.all { for f in e.f { XCTAssertTrue(MedNames.units.contains(MedNames.unit(forForm: f)), f) } }
    }

    func testDoseAmountAndUnit() {
        XCTAssertEqual(MedNames.splitDose("1 tablet")?.unit, "tablet"); XCTAssertEqual(MedNames.splitDose("2 puffs")?.unit, "puff")
        XCTAssertEqual(MedNames.splitDose("5 ml")?.unit, "mL"); XCTAssertEqual(MedNames.splitDose("1")?.amount, "1")
        XCTAssertNil(MedNames.splitDose("half in the morning"), "words that aren't a number + unit stay as typed")
        XCTAssertEqual(MedNames.dose(amount: "1", unit: "injection"), "1 " + L("injection"))
        XCTAssertEqual(MedNames.dose(amount: "2", unit: "puff"), "2 " + L("puffs"))
        XCTAssertEqual(MedNames.dose(amount: "5", unit: "mL"), "5 mL")
    }
    // MARK: sending the list to another phone (26 Dec)

    /// The same two medicines Android's MedShareTest packs (and the m.html page reads).
    static let otherPhone = "W3siaWQiOiI2Rjk2MTlGRi04Qjg2LUQwMTEtQjQyRC0wMEMwNEZDOTY0RkYiLCJuYW1lIjoiU2t5cml6aSIsImRvc2UiOiIxIGluamVjdGlvbiIsIm5vdGUiOiIiLCJwYXR0ZXJuIjoiZXZlcnlNb250aHMiLCJldmVyeSI6MywidGltZXMiOlt7ImhvdXIiOjksIm1pbnV0ZSI6MH1dLCJ3ZWVrZGF5cyI6WzJdLCJldmVyeUhvdXJzIjo4LCJmaXJzdEhvdXIiOjgsImxhc3RIb3VyIjoyMiwic3RhcnQiOjc4ODkxODQwMCwiZm9sbG93VXBOb3RlIjoiUmVmaWxsIG9yIGNoZWNrIGluIHdpdGggeW91ciBkb2N0b3IiLCJwYXVzZWQiOmZhbHNlfSx7ImlkIjoiNkY5NjE5RkYtOEI4Ni1EMDExLUI0MkQtMDBDMDRGQzk2NEZFIiwibmFtZSI6Ik1ldGZvcm1pbiIsImRvc2UiOiIxIHRhYmxldCIsIm5vdGUiOiJ3aXRoIGZvb2QiLCJwYXR0ZXJuIjoiZGFpbHkiLCJ0aW1lcyI6W3siaG91ciI6OCwibWludXRlIjowfV0sIndlZWtkYXlzIjpbMl0sImV2ZXJ5SG91cnMiOjgsImZpcnN0SG91ciI6OCwibGFzdEhvdXIiOjIyLCJzdGFydCI6Nzg4OTE4NDAwLCJmb2xsb3dVcE5vdGUiOiJ4IiwicGF1c2VkIjpmYWxzZX1d"

    func testLinkCarriesTheListBothWays() {
        let c = cal(); var a = med(.everyMonths, from: day(2026, 12, 25, 0, 0, c), every: 3, early: 2, c); a.strength = "150 mg/mL"; a.form = "auto-injector"
        var b = med(.daily, from: day(2026, 12, 1, 0, 0, c), c); b.name = "Metformin"; b.dose = "1 tablet"
        let url = MedCare.shareLink([a, b])
        XCTAssertTrue(url.absoluteString.hasPrefix("https://manan99991.github.io/tenzy/m.html#"))
        XCTAssertNil(url.query, "the list is only ever after #, never sent to the website")
        XCTAssertFalse(url.fragment!.contains("+") || url.fragment!.contains("/") || url.fragment!.contains("="), "a link-safe code")
        let back = MedCare.imported(url.absoluteString)!
        XCTAssertEqual(back.map(\.name), ["Skyrizi", "Metformin"]); XCTAssertEqual(back[0].every, 3); XCTAssertEqual(back[0].earlyDays, 2); XCTAssertEqual(back[0].pattern, .everyMonths)
        XCTAssertNotEqual(back[0].id, a.id, "added as new medicines")
        XCTAssertEqual(MedCare.imported("tenzy://meds?d=" + url.fragment!)?.count, 2)
        XCTAssertEqual(MedCare.imported("Your reminders:\n" + url.absoluteString + "\nthanks")?.count, 2)
        XCTAssertNil(MedCare.imported("https://manan99991.github.io/tenzy/m.html#nonsense"))
    }

    func testAListMadeOnAndroidOpensHere() {
        let got = MedCare.imported(MedCare.linkPage + "#" + Self.otherPhone)
        XCTAssertEqual(got?.map(\.name), ["Skyrizi", "Metformin"]); XCTAssertEqual(got?.first?.pattern, .everyMonths); XCTAssertEqual(got?.first?.every, 3)
        XCTAssertEqual(got?.last?.note, "with food")
    }

    func testCaregiverUpdateSaysWhenTakenAndWhenNext() {
        let c = Calendar.current
        let start = c.date(byAdding: .day, value: -1, to: c.startOfDay(for: Date()))!
        var m = Med(); m.name = "Skyrizi"; m.pattern = .everyMonths; m.every = 3; m.times = [TimeOfDay(hour: 9, minute: 0)]; m.start = start
        let took = start.addingTimeInterval(9 * 3600)
        let lines = MedCare.medLines([m], lastTaken: { _ in took })
        let next = MedSchedule.next(m, after: Date(), count: 1).first!
        let day = Date.FormatStyle(locale: Localizer.shared.locale).month(.abbreviated).day()
        XCTAssertEqual(lines, [LF("Took %1$@ %2$@", "Skyrizi", took.formatted(day)) + ", " + LF("next due %@", next.formatted(day)) + "."])
        let text = MedCare.update(to: "Chaitali", meds: [m], taken: 0, due: 0, missed: [], today: [], lastTaken: { _ in took })
        XCTAssertTrue(text.contains(lines[0]), text)
    }
}
