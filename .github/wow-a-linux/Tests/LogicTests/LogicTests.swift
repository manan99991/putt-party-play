import Foundation
import XCTest
@testable import Logic

/// The same checks as the Mac's WowDailyTests, WowVideoTests and WowPhotoTests for these sums, on numbers made here.
final class LogicTests: XCTestCase {
    private var cal: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; c.firstWeekday = 2; return c }
    private func day(_ y: Int, _ m: Int, _ d: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: d))! }
    private func folder() -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true); try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u }

    // GPS Dashboard
    func testClimbIgnoresTheWobble() {
        let hill: [Double] = (0...600).map { (s: Int) -> Double in let t = Double(s) / 600 * Double.pi; let wob: Double = s % 2 == 0 ? 1.5 : -1.5; return 500 + 60 * sin(t) + wob }
        XCTAssertEqual(TripSums.climb(hill), 60, accuracy: 8, "the GPS's wobble was counted as climbing")
        XCTAssertEqual(TripSums.climb([0, 3, 0, 3, 0, 3]), 0); XCTAssertEqual(TripSums.climb([0, 10, 0, 10]), 20); XCTAssertEqual(TripSums.climb([]), 0)
        XCTAssertEqual(TripSums.climb((0...100).map(Double.init)), 100); XCTAssertEqual(TripSums.climb((0...100).reversed().map(Double.init)), 0)
        let long = TripSums.thinned(Array(0..<50_000)); XCTAssertEqual(long.count, 4000); XCTAssertEqual(long.first, 0); XCTAssertEqual(long.last, 49_999); XCTAssertEqual(TripSums.thinned([1, 2, 3]), [1, 2, 3])
    }
    // Search My Photos
    func testTimesAreUnderstoodInNineLanguages() {
        let now = cal.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 10))!
        func r(_ q: String) -> (DateInterval?, String) { let x = WhenWords.read(q, now: now, calendar: cal); return (x.when, x.rest) }
        for (q, rest) in [("beach last year", "beach"), ("playa el año pasado", "playa"), ("plage l'année dernière", "plage"), ("Strand letztes Jahr", "strand"), ("spiaggia l'anno scorso", "spiaggia"), ("praia ano passado", "praia"), ("पिछले साल समुद्र", "समुद्र"), ("去年の海", "の海"), ("去年的海滩", "的海滩")] {
            let x = r(q); XCTAssertEqual(x.0?.start, day(2025, 1, 1), q); XCTAssertEqual(x.0?.end, day(2026, 1, 1), q); XCTAssertEqual(x.1, rest, q)
        }
        for q in ["invoice march 2024", "factura marzo 2024", "facture mars 2024", "Rechnung März 2024", "fattura marzo 2024", "fatura março 2024", "2024年3月 請求書"] { let x = r(q); XCTAssertEqual(x.0?.start, day(2024, 3, 1), q); XCTAssertEqual(x.0?.end, day(2024, 4, 1), q) }
        XCTAssertEqual(r("yesterday").0?.start, day(2026, 12, 23)); XCTAssertEqual(r("december").0?.start, day(2026, 12, 1)); XCTAssertEqual(r("snow in november").0?.start, day(2026, 11, 1))
        XCTAssertEqual(r("receipt 2023").0?.duration, 365 * 86_400)
        for q in ["wifi password", "march of the penguins", "may I park here", "order 20234511", "room 2031"] { XCTAssertNil(r(q).0, q) }
    }
    // See & Read
    func testReadingGoesOnWhereItStopped() {
        let u = folder().appendingPathComponent("place.json"), text = (1...40).map { "Sentence number \($0) is here." }.joined(separator: " ")
        ReadingPlace.save(ReadingPlace(text: text, sentence: 17, of: 40, date: Date()), u); XCTAssertEqual(ReadingPlace.load(u)?.sentence, 17); XCTAssertEqual(ReadingPlace.load(u)?.text, text)
        ReadingPlace.save(ReadingPlace(text: "A short note.", sentence: 0, of: 1, date: Date()), u); XCTAssertEqual(ReadingPlace.load(u)?.sentence, 17, "a short note took the long text's place")
        ReadingPlace.save(ReadingPlace(text: text, sentence: 39, of: 40, date: Date()), u); XCTAssertNil(ReadingPlace.load(u), "it was read to the end")
    }
    // File Opener
    func testTheLastFilesComeBackAndTheOldestGo() throws {
        RecentFiles.folder = folder()
        let from = folder(); func file(_ n: String, _ size: Int) throws -> URL { let u = from.appendingPathComponent(n); try Data(repeating: 7, count: size).write(to: u); return u }
        for i in 1...10 { RecentFiles.add(try file("doc \(i).txt", 100 + i), now: Date(timeIntervalSince1970: Double(i))) }
        var l = RecentFiles.load(); XCTAssertEqual(l.map(\.name), (3...10).reversed().map { "doc \($0).txt" }); XCTAssertEqual(try Data(contentsOf: l[0].url).count, 110)
        try FileManager.default.removeItem(at: from.appendingPathComponent("doc 10.txt")); XCTAssertEqual(try Data(contentsOf: l[0].url).count, 110, "it went with the person's own file")
        RecentFiles.add(l[3].url); l = RecentFiles.load(); XCTAssertEqual(l[0].name, "doc 7.txt"); XCTAssertEqual(l.count, 8, "opening from the list made a copy")
        RecentFiles.add(try file("doc 9.txt", 109)); XCTAssertEqual(RecentFiles.load().filter { $0.name == "doc 9.txt" }.count, 1)
        let gone = l[1].url; XCTAssertFalse(RecentFiles.forget(l[1]).contains { $0.id == l[1].id }); XCTAssertFalse(FileManager.default.fileExists(atPath: gone.path))
        let big = try file("big.mov", RecentFiles.each + 1); RecentFiles.add(big); XCTAssertFalse(RecentFiles.load().contains { $0.name == "big.mov" }, "over 60 MB")
    }
    // Beat Reel, Movie Trailer
    func testTheShapes() {
        XCTAssertEqual(ReelShape.tall.size, CGSize(width: 1080, height: 1920)); XCTAssertEqual(ReelShape.wide.size, CGSize(width: 1920, height: 1080))
        XCTAssertEqual(ReelShape.fitting([CGSize(width: 16, height: 9), CGSize(width: 16, height: 9), CGSize(width: 9, height: 16)]), .wide)
        XCTAssertEqual(ReelShape.fitting([CGSize(width: 16, height: 9), CGSize(width: 9, height: 16)]), .tall); XCTAssertEqual(ReelShape.fitting([]), .tall)
    }
    // Cleaner: Similar shots and Blurry
    /// A photo-like picture: a soft sky-to-ground light, and a few large hard-edged shapes placed by the seed.
    private func picture(_ seed: Int, shift: Int = 0, blur: Int = 0) -> [UInt8] {
        let w = 512; var g = [UInt8](repeating: 0, count: w * w), r = UInt64(seed * 7919 + 17)
        func next(_ n: Int) -> Int { r = r &* 6364136223846793005 &+ 1442695040888963407; return Int((r >> 33) % UInt64(n)) }
        var shapes: [(x: Int, y: Int, w: Int, h: Int, v: Int)] = []; for _ in 0..<9 { shapes.append((next(440), next(440), 40 + next(140), 40 + next(140), next(256))) }
        for y in 0..<w { for x in 0..<w {
            var v = 60 + y * 120 / w; let xx = x + shift
            for s in shapes where xx >= s.x && xx < s.x + s.w && y >= s.y && y < s.y + s.h { v = s.v }
            g[y * w + x] = UInt8(max(0, min(255, v)))
        } }
        guard blur > 0 else { return g }
        var o = g; for y in 0..<w { for x in 0..<w { var t = 0, n = 0; for dy in -blur...blur { for dx in -blur...blur { let yy = y + dy, xx = x + dx; if yy >= 0, yy < w, xx >= 0, xx < w { t += Int(g[yy * w + xx]); n += 1 } } }; o[y * w + x] = UInt8(t / n) } }
        return o
    }
    private func small(_ g: [UInt8], _ w: Int = 512) -> [UInt8] { ShotLook.small(g, w: w, h: w) }
    func testSharpIsNeverBlurryAndBlurredIs() {
        let sharp = ShotLook.sharpness(picture(1), w: 512, h: 512), soft = ShotLook.sharpness(picture(1, blur: 6), w: 512, h: 512)
        XCTAssertFalse(ShotLook.isBlurry(sharp), "\(String(describing: sharp))"); XCTAssertTrue(ShotLook.isBlurry(soft), "\(String(describing: soft))")
        XCTAssertFalse(ShotLook.isBlurry(ShotLook.sharpness([UInt8](repeating: 128, count: 512 * 512), w: 512, h: 512)), "a plain wall isn't blurry")
    }
    func testAlikeAndSets() {
        let a = small(picture(1)), moved = small(picture(1, shift: 8)), other = small(picture(4))
        XCTAssertGreaterThanOrEqual(ShotLook.alike(a, moved), ShotLook.similarOver); XCTAssertLessThan(ShotLook.alike(a, other), ShotLook.similarOver)
        func s(_ id: String, _ t: Double, _ g: [UInt8], _ q: Double = 1, fav: Bool = false) -> ShotLook.Shot { .init(id: id, time: t, small: g, wide: 1.5, sharp: q, favourite: fav) }
        let sets = ShotLook.sets([s("1", 0, a), s("2", 20, moved, 2), s("3", 200, a), s("4", 230, other), s("5", 1000, other), s("6", 1010, other)], copies: ["6"])
        XCTAssertEqual(sets.map { $0.map(\.id) }, [["1", "2"]], "too far apart, another place, or an exact copy")
        XCTAssertEqual(ShotLook.small([UInt8](repeating: 9, count: 100 * 60), w: 100, h: 60), [UInt8](repeating: 9, count: 48 * 48)); XCTAssertTrue(ShotLook.small([], w: 0, h: 0).isEmpty)
        // A 5% zoom and a small move, as a second shot from the same spot: still alike.
        let big = picture(2), w = 512, k = 486, o = 10; var crop = [UInt8](repeating: 0, count: w * w)
        for y in 0..<w { for x in 0..<w { crop[y * w + x] = big[(o + y * k / w) * w + o + x * k / w] } }
        XCTAssertGreaterThanOrEqual(ShotLook.alike(small(big), small(crop)), ShotLook.similarOver)
        XCTAssertTrue(ShotLook.isPage(area: 0.4, lines: 6)); XCTAssertFalse(ShotLook.isPage(area: 0.99, lines: 20), "the whole frame isn't a page"); XCTAssertFalse(ShotLook.isPage(area: 0.4, lines: 0)); XCTAssertFalse(ShotLook.isPage(area: 0.1, lines: 9))
        XCTAssertEqual(ShotLook.textShare([0.05, 0.05, 0.05]), 0.15, accuracy: 0.0001); XCTAssertEqual(ShotLook.textShare([0.7, 0.7]), 1)
        XCTAssertEqual(ShotLook.best(sets[0]).id, "2"); XCTAssertEqual(ShotLook.best([s("x", 0, a, 3), s("y", 1, a, 1, fav: true)]).id, "y")
    }
}
