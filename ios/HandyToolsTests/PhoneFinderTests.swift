import XCTest
@testable import HandyTools

/// Find My Phone's ears (Engines/PhoneFinder.swift). The same sounds the detector was tuned on off-device: claps,
/// speech, music, typing, knocking, room noise and whistles, made here sample by sample at 48 kHz.
final class PhoneFinderTests: XCTestCase {
    private let sr = 48_000.0
    private var seed: UInt64 = 42
    private func rnd() -> Double { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return Double(seed >> 11) / Double(1 << 53) }
    private func gauss() -> Double { let u = max(rnd(), 1e-12), v = rnd(); return (-2 * log(u)).squareRoot() * cos(2 * .pi * v) }

    private func clap(_ amp: Double = 0.7) -> [Double] {
        let n = Int(0.12 * sr)
        var x = (0..<n).map { i -> Double in let t = Double(i) / sr; return gauss() * exp(-t / 0.012) * min(1, t / 0.0008) }
        var prev = 0.0
        x = x.map { v in let d = v - prev; prev = v; return d * 0.7 + v * 0.3 }
        let m = x.map(abs).max() ?? 1
        return x.map { amp * $0 / m }
    }
    private func knock(_ amp: Double = 0.6) -> [Double] {
        (0..<Int(0.08 * sr)).map { i in let t = Double(i) / sr; return amp * sin(2 * .pi * 180 * t) * exp(-t / 0.015) + amp * 0.2 * gauss() * exp(-t / 0.003) }
    }
    private func key() -> [Double] { (0..<Int(0.01 * sr)).map { i in 0.08 * gauss() * exp(-Double(i) / sr / 0.002) } }
    private func tone(_ dur: Double, f: Double = 1800, amp: Double = 0.3) -> [Double] {
        var ph = 0.0
        return (0..<Int(dur * sr)).map { i in let t = Double(i) / sr; ph += 2 * .pi * f * (1 + 0.01 * sin(2 * .pi * 5 * t)) / sr; return amp * sin(ph) * min(1, t / 0.03) }
    }
    private func room(_ secs: Double, noise: Double = 0.004) -> [Double] { (0..<Int(secs * sr)).map { _ in gauss() * noise } }
    private func place(_ secs: Double, _ events: [(Double, [Double])], noise: Double = 0.004) -> [Double] {
        var y = room(secs, noise: noise)
        for (t0, s) in events { let i = Int(t0 * sr); for (k, v) in s.enumerated() where i + k < y.count { y[i + k] += v } }
        return y
    }
    private func speech(_ secs: Double) -> [Double] {
        var ph = 0.0
        var x = (0..<Int(secs * sr)).map { i -> Double in
            let t = Double(i) / sr; ph += 2 * .pi * (120 + 20 * sin(2 * .pi * 0.7 * t)) / sr
            var v = 0.0; for k in 1...24 { v += sin(Double(k) * ph) / Double(k) }
            return v * pow(max(0, sin(2 * .pi * 4 * t)), 2) * 0.25 + gauss() * 0.004
        }
        var s = 0.1
        while s < secs { let i = Int(s * sr); for k in 0..<Int(0.02 * sr) where i + k < x.count { x[i + k] += gauss() * exp(-Double(k) / sr / 0.004) * 0.15 }; s += 0.25 }
        return x
    }
    private func music(_ secs: Double) -> [Double] {
        var x = (0..<Int(secs * sr)).map { i -> Double in let t = Double(i) / sr; return 0.1 * (sin(2 * .pi * 220 * t) + sin(2 * .pi * 277 * t) + sin(2 * .pi * 330 * t)) }
        var s = 0.0
        while s < secs {
            let i = Int(s * sr); for k in 0..<Int(0.1 * sr) where i + k < x.count { let t = Double(k) / sr; x[i + k] += 0.5 * sin(2 * .pi * 60 * t) * exp(-t / 0.03) }
            let j = Int((s + 0.25) * sr); for k in 0..<Int(0.03 * sr) where j + k < x.count { x[j + k] += 0.25 * gauss() * exp(-Double(k) / sr / 0.005) }
            s += 0.5
        }
        return x
    }

