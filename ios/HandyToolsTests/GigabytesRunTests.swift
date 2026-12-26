import XCTest
import UniformTypeIdentifiers
import ImageIO
@testable import HandyTools

/// 25 Dec batch: Free up gigabytes (order, lanes, time left from bytes, save after each item), crash reports, Most loved by use.
final class GigabytesRunTests: XCTestCase {
    func testBiggestFirst() {
        let o = ReclaimRun.order([("a", 10), ("b", 4_000), ("c", 300), ("d", 4_000)]) { $0.1 }
        XCTAssertEqual(o.map(\.0), ["b", "d", "c", "a"])
    }
    func testLanes() {
        XCTAssertEqual(ReclaimRun.atOnce(lowPower: false, thermal: .nominal, cores: 6), 3)
        XCTAssertEqual(ReclaimRun.atOnce(lowPower: false, thermal: .fair, cores: 6), 2)
        XCTAssertEqual(ReclaimRun.atOnce(lowPower: true, thermal: .nominal, cores: 6), 1)
        XCTAssertEqual(ReclaimRun.atOnce(lowPower: false, thermal: .serious, cores: 6), 1)
    }
    /// The owner saw the estimate climb. From bytes at a steady rate, it only falls as the run goes on.
    func testTimeLeftFromBytesNeverClimbsAtASteadyRate() {
        let total = 10_000_000_000.0, rate = 20_000_000.0   // 20 MB a second
        XCTAssertNil(ReclaimRun.secondsLeft(doneBytes: rate * 3, totalBytes: total, elapsed: 3), "no wild first guess")
        var last = Double.infinity
        for t in stride(from: 10.0, through: 490, by: 20) {
            let s = ReclaimRun.secondsLeft(doneBytes: rate * t, totalBytes: total, elapsed: t)!
            XCTAssertEqual(s, total / rate - t, accuracy: 0.5)
            XCTAssertLessThan(s, last); last = s
        }
    }
    func testLeftLine() {
        XCTAssertEqual(ReclaimRun.leftLine(30), L("Under a minute left"))
        XCTAssertEqual(ReclaimRun.leftLine(361), String(format: L("About %d min left"), 7))
        XCTAssertEqual(ReclaimRun.leftLine(nil), L("Working out the time left…"))
    }
    /// Saved after every item; reloading gives what's left, so a stopped run carries on where it stopped.
    func testSavedAfterEachItemAndResumes() {
        var s = ReclaimRun.State(todo: ["a", "b", "c"], bytes: ["a": 3, "b": 2, "c": 1], done: [], skipped: [], strength: "same", started: Date())
        ReclaimRun.save(s)
        ReclaimRun.update { ReclaimRun.finish($0, id: "a", made: .init(id: "a", file: "/x/a.mov", before: 3, after: 1, worstDB: 40, isVideo: true)) }
        ReclaimRun.update { ReclaimRun.finish($0, id: "b", made: nil) }
        s = ReclaimRun.load()!
        XCTAssertEqual(s.todo, ["c"]); XCTAssertEqual(s.done.map(\.id), ["a"]); XCTAssertEqual(s.skipped, ["b"])
        XCTAssertNotNil(ReclaimRun.unfinished)
        ReclaimRun.update { var x = ReclaimRun.finish($0, id: "c", made: nil); x.kept = ["a"]; return x }
        XCTAssertNil(ReclaimRun.unfinished, "all done and kept: nothing to carry on")
        ReclaimRun.clear(); XCTAssertNil(ReclaimRun.load())
    }
    func testFreeSpaceIsRead() { XCTAssertGreaterThan(ReclaimRun.freeBytes(), 0) }

    // MARK: Crash reports
    func testCrashLines() {
        XCTAssertEqual(CrashReports.crashLine(signal: 11, exceptionType: 1, reason: nil), "SIGSEGV · exception 1")
        XCTAssertEqual(CrashReports.crashLine(signal: nil, exceptionType: nil, reason: nil), "crash")
        XCTAssertEqual(CrashReports.hangLine(seconds: 2.345), "froze for 2.3 s")
    }
    func testMergeNewestFirstNoDoubles() {
        let a = CrashReports.Entry(kind: "crash", when: Date(timeIntervalSince1970: 10), detail: "x", version: "1")
        let b = CrashReports.Entry(kind: "hang", when: Date(timeIntervalSince1970: 20), detail: "y", version: "1")
        let m = CrashReports.merge([a], [b, a])
        XCTAssertEqual(m, [b, a])
        XCTAssertTrue(CrashReports.summary(m).contains("1"))
        XCTAssertEqual(CrashReports.summary([]), L("No crashes or freezes reported. All good."))
        let mail = CrashReports.emailBody(m, device: "iPhone", os: "26.0", version: "1.2.73")
        XCTAssertTrue(mail.contains("hang") && mail.contains("crash") && mail.hasPrefix("Tenzy 1.2.73"))
    }

