import AVFoundation
import Photos
import UserNotifications
import Vision
import XCTest
@testable import HandyTools

/// Nothing unread may be offered for deleting, and nothing Tenzy waits on may hold a tool: each thing it depends on is made to hang, and
/// the tools that use it must come back, in time, with a true answer.
final class StallTests: XCTestCase {
    override func tearDown() { Deadline.hanging = []; Deadline.scale = 1; Deadline.Pause.shared.clear() }

    private func within<T>(_ s: Double, _ what: String, line: UInt = #line, _ work: () async -> T) async -> T {
        let t = Date(), r = await work(), took = Date().timeIntervalSince(t)
        XCTAssertLessThan(took, s, "\(what) took \(String(format: "%.1f", took)) s", line: line); print("DIAG| \(what): \(String(format: "%.1f", took)) s"); return r
    }
    private static func page(_ lines: [String]) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: 900, height: 1500), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 900, height: 1500))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 60, y: 120 + CGFloat(i) * 80), withAttributes: [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black]) }
        }
    }
    private static let chat = page(["lol ok", "see you there", "running late", "no worries"])
    private static let bill = page(["CORNER MARKET", "Order # 1182", "Bread 4.20", "Milk 3.10", "Subtotal 42.10", "Tax 3.47", "Total 45.57", "Visa ending 4821", "Thank you for shopping"])
    private func shot(_ id: String, _ what: @escaping @Sendable (Bool) async -> PhotoFinder.Loaded) -> SweepPhoto { SweepPhoto(id: id, modified: 1, taken: Date(), saved: nil, screenshot: true) { _, cloud, _ in await what(cloud) } }
    private func image(_ i: UIImage) -> PhotoFinder.Loaded { .image(i.resized(maxDimension: 720)) }

    // MARK: 1. deleting

    func testOnlyAPictureThatWasLookedAtCanBeClutter() async {
        nonisolated(unsafe) let chat = image(Self.chat), bill = image(Self.bill)
        let photos = [shot("chat") { _ in chat }, shot("bill") { _ in bill }, shot("cloud") { $0 ? .failed : .cloudOnly }, shot("broken") { _ in .failed },
                      shot("slow") { _ in try? await Task.sleep(for: .seconds(3600)); return .failed }]
        var l = PhotoSweep.Limits(); l.local = 2; l.cloud = 1
        let r = await within(20, "tidy with unreadable, iCloud-only and slow photos") { await SmartTidy.sort(photos, cache: [:], limits: l) }
        XCTAssertEqual(r.clutter, ["chat"], "only the chat was read and is of no use"); XCTAssertEqual(r.useful, ["bill"]); XCTAssertEqual(Set(r.unread), ["cloud", "broken", "slow"])
        // An older look that never checked for faces doesn't count as looked at.
        let old = PhotoFinder.Seen(modified: 1, labels: [], text: "", faces: 0, codes: 0, screenshot: true)
        let again = await SmartTidy.sort([photos[2]], cache: ["cloud": old], limits: l); XCTAssertEqual(again.unread, ["cloud"]); XCTAssertTrue(again.clutter.isEmpty)
    }
    func testWithAReaderThatNeverAnswersNothingIsOffered() async {
        nonisolated(unsafe) let chat = image(Self.chat); Deadline.hanging = [.vision]; Deadline.scale = 0.2
        let r = await within(20, "tidy, Vision silent") { await SmartTidy.sort((0..<12).map { shot("s\($0)") { _ in chat } }, cache: [:]) }
        XCTAssertTrue(r.clutter.isEmpty, "\(r.clutter.count) pictures nobody looked at were offered"); XCTAssertEqual(r.unread.count, 12)
        let people = await PeopleScan.hasPeople(shot("x") { _ in chat }); XCTAssertNil(people, "not checked was called no people")
        Deadline.hanging = []; Deadline.scale = 1; let away = await PeopleScan.hasPeople(shot("y") { _ in .cloudOnly }); XCTAssertNil(away)
        let seen = await PeopleScan.hasPeople(shot("z") { _ in chat }); XCTAssertEqual(seen, false)
    }
    func testBurstFramesThatDontOpenAreLeftOut() async {
        nonisolated(unsafe) let pic = image(Self.chat)
        let open = await within(8, "burst frames") { await SmartTidy.opens([shot("a") { _ in pic }, shot("b") { _ in .cloudOnly }, shot("c") { _ in try? await Task.sleep(for: .seconds(3600)); return .failed }]) }
        XCTAssertEqual(open, ["a"])
    }
    @MainActor func testTheUnreadAreShownButNeverCountedOrTicked() {
        let g = SmartTidy.Group(id: "unread", ids: [], bytes: 0, kept: 0, selected: false, unread: ["a", "b"])
        XCTAssertEqual(SmartTidy.title(g), "Not checked yet"); XCTAssertFalse(g.selected); XCTAssertTrue(g.ids.isEmpty)
        let was = try? JSONDecoder().decode(SmartTidy.Group.self, from: Data(#"{"id":"bursts","ids":["x"],"bytes":5,"kept":1,"selected":true}"#.utf8)); XCTAssertEqual(was?.ids, ["x"])
    }

    // MARK: 2. the guard

    func testLongWorkThatMovesIsNeverCutOff() async {
        let r = await Deadline.moving(for: .export, still: 1) { beat -> Int in for i in 0..<8 { try? await Task.sleep(for: .milliseconds(500)); beat.at(Double(i + 1) / 8) }; return 7 }
        XCTAssertEqual(r, 7, "four seconds of work with a one-second standstill limit was stopped while it moved")
        let stuck = await within(4, "work that stops halfway") { await Deadline.moving(for: .export, still: 1) { beat -> Int in beat.at(0.5); while true { beat.at(0.5); usleep(100_000) } } }
        XCTAssertNil(stuck, "the same number again isn't progress")
    }
    func testStopEndsAGuardedWaitAtOnce() async throws {
        let t = Task { await Deadline.moving(for: .icloud) { _ in try? await Task.sleep(for: .seconds(3600)); return 1 } }
        try await Task.sleep(for: .milliseconds(300)); let at = Date(); t.cancel(); let r = await t.value; XCTAssertNil(r); XCTAssertLessThan(Date().timeIntervalSince(at), 0.5)
    }
    func testAFilmOfAThousandFramesDoesntWaitAThousandTimes() async {
        Deadline.hanging = [.vision]; Deadline.scale = 0.1
        _ = await within(5, "300 looks at a silent Vision") { await OffPool.run { for _ in 0..<300 { _ = Deadline.blocking(for: .vision) { 1 } } } }
        Deadline.hanging = []; let ok = await OffPool.run { Deadline.blocking(for: .vision) { 1 } }; XCTAssertEqual(ok, 1)
    }

    /// One hiccup must not cost half a minute of poor reading: right after two silences a page is still read in full.
    func testAReadRightAfterTwoSilencesHasAllItsWords() async {
        defer { Deadline.Pause.shared.clear() }
        let r = VNRecognizeTextRequest(), kind = VNImageRequestHandler.kind([r])
        for _ in 0..<2 { Deadline.Pause.shared.note(.vision, kind, answered: false) }
        XCTAssertEqual(Deadline.Pause.shared.turn(.vision, kind), .wait, "two silences pause that kind"); XCTAssertEqual(Deadline.Pause.shared.turn(.vision, "faces"), .go, "and no other")
        let words = await OffPool.run { DocEngine.recognize(Self.bill) }.map(\.text).joined(separator: "\n").uppercased()
        for w in ["CORNER MARKET", "45.57", "SUBTOTAL", "VISA"] { XCTAssertTrue(words.contains(w), "\(w) is missing: \(words)") }
        // A question let through after five seconds, and answered, ends it.
        XCTAssertEqual(Deadline.Pause.shared.turn(.vision, kind, now: Date().addingTimeInterval(6)), .probe); Deadline.Pause.shared.note(.vision, kind, answered: true)
        XCTAssertEqual(Deadline.Pause.shared.turn(.vision, kind), .go)
    }

    // MARK: 6. each thing Tenzy depends on, hanging

    func testPhotosAndICloudHang() async {
        Deadline.hanging = [.photos, .icloud]; Deadline.scale = 0.1; let a = PHAsset()
        let v = await within(6, "an iCloud video") { await PhotoFetch.video(a) }; XCTAssertNil(v)
        let d = await within(6, "an iCloud original") { await PhotoFinder.original(a) }; XCTAssertNil(d)
        let p = await within(6, "an iCloud picture") { await PhotoFinder.image(a, side: 300) }; XCTAssertNil(p)
        let shy = PhotoFinder.Patience(); _ = await within(8, "ten iCloud pictures in a row") { for _ in 0..<10 { _ = await PhotoFinder.image(a, side: 300, patience: shy) } }; XCTAssertFalse(shy.left)
    }
    func testNetworkAndMapsHang() async {
        Deadline.hanging = [.network]; Deadline.scale = 0.1; let u = URL(string: "https://example.com/page")!
        let m = await within(4, "road miles") { await MileageRoute.find(from: "Home", to: "Work") }; XCTAssertNil(m)
        let n = await within(3, "a drive's street") { await DrivePlaces.name(lat: 41.7, lng: -88.1) }; XCTAssertEqual(n, "")
        let w = await within(6, "a page read aloud") { await ReadSource.fromWeb(u) }; XCTAssertEqual(w, "")
        let f = await within(6, "a page for a tool") { await ChainExtras.fetch(u) }; XCTAssertNil(f)
        let p = await within(6, "a watched price") { await PageWatcher.fetch(u, etag: nil) }; if case .failed(let why) = p { XCTAssertTrue(why.contains("too long")) } else { XCTFail("a silent page wasn't called one") }
    }
    func testVisionHangs() async {
        Deadline.hanging = [.vision]; Deadline.scale = 0.1; let img = Self.bill
        let l = await within(5, "a page's words") { await OffPool.run { DocEngine.recognize(img) } }; XCTAssertTrue(l.isEmpty)
        let t = await within(5, "a picture's words") { await AIEngine.recognizeText(img) }; XCTAssertEqual(t, "")
        let b = await within(5, "a licence's code") { await AccidentKit.barcode(in: img) }; XCTAssertNil(b)
    }
    func testSpeechHangs() async throws {
        Deadline.hanging = [.speech]; Deadline.scale = 0.1; let s = await within(5, "a spoken sample") { await SpokenSample.make("Hello from the stall test \(UUID().uuidString)") }; XCTAssertNil(s)
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "nothing", withExtension: "m4a") ?? { let o = FileManager.default.temporaryDirectory.appendingPathComponent("quiet.wav"); let f = AVAudioFormat(standardFormatWithSampleRate: 16_000, channels: 1)!; guard let w = try? AVAudioFile(forWriting: o, settings: f.settings), let b = AVAudioPCMBuffer(pcmFormat: f, frameCapacity: 32_000) else { return nil }; b.frameLength = 32_000; try? w.write(from: b); return o }())
        let h = await within(12, "the best transcriber") { await BestSpeech.transcribe(u) }; XCTAssertNil(h)
    }
    func testAppleIntelligenceHangs() async {
        Deadline.hanging = [.intelligence]; Deadline.scale = 0.05
        let r = await within(6, "a question to the model") { await AIEngine.ask(60) { 1 } }; XCTAssertNil(r); _ = await AIEngine.ask(60) { 1 }
        _ = await within(1, "twenty more once it's known to be silent") { for _ in 0..<20 { _ = await AIEngine.ask(60) { 1 } } }
        // A thinking tool still answers, with its built-in way.
        let a = await within(20, "Think it through") { await Self.think("Should I lease or buy a car if I drive 8,000 miles a year?") }; XCTAssertFalse(a.isEmpty)
    }
    @MainActor private static func think(_ q: String) async -> String { let c = ThinkBrain.Conversation(); await c.ask(q); return c.last?.headline ?? "" }
    func testAnExportHangs() async throws {
        let made = await SampleAssets.movie(seconds: 3, withSound: true), clip = try XCTUnwrap(made); Deadline.scale = 0.05
        let before = temp(); Deadline.hanging = [.export]
        let t = await within(20, "a trim") { await VideoEngine.trim(clip, start: 0, end: 1) }; XCTAssertNil(t)
        let j = await within(20, "a join") { await VideoJoin.join([clip, clip]) }; XCTAssertNil(j)
        let s = await within(20, "a re-save") { await VideoEngine.transcodeH264(AVURLAsset(url: clip)) }; XCTAssertNil(s)
        XCTAssertEqual(temp().subtracting(before).filter { $0.hasSuffix("mp4") }, [], "half a video was left behind")
        Deadline.hanging = []; Deadline.scale = 1; let ok = await VideoEngine.trim(clip, start: 0, end: 1); XCTAssertNotNil(ok, "nothing works after a stall")
    }
    private func temp() -> Set<String> { Set((try? FileManager.default.contentsOfDirectory(atPath: NSTemporaryDirectory())) ?? []) }

    // MARK: 5. the reminder and the time left

    func testNothingIsBookedAheadForAutoruns() {
        var p = SmartRuns.Plan(); p.on = true; p.twice = true
        for k in SmartRuns.Kind.allCases {
            XCTAssertTrue(SmartRunAlerts.requests(k, p, waiting: 3).isEmpty, "\(k) still books an alert ahead")
            XCTAssertTrue(SmartRunAlerts.requests(k, p, waiting: 0).isEmpty, "\(k) still books a 'Tap and Tenzy…' alert")
        }
    }
    func testTimeLeftIsTrue() {
        func run(_ pace: (Double) -> Double, check: (Double, Double) -> Void) {   // pace: share a second at a moment; told every 0.4 s
            var v = 0.0, t = 0.0, path: [(Double, Double)] = []; while v < 1 { t += 0.4; v = min(1, v + pace(t) * 0.4); path.append((v, t)) }
            let g = TimeLeft(), end = t; for (v, t) in path { g.saw(v, at: t); if let s = g.seconds(at: t), v < 1 { XCTAssertGreaterThanOrEqual(s, 0); check(end - t, s) } }
        }
        run({ _ in 1 / 60 }) { real, said in XCTAssertEqual(said, real, accuracy: max(1.5, real * 0.1), "steady work") }
        // Slows to a third halfway: a quarter minute later the number is within a third of the truth.
        var worst = 0.0; run({ $0 < 30 ? 1 / 60 : 1 / 180 }) { real, said in if real < 70, real > 15 { worst = max(worst, abs(said - real) / real) } }; XCTAssertLessThan(worst, 0.5)
        // Standing still: it doesn't run down to nothing.
        let g = TimeLeft(); for i in 1...20 { g.saw(Double(i) * 0.02, at: Double(i)) }; let now = g.seconds(at: 20)!, later = g.seconds(at: 80)!; XCTAssertGreaterThanOrEqual(later, now, "the time left ran down while nothing happened")
        XCTAssertNil(TimeLeft().seconds(at: 5))
    }
    /// On real work: twenty photos of 0.3 s each. Halfway, what's said is within half of what it then takes.
    func testTimeLeftOnARealScan() async {
        nonisolated(unsafe) let pic = image(Self.chat); let g = TimeLeft(), start = Date(), lock = NSLock(); nonisolated(unsafe) var said: (Double, Double)?; nonisolated(unsafe) let guess = g
        let bar = LiveBar(total: 60) { v, _ in lock.lock(); defer { lock.unlock() }; let t = Date().timeIntervalSince(start); guess.saw(v, at: t); if said == nil, v > 0.5, let s = guess.seconds(at: t) { said = (t, s) } }
        _ = await PhotoSweep.look((0..<60).map { i in shot("p\(i)") { _ in try? await Task.sleep(for: .milliseconds(300)); return pic } }, cache: [:], bar: bar); bar.finish()
        let took = Date().timeIntervalSince(start); guard let said else { return XCTFail("no time left was ever said in \(took) s") }
        print("DIAG| time left: at \(said.0) s said \(said.1), it took \(took - said.0)"); XCTAssertEqual(said.1, took - said.0, accuracy: max(2, (took - said.0) * 0.5))
    }
}