    private func claps(_ x: [Double], needed: Int = 3) -> Bool {
        let d = PhoneFinder.Claps(sampleRate: sr, needed: needed)
        let f = x.map(Float.init); var heard = false
        var i = 0; while i < f.count { if d.feed(Array(f[i..<min(f.count, i + 4800)])) { heard = true }; i += 4800 }
        return heard
    }
    private func whistle(_ x: [Double]) -> Bool {
        let d = PhoneFinder.Whistle(sampleRate: sr)
        let f = x.map(Float.init); var heard = false
        var i = 0; while i < f.count { if d.feed(Array(f[i..<min(f.count, i + 4800)])) { heard = true }; i += 4800 }
        return heard
    }

    func testThreeClapsRing() { XCTAssertTrue(claps(place(4, [(1, clap()), (1.4, clap(0.6)), (1.8, clap(0.8))]))) }
    func testSoftFarClapsRing() { XCTAssertTrue(claps(place(4, [(1, clap(0.12)), (1.45, clap(0.1)), (1.9, clap(0.12))]))) }
    func testFourAndFiveClapsRing() {
        XCTAssertTrue(claps(place(5, [(1, clap()), (1.4, clap()), (1.8, clap()), (2.2, clap())])))
        XCTAssertTrue(claps(place(5, (0..<5).map { (1 + 0.35 * Double($0), clap()) })))
    }
    func testClapsOverSpeechAndMusicRing() {
        let c = place(4, [(1, clap()), (1.4, clap()), (1.8, clap())])
        XCTAssertTrue(claps(zip(speech(4), c).map(+)))
        let m = place(4, [(1, clap()), (1.45, clap()), (1.9, clap())])
        XCTAssertTrue(claps(zip(music(4), m).map(+)))
    }
    func testTwoClapsDoNot() { XCTAssertFalse(claps(place(4, [(1, clap()), (1.4, clap())]))) }
    func testSpeechMusicTypingKnockingDoNot() {
        XCTAssertFalse(claps(speech(8)), "speech")
        XCTAssertFalse(claps(music(8)), "music")
        XCTAssertFalse(claps(music(8).map { $0 * 2 }), "loud music")
        XCTAssertFalse(claps(place(6, stride(from: 0.5, to: 5.5, by: 0.13).map { ($0, key()) })), "typing")
        XCTAssertFalse(claps(place(4, [(1, knock()), (1.2, knock()), (1.4, knock())])), "knock knock knock")
        XCTAssertFalse(claps(room(6, noise: 0.05)), "loud steady noise")
    }
    func testSlowOrUnevenClapsDoNot() {
        XCTAssertFalse(claps(place(8, [(1, clap()), (3, clap()), (5, clap())])), "2 s apart")
        XCTAssertFalse(claps(place(4, [(1, clap()), (1.25, clap()), (2.0, clap())])), "uneven")
    }

    func testAHeldWhistleRings() {
        XCTAssertTrue(whistle(place(3, [(1, tone(0.8))])))
        XCTAssertTrue(whistle(place(3, [(1, tone(0.8, amp: 0.05))])), "quiet whistle")
        XCTAssertTrue(whistle(place(3, [(1, tone(0.8, f: 1200))])), "lower whistle")
    }
    func testShortBeepsSpeechMusicAndNoiseDoNotWhistle() {
        XCTAssertFalse(whistle(place(3, [(1, tone(0.2))])), "0.2 s")
        XCTAssertFalse(whistle(place(3, [(1, tone(0.3, f: 3000))])), "short beep")
        XCTAssertFalse(whistle(speech(8)), "speech")
        XCTAssertFalse(whistle(music(8)), "music")
        XCTAssertFalse(whistle(room(8, noise: 0.05)), "noise")
    }
}