    // MARK: Most loved
    func testMostLovedDefaultsUntilUsed() {
        let r = HomeLoved.rank(uses: ["rest": 1], known: { _ in nil })
        XCTAssertEqual(r.prefix(3).map(\.id), ["voicenotes", "reclaim", "contacts"])
        XCTAssertEqual(r.count, 6); XCTAssertEqual(Set(r.map(\.id)).count, 6, "never a tile twice")
    }
    func testMostLovedGoesByRealUse() {
        let known: (String) -> HomeStarters.Starter? = { .init(id: $0, title: $0, line: "", icon: "star", art: "", badge: "", hex: 0) }
        let r = HomeLoved.rank(uses: ["rest": 5, "scan": 2, "contacts": 3, "collage": 1], known: known)
        XCTAssertEqual(r.prefix(3).map(\.id), ["rest", "contacts", "scan"])
        XCTAssertFalse(r.contains { $0.id == "collage" }, "one open isn't enough")
        XCTAssertEqual(r.count, 6); XCTAssertEqual(Set(r.map(\.id)).count, 6)
    }
    func testOnceADay() {
        XCTAssertTrue(HomeLoved.fresh(savedDay: 5, today: 5)); XCTAssertFalse(HomeLoved.fresh(savedDay: 4, today: 5))
    }

    // MARK: "damaged: left alone" (owner's log, 26 Dec): a real video is never called damaged; a broken one is.
    func testRealVideoIsPlayable() async throws {
        let u = try await ShrinkKeepsTests.clip("giga")
        let ok = await Respeed.playable(u)
        XCTAssertTrue(ok, "a good clip was called damaged")
    }
    func testCutOffOrEmptyVideoIsNot() async throws {
        let u = try await ShrinkKeepsTests.clip("giga2")
        let d = try Data(contentsOf: u)
        let cut = FileManager.default.temporaryDirectory.appendingPathComponent("cut-\(UUID().uuidString).mov")
        try d.prefix(d.count / 8).write(to: cut)
        let a = await Respeed.playable(cut)
        XCTAssertFalse(a, "an eighth of a file passed")
        let junk = FileManager.default.temporaryDirectory.appendingPathComponent("junk-\(UUID().uuidString).mov")
        try Data(repeating: 7, count: 50_000).write(to: junk)
        let b = await Respeed.playable(junk)
        XCTAssertFalse(b)
    }

    /// 26 Dec: a PNG stays a PNG; a huge one comes down to 4096 px on its long side.
    func testPNGStaysPNG() throws {
        let r = UIGraphicsImageRenderer(size: CGSize(width: 5000, height: 300), format: { let f = UIGraphicsImageRendererFormat(); f.scale = 1; return f }())
        let big = r.pngData { c in UIColor.systemBlue.setFill(); c.fill(CGRect(x: 0, y: 0, width: 5000, height: 300)); UIColor.white.setFill(); c.fill(CGRect(x: 100, y: 100, width: 3000, height: 50)) }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("p-\(UUID().uuidString).png")
        XCTAssertTrue(Shrinker.pngCopy(big, to: out))
        let src = try XCTUnwrap(CGImageSourceCreateWithURL(out as CFURL, nil))
        XCTAssertEqual(CGImageSourceGetType(src) as String?, UTType.png.identifier, "the type changed")
        let p = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any])
        XCTAssertEqual(p[kCGImagePropertyPixelWidth] as? Int, 4096)
    }

    /// 26 Dec: a PNG made smaller stays PNG: a palette PNG that ImageIO opens, at most 256 colours, same picture on a screenshot.
    func testPaletteQuantizedPNG() throws {
        let w = 600, h = 400
        var px = [UInt8](repeating: 255, count: w * h * 4)
        for y in 0..<h { for x in 0..<w {
            let o = (y * w + x) * 4
            let c: (UInt8, UInt8, UInt8) = y < 60 ? (37, 99, 235) : (y >= 100 && y <= 110 && x % 7 < 4) ? (17, 17, 17) : y > 300 ? (UInt8(x * 255 / w), 120, 200) : (248, 250, 252)
            px[o] = c.0; px[o + 1] = c.1; px[o + 2] = c.2
        } }
        let q = try XCTUnwrap(PngQuant.encode(px, w: w, h: h))
        XCTAssertGreaterThanOrEqual(q.db, SmartRuns.samePictureDB)
        let src = try XCTUnwrap(CGImageSourceCreateWithData(q.png as CFData, nil))
        XCTAssertEqual(CGImageSourceGetType(src) as String?, UTType.png.identifier)
        let img = try XCTUnwrap(CGImageSourceCreateImageAtIndex(src, 0, nil))
        XCTAssertEqual(img.width, w)
        XCTAssertEqual(img.colorSpace?.model, .indexed, "not a palette PNG")
        XCTAssertLessThan(q.png.count, w * h)
    }

    /// Owner target: the palette step on a 12 MP picture in under a second on a phone (release build). The test build is
    /// unoptimised, so it allows more and prints the time; the number is read from the log.
    func testPaletteSpeedOn12MP() throws {
        let w = 4000, h = 3000
        var px = [UInt8](repeating: 255, count: w * h * 4)
        px.withUnsafeMutableBufferPointer { b in
            for y in 0..<h { for x in 0..<w { let o = (y * w + x) * 4; b[o] = UInt8(x % 256); b[o + 1] = UInt8(y % 256); b[o + 2] = UInt8((x + y) / 28 % 256) } }
        }
        let t = Date()
        let q = try XCTUnwrap(PngQuant.encode(px, w: w, h: h))
        let took = Date().timeIntervalSince(t)
        print("PNGSPEED| 12 MP palette PNG in \(String(format: "%.2f", took)) s, \(q.png.count) bytes, \(String(format: "%.1f", q.db)) dB")
        XCTAssertLessThan(took, 20, "far too slow even for a test build")
    }
}
