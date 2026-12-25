import AVFoundation
import XCTest
@testable import HandyTools

/// Group B, 24 Dec: the finished thing of each upgrade. Voice notes and meetings, scam check, checklist, plan my day.
@MainActor final class WowTalkTests: XCTestCase {
    private func day(_ y: Int, _ m: Int, _ d: Int, _ h: Int = 9, _ min: Int = 0) -> Date { Calendar.current.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min))! }
    private func parts(_ d: Date?) -> [Int] { guard let d else { return [] }; let c = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: d); return [c.year!, c.month!, c.day!, c.hour!, c.minute!] }

    // MARK: the sound kept with the words

    /// A tone of a given pitch, written in microphone-sized pieces.
    private func say(_ hz: Double, _ seconds: Double, to u: URL) throws {
        let f = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 48_000, channels: 1, interleaved: false)!
        let k = try XCTUnwrap(SoundKeeper(u, format: f)); var at = 0.0
        while at < seconds {
            let b = AVAudioPCMBuffer(pcmFormat: f, frameCapacity: 2048)!; b.frameLength = 2048
            for i in 0..<2048 { b.floatChannelData![0][i] = Float(sin(2 * .pi * hz * (at + Double(i) / 48_000)) * 0.4) }
            k.write(b); at += 2048 / 48_000
        }
        k.close()
    }
    /// The pitch at a moment, by counting how often the wave crosses zero.
    private func pitch(_ u: URL, at t: Double) throws -> Double {
        let f = try AVAudioFile(forReading: u), sr = f.processingFormat.sampleRate; f.framePosition = AVAudioFramePosition(t * sr)
        let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(sr * 0.25))!; try f.read(into: b)
        let p = b.floatChannelData![0]; var n = 0; for i in 1..<Int(b.frameLength) where (p[i - 1] < 0) != (p[i] < 0) { n += 1 }
        return Double(n) / 2 / 0.25
    }

    func testTwoStretchesOfSpeechAreOneRecordingThatOpensAnywhere() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        let a = dir.appendingPathComponent("a.aac"), b = dir.appendingPathComponent("next-a.aac")
        try say(440, 3, to: a); try say(880, 2, to: b)
        SoundKeeper.add(b, to: a); XCTAssertFalse(FileManager.default.fileExists(atPath: b.path), "the part is in, so it's gone")
        let made = await SoundKeeper.sendable(a, name: "Ideas / Monday"), m4a = try XCTUnwrap(made)
        XCTAssertEqual(m4a.pathExtension, "m4a"); XCTAssertFalse(m4a.lastPathComponent.contains("/"))
        let asset = AVURLAsset(url: m4a), seconds = try await asset.load(.duration).seconds
        XCTAssertEqual(seconds, 5, accuracy: 0.3); let playable = try await asset.load(.isPlayable); XCTAssertTrue(playable)
        XCTAssertEqual(try pitch(m4a, at: 1), 440, accuracy: 12); XCTAssertEqual(try pitch(m4a, at: 4), 880, accuracy: 20, "the second stretch comes after the first")
        try? FileManager.default.removeItem(at: m4a)
    }

    func testAnUnfinishedRecordingStillPlays() throws {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".aac"), f = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 48_000, channels: 1, interleaved: false)!
        defer { try? FileManager.default.removeItem(at: u) }
        let k = try XCTUnwrap(SoundKeeper(u, format: f)), b = AVAudioPCMBuffer(pcmFormat: f, frameCapacity: 48_000)!; b.frameLength = 48_000
        for i in 0..<48_000 { b.floatChannelData![0][i] = Float(sin(Double(i) * 0.06) * 0.4) }
        for _ in 0..<4 { k.write(b) }
        // Copied as it stands on the disk, before it's closed: what is left after Tenzy is closed by iPhone.
        let left = u.deletingPathExtension().appendingPathExtension("left.aac"); try FileManager.default.copyItem(at: u, to: left); defer { try? FileManager.default.removeItem(at: left) }
        let r = try AVAudioFile(forReading: left); XCTAssertGreaterThan(Double(r.length) / r.fileFormat.sampleRate, 2.5); k.close()
    }

    func testEveryLineKnowsWhenItWasSaid() {
        var w = HeardWords(), t = SpokenTimes()
        w.live = "Call"; t.saw(w, at: 2); w.live = "Call Anna"; t.saw(w, at: 3); w.finished("Call Anna today."); t.saw(w, at: 4)
        w.live = "Then"; t.saw(w, at: 9); w.finished("Then buy milk."); t.saw(w, at: 11); w.finished("And bread."); t.saw(w, at: 12, exact: 11.4)
        XCTAssertEqual(t.lines(w.committed), [NoteLine(at: 2, text: "Call Anna today."), NoteLine(at: 9, text: "Then buy milk."), NoteLine(at: 11.4, text: "And bread.")])
        XCTAssertEqual(NoteLine.playing(t.lines(w.committed), at: 10), 1); XCTAssertNil(NoteLine.playing(t.lines(w.committed), at: 1))
    }

    func testChangedWordsKeepTheirMomentAndName() {
        let old = [NoteLine(at: 0, text: "We meet on friday at tree", who: "Sam"), NoteLine(at: 8, text: "Bring the plans"), NoteLine(at: 15, text: "Thanks everyone")]
        let new = NoteLine.rejoined(old, "We meet on Friday at three\nIn the big room\nBring the plans\n\nThanks everyone")
        XCTAssertEqual(new.map(\.at), [0, 0, 8, 15]); XCTAssertEqual(new.map(\.who), ["Sam", "Sam", nil, nil]); XCTAssertEqual(new[0].text, "We meet on Friday at three")
        XCTAssertEqual(NoteLine.script([new[0]]), "[0:00] Sam: We meet on Friday at three"); XCTAssertEqual(NoteLine.matching(new, "PLANS"), [2]); XCTAssertEqual(NoteLine.matching(new, "sam").count, 2)
    }

    /// A note from an earlier version, without the new things, still opens; a deleted one comes back with its sound.
    func testOldNotesOpenAndADeletedOneComesBackWithItsSound() throws {
        let was = #"[{"id":"0E3C7A0E-3A52-4B5B-9E57-1D7E0C0F1A11","date":700000000,"title":"Old","text":"One\nTwo","summary":[],"todos":[]}]"#
        let n = try XCTUnwrap(try JSONDecoder().decode([VoiceNote].self, from: Data(was.utf8)).first); XCTAssertEqual(n.allLines.map(\.text), ["One", "Two"])
        let name = UUID().uuidString + ".aac"; try say(440, 1, to: SoundKeeper.url(name)); let bytes = try Data(contentsOf: SoundKeeper.url(name))
        let store = VoiceNoteStore.shared, mine = VoiceNote(title: "Wow test", text: "Hello there", summary: [], todos: [], sound: name)
        store.add(mine); store.delete(mine); XCTAssertFalse(FileManager.default.fileExists(atPath: SoundKeeper.url(name).path))
        let e = try XCTUnwrap(AppBin.all().first { $0.title == "Wow test" }); XCTAssertTrue(AppBin.restore(e))
        XCTAssertEqual(store.items.first { $0.id == mine.id }?.sound, name); XCTAssertEqual(try Data(contentsOf: SoundKeeper.url(name)), bytes)
        store.delete(mine); for e in AppBin.all() where e.title == "Wow test" { XCTAssertEqual(e.kind, .voiceNote) }
    }

    // MARK: ask about it

    private let meeting = ["Welcome everyone, thanks for joining on such short notice.", "The budget for the launch is 40,000 dollars, not a cent more.", "Priya will book the venue by next Friday.", "I think the blue logo looks better than the green one.",
        "We decided to move the launch to March 12 because the printers are late.", "Tom is on holiday until Monday, so Sam covers support.", "Let's talk about lunch.", "The website still needs photos of the team."]
    func testAQuestionIsAnsweredWithTheRightLine() {
        for (q, want) in [("How much money do we have?", 1), ("What's the budget?", 1), ("Who books the venue?", 2), ("When is the launch?", 4), ("Who covers support?", 5), ("Which logo looks better?", 3), ("Does the website need pictures?", 7)] {
            XCTAssertEqual(AskText.find(q, in: meeting).first, want, q)
        }
    }
    func testWhatIsntInItIsSaidToBeMissing() { for q in ["What is the wifi password?", "Who won the football match?", "How do I bake bread?", "When does the airport close?"] { XCTAssertEqual(AskText.find(q, in: meeting), [], q) } }

    // MARK: scam check

    func testSeveralScreenshotsReadAsOneTalk() {
        let a = ["Hi Mum", "I lost my phone", "This is my new number"], b = ["I lost my phone", "This is my new number", "Can you send me $300 today?", "OK"], c = ["OK", "Thank you"]
        XCTAssertEqual(ScamAnalyzer.joined([a, b, c]), "Hi Mum\nI lost my phone\nThis is my new number\nCan you send me $300 today?\nOK\nOK\nThank you")
        XCTAssertEqual(ScamAnalyzer.analyze(ScamAnalyzer.joined([a, b, c])).verdict, .likelyScam)
        XCTAssertNotEqual(ScamAnalyzer.analyze(a[0]).verdict, .likelyScam, "alone the first picture says nothing")
    }
    func testAddressesAndNumbersAreLookedAt() {
        func bad(_ s: String, _ claims: Bool = true, _ region: String = "US") -> [Bool] { ScamAnalyzer.senders(in: s, claims: claims, region: region).map(\.bad) }
        XCTAssertEqual(bad("Write to apple.support77@gmail.com"), [true]); XCTAssertEqual(bad("Lunch? anna@gmail.com", false), [false])
        XCTAssertEqual(bad("no-reply@paypal-billing.com"), [true]); XCTAssertEqual(bad("service@paypal.com"), [false]); XCTAssertEqual(bad("auto@mail.amazon.com"), [false]); XCTAssertEqual(bad("info@mybakery.com"), [false])
        XCTAssertEqual(bad("Call +1 876 555 0142"), [true]); XCTAssertEqual(bad("Call 1-900-555-0199"), [true]); XCTAssertEqual(bad("Call (312) 555-0142"), [false])
        XCTAssertEqual(bad("Call +63 2 8123 4567"), [true]); XCTAssertEqual(bad("Call +63 2 8123 4567", false), [false]); XCTAssertEqual(bad("Call +44 20 7946 0958", true, "GB"), [false])
        XCTAssertEqual(ScamAnalyzer.owner("mail.amazon.co.uk"), "amazon.co.uk")
        XCTAssertEqual(ScamAnalyzer.analyze("Your Apple ID is locked. Verify your account within 24 hours: write to apple.support77@gmail.com").verdict, .likelyScam)
    }
    func testAfterAScamTheFirstStepsComeFirst() {
        let s = ScamAnalyzer.after([.link, .card]); XCTAssertTrue(s[0].hasPrefix("Call the number on the back of your card")); XCTAssertEqual(ScamAnalyzer.after([]), [])
        for lang in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] { let w = Localizer.read(lang); for a in ScamAnalyzer.Already.allCases { for l in ScamAnalyzer.after([a]) + [a.title] { XCTAssertNotNil(w[l], "\(lang): \(l)") } } }
    }

    // MARK: checklist

    func testTypedLinesGetTheirDayTimeAndRepeat() {
        let now = day(2026, 12, 23)    // a Wednesday
        let e = PlannerStore.typed("Call the dentist Friday 3pm\nWater the plants every Sunday\n- Milk\nPay rent monthly\nGym every day at 7am\nPassport by Jan 15", list: "My list", now: now)
        XCTAssertEqual(e.map(\.text), ["Call the dentist Friday 3pm", "Water the plants every Sunday", "Milk", "Pay rent monthly", "Gym every day at 7am", "Passport by Jan 15"])
        XCTAssertEqual(parts(e[0].due), [2026, 12, 25, 15, 0]); XCTAssertTrue(e[0].hasTime); XCTAssertEqual(e[0].reminds, true)
        XCTAssertEqual(parts(e[1].due), [2026, 12, 27, 0, 0]); XCTAssertEqual(e[1].repeats, .weekly); XCTAssertNil(e[2].due); XCTAssertNil(e[2].repeats)
        XCTAssertEqual(e[3].repeats, .monthly); XCTAssertEqual(e[4].repeats, .daily); XCTAssertEqual(parts(e[4].due), [2026, 12, 24, 7, 0]); XCTAssertEqual(parts(e[5].due), [2027, 1, 15, 0, 0])
    }
    func testTickingARepeatMovesItOn() {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"); defer { try? FileManager.default.removeItem(at: u) }
        let s = PlannerStore(file: u); s.add([.init(text: "Rent", list: "Home", due: day(2027, 1, 31, 8), hasTime: true, repeats: .monthly), .init(text: "Milk", list: "Home"), .init(text: "Bins", list: "Home", due: day(2026, 12, 25), repeats: .weekdays)])
        XCTAssertEqual(parts(s.toggle(s.entries[0], now: day(2027, 1, 31))), [2027, 2, 28, 8, 0]); XCTAssertFalse(s.entries[0].done)
        XCTAssertEqual(parts(s.toggle(s.entries[0], now: day(2027, 2, 28))), [2027, 3, 31, 8, 0], "back on the 31st")
        XCTAssertNil(s.toggle(s.entries[1])); XCTAssertTrue(s.entries[1].done)
        XCTAssertEqual(parts(s.toggle(s.entries[2], now: day(2026, 12, 25))), [2026, 12, 28, 9, 0], "Friday goes on to Monday")
        s.reorder([s.entries[2].id, s.entries[0].id, s.entries[1].id]); XCTAssertEqual(PlannerStore(file: u).entries.map(\.text), ["Bins", "Rent", "Milk"])
        XCTAssertTrue(PlannerStore.words(s.entries, title: "Home").hasPrefix("Home\n☐ Bins · ")); XCTAssertTrue(PlannerStore.words(s.entries).hasSuffix("☑ Milk"))
        XCTAssertEqual(PlannerStore.Repeats.weekdays.rule.daysOfTheWeek?.count, 5)
    }
    func testOnlyComingTimesRing() {
        let now = day(2026, 12, 23); func e(_ d: Date, _ r: Bool? = true, done: Bool = false) -> PlannerStore.Entry { .init(text: "x", list: "l", done: done, due: d, hasTime: true, reminds: r) }
        XCTAssertEqual(PlannerStore.ringing([e(day(2026, 12, 25)), e(day(2026, 12, 24)), e(day(2026, 12, 22)), e(day(2026, 12, 24), nil), e(day(2026, 12, 24), done: true)], now: now).map { parts($0.due)[2] }, [24, 25])
        XCTAssertEqual(PlannerStore.ringing((0..<50).map { e(now.addingTimeInterval(Double($0 + 1) * 60)) }, now: now).count, 20)
    }

    // MARK: plan my day

    func testLengthsAreReadAndCanBeSet() {
        for (s, m) in [("Study for 2 hours", 120), ("Write report 45 min", 45), ("Run 1h 30m", 90), ("Clean half an hour", 30), ("Read 1.5 hours", 90), ("Dentist at 3pm", nil), ("Leave in 20 minutes", nil), ("Buy 2 melons", nil), ("Call mum an hour", 60)] as [(String, Int?)] { XCTAssertEqual(UntanglePlan.length(in: s), m, s) }
        let start = day(2026, 12, 23, 9); var p = UntanglePlan.make(from: "Write report 45 min\nStudy for 2 hours\nDentist at 3pm", energy: .normal, start: start)
        let report = p.steps.first { $0.title.contains("report") }!, study = p.steps.first { $0.title.contains("Study") }!; XCTAssertEqual(report.minutes, 45); XCTAssertEqual(study.minutes, 120)
        UntanglePlan.setLength(&p, report.id, 60); let flex = p.steps.filter { $0.fixedAt == nil }
        XCTAssertEqual(flex[1].start.timeIntervalSince(flex[0].start), Double(flex[0].totalMinutes) * 60); XCTAssertEqual(flex[0].start, start)
        let d = p.steps.first { $0.fixedAt != nil }!; XCTAssertEqual(UntanglePlan.free(before: d, in: p), Int(d.start.timeIntervalSince(flex.last!.end) / 60))
        let ev = UntanglePlan.events(p); XCTAssertEqual(ev.count, 3); for (a, b) in zip(ev, ev.dropFirst()) { XCTAssertLessThanOrEqual(a.end, b.start) }
    }
    func testThePlanIsThereAgainUntilItsOver() {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"), now = day(2026, 12, 23, 9); defer { try? FileManager.default.removeItem(at: u) }
        var p = UntanglePlan.make(from: "Laundry\nEmails", energy: .normal, start: now); UntanglePlan.markDone(&p, p.steps[0].id, now: now)
        UntanglePlan.keep(p, words: "Laundry\nEmails", at: u); let k = UntanglePlan.last(now, at: u); XCTAssertEqual(k?.plan, p); XCTAssertEqual(k?.words, "Laundry\nEmails")
        XCTAssertNil(UntanglePlan.last(now.addingTimeInterval(2 * 86_400), at: u)); UntanglePlan.keep(nil, words: "", at: u); XCTAssertNil(UntanglePlan.last(now, at: u))
    }
}