/// v12 (14 Dec): recorded clips, made off-device (scratchpad clap/fixtures.py) and kept as 48 kHz WAVs that the Android
/// tests read too, so both phones are held to the same sounds. "fp_ring_*" must ring: hand claps near, across a 3 m room,
/// and across the room with a TV on. "fp_quiet_*" must not: talk and a TV in a quiet room and short phrases (each of
/// these rang the v11 detector), and doors. No real person's audio.
final class PhoneFinderRecordedTests: XCTestCase {
    static func wav(_ url: URL) -> (rate: Double, samples: [Float])? {
        guard let d = try? Data(contentsOf: url), d.count > 44 else { return nil }
        let b = [UInt8](d)
        func u32(_ i: Int) -> Int { Int(b[i]) | Int(b[i + 1]) << 8 | Int(b[i + 2]) << 16 | Int(b[i + 3]) << 24 }
        let rate = Double(u32(24))
        var i = 12
        while i + 8 <= b.count {
            let id = String(bytes: b[i..<(i + 4)], encoding: .ascii) ?? ""
            let size = u32(i + 4)
            if id == "data" {
                var out: [Float] = []
                out.reserveCapacity(size / 2)
                var k = i + 8
                let end = min(b.count, i + 8 + size)
                while k + 1 < end {
                    let v = Int16(bitPattern: UInt16(b[k]) | UInt16(b[k + 1]) << 8)
                    out.append(Float(v) / 32767)
                    k += 2
                }
                return (rate, out)
            }
            i += 8 + size
        }
        return nil
    }

    static func clips() -> [URL] {
        let bundle = Bundle(for: PhoneFinderRecordedTests.self)
        let urls = bundle.urls(forResourcesWithExtension: "wav", subdirectory: nil) ?? []
        return urls.filter { $0.lastPathComponent.hasPrefix("fp_") }.sorted { $0.lastPathComponent < $1.lastPathComponent }
    }

    func testRecordedClapsRingAndHouseholdSoundsDoNot() throws {
        let clips = Self.clips()
        XCTAssertGreaterThanOrEqual(clips.count, 7, "the recorded clips are missing from the test bundle")
        for url in clips {
            guard let w = Self.wav(url) else { XCTFail("can't read \(url.lastPathComponent)"); continue }
            let d = PhoneFinder.Claps(sampleRate: w.rate)
            var heard = false
            var i = 0
            while i < w.samples.count { if d.feed(Array(w.samples[i..<min(w.samples.count, i + 4800)])) { heard = true }; i += 4800 }
            let want = url.lastPathComponent.hasPrefix("fp_ring_")
            XCTAssertEqual(heard, want, "\(url.lastPathComponent): \(heard ? "rang" : "stayed quiet")")
        }
    }

    func testP90IsLinearLikeTheOffDeviceBench() {
        XCTAssertEqual(PhoneFinder.Claps.p90([1, 2, 3, 4, 5, 6, 7, 8, 9, 10]), 9.1, accuracy: 1e-9)
        XCTAssertEqual(PhoneFinder.Claps.p90([5]), 5)
        XCTAssertEqual(PhoneFinder.Claps.p90([]), 0)
    }
}

/// Ringing at full volume and putting the volume back (Manan's phone rang silently with the volume at zero).
final class VolumeBoostTests: XCTestCase {
    func testRingsAtFullFromZeroAndPutsItBack() {
        var b = VolumeBoost()
        XCTAssertEqual(b.begin(current: 0), 1)
        XCTAssertEqual(b.end(current: 1), 0)
    }
    func testRingingAgainKeepsTheFirstLevel() {
        var b = VolumeBoost()
        _ = b.begin(current: 0.3)
        _ = b.begin(current: 1)
        XCTAssertEqual(b.end(current: 1), 0.3)
    }
    func testThePersonsOwnChangeWins() {
        var b = VolumeBoost()
        _ = b.begin(current: 0.2)
        XCTAssertNil(b.end(current: 0.5), "they turned it down while it rang: leave it where they put it")
    }
    func testNothingToPutBack() {
        var b = VolumeBoost()
        XCTAssertNil(b.end(current: 0.4), "it never rang")
        _ = b.begin(current: 1)
        XCTAssertNil(b.end(current: 1), "it was already at full")
        XCTAssertNil(b.end(current: 1), "only once")
    }
}