/// The readings that failed in the long check, run right after everything above has hung, in the same process (its name puts it there).
final class StallThenReadTests: XCTestCase {
    func testADimPhotoIsStillRead() async throws { try await RunCheckTests().testAnotherWayReadsADimPhoto() }
    func testADimPhotoTheFinderMissesIsStillRead() async throws { try await RunCheckTests().testADimPhotoIsReadWhenTheReaderAndTheFinderBothMissIt() }
    func testAStripIsStillNotThePage() throws { try PageCutTests().testAStripOfAPageIsNeverTakenForThePage() }
    func testAReceiptsReturnDateIsStillFound() async throws { try await SampleJobTests().testRecentReceiptGetsAReturnByReminder() }
    func testEveryPageOfAPDFKeepsItsWords() async throws { try await StepRuleTests().testAPhotoStepOnEveryPageOfAPDF() }
}

/// 25 Dec (Manan): six autorun alerts at once, "Tap and Tenzy…" nudges, taps that opened the autoruns page.
final class AutorunAlertTapTests: XCTestCase {
    func testOneAlertOpensWhatItMade() {
        for k in SmartRuns.Kind.allCases {
            let c = SmartRunAlerts.digest([(k, 2)])
            XCTAssertEqual(c?.userInfo["open"] as? String, SmartRunAlerts.page(k), "\(k) must open its result")
            XCTAssertNotEqual(c?.userInfo["open"] as? String, "smartruns")
            XCTAssertEqual(c?.threadIdentifier, "autoruns")
            XCTAssertNil(c?.body.range(of: "Tap and Tenzy"), "\(k): a result alert never asks for a tap to make it")
        }
        XCTAssertNil(SmartRunAlerts.digest([(.receipts, 0), (.dayCollage, 0)]), "nothing made, nothing said")
        let many = SmartRunAlerts.digest([(.heavyVideos, 2), (.tidyPhotos, 20), (.readyToPost, 6), (.receipts, 0)])
        XCTAssertEqual(many?.body, "2 videos can be smaller · 20 photos to tidy · 6 clips ready to post")
        XCTAssertEqual(many?.userInfo["open"] as? String, "autorunresults", "several results open the list of them")
        XCTAssertEqual(SmartRunAlerts.page(.dayCollage), "smartcollage")
    }
}

