import XCTest
@testable import HandyTools

/// Every alert, builder line and Share sheet line, in each of the app's languages: nothing in English, nothing half filled in, and the
/// name, number and time it is about still in it.
final class AlertWordsTests: XCTestCase {
    private let codes = ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"]

    private func med() -> Med {
        var m = Med(); m.name = "Zofrax"; m.times = [TimeOfDay(hour: 20, minute: 30)]; m.supply = 12; m.perDose = 1
        m.followUp = Date().addingTimeInterval(5 * 86_400); return m
    }
    private func at(_ h: Int, _ m: Int) -> Date { Calendar.current.date(bySettingHour: h, minute: m, second: 0, of: Date())! }
    /// Everything said, with what must still be in it.
    @MainActor private func all() -> [(said: String, has: [String])] {
        let m = med(), due = at(20, 30), time = due.saidTime
        var out: [(String, [String])] = []
        let plans = MedSchedule.plans([m]).plans
        for p in plans { out.append((p.title, ["Zofrax"])) }
        out.append((plans.first { $0.id.hasSuffix("-follow") }?.body ?? "", []))
        let r = MedSchedule.refillMessage(m); out += [(r.title, ["Zofrax"]), (r.body, ["12"])]
        out.append((MedSchedule.summary(m), [time, "12"]))
        let f = MedCare.followUpMessage(m, dose: due, caregiver: "Ana"), g = MedCare.followUpMessage(m, dose: due, caregiver: "")
        out += [(f.title, ["Zofrax"]), (f.body, [time, L("Taken ✓"), "Ana"]), (g.body, [time, L("Taken ✓")])]
        out.append((MedCare.weekSummary(taken: 13, due: 14, missed: ["Zofrax"]), ["13", "14", "93", "Zofrax"]))
        out.append((MedCare.weekSummary(taken: 3, due: 14, missed: ["a1", "b2", "c3", "d4", "e5", "f6"], person: "Ana"), ["Ana", "3", "14", "21", "d4", "2"]))
        out.append((MedCare.weekSummary(taken: 0, due: 0, missed: []), []))
        out.append((MedCare.update(to: "Jay", meds: [m], taken: 6, due: 7, missed: ["Zofrax"], today: [("Zofrax", due, true)]), ["Jay", "6", "7", "86", time, "✓"]))
        out += [(MedCare.missedNote("Zofrax", due: due, to: "Jay"), ["Jay", "Zofrax", time]), (MedCare.missedNote("Zofrax", due: nil, to: ""), ["Zofrax"])]
        for (d, n) in [(0, ""), (1, ""), (5, "5")] {
            let i = SortedLetters.message(SortedLetters.Item(kind: "Bill", title: "ACME-1", amount: "$48.10", due: Calendar.current.date(byAdding: .day, value: d, to: Date()), summary: "", remindDays: 1))
            out += [(i.title, n.isEmpty ? ["ACME-1"] : ["ACME-1", n]), (i.body, ["$48.10"])]
        }
        for k in SmartAlerts.Kind.allCases { let a = SmartAlerts.message(k, value: 212, limit: 150); out += [(a.title, ["212"]), (a.body, ["150"])] }
        let end = at(12, 0).addingTimeInterval(40 * 86_400)
        out.append((WarrantyReminders.body("ACME-1", end), ["ACME-1", end.saidDay]))
        for months in [6, 1] { let v = VaultExpiry.message(months: months, expires: end); out += [(v.title, []), (v.body, [end.saidLongDay])] }
        out += [DayDiary.message(for: .good), DayDiary.message(for: .bad), RestNight.message.0, RestNight.message.1, ContactBackupReminder.message.0, ContactBackupReminder.message.1].map { ($0, []) }
        out += [(PlannerStore.things(0), []), (PlannerStore.things(1), ["1"]), (PlannerStore.things(4), ["4"])]
        for a in [MedSchedule.registerCategory(), DayDiary.registerCategory(), DayDiary.savedCategoryDef(), ContactPlans.registerCategory()].flatMap(\.actions) { out.append((a.title, [])) }
        for x in [ChainRunner.Failure.wrongInput(.readText), .nothingFound(.pullReceipt), .failed(.translate), .invalid("Add captions found no sound in that video.")] { out += [(ChainRunView.words(x), []), (ToolIntentSupport.words(x), [])] }
        out.append((Chain(id: "a", name: "A", steps: [ChainStep(block: .videoMute), ChainStep(block: .readText)]).problem(starting: .video) ?? "", ["2"]))
        for p in [Transcriber.Problem.damaged, .denied, .unavailable, .nothing, .recognizerFailed, .language("Tamil")] { out.append((p.words(for: .speechText), [])) }
        return out
    }
    @MainActor func testNothingIsLeftInEnglish() {
        let was = Localizer.chosen; defer { Localizer.shared.use(was) }
        Localizer.shared.use("en"); let english = all()
        for (s, has) in english { XCTAssertFalse(s.isEmpty); XCTAssertFalse(s.contains("%@") || s.contains("$@"), s); for h in has { XCTAssertTrue(s.contains(h), "\(h) is missing: \(s)") } }
        for code in codes {
            Localizer.shared.use(code); let own = all()
            XCTAssertEqual(own.count, english.count)
            for (e, o) in zip(english, own) {
                XCTAssertNotEqual(o.said, e.said, "\(code) is in English")
                XCTAssertFalse(o.said.contains("%@") || o.said.contains("$@") || o.said.contains("$d"), "\(code): \(o.said)")
                for h in o.has { XCTAssertTrue(o.said.contains(h), "\(code): \(h) is missing: \(o.said)") }
            }
        }
    }
    /// The words of a dose, exactly as they reach someone.
    @MainActor func testADoseInEachLanguage() {
        let was = Localizer.chosen; defer { Localizer.shared.use(was) }
        let want = ["es": "Es hora de Zofrax", "fr": "C'est l'heure : Zofrax", "de": "Zeit für Zofrax", "it": "È ora di Zofrax", "pt": "Hora de Zofrax", "hi": "Zofrax का समय", "ja": "Zofraxの時間です", "zh": "Zofrax 的时间到了", "en": "Time for Zofrax"]
        for (code, line) in want { Localizer.shared.use(code); XCTAssertTrue(MedSchedule.plans([med()]).plans.contains { $0.title == line }, "\(code)") }
        Localizer.shared.use("de")
        XCTAssertEqual(MedCare.followUpMessage(med(), dose: at(20, 30), caregiver: "").body, "Fällig war es um \(at(20, 30).saidTime). Tippe auf „Genommen ✓“, wenn ja.")
    }
    /// Every sentence with a blank in it has the same blanks in every language, or the app would show the wrong value or stop.
    func testEveryBlankIsKept() throws {
        let u = try XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json")), t = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: u)) as? [String: [String: String]])
        func blanks(_ s: String) -> [String] { let re = try! NSRegularExpression(pattern: #"%(?:\d\$)?([@d])"#); return re.matches(in: s, range: NSRange(s.startIndex..., in: s)).map { String(s[Range($0.range(at: 1), in: s)!]) }.sorted() }
        for (k, v) in t where k.contains("%") { for (c, w) in v { XCTAssertEqual(blanks(w), blanks(k), "\(c): \(w)") } }
    }
}