/// Phone safety (14 Dec, Manan): Find My Phone folded into one tool, off Home, still found by the words people use.
@MainActor
final class PhoneSafetyCatalogTests: XCTestCase {
    func testRenamedOffHomeAndStillFoundBySearchWords() {
        guard let t = TOOLS.first(where: { $0.id == "findphone" }) else { return XCTFail("the tool is gone") }
        XCTAssertEqual(t.name, "Phone safety")
        XCTAssertEqual(HomeShelves.jobName("findphone"), "Phone safety")
        for w in ["clap", "whistle", "find my phone", "find phone", "lost phone", "phone safety"] {
            XCTAssertTrue(t.keywords.contains(w), "search word \(w) no longer finds Phone safety")
        }
        XCTAssertFalse(HomeLoved.picks.contains { $0.id == "findphone" }, "still in Most loved")
        XCTAssertFalse(TryNew.list.contains { $0.id == "findphone" }, "still in Try something new")
        XCTAssertNotNil(HomeShelves.shelf(of: "findphone"), "not in All helpers any more")
        for p in HomeLoved.picks { XCTAssertFalse(p.title.lowercased().contains("clap"), "\(p.id) still says clap") }
    }
}

/// The 8 PM reminder: always the next 8 PM, never one in the past.
final class FindNudgeTests: XCTestCase {
    func testNextEvening() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "America/Chicago")!
        let morning = cal.date(from: DateComponents(year: 2026, month: 12, day: 14, hour: 9))!
        let night = cal.date(from: DateComponents(year: 2026, month: 12, day: 14, hour: 21))!
        let eight = cal.date(from: DateComponents(year: 2026, month: 12, day: 14, hour: 20))!
        XCTAssertEqual(FindNudge.next(after: morning, calendar: cal), eight)
        XCTAssertEqual(FindNudge.next(after: night, calendar: cal), cal.date(from: DateComponents(year: 2026, month: 12, day: 15, hour: 20))!)
        XCTAssertEqual(FindNudge.next(after: eight, calendar: cal), cal.date(from: DateComponents(year: 2026, month: 12, day: 15, hour: 20))!)
    }
}

/// Phone Guard: picked up = tilted past 20° or jolted, never set off by the table's tiny shakes.
final class PhoneGuardTests: XCTestCase {
    private let flat = (x: 0.0, y: 0.0, z: -1.0)
    func testLyingStillIsNotMoved() {
        XCTAssertFalse(PhoneFinder.moved(baseline: flat, now: (0.02, -0.01, -0.99)))
        XCTAssertFalse(PhoneFinder.moved(baseline: flat, now: (0.1, 0.05, -1.05)), "a tap on the table")
    }
    func testPickedUpIsMoved() {
        XCTAssertTrue(PhoneFinder.moved(baseline: flat, now: (0, -0.5, -0.86)), "tilted 30°")
        XCTAssertTrue(PhoneFinder.moved(baseline: flat, now: (0, 0, -1.5)), "lifted fast")
        XCTAssertTrue(PhoneFinder.moved(baseline: flat, now: (0, -1, 0)), "stood up")
    }
}

/// The "If found, please call" Lock Screen picture: the screen's own size, the words drawn on it.
final class LostScreenTests: XCTestCase {
    func testThePictureIsTheScreensSizeWithTheCardOnIt() {
        let size = CGSize(width: 390, height: 844)
        let img = LostScreen.render(phone: "(555) 010-2234", note: "Reward offered", photo: nil, size: size, scale: 1)
        XCTAssertEqual(img.size, size)
        guard let cg = img.cgImage, let data = cg.dataProvider?.data, let p = CFDataGetBytePtr(data) else { return XCTFail("no pixels") }
        let bpr = cg.bytesPerRow, bpp = cg.bitsPerPixel / 8
        // Count near-white pixels inside the card: the number is drawn in white there and nowhere else.
        var white = 0
        for y in Int(844 * 0.58)..<Int(844 * 0.75) { for x in 30..<360 {
            let o = y * bpr + x * bpp
            if p[o] > 230 && p[o + 1] > 230 && p[o + 2] > 230 { white += 1 }
        } }
        XCTAssertGreaterThan(white, 400, "the number is on the card")
        var whiteTop = 0
        for y in 40..<200 { for x in 30..<360 { let o = y * bpr + x * bpp; if p[o] > 230 && p[o + 1] > 230 && p[o + 2] > 230 { whiteTop += 1 } } }
        XCTAssertEqual(whiteTop, 0, "nothing under the clock")
    }
}
