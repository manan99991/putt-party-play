import AVFoundation
import XCTest
@testable import HandyTools
/// AudioToolbox has a MusicTrack of its own.
import enum HandyTools.MusicTrack

/// Batch 4 (24 Dec): Beat Reel, Movie Trailer, Funny Moments, Comic Strip, Put Me In, Pro Camera. The finished files are looked into and listened to.
final class WowShowTests: XCTestCase {
    private func clips() async throws -> [URL] {
        let a = await SampleAssets.movie(seconds: 4, size: CGSize(width: 640, height: 360)), b = await SampleAssets.movie(seconds: 3, size: CGSize(width: 360, height: 640))
        let all = [a, b].compactMap { $0 }; XCTAssertEqual(all.count, 2, "no sample clips"); return all
    }
    private func shape(_ u: URL) async throws -> (size: CGSize, seconds: Double) {
        let a = AVURLAsset(url: u), v = try await a.loadTracks(withMediaType: .video), t = try XCTUnwrap(v.first)
        let r = CGRect(origin: .zero, size: try await t.load(.naturalSize)).applying(try await t.load(.preferredTransform)); return (CGSize(width: abs(r.width), height: abs(r.height)), try await a.load(.duration).seconds)
    }
    private func grays(_ u: URL, _ times: [Double]) async throws -> [[UInt8]] {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: u)); g.appliesPreferredTrackTransform = true; g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero
        var out: [[UInt8]] = []; for t in times { out.append(Stitcher.grayscale(UIImage(cgImage: try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image), width: 120).px) }; return out
    }
    private func apart(_ a: [UInt8], _ b: [UInt8]) -> Double { Double(zip(a, b).reduce(0) { $0 + abs(Int($1.0) - Int($1.1)) }) / Double(max(1, min(a.count, b.count))) }

    // MARK: Beat Reel

    /// A click twice a second and a low hum: 120 beats a minute, whatever reads it.
    private func song(seconds: Double = 24) throws -> MusicTrack.Song {
        let rate = Synth.rate; var x = [Float](repeating: 0, count: Int(seconds * rate))
        for i in x.indices { let t = Double(i) / rate, k = t.truncatingRemainder(dividingBy: 0.5); x[i] = Float(0.06 * sin(2 * .pi * 110 * t) + 0.8 * exp(-k * 60) * sin(2 * .pi * 1800 * k)) }
        let u = try XCTUnwrap(Synth.file(x, name: "own-song")); return MusicTrack.Song(id: "t", title: "Clicks", artist: "", seconds: seconds, url: u)
    }
    func testAReelToTheirOwnSongCutsOnItsBeat() async throws {
        let ready = await MusicTrack.prepare(try song(), videoLength: 8), pick = try XCTUnwrap(ready), beat = try XCTUnwrap(pick.beat); XCTAssertEqual(beat, 0.5, accuracy: 0.01)
        let made = await BeatReel.make(try await clips(), style: "party", seconds: 8, shape: .square, song: pick), out = try XCTUnwrap(made, BeatReel.lastProblem ?? "no reel"), s = try await shape(out)
        XCTAssertEqual(s.size, CGSize(width: 1080, height: 1080)); XCTAssertEqual(s.seconds, 8 + 1.4, accuracy: 0.4)   // 25 Dec engine: the ending rings 1.4 s
        // Their song is in it, still at its own beat, and starting on one.
        let heard = MusicTrack.envelope(out), env = try XCTUnwrap(heard, "no sound"), t = try XCTUnwrap(MusicTrack.tempo(onset: env.onset)); XCTAssertEqual(t.period, 0.5, accuracy: 0.02)
        let off = t.phase.truncatingRemainder(dividingBy: 0.5); XCTAssertLessThan(min(off, 0.5 - off), 0.07, "the first beat isn't at the first cut: \(t.phase)")
        print("DIAG|reel own song \(s), beat \(t.period) from \(t.phase)")
    }
    func testCutsFollowAnyBeat() {
        for bpm in [60.0, 92, 128, 174] {
            let beat = 60 / bpm, p = BeatReel.plan(lengths: [5, 8, 2], beat: beat, beatsPerCut: BeatReel.perCut(beat: beat), seconds: 15); var at = 0.0
            XCTAssertGreaterThanOrEqual(p.cuts[0].lasts, 0.74)
            for c in p.cuts { XCTAssertEqual((at / beat).rounded(), at / beat, accuracy: 0.001); at += c.lasts }; XCTAssertEqual(at, p.total, accuracy: 0.01)
        }
        XCTAssertEqual(ReelShape.fitting([CGSize(width: 16, height: 9), CGSize(width: 16, height: 9), CGSize(width: 9, height: 16)]), .wide); XCTAssertEqual(ReelShape.fitting([]), .tall)
    }

    // MARK: Trailer

    func testAShortWideTrailer() async throws {
        let ps = Trailer.parts(short: true), end = try XCTUnwrap(ps.last).end; XCTAssertEqual(end, 16.2, accuracy: 0.1); for (a, b) in zip(ps, ps.dropFirst()) { XCTAssertEqual(a.end, b.start, accuracy: 0.0001) }
        XCTAssertEqual(Trailer.cues(ps).map(\.line), [0, 3, 4])
        let made = await Trailer.make(try await clips(), title: "The Very Long Name Of A Film That Goes On", lines: [], shape: .wide, short: true), out = try XCTUnwrap(made, BeatReel.lastProblem ?? "no trailer"), s = try await shape(out)
        XCTAssertEqual(s.size, CGSize(width: 1920, height: 1080)); XCTAssertEqual(s.seconds, end, accuracy: 0.4)
        // The title is whole: letters in the middle, black at the top and the bottom edge.
        let at = try XCTUnwrap(ps.first { $0.kind == .title }).start + 1.2, px = try await grays(out, [at])[0], w = 120, h = px.count / w
        XCTAssertGreaterThan(px.max() ?? 0, 150, "no title"); XCTAssertLessThan((px.prefix(w) + px.suffix(w)).max() ?? 255, 60, "the title runs off the picture (\(h) rows)")
    }

    // MARK: Funny Moments

    func testThreeJokesInOneVideo() async throws {
        let film = await SampleAssets.movie(seconds: 8, withSound: true), src = try XCTUnwrap(film)
        let jokes = [FunnyMoment.Joke(kind: "crickets", at: 5.5), FunnyMoment.Joke(kind: "scratch", at: 2, words: "Oh no"), FunnyMoment.Joke(kind: "boing", at: 3.7)]
        let made = await FunnyMoment.make(src, jokes: jokes), out = try XCTUnwrap(made), s = try await shape(out), was = try await shape(src)
        XCTAssertEqual(s.size, was.size); XCTAssertEqual(s.seconds, was.seconds + 2.6 + 2.4, accuracy: 0.25, "both freezes are in, once each")
        let t = FunnyMoment.times(jokes.sorted { $0.at < $1.at }, start: 0, end: was.seconds); XCTAssertEqual(t.at[0], 2, accuracy: 0.001); XCTAssertEqual(t.at[1], 6.3, accuracy: 0.001); XCTAssertEqual(t.at[2], 8.1, accuracy: 0.001); XCTAssertEqual(t.total, was.seconds + 5, accuracy: 0.001)
        // Each freeze holds its picture; the crickets are heard while the video's own sound is stopped.
        let p = try await grays(out, [3.4, 4.2, 9.4, 10.2]), loud = await FunnyMoment.loudness(out)
        XCTAssertLessThan(apart(p[0], p[1]), 6, "the scratch doesn't hold"); XCTAssertLessThan(apart(p[2], p[3]), 12, "the silence doesn't hold"); XCTAssertGreaterThan(apart(p[0], p[2]), 1)
        for (from, name) in [(2.0, "scratch"), (8.1, "crickets")] { let i = Int(from / 0.05); XCTAssertGreaterThan(loud[i..<min(loud.count, i + 20)].max() ?? 0, 0.01, "\(name) isn't heard") }
        print("DIAG|jokes \(s.seconds) s, holds \(apart(p[0], p[1])) \(apart(p[2], p[3]))")
    }
    func testAnotherJokeGoesWhereItsLoudAndFree() {
        var loud = [Double](repeating: 0.02, count: 400); loud[100] = 0.9; loud[101] = 0.9; loud[300] = 0.6; loud[301] = 0.6
        XCTAssertEqual(try XCTUnwrap(FunnyMoment.another(loudness: loud, hop: 0.05, duration: 20, taken: [5])), 15, accuracy: 0.2)
        XCTAssertEqual(try XCTUnwrap(FunnyMoment.another(loudness: [], hop: 0.05, duration: 20, taken: [2])), 10.5, accuracy: 0.1)
        XCTAssertNil(FunnyMoment.another(loudness: loud, hop: 0.05, duration: 4, taken: [1, 2, 3]))
    }

    // MARK: Comic Strip

    func testSixPanelsAndBubblesThatLeaveTheFaceAlone() {
        for n in 1...6 { for size in [CGSize(width: 1080, height: 1080), CGSize(width: 1080, height: 1920)] {
            let f = ComicStrip.frames(count: n, title: "Hi", canvas: size).panels; XCTAssertEqual(f.count, n)
            for (i, a) in f.enumerated() { XCTAssertTrue(CGRect(origin: .zero, size: size).contains(a)); for b in f.dropFirst(i + 1) { XCTAssertFalse(a.intersects(b), "\(n) panels overlap") } }
            // A face at the top left, where a bubble would go: the bubble moves, stays in the panel, and its tail points at the mouth without covering it.
            let face = CGRect(x: 0.08, y: 0.05, width: 0.3, height: 0.35), pic = f.map(\.size), words = Array(repeating: "I can't believe this!", count: n)
            for b in ComicStrip.bubbles(panels: f, pictures: pic, words: words, faces: Array(repeating: face, count: n)) {
                let p = f[b.panel], r = ComicStrip.place(face, of: pic[b.panel], in: p); XCTAssertTrue(p.contains(b.box)); XCTAssertTrue(p.contains(b.tail)); let c = b.box.intersection(r); XCTAssertLessThan(c.isNull ? 0 : c.width * c.height, r.width * r.height * 0.12, "\(n) panels: the bubble is on the face")
                let mouth = CGPoint(x: r.midX, y: r.minY + r.height * 0.78); XCTAssertLessThan(hypot(b.tail.x - mouth.x, b.tail.y - mouth.y), hypot(b.box.midX - mouth.x, b.box.midY - mouth.y), "the tail points away")
            }
            let far = ComicStrip.bubbles(panels: f, pictures: pic, words: words, moved: [0: CGPoint(x: 1, y: 1)]); XCTAssertTrue(f[0].contains(far[0].box), "a moved bubble left its panel"); XCTAssertGreaterThan(far[0].box.midY, f[0].midY)
        } }
    }
    func testAMovedBubbleIsDrawnWhereItWasPut() throws {
        let grey = UIGraphicsImageRenderer(size: CGSize(width: 600, height: 600)).image { c in UIColor.darkGray.setFill(); c.fill(CGRect(x: 0, y: 0, width: 600, height: 600)) }
        func white(_ i: UIImage, _ y: Double) -> Int { let g = Stitcher.grayscale(i, width: 200), row = Int(y * Double(g.px.count / 200)); return g.px[(row * 200)..<(row * 200 + 200)].filter { $0 > 230 }.count }
        let size = CGSize(width: 1000, height: 1000), up = ComicStrip.render(panels: [grey], words: ["Hello there friend"], title: "", canvas: size), down = ComicStrip.render(panels: [grey], words: ["Hello there friend"], title: "", canvas: size, moved: [0: CGPoint(x: 0.5, y: 0.8)])
        XCTAssertGreaterThan(white(up, 0.09), 30); XCTAssertLessThan(white(up, 0.8), 20); XCTAssertGreaterThan(white(down, 0.8), 30); XCTAssertLessThan(white(down, 0.09), 20)
        // A close-up, as in a selfie: the bubble stays off the eyes and mouth.
        let close = CGRect(x: 0.12, y: 0.08, width: 0.76, height: 0.8), pane = [CGRect(x: 0, y: 0, width: 500, height: 400)]
        for w in ["Morning!", "Wait, what day is it?", "I can't believe this happened again"] {
            let b = try XCTUnwrap(ComicStrip.bubbles(panels: pane, pictures: [CGSize(width: 1000, height: 800)], words: [w], faces: [close]).first), f = ComicStrip.place(close, of: CGSize(width: 1000, height: 800), in: pane[0])
            XCTAssertLessThanOrEqual(b.box.maxY, f.minY + f.height * 0.3 + 2, "\(w): the bubble covers the eyes")
        }
        if let dir = ProcessInfo.processInfo.environment["SHOTS_DIR"] {
            let six = ComicStrip.render(panels: Array(repeating: SampleAssets.person(), count: 6), words: ["Morning!", "Wait, what day is it?", "", "I can't believe this happened again", "Coffee.", "The end"], title: "Monday", canvas: CGSize(width: 1080, height: 1350), faces: Array(repeating: ComicStrip.face(in: SampleAssets.person()), count: 6))
            try? six.jpegData(compressionQuality: 0.8)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent("comic-six.jpg"))
        }
    }

    // MARK: Put Me In, Pro Camera

    func testOwnScenesAreLookedAtFirst() async {
        let none: @Sendable (String) -> [String] = { _ in [] }
        for good in ["riding a giant snail through Rome", "montando un caballo en la playa", "海辺で乗馬している"] { let p = await SceneWords.problem(good, reader: none); XCTAssertNil(p) }
        for bad in ["", "  ", "!!", "a"] { let p = await SceneWords.problem(bad, reader: none); XCTAssertNotNil(p) }
        let named = await SceneWords.problem("dinner with Someone Famous", reader: { _ in ["Someone Famous"] }); XCTAssertEqual(named?.hasPrefix("Real people"), true)
        XCTAssertEqual(SceneWords.clean("  on a   beach. "), "on a beach")
        // A reader that never answers doesn't hold the page.
        let from = Date(), slow = await SceneWords.problem("on a beach", reader: { _ in Thread.sleep(forTimeInterval: 30); return ["x"] }); XCTAssertNil(slow); XCTAssertLessThan(Date().timeIntervalSince(from), 8)
    }
    func testTheCameraRow() {
        XCTAssertEqual(CamChoice.times(120, main: 73), 0.5); XCTAssertEqual(CamChoice.times(73, main: 73), 1); XCTAssertEqual(CamChoice.times(28, main: 73), 3); XCTAssertEqual(CamChoice.times(17, main: 73), 5); XCTAssertEqual(CamChoice.times(0, main: 73), 1)
        XCTAssertEqual(CamChoice.label(0.5), ".5×"); XCTAssertEqual(CamChoice.label(1), "1×"); XCTAssertEqual(CamChoice.label(2.5), "2.5×")
        let all = [CMVideoDimensions(width: 8064, height: 6048), CMVideoDimensions(width: 4032, height: 3024), CMVideoDimensions(width: 5712, height: 4284)]
        XCTAssertEqual(CamChoice.size(all, full: false)?.width, 5712); XCTAssertEqual(CamChoice.size(all, full: true)?.width, 8064); XCTAssertEqual(CamChoice.megapixels(all[0]), 48); XCTAssertNil(CamChoice.size([], full: true)); XCTAssertEqual(CamChoice.size([all[0]], full: false)?.width, 8064)
        XCTAssertEqual([0, 3, 10, 7].map(CamChoice.nextTimer), [3, 10, 0, 3]); XCTAssertEqual(CamChoice.width(fourK: true, fps: 60), 1920); XCTAssertEqual(CamChoice.width(fourK: true, fps: 24), 3840)
    }
}
