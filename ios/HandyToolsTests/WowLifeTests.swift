import PDFKit
import XCTest
@testable import HandyTools

/// Group B, 24 Dec: subscriptions, terms, fix it, menu, diary, parking, accident, price list. Judged on what comes out.
@MainActor final class WowLifeTests: XCTestCase {
    private func day(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 9) -> Date { Calendar.current.date(from: DateComponents(year: y, month: m, day: d, hour: h))! }
    private func temp(_ ext: String) -> URL { FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension(ext) }

    // MARK: subscriptions

    func testRhythmCurrencyAndARiseAreRead() throws {
        let now = day(2026, 12, 20)
        let s = SubFinder.find(in: """
        12/03 NETFLIX.COM £12.99
        11/03 NETFLIX.COM £10.99
        10/03 NETFLIX.COM £10.99
        12/14 HELLO FRESH BOX £42.00
        12/07 HELLO FRESH BOX £42.00
        11/30 HELLO FRESH BOX £42.00
        12/01 GREEN GYM CLUB £33.00
        11/01 GREEN GYM CLUB £30.00
        10/01 GREEN GYM CLUB £30.00
        12/02 CORNER SHOP £8.10
        11/14 CORNER SHOP £21.40
        """, now: now)
        let n = try XCTUnwrap(s.first { $0.name == "Netflix" }); XCTAssertEqual(n.rate, .monthly); XCTAssertEqual(n.currency, "GBP"); XCTAssertEqual(n.amount, 12.99); XCTAssertEqual(n.was, 10.99); XCTAssertEqual(n.perYear, 155.88, accuracy: 0.01)
        let box = try XCTUnwrap(s.first { $0.name.hasPrefix("Hello Fresh") }); XCTAssertEqual(box.rate, .weekly); XCTAssertEqual(box.perYear, 2184, accuracy: 0.01)
        let gym = try XCTUnwrap(s.first { $0.name.hasPrefix("Green Gym") }); XCTAssertEqual(gym.was, 30); XCTAssertEqual(gym.amount, 33)
        XCTAssertFalse(s.contains { $0.name.hasPrefix("Corner") }); XCTAssertEqual(SubFinder.totals(s).map(\.currency), ["GBP"])
    }
    func testRhythms() {
        XCTAssertEqual(PayEvery.rhythm([day(2026, 1, 5), day(2026, 4, 5), day(2026, 7, 5)]), .quarterly); XCTAssertEqual(PayEvery.rhythm([day(2025, 3, 1), day(2026, 3, 1)]), .yearly)
        XCTAssertNil(PayEvery.rhythm([day(2026, 1, 5), day(2026, 1, 20), day(2026, 4, 5)])); XCTAssertNil(PayEvery.rhythm([day(2026, 1, 5)]))
        XCTAssertEqual(SubFinder.currency(in: "Miete 12,00 €"), "EUR"); XCTAssertEqual(SubFinder.currency(in: "R$ 29,90"), "BRL"); XCTAssertEqual(SubFinder.currency(in: "NETFLIX $9.99", local: "CAD"), "CAD"); XCTAssertNil(SubFinder.currency(in: "NETFLIX 9.99"))
    }
    func testWhatWasTypedStaysAndANewStatementOnlyAdds() throws {
        let d = try XCTUnwrap(UserDefaults(suiteName: UUID().uuidString)), s = SubStore(d)
        s.put(.init(name: "Piano lessons", amount: 60, yearly: false, times: 1, known: false, every: .quarterly, currency: "EUR", byHand: true)); s.take([.init(name: "Spotify", amount: 9.99, yearly: false, lastCharged: day(2026, 11, 1), times: 1, known: true)])
        s.take([.init(name: "Spotify", amount: 11.99, yearly: false, lastCharged: day(2026, 12, 1), times: 1, known: true)]); s.take([.init(name: "Spotify", amount: 7.99, yearly: false, lastCharged: day(2025, 1, 1), times: 1, known: true)])
        let again = SubStore(d).subs ?? []; XCTAssertEqual(Set(again.map(\.name)), ["Piano lessons", "Spotify"]); XCTAssertEqual(again.first { $0.name == "Spotify" }?.amount, 11.99); XCTAssertEqual(again.first { $0.name == "Spotify" }?.was, 9.99); XCTAssertEqual(again.first { $0.name == "Piano lessons" }?.perYear, 240)
        // Kept by an earlier version, without the new things.
        let old = try JSONDecoder().decode(SubFinder.Sub.self, from: Data(#"{"name":"Hulu","amount":80,"yearly":true,"times":1,"known":true}"#.utf8)); XCTAssertEqual(old.perYear, 80); XCTAssertEqual(old.rate, .yearly)
    }

    // MARK: terms

    private let terms = "Acme Streaming LLC Terms. Your subscription renews automatically each month until you cancel. You must cancel at least 5 days before the next billing date by writing to billing@acmestream.com. Any dispute is decided by binding arbitration. You may opt out of arbitration within 30 days by emailing legal@acmestream.com. We may share your information with third-party partners for advertising. Fees are non-refundable. We keep viewing history for 18 months."
    func testTheRightLetterToTheRightAddress() throws {
        let f = TermsExplainer.flags(in: terms); XCTAssertEqual(TermsLetter.fitting(f), [.optOut, .cancel, .delete]); XCTAssertEqual(TermsLetter.fitting([]), [])
        let who = TermsExplainer.company(in: terms), q = f.first { $0.id == "optout" }?.quote
        let l = TermsLetter.optOut.text(company: who, name: "Ana Reyes", account: "ana@home.net", clause: q, date: day(2026, 12, 24))
        for w in ["December 24, 2026", "Acme Streaming LLC", "Ana Reyes", "ana@home.net", "opt out of the arbitration agreement", "within 30 days"] { XCTAssertTrue(l.contains(w), "\(w) in:\n\(l)") }
        XCTAssertEqual(TermsLetter.optOut.address(in: terms), "legal@acmestream.com"); XCTAssertEqual(TermsLetter.cancel.address(in: terms), "billing@acmestream.com"); XCTAssertNil(TermsLetter.cancel.address(in: "Write to us."))
        let u = try XCTUnwrap(TermsLetter.optOut.mail(l, to: "legal@acmestream.com")); let c = try XCTUnwrap(URLComponents(url: u, resolvingAgainstBaseURL: false)); XCTAssertEqual(c.path, "legal@acmestream.com"); XCTAssertEqual(c.queryItems?.last?.value, l)
    }
    func testTermsQuestionsAreAnsweredFromTheirOwnLines() {
        let s = TermsExplainer.sentences(terms)
        for (q, w) in [("How do I cancel?", "cancel at least 5 days"), ("Can I get a refund?", "non-refundable"), ("Do they share my data?", "share your information"), ("How long do they keep my viewing history?", "18 months"), ("Can I sue them in court?", "arbitration")] {
            let a = AskText.find(q, in: s); XCTAssertTrue(a.contains { s[$0].contains(w) }, "\(q): \(a.map { s[$0] })")
        }
        XCTAssertEqual(AskText.find("Is there a student discount?", in: s), [])
    }

    // MARK: fix it

    func testTheNewCodesAndTheStepsAreKept() throws {
        XCTAssertEqual(FixIt.codes(in: "Whirlpool F8 E1").matches.map(\.answer.id), ["whi-f8e1"]); XCTAssertEqual(FixIt.codes(in: "MIELE F11").matches.map(\.answer.id), ["mie-f11"]); XCTAssertEqual(FixIt.codes(in: "Samsung LC").matches.map(\.answer.id), ["sam-le"])
        let u = temp("json"); defer { try? FileManager.default.removeItem(at: u) }
        let a = try XCTUnwrap(FixIt.answer(id: "stain-wine")), k = FixKept(file: u); k.open(a); k.tick(a, 0); k.tick(a, 2); k.tick(a, 0)
        let again = FixKept(file: u); XCTAssertEqual(again.item(a)?.done, [2]); again.fixed(a); XCTAssertEqual(FixKept(file: u).item(a)?.fixed, true); again.open(a); XCTAssertEqual(again.item(a)?.done, [], "the next time it starts afresh")
    }

    // MARK: menu

    func testTheWaiterCardIsWholeInEveryLanguage() {
        XCTAssertEqual(Set(WaiterCard.words.keys), Set(WaiterCard.languages))
        for l in WaiterCard.languages { for d in MenuReader.Diet.allCases { XCTAssertFalse((WaiterCard.words[l]?.not[d] ?? "").isEmpty, "\(l) \(d)") } }
        let t = WaiterCard.text(order: [("外婆菜炒鸡蛋", 2)], diets: [.noNuts, .noPork], extra: "芝麻", language: "zh")
        for w in ["2 × 外婆菜炒鸡蛋", "花生", "猪肉", "芝麻", "厨房"] { XCTAssertTrue(t.contains(w), w) }
        XCTAssertEqual(WaiterCard.text(order: [], diets: [.vegan, .noPork, .dairyFree], language: "es").components(separatedBy: "• ").count, 2, "vegan says it all")
        XCTAssertFalse(WaiterCard.text(order: [("Paella", 1)], diets: [], language: "es").contains("No puedo"))
        XCTAssertEqual(WaiterCard.language(for: ["Gambas al ajillo", "Tortilla española con cebolla", "Croquetas de jamón"]), "es")
    }

    // MARK: diary

    func testADayKeepsItsShadeWordsAndDoings() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true); defer { try? FileManager.default.removeItem(at: dir) }
        let s = DiaryStore(folder: dir), d = try XCTUnwrap(s.log(.good, at: day(2026, 12, 20, 20)))
        XCTAssertNotNil(s.change(d.key) { $0.level = 5; $0.did = ["Friends"]; $0.notes.append(.init(at: Date(), mood: .good, transcript: "Cake with Mia")) })
        let r = try XCTUnwrap(DiaryStore(folder: dir).day(d.key)); XCTAssertEqual(r.level, 5); XCTAssertEqual(DayDiary.words(r), "A great day")
        let t = DayDiary.text([r]); XCTAssertTrue(t.contains("Cake with Mia")); XCTAssertTrue(t.contains(L("Friends")))
        let raw = try Data(contentsOf: dir.appendingPathComponent(d.key + ".day")); XCTAssertNil(raw.range(of: Data("Mia".utf8)), "still encrypted on disk")
        XCTAssertNil(s.log(.bad, at: day(2026, 12, 20, 21))?.level, "a changed answer drops the shade of the old one")
        let old = try JSONDecoder().decode(DayDiary.Day.self, from: Data(#"{"key":"2026-01-02","mood":"bad","notes":[],"updated":700000000}"#.utf8)); XCTAssertEqual(DayDiary.words(old), "A hard day")
    }
    func testOnlyAClearPatternIsSaid() {
        func d(_ i: Int, _ m: DayDiary.Mood, _ did: [String]) -> DayDiary.Day { .init(key: String(format: "2026-11-%02d", i), mood: m, updated: Date(), did: did) }
        let days = (1...6).map { d($0, .good, ["Outdoors", "Work"]) } + (7...12).map { d($0, $0 % 2 == 0 ? .good : .bad, ["Work"]) } + [d(13, .bad, ["Travel"]), d(14, .bad, []), d(15, .good, []), d(16, .bad, [])]
        let t = DayDiary.together(days); XCTAssertEqual(t.first, .init(what: "Outdoors", days: 6, good: 100, usual: 40)); XCTAssertFalse(t.contains { $0.what == "Travel" }, "one day is no pattern"); XCTAssertEqual(DayDiary.together(Array(days.prefix(9))), [])
    }

    // MARK: parking

    private var cal: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "Europe/Madrid")!; return c }
    /// 2026-12-14 is a Monday.
    private func at(_ d: Int, _ h: Int, _ m: Int = 0) -> Date { cal.date(from: DateComponents(year: 2026, month: 12, day: 13 + d, hour: h, minute: m))! }
    func testSignsInOtherLanguages() {
        for (sign, noAt, okAt) in [("PROHIBIDO ESTACIONAR\nLUNES A VIERNES\n8:00 A 20:00", at(3, 10), at(6, 10)), ("STATIONNEMENT INTERDIT\nLUNDI AU VENDREDI\n8H-19H", at(1, 9), at(7, 9)), ("HALTEVERBOT\nMO-FR 7-17 UHR", at(5, 8), at(5, 18)),
                                   ("DIVIETO DI SOSTA\nMARTEDÌ 0:00-6:00\nPULIZIA STRADE", at(2, 3), at(3, 3)), ("PROIBIDO ESTACIONAR\nSEGUNDA A SEXTA\n07:00-10:00", at(4, 8), at(4, 12))] {
            XCTAssertEqual(ParkSign.answer(sign, now: noAt, cal: cal).verdict, .no, "\(sign) → \(ParkSign.plainEnglish(sign)) \(ParkSign.rules(in: sign))"); XCTAssertNotEqual(ParkSign.answer(sign, now: okAt, cal: cal).verdict, .no, sign)
        }
        XCTAssertEqual(ParkSign.answer("MÁXIMO 2 HORAS\nLUN-SAB 9:00-20:00", now: at(1, 10), cal: cal).limitMinutes, 120)
    }
    func testMoreEnglishWording() {
        let us = "2 HOUR PARKING 9AM-6PM MON-SAT PAY AT METER", a = ParkSign.answer(us, now: at(1, 10), cal: cal); XCTAssertEqual(a.limitMinutes, 120); XCTAssertTrue(a.paid); XCTAssertFalse(ParkSign.answer(us, now: at(1, 20), cal: cal).paid, "free in the evening")
        let tow = "NO PARKING 7AM-9AM MON-FRI TOW-AWAY ZONE"; XCTAssertEqual(ParkSign.answer(tow, now: at(1, 8), cal: cal).verdict, .no); XCTAssertNotEqual(ParkSign.answer(tow, now: at(1, 12), cal: cal).verdict, .no, "the tow line belongs to the hours above it")
        XCTAssertEqual(ParkSign.answer("DISABLED PARKING ONLY", now: at(1, 12), cal: cal).verdict, .no); XCTAssertEqual(ParkSign.answer("BUS STOP", now: at(1, 12), cal: cal).verdict, .no)
        XCTAssertEqual(ParkSign.hours(in: "0800-1800 HRS").map { [$0.0, $0.1] }, [480, 1080]); XCTAssertNil(ParkSign.hours(in: "LEVEL 2-3"))
    }
    func testHowLongTheCarCanStay() {
        let s = "NO PARKING 7AM-9AM MON-FRI"
        XCTAssertEqual(ParkSign.stay(s, from: at(1, 20), hours: 8, cal: cal), .fine); XCTAssertEqual(ParkSign.stay(s, from: at(1, 20), hours: 12, cal: cal), .moveBy(at(2, 7))); XCTAssertEqual(ParkSign.stay(s, from: at(1, 8), hours: 1, cal: cal), .notAtAll); XCTAssertEqual(ParkSign.stay(s, from: at(5, 20), hours: 24, cal: cal), .fine, "Friday night to Saturday")
    }