/// 25 Dec (Manan): one note for the whole sweep, saying what was done and where it is.
final class SweepNoteTests: XCTestCase {
    func testOneNoteSaysWhatWasDoneAndWhatWaits() {
        let c = SmartRunAlerts.digest([(.dayCollage, 0), (.heavyVideos, 3)], done: [.receipts: 11, .dayCollage: 1])
        XCTAssertEqual(c?.title, "Today's sweep is done")
        XCTAssertEqual(c?.body, "11 expenses added to your sheet · your collage is saved in Photos · 3 videos can be smaller")
        XCTAssertEqual(c?.userInfo["open"] as? String, "autorunresults")
        XCTAssertEqual(SmartRunAlerts.digest([], done: [.receipts: 2])?.userInfo["open"] as? String, "smartreceipts", "one result opens it")
        XCTAssertNil(SmartRunAlerts.digest([(.receipts, 0)], done: [:]))
    }
    func testAutoIsKeptWithThePlan() throws {
        var p = SmartRuns.Plan(); p.on = true; p.auto = true
        let back = try JSONDecoder().decode(SmartRuns.Plan.self, from: JSONEncoder().encode(p))
        XCTAssertEqual(back.auto, true)
        let old = try JSONDecoder().decode(SmartRuns.Plan.self, from: Data(#"{"on":true,"twice":false,"hour":20,"minute":0}"#.utf8))
        XCTAssertNil(old.auto, "a plan saved before this still loads, as Let me look first")
        XCTAssertTrue(SmartRuns.Kind.receipts.canAuto); XCTAssertFalse(SmartRuns.Kind.heavyVideos.canAuto, "originals are never replaced on their own")
    }
}

/// 25 Dec: "scan my receipts… into my Excel sheet" offered Watermark my ID and Hear the words in a photo.
final class ReceiptOffersTests: XCTestCase {
    func testReceiptWordsAreSeenInEveryLanguage() {
        for s in ["scan my receipts and put them in excel", "track my expenses", "mis recibos de hoy", "mes reçus", "meine Quittungen", "le mie ricevute", "minhas despesas", "मेरी रसीदें", "レシートを読んで", "我的收据"] { XCTAssertTrue(BuilderView.aboutReceipts(s), s) }
        for s in ["watermark my id", "read the words in my photo", "make a gif"] { XCTAssertFalse(BuilderView.aboutReceipts(s), s) }
    }
}

/// 25 Dec (Manan): an MP4 named ".webm" was taken for a WebM; what a file is comes from its bytes.
final class ContentNotNameTests: XCTestCase {
    func testAnMP4CalledWebmIsAnMP4() throws {
        let src = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "smp-redfilm", withExtension: "mp4"))
        let fake = FileManager.default.temporaryDirectory.appendingPathComponent("holiday-\(UUID().uuidString.prefix(4)).webm")
        try? FileManager.default.removeItem(at: fake); try FileManager.default.copyItem(at: src, to: fake)
        let staged = try XCTUnwrap(FileLanding.stage(fake))
        XCTAssertEqual(staged.pathExtension, "mp4", "still called \(staged.lastPathComponent)")
        XCTAssertTrue(staged.lastPathComponent.hasPrefix("holiday-"), "the name was lost: \(staged.lastPathComponent)")
    }
    func testSameFamilyNamesAreLeftAlone() {
        XCTAssertFalse(FileSniff.contradicts(name: "jpeg", content: "jpg"))
        XCTAssertFalse(FileSniff.contradicts(name: "mov", content: "mp4"))
        XCTAssertFalse(FileSniff.contradicts(name: "png", content: "jpg"), "a picture is a picture")
        XCTAssertTrue(FileSniff.contradicts(name: "webm", content: "mp4"))
        XCTAssertTrue(FileSniff.contradicts(name: "mp3", content: "wav"))
        XCTAssertTrue(FileSniff.contradicts(name: "pdf", content: "mp4"))
        XCTAssertFalse(FileSniff.contradicts(name: "txt", content: "pdf"), "only media and paper names are changed")
    }
}
