import XCTest
import AVFoundation
import Photos
import ImageIO
@testable import HandyTools

/// Wow pass, group A, batch 2: Video Studio, Social Video, Identify, Animate, Search My Photos, See & Read.
final class WowVideoTests: XCTestCase {
    private func pixel(_ i: UIImage, _ x: Double, _ y: Double) -> [Int] {
        let cg = i.cgImage!; var p = [UInt8](repeating: 0, count: 4)
        let c = CGContext(data: &p, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        c.draw(cg, in: CGRect(x: -x * Double(cg.width), y: -(1 - y) * Double(cg.height), width: Double(cg.width), height: Double(cg.height))); return p.map(Int.init)
    }
    /// A red block going from the left edge to the right over grey, `seconds` long.
    private func movie(_ w: Int, _ h: Int, seconds: Int, moves: Bool = true) async throws -> URL {
        let n = seconds * 30, u = await Animate.encode(size: CGSize(width: w, height: h), fps: 30, frameCount: n, bitRate: 3_000_000, progress: nil) { i, c in
            c.setFillColor(UIColor(white: 0.5, alpha: 1).cgColor); c.fill(CGRect(x: 0, y: 0, width: w, height: h))
            let b = h / 4, x = moves ? (w - b) * i / n : w * 3 / 4
            c.setFillColor(UIColor.red.cgColor); c.fill(CGRect(x: x, y: h / 2 - b / 2, width: b, height: b)) }
        return try XCTUnwrap(u)
    }
    /// The middle of what's red, 0…1.
    private static let red: @Sendable (CGImage) -> Double? = { cg in
        let w = 64, h = 36; var p = [UInt8](repeating: 0, count: w * h * 4)
        CGContext(data: &p, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var s = 0.0, n = 0.0; for y in 0..<h { for x in 0..<w where p[(y * w + x) * 4] > 180 && p[(y * w + x) * 4 + 1] < 90 { s += Double(x) + 0.5; n += 1 } }
        return n > 0 ? s / n / Double(w) : nil
    }

    // MARK: Social Video

    func testTheCutIsStillForAStillFaceAndSmoothForAMovingOne() {
        XCTAssertEqual(Reframe.path([(0, nil), (1, nil)]).map(\.x), [0.5, 0.5])
        XCTAssertEqual(Set(Reframe.path([(0, 0.61), (1, 0.63), (2, nil), (3, 0.6)]).map(\.x)).count, 1, "a face that hardly moves makes the picture shake")
        let seen: [(t: Double, x: Double?)] = (0..<20).map { (i: Int) -> (t: Double, x: Double?) in let t = Double(i) * 0.5, x: Double? = i % 5 == 2 ? nil : 0.2 + 0.03 * Double(i); return (t, x) }
        let walk = Reframe.path(seen), steps = zip(walk, walk.dropFirst()).map { $1.x - $0.x }
        XCTAssertTrue(steps.allSatisfy { $0 >= 0 && $0 < 0.05 }, "\(steps)"); XCTAssertEqual(Reframe.at(0.25, in: [(0, 0.2), (0.5, 0.4)]), 0.3, accuracy: 0.001)
        for x in [0.0, 0.3, 1] { let c = Reframe.cut(CGSize(width: 1920, height: 1080), x: x); XCTAssertEqual(c.width / c.height, 9.0 / 16, accuracy: 0.001); XCTAssertGreaterThanOrEqual(c.minX, 0); XCTAssertLessThanOrEqual(c.maxX, 1920) }
    }
    func testFillingTheFrameFollowsWhatMoves() async throws {
        let u = try await movie(1280, 720, seconds: 6), made = await Reframe.tall(u, find: Self.red), out = try XCTUnwrap(made), read = await VideoFacts.read(out), f = try XCTUnwrap(read)
        XCTAssertEqual(f.size.width / f.size.height, 9.0 / 16, accuracy: 0.01); XCTAssertEqual(f.seconds, 6, accuracy: 0.2)
        for t in [1.5, 3, 4.5] { let shot = await VideoEngine.thumbnail(out, at: t), x = try XCTUnwrap(shot?.cgImage.flatMap(Self.red), "gone out of the picture at \(t) s"); XCTAssertEqual(x, 0.5, accuracy: 0.25, "at \(t) s") }
        let corner = await VideoEngine.thumbnail(out, at: 3), edge = pixel(try XCTUnwrap(corner), 0.02, 0.02); XCTAssertEqual(edge[0], 128, accuracy: 14, "the frame isn't filled: \(edge)")
    }
    func testPartsCarryTheirNumber() async throws {
        let p = try XCTUnwrap(SocialPost.platforms.first { $0.splits && $0.maxSeconds != nil }), u = try await movie(360, 640, seconds: Int(p.maxSeconds!) + 6)
        let plain = await SocialPost.prepare(u, for: p), marked = await SocialPost.prepare(u, for: p, wishes: .init(numbers: true)); XCTAssertEqual(plain.count, 2); XCTAssertEqual(marked.count, 2)
        for (a, b) in zip(plain, marked) {
            let x = await VideoEngine.thumbnail(a, at: 1), y = await VideoEngine.thumbnail(b, at: 1)
            // The number sits 12 to 18% down the frame, below the apps' own tabs at the top.
            func bright(_ i: UIImage?) throws -> Int { let i = try XCTUnwrap(i); return (0..<60).flatMap { x in [0.13, 0.15, 0.17].map { y in pixel(i, 0.4 + Double(x) / 300, y)[0] > 220 ? 1 : 0 } }.reduce(0, +) }
            if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"], let y { try? y.pngData()?.write(to: URL(fileURLWithPath: d).appendingPathComponent("part-number.png")) }
            XCTAssertEqual(try bright(x), 0); XCTAssertGreaterThan(try bright(y), 0, "no number on the part")
            let (l1, l2) = (await VideoEngine.duration(a), await VideoEngine.duration(b)); XCTAssertEqual(l1, l2, accuracy: 0.2)
        }
    }

    // MARK: Video Studio

    func testAKeptLookComesBackAndHoldsNoFiles() throws {
        let d = try XCTUnwrap(UserDefaults(suiteName: "wow-\(UUID().uuidString)")); var r = VideoFX.vibes[1].recipe
        r.background = "photo"; r.backdrop = URL(fileURLWithPath: "/tmp/a.jpg"); r.music = "file"; r.song = URL(fileURLWithPath: "/tmp/a.m4a")
        let l = try XCTUnwrap(StudioLook.adding(r, name: "Mine", to: [])); StudioLook.save(l, d); let back = StudioLook.load(d)
        XCTAssertEqual(back, l); XCTAssertNil(back[0].recipe.backdrop); XCTAssertNil(back[0].recipe.song); XCTAssertEqual(back[0].recipe.music, "original"); XCTAssertEqual(back[0].recipe.look, r.look)
        XCTAssertEqual(StudioLook.adding(r, name: "Again", to: l)?.count, 1, "the same mix is there twice"); XCTAssertNil(StudioLook.adding(VideoFX.Recipe(), name: "", to: []), "nothing to keep")
    }

    // MARK: Identify

    func testATapMeansTheSmallestThingThere() {
        let big = CGRect(x: 0.1, y: 0.1, width: 0.7, height: 0.7), cup = CGRect(x: 0.5, y: 0.5, width: 0.15, height: 0.2)
        let a = Identifier.area(at: CGPoint(x: 0.55, y: 0.6), things: [big, cup]); XCTAssertTrue(a.contains(cup)); XCTAssertLessThan(a.width, 0.2)
        for p in [CGPoint(x: 0, y: 0), CGPoint(x: 1, y: 1), CGPoint(x: 0.9, y: 0.05)] { let s = Identifier.area(at: p, things: [cup]); XCTAssertTrue(CGRect(x: -0.001, y: -0.001, width: 1.002, height: 1.002).contains(s)); XCTAssertEqual(s.width, 0.42, accuracy: 0.001) }
    }
    func testOnlyThePartUnderTheFingerIsLookedAt() throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let img = UIGraphicsImageRenderer(size: CGSize(width: 1000, height: 800), format: f).image { c in UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1000, height: 800)); UIColor.blue.setFill(); c.fill(CGRect(x: 700, y: 500, width: 200, height: 200)) }
        let p = try XCTUnwrap(Identifier.part(img, at: CGPoint(x: 0.8, y: 0.75))); XCTAssertLessThan(p.image.size.width, 600); let m = pixel(p.image, (0.8 - p.area.minX) / p.area.width, (0.75 - p.area.minY) / p.area.height); XCTAssertGreaterThan(m[2], 200); XCTAssertLessThan(m[0], 60)
    }
    func testNextStepsFitTheThing() {
        XCTAssertEqual(Identifier.steps("Orchid").map(\.icon), ["leaf"]); XCTAssertEqual(Identifier.steps("Lighthouse").first?.url.host, "maps.apple.com")
        XCTAssertEqual(Identifier.steps("Headphone", text: "Acme 300", barcode: "4006381333931").count, 2); XCTAssertTrue(Identifier.steps("Headphone", text: "Acme 300").first!.url.absoluteString.contains("Acme"))
    }

    // MARK: Animate

    private func plain(_ c: UIColor) -> UIImage { let f = UIGraphicsImageRendererFormat(); f.scale = 1; return UIGraphicsImageRenderer(size: CGSize(width: 540, height: 960), format: f).image { x in c.setFill(); x.fill(CGRect(x: 0, y: 0, width: 540, height: 960)) } }
    func testEachPhotoStaysAsLongAsAsked() {
        for each in [0.5, 2, 8] { for n in [1, 3, 12] { var s = Animate.Settings(); s.style = .slide; s.secondsEach = each; XCTAssertEqual(Animate.timeline(count: n, settings: s).seconds, each * Double(n), accuracy: each * 0.5, "\(n) photos, \(each) s") } }
        var s = Animate.Settings(); let was = Animate.timeline(count: 5, settings: s); s.secondsEach = nil; XCTAssertEqual(Animate.timeline(count: 5, settings: s), was)
    }
    func testWordsAreOnTheirOwnPhotoOnly() async throws {
        var s = Animate.Settings(); s.style = .crossfade; s.secondsEach = 2; s.words = ["", "Grandma's garden", ""]
        let made = await Animate.render([plain(.darkGray), plain(.brown), plain(.blue)], settings: s, scale: 0.5, fps: 20), u = try XCTUnwrap(made)
        // The exact frame (25 Dec): the ordinary thumbnail snaps to the nearest keyframe, every 2 s here, which is the very
        // start of the second photo, where its words are still fading in.
        func exact(_ t: Double) -> UIImage? {
            let g = AVAssetImageGenerator(asset: AVURLAsset(url: u)); g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero; g.maximumSize = CGSize(width: 640, height: 640)
            return (try? g.copyCGImage(at: CMTime(seconds: t, preferredTimescale: 600), actualTime: nil)).map { UIImage(cgImage: $0) }
        }
        func white(_ t: Double) async throws -> Int { let shot = exact(t), i = try XCTUnwrap(shot); var n = 0; for y in 0..<30 { for x in 0..<50 { let p = pixel(i, 0.1 + Double(x) * 0.016, 0.66 + Double(y) * 0.005); if p.prefix(3).min()! > 215 { n += 1 } } }; return n }
        let still = Animate.still([plain(.darkGray), plain(.brown), plain(.blue)], settings: s, at: 2.7 / Animate.timeline(count: 3, settings: s).seconds, scale: 0.5)
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"], let still { try? still.pngData()?.write(to: URL(fileURLWithPath: d).appendingPathComponent("animate-still.png")) }
        if let d = ProcessInfo.processInfo.environment["SHOTS_DIR"], let shot = await VideoEngine.thumbnail(u, at: 2.7) { try? shot.pngData()?.write(to: URL(fileURLWithPath: d).appendingPathComponent("animate-words.png")) }
        let (a, b, c) = (try await white(0.8), try await white(2.7), try await white(4.8)); XCTAssertEqual(a, 0); XCTAssertGreaterThan(b, 20, "no words on the second photo"); XCTAssertEqual(c, 0)
        let long = Animate.wordsImage(String(repeating: "long words here ", count: 12), size: CGSize(width: 1080, height: 1920)); XCTAssertEqual(long.size, CGSize(width: 1080, height: 1920))
    }

    // MARK: Search My Photos

    private var cal: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; c.firstWeekday = 2; return c }
    private func day(_ y: Int, _ m: Int, _ d: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: d))! }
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
    func testASearchWithATimeLooksOnlyThere() {
        let now = day(2026, 12, 24)
        func e(_ id: String, _ d: Date, _ l: String) -> MemoryEngine.Entry { .init(id: id, date: d, text: "", modified: d, labels: [l]) }
        let all = [e("a", day(2025, 7, 3), "beach"), e("b", day(2026, 7, 3), "beach"), e("c", day(2025, 7, 9), "dog")]
        XCTAssertEqual(MemoryEngine.find("beach 2025", in: all, now: now).map(\.id), ["a"]); XCTAssertEqual(MemoryEngine.find("july 2025", in: all, now: now).map(\.id), ["c", "a"]); XCTAssertEqual(Set(MemoryEngine.find("beach", in: all, now: now).map(\.id)), ["a", "b"])
    }
    func testSeveralFoundPhotosBecomeFilesAndAnAlbum() async throws {
        let d = ShrinkKeepsTests.jpeg(ShrinkKeepsTests.picture(9, 800, 600)), a = try await ShrinkKeepsTests.add(d), b = try await ShrinkKeepsTests.add(d)
        let got = await PhotoGather.files([b.localIdentifier, "not there", a.localIdentifier]); XCTAssertEqual(got.files.count, 2); XCTAssertEqual(got.missing, 1); XCTAssertTrue(try Self.samePixels(Data(contentsOf: got.files[0]), d), "not the original picture")
        let name = "Lake \(Int.random(in: 1000...9999))", ok = await PhotoGather.album(name, [a.localIdentifier]), again = await PhotoGather.album(name, [b.localIdentifier]); XCTAssertTrue(ok && again)
        XCTAssertEqual(ShrinkKeepsTests.albums(a), [name]); XCTAssertEqual(ShrinkKeepsTests.albums(b), [name])
        let o = PHFetchOptions(); o.predicate = NSPredicate(format: "title = %@", name); XCTAssertEqual(PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: o).count, 1, "a second album of the same name")
    }

    // MARK: See & Read

    func testReadingGoesOnWhereItStopped() {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("place-\(UUID().uuidString).json"), text = (1...40).map { "Sentence number \($0) is here." }.joined(separator: " ")
        ReadingPlace.save(ReadingPlace(text: text, sentence: 17, of: 40, date: Date()), u); XCTAssertEqual(ReadingPlace.load(u)?.sentence, 17); XCTAssertEqual(ReadingPlace.load(u)?.text, text)
        ReadingPlace.save(ReadingPlace(text: "A short note.", sentence: 0, of: 1, date: Date()), u); XCTAssertEqual(ReadingPlace.load(u)?.sentence, 17, "a short note took the long text's place")
        ReadingPlace.save(ReadingPlace(text: text, sentence: 39, of: 40, date: Date()), u); XCTAssertNil(ReadingPlace.load(u), "it was read to the end")
    }
    /// The same picture pixel for pixel: Photos may add its own tags to a file it keeps, but the photo itself is never written again.
    static func samePixels(_ a: Data, _ b: Data) throws -> Bool {
        func px(_ d: Data) throws -> [UInt8] {
            let s = try XCTUnwrap(CGImageSourceCreateWithData(d as CFData, nil)), cg = try XCTUnwrap(CGImageSourceCreateImageAtIndex(s, 0, nil)); var p = [UInt8](repeating: 0, count: cg.width * cg.height * 4)
            let c = try XCTUnwrap(CGContext(data: &p, width: cg.width, height: cg.height, bitsPerComponent: 8, bytesPerRow: cg.width * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            c.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height)); return p
        }
        return try px(a) == px(b)
    }
}