    // MARK: accident

    func testTheReportHasEveryCarTheDamageAndTheSketch() throws {
        var r = AccidentKit.Report(); r.other.name = "John Sample"; r.other.damage = [.frontLeft, .front]; r.others = [.init()]; r.others[0].name = "Mia Third"; r.others[0].plate = "XY12345"; r.mine.damage = [.back]
        r.sketch = AccidentKit.sketch([[CGPoint(x: 10, y: 200), CGPoint(x: 290, y: 200)]], cars: [(CGPoint(x: 80, y: 120), 45, "Me"), (CGPoint(x: 200, y: 260), 0, "Other")], size: CGSize(width: 300, height: 400))
        let dir = temp("d"); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); defer { try? FileManager.default.removeItem(at: dir) }
        guard case .success(let m) = AccidentKit.write(r, to: dir) else { return XCTFail("no report") }
        let doc = try XCTUnwrap(PDFDocument(url: m.url)); XCTAssertEqual(doc.pageCount, 2); let t = doc.string ?? ""; for w in ["John Sample", "Mia Third", "XY12345", L("Front left"), L("Sketch")] { XCTAssertTrue(t.contains(w), w) }
        // The road and the blue car are really on the page.
        let page = try XCTUnwrap(doc.page(at: 1)?.thumbnail(of: CGSize(width: 612, height: 792), for: .mediaBox).cgImage); var px = [UInt8](repeating: 0, count: page.width * page.height * 4)
        let c = try XCTUnwrap(CGContext(data: &px, width: page.width, height: page.height, bitsPerComponent: 8, bytesPerRow: page.width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)); c.draw(page, in: CGRect(x: 0, y: 0, width: page.width, height: page.height))
        var blue = 0; for i in stride(from: 0, to: px.count, by: 4) where px[i + 2] > 180 && px[i] < 90 { blue += 1 }; XCTAssertGreaterThan(blue, 500)
        let draft = AccidentDraft(folder: dir.appendingPathComponent("draft")); draft.save(r, names: []); let back = try XCTUnwrap(draft.load()?.0); XCTAssertEqual(back.others, r.others); XCTAssertNotNil(back.sketch); XCTAssertEqual(back.mine.damage, [.back])
        XCTAssertNil(AccidentKit.myDetails(r.other, in: dir)?.damage); XCTAssertEqual(AccidentKit.myDetails(in: dir)?.name, "John Sample")
    }

    // MARK: price list

    func testPricesGoUpAndComeBackRounded() {
        let i = [PriceList.Item(name: "Tap", price: 120, group: "Repairs"), .init(name: "Visit", price: 65)]
        XCTAssertEqual(PriceList.changed(i, by: 5, round: .cents).map(\.price), [126, 68.25]); XCTAssertEqual(PriceList.changed(i, by: 5, round: .half).map(\.price), [126, 68.5]); XCTAssertEqual(PriceList.changed(i, by: -10, round: .whole, group: "Repairs").map(\.price), [108, 65])
        XCTAssertEqual(PriceList.changed(i, by: 5, round: .ninetyNine).map(\.price), [125.99, 67.99])
    }
    func testTheSpreadsheetGoesOutAndComesBackTheSame() {
        let i = [PriceList.Item(name: "Tap, \"big\"", price: 1120.5, unit: "each", group: "Repairs"), .init(name: "Logo\ndesign", price: 65), .init(name: "=2+2", price: 3)]
        let r = PriceList.read(csv: "\u{FEFF}" + PriceList.csv(i)); XCTAssertEqual(r.left, 0); XCTAssertEqual(r.items.map(\.name), i.map(\.name)); XCTAssertEqual(r.items.map(\.price), i.map(\.price)); XCTAssertEqual(r.items.map(\.group), ["Repairs", nil, nil]); XCTAssertEqual(r.items[0].unit, "each")
        let de = PriceList.read(csv: "Artikel;Preis\nHaarschnitt;1.025,50 €\nFöhnen;12,00 €\nSumme;\n"); XCTAssertEqual(de.items.map(\.price), [1025.5, 12]); XCTAssertEqual(de.left, 1)
        let bare = PriceList.read(csv: "Coffee,3.50\nTea,2.80\n"); XCTAssertEqual(bare.items.map(\.name), ["Coffee", "Tea"]); XCTAssertEqual(bare.items.map(\.price), [3.5, 2.8])
        XCTAssertEqual(PriceList.read(csv: "hello\nworld").items.count, 0)
    }
    func testThePDFShowsTheGroups() throws {
        let d = PriceList.pdf([.init(name: "Tap", price: 120, group: "Repairs"), .init(name: "Visit", price: 65), .init(name: "Boiler", price: 300, group: "Repairs")], from: "Ana", currency: "USD", locale: Locale(identifier: "en_US")), t = PDFDocument(data: d)?.string ?? ""
        let order = ["Visit", "Repairs", "Tap", "Boiler"].compactMap { t.range(of: $0)?.lowerBound }; XCTAssertEqual(order.count, 4); XCTAssertEqual(order, order.sorted())
    }
}
