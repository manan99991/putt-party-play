import XCTest
import AVFoundation
import Vision
@testable import HandyTools

/// 25 Dec rebuild of Beat Reel and the trailer on one engine. The edit is checked as numbers (every cut on a beat, the
/// best moments on the drop, dark and blurry bits left out, faces always inside the reframed shot) and made for real
/// from real clips in every style, then the frames are checked: no bars, colour not washed out, faces in frame, the
/// picture really changes on the beat. Sample frames are attached for a person to look at.
final class ReelEngineTests: XCTestCase {

    // MARK: helpers

    private func sample(_ name: String, _ ext: String) throws -> URL {
        try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: ext), "missing sample \(name).\(ext)")
    }
    private func realClips() throws -> [URL] {
        [try sample("smp-reel-family", "mov"), try sample("smp-reel-portrait", "mov"), try sample("smp-reel-wide60", "mp4"), try sample("smp-reel-scene", "mov")]
    }
    /// A clip as the director sees it, with good and bad parts where we say.
    private func clip(_ length: Double, faces: Bool = true, darkUntil: Double = 0, blurFrom: Double = 99, cheerAt: Double = -9) -> ReelDirector.Clip {
        let looks = stride(from: 0.1, to: length, by: 0.25).map { t -> ReelDirector.Look in
            var l = ReelDirector.Look(t: t, sharp: 0.7, bright: 0.5, motion: 0.3)
            if t < darkUntil { l.bright = 0.05 }
            if t >= blurFrom && t < blurFrom + 1 { l.sharp = 0.05; l.shake = 0.8 }
            if faces { l.faces = [CGRect(x: 0.6, y: 0.2, width: 0.2, height: 0.25)] }
            if abs(t - cheerAt) < 0.5 { l.loud = 1; l.smile = 1 }
            return l
        }
        return ReelDirector.Clip(length: length, size: CGSize(width: 1280, height: 720), looks: looks)
    }

    struct Pixels { let w: Int; let h: Int; let rgb: [UInt8] }
    private func frames(_ url: URL, at times: [Double], width: Int = 180) async throws -> [Pixels] {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero
        var out: [Pixels] = []
        for t in times {
            let cg = try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image
            let h = Int(Double(width) * Double(cg.height) / Double(cg.width))
            var buf = [UInt8](repeating: 0, count: width * h * 4)
            let ctx = CGContext(data: &buf, width: width, height: h, bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(),
                                bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: h))
            out.append(Pixels(w: width, h: h, rgb: buf))
        }
        return out
    }
    private func image(_ url: URL, at t: Double) async throws -> CGImage {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero; g.maximumSize = CGSize(width: 540, height: 960)
        return try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image
    }
    private func luma(_ p: Pixels, x: Int, y: Int) -> Double {
        let i = (y * p.w + x) * 4
        return (0.299 * Double(p.rgb[i]) + 0.587 * Double(p.rgb[i + 1]) + 0.114 * Double(p.rgb[i + 2])) / 255
    }
    /// The darkest band along any edge (a black bar shows up as a band near 0).
    private func edgeBands(_ p: Pixels) -> Double {
        let bw = max(2, p.w / 30), bh = max(2, p.h / 30)
        func mean(_ xs: Range<Int>, _ ys: Range<Int>) -> Double {
            var s = 0.0, n = 0.0
            for y in ys { for x in xs { s += luma(p, x: x, y: y); n += 1 } }
            return s / max(1, n)
        }
        return [mean(0..<p.w, 0..<bh), mean(0..<p.w, (p.h - bh)..<p.h), mean(0..<bw, 0..<p.h), mean((p.w - bw)..<p.w, 0..<p.h)].min() ?? 0
    }
    /// How colourful and how contrasty a frame is.
    private func colour(_ p: Pixels) -> (sat: Double, lo: Double, hi: Double) {
        var sats: [Double] = [], ls: [Double] = []
        for i in stride(from: 0, to: p.rgb.count, by: 4) {
            let r = Double(p.rgb[i]) / 255, g = Double(p.rgb[i + 1]) / 255, b = Double(p.rgb[i + 2]) / 255
            let mx = max(r, g, b), mn = min(r, g, b)
            sats.append(mx > 0 ? (mx - mn) / mx : 0); ls.append(0.299 * r + 0.587 * g + 0.114 * b)
        }
        ls.sort()
        return (sats.reduce(0, +) / Double(sats.count), ls[ls.count / 20], ls[ls.count * 19 / 20])
    }
    private func apart(_ a: Pixels, _ b: Pixels) -> Double {
        Double(zip(a.rgb, b.rgb).reduce(0) { $0 + abs(Int($1.0) - Int($1.1)) }) / Double(a.rgb.count) / 255
    }
    private func attach(_ cg: CGImage, _ name: String) {
        let a = XCTAttachment(image: UIImage(cgImage: cg)); a.name = name; a.lifetime = .keepAlways; add(a)
    }

    // MARK: the styles

    func testEveryStyleIsItsOwnAndNeverWashesOut() {
        let all = ReelStyle.all
        XCTAssertGreaterThanOrEqual(all.count, 8)
        XCTAssertEqual(Set(all.map(\.id)).count, all.count, "two styles share an id")
        XCTAssertEqual(Set(all.map(\.name)).count, all.count, "two styles share a name (duplicate options)")
        for s in all {
            XCTAssertGreaterThanOrEqual(s.saturation, 1, "\(s.id) lowers saturation (washed out)")
            XCTAssertGreaterThanOrEqual(s.contrast, 1, "\(s.id) lowers contrast (washed out)")
            XCTAssertFalse(s.transitions.isEmpty)
            XCTAssertLessThanOrEqual(s.name.count, 10, "\(s.id): name too long for its card")
        }
        // No two styles are the same edit.
        for (i, a) in all.enumerated() { for b in all[(i + 1)...] {
            let same = a.transitions == b.transitions && a.motion == b.motion && a.title == b.title && a.beatsPerShot == b.beatsPerShot
            XCTAssertFalse(same, "\(a.id) and \(b.id) make the same edit")
        } }
        XCTAssertEqual(ReelMaker.styleID("upbeat"), "travel"); XCTAssertEqual(ReelStyle.style("nope").id, "party")
    }

    // MARK: the edit

    func testEveryCutLandsOnABeatAndTheBestMomentIsOnTheDrop() {
        let clips = [clip(8, darkUntil: 1.5, blurFrom: 4.5, cheerAt: 3), clip(6, faces: false), clip(12)]
        for st in ReelStyle.all {
            let beats = ReelAnalyzer.ownBeats(st, seconds: 40)
            let p = try! XCTUnwrap(ReelDirector.plan(clips: clips, style: st, beats: beats, seconds: 20))
            let bar = 4 * 60 / st.bpm
            XCTAssertEqual(p.shots.first?.start ?? -1, 0, accuracy: 0.0001)
            for (a, b) in zip(p.shots, p.shots.dropFirst()) { XCTAssertEqual(a.end, b.start, accuracy: 0.0001, "\(st.id): a gap or overlap between shots") }
            for s in p.shots {
                XCTAssertTrue(beats.times.contains { abs($0 - s.start) < 0.001 }, "\(st.id): a cut at \(s.start) is off the beat")
                XCTAssertLessThanOrEqual(s.from + s.sourceLength, clips[s.clip].length + 0.001, "\(st.id): a shot runs past its clip")
                XCTAssertGreaterThanOrEqual(s.from, 0)
                // Dark and blurry moments are left out.
                if s.clip == 0 {
                    XCTAssertGreaterThanOrEqual(s.from + 0.13, 1.5 - 0.25, "\(st.id): the dark start was used")
                }
            }
            let reel = p.shots.last!.end
            XCTAssertEqual((reel / bar).rounded(), reel / bar, accuracy: 0.001, "\(st.id): whole bars")
            XCTAssertEqual(reel, 20, accuracy: bar / 2 + 0.01)
            XCTAssertEqual(Set(p.shots.map(\.clip)), [0, 1, 2], "\(st.id): every clip is used")
            let hero = try! XCTUnwrap(p.shots.first { $0.hero }, "\(st.id): no shot on the drop")
            XCTAssertEqual(hero.start, try! XCTUnwrap(beats.drop), accuracy: 0.001)
            XCTAssertEqual(hero.clip, 0, "\(st.id): the cheering, smiling moment should be on the drop")
            XCTAssertLessThan(abs(hero.from + hero.sourceLength / 2 - 3), 2.0, "\(st.id): the drop shot isn't around the cheer (\(hero.from))")
            if st.slowOnDrop { XCTAssertTrue(hero.slow, "\(st.id): no slow motion on the drop") }
            for s in p.shots.dropFirst() where s.transition.overlaps { XCTAssertGreaterThan(s.overlap, 0) }
            // Another take is a different edit, the same take the same edit.
            XCTAssertEqual(ReelDirector.plan(clips: clips, style: st, beats: beats, seconds: 20), p)
            XCTAssertNotEqual(ReelDirector.plan(clips: clips, style: st, beats: beats, seconds: 20, take: 3)?.shots.map(\.from), p.shots.map(\.from), "\(st.id): Shuffle changes nothing")
        }
    }

    func testOneClipOnePhotoAndALongClipAllFillTheReel() {
        let st = ReelStyle.style("party"), beats = ReelAnalyzer.ownBeats(st, seconds: 70)
        for clips in [[clip(3)], [ReelDirector.Clip(length: 3, size: CGSize(width: 800, height: 1000), looks: [ReelDirector.Look(t: 1.5)], photo: true)], [clip(120)]] {
            let p = try! XCTUnwrap(ReelDirector.plan(clips: clips, style: st, beats: beats, seconds: 30))
            XCTAssertEqual(p.shots.last!.end, 30, accuracy: 1.0)
            for s in p.shots { XCTAssertLessThanOrEqual(s.from + s.sourceLength, clips[0].length + 0.001); XCTAssertGreaterThanOrEqual(s.duration, 60 / st.bpm * 2 - 0.001) }
        }
        XCTAssertNil(ReelDirector.plan(clips: [], style: st, beats: beats, seconds: 10))
    }

    func testFacesAreNeverCroppedOutAndThereAreNeverBars() {
        var r = SeededRandom(seed: 7)
        for _ in 0..<400 {
            let src = CGSize(width: r.next(300, 4000), height: r.next(300, 4000))
            let w = r.next(0.03, 0.3), h = r.next(0.03, 0.3)
            let face = CGRect(x: r.next(0, 1 - w), y: r.next(0, 1 - h), width: w, height: h)
            for out in ReelShape.allCases.map(\.size) {
                for z in [1.0, 1.15, 1.4] {
                    let c = ReelDirector.crop(source: src, out: out, focus: CGPoint(x: face.midX, y: face.midY), faces: face, zoom: z)
                    XCTAssertGreaterThanOrEqual(c.minX, -0.5); XCTAssertGreaterThanOrEqual(c.minY, -0.5)
                    XCTAssertLessThanOrEqual(c.maxX, src.width + 0.5); XCTAssertLessThanOrEqual(c.maxY, src.height + 0.5)
                    XCTAssertEqual(c.width / c.height, out.width / out.height, accuracy: 0.01, "the crop isn't the reel's shape (it would stretch or show bars)")
                    let f = CGRect(x: face.minX * src.width, y: face.minY * src.height, width: face.width * src.width, height: face.height * src.height)
                    // A face that fits in the frame at all is wholly inside it.
                    if f.width <= c.width && f.height <= c.height {
                        XCTAssertTrue(c.insetBy(dx: -1, dy: -1).contains(f), "face \(f) cut by crop \(c) (source \(src), out \(out), zoom \(z))")
                    }
                }
            }
        }
    }

    func testTheirSongsDropIsFound() {
        let rate = 86.0, period = 0.5
        // Quiet for 4 bars, then loud: the drop is at 8 s.
        let energy: [Float] = (0..<Int(30 * rate)).map { i in let t = Double(i) / rate; let k = t.truncatingRemainder(dividingBy: 0.5) < 0.08 ? 1.0 : 0.3; return Float((t < 8 ? 0.15 : 1) * k) }
        let b = ReelAnalyzer.songBeats(energy: energy, rate: rate, period: period, start: 0, seconds: 20)
        XCTAssertEqual(try XCTUnwrap(b.drop), 8, accuracy: 0.01)
        XCTAssertEqual(b.period, 0.5, accuracy: 0.0001)
        XCTAssertLessThan(b.energy[2], b.energy[20])
    }

    func testMomentsAreScoredLikeAPersonWould() {
        let good = ReelDirector.Look(t: 0, sharp: 0.8, bright: 0.5, motion: 0.3, faces: [CGRect(x: 0.4, y: 0.3, width: 0.2, height: 0.2)], smile: 1, loud: 0.8)
        let dark = ReelDirector.Look(t: 0, sharp: 0.8, bright: 0.05, motion: 0.3)
        let blurry = ReelDirector.Look(t: 0, sharp: 0.05, bright: 0.5, motion: 0.8, shake: 0.9)
        let plain = ReelDirector.Look(t: 0, sharp: 0.6, bright: 0.5, motion: 0.2)
        XCTAssertGreaterThan(ReelDirector.score(good), ReelDirector.score(plain))
        XCTAssertGreaterThan(ReelDirector.score(plain), ReelDirector.score(dark))
        XCTAssertGreaterThan(ReelDirector.score(plain), ReelDirector.score(blurry))
    }

    // MARK: made for real

    /// Reads the real test clips: the portrait clip is read upright (faces where they'll be shown), the family clip's
    /// dark start is dark and its blurred second soft, faces are found.
    func testTheClipsAreReadForReal() async throws {
        let r = await ReelAnalyzer.read(try realClips())
        XCTAssertEqual(r.sources.count, 4, "skipped: \(r.skipped)")
        let fam = r.sources[0].facts, por = r.sources[1].facts, wide = r.sources[2].facts, scene = r.sources[3].facts
        XCTAssertEqual(por.size.width, 720, accuracy: 2, "the sideways-stored clip isn't read upright"); XCTAssertEqual(por.size.height, 1280, accuracy: 2)
        XCTAssertGreaterThanOrEqual(wide.fps, 50)
        XCTAssertTrue(fam.looks.filter { $0.t > 2 && $0.t < 4 }.contains { !$0.faces.isEmpty }, "no face found in the family clip")
        XCTAssertTrue(por.looks.contains { !$0.faces.isEmpty }, "no face found in the portrait clip")
        XCTAssertTrue(scene.looks.allSatisfy { $0.faces.isEmpty }, "a face found in the harbour picture")
        let darkB = fam.looks.filter { $0.t < 1.3 }.map(\.bright).max() ?? 1, lightB = fam.looks.filter { $0.t > 2 && $0.t < 4 }.map(\.bright).min() ?? 0
        XCTAssertLessThan(darkB, lightB, "the dark start isn't darker")
        let soft = fam.looks.filter { $0.t > 4.6 && $0.t < 5.4 }.map(\.sharp).max() ?? 1, crisp = fam.looks.filter { $0.t > 2 && $0.t < 4 }.map(\.sharp).min() ?? 0
        XCTAssertLessThan(soft, crisp, "the blurred second isn't softer")
        XCTAssertGreaterThan(fam.looks.filter { abs($0.t - 3.3) < 0.5 }.map(\.loud).max() ?? 0, 0.5, "the cheer isn't heard")
        // Faces sit on the right in the family clip (top-left origin, upright).
        let fx = fam.looks.flatMap(\.faces).map(\.midX)
        XCTAssertGreaterThan(fx.reduce(0, +) / Double(max(1, fx.count)), 0.6)
    }

    /// Every style, made for real from the real clips, checked frame by frame.
    func testEveryStyleMadeForRealLooksRight() async throws {
        let r = await ReelAnalyzer.read(try realClips())
        XCTAssertEqual(r.sources.count, 4)
        var report: [String] = []
        for st in ReelStyle.all {
            let started = Date()
            let made = await ReelMaker.edit(r.sources, style: st, song: nil, seconds: 10, shape: .tall, take: 0, title: st.id == "travel" ? "Lisbon" : "Our day")
            let e = try XCTUnwrap(made, "\(st.id): \(BeatReel.lastProblem ?? "no edit")")
            let saved = await ReelRenderer.export(e.built, progress: nil)
            let out = try XCTUnwrap(saved, "\(st.id): \(BeatReel.lastProblem ?? "didn't save")")
            let took = Date().timeIntervalSince(started)
            let asset = AVURLAsset(url: out)
            let d = try await asset.load(.duration).seconds
            XCTAssertEqual(d, e.plan.total, accuracy: 0.25, "\(st.id): length")
            let vt = try await asset.loadTracks(withMediaType: .video).first!
            let n = try await vt.load(.naturalSize)
            XCTAssertEqual(n, CGSize(width: 1080, height: 1920), "\(st.id): not full size")
            let fps = try await vt.load(.nominalFrameRate)
            XCTAssertEqual(Double(fps), Double(e.plan.fps), accuracy: 2, "\(st.id): frame rate")
            let au = try await asset.loadTracks(withMediaType: .audio)
            XCTAssertFalse(au.isEmpty, "\(st.id): no sound")

            // The middle of every shot (away from transitions and titles).
            let shots = e.plan.shots
            let mids = shots.map { $0.start + $0.duration * 0.55 }
            let px = try await frames(out, at: mids)
            for (s, p) in zip(shots, px) {
                XCTAssertGreaterThan(edgeBands(p), 0.035, "\(st.id): a black bar at \(s.start + s.duration * 0.55)s")
                let c = colour(p)
                XCTAssertGreaterThan(c.hi - c.lo, 0.25, "\(st.id): flat, washed-out frame at \(s.start)s (\(c))")
                XCTAssertLessThan(c.lo, 0.45, "\(st.id): blacks lifted (washed out) at \(s.start)s")
            }
            // Faces: a shot from a face clip shows the face whole.
            for s in shots where s.clip <= 2 && s.faces != nil && s.freezeAt == nil {
                let cg = try await image(out, at: s.start + s.duration * 0.55)
                let req = VNDetectFaceRectanglesRequest()
                try VNImageRequestHandler(cgImage: cg, options: [:]).perform([req])
                let faces = (req.results ?? []).filter { $0.confidence > 0.5 }
                XCTAssertFalse(faces.isEmpty, "\(st.id): the face is out of the frame at \(s.start)s (clip \(s.clip))")
                for f in faces { XCTAssertTrue(CGRect(x: -0.02, y: -0.02, width: 1.04, height: 1.04).contains(f.boundingBox), "\(st.id): a face cut at the edge") }
            }
            // The picture changes on the beat: for straight cuts, the biggest change near the cut is within 40 ms of it.
            var worst = 0.0
            for s in shots.dropFirst() where !s.transition.overlaps {
                let dt = 1.0 / Double(e.plan.fps)
                let ts = stride(from: s.start - 3 * dt, through: s.start + 3 * dt, by: dt).map { $0 }
                let f = try await frames(out, at: ts, width: 64)
                let jumps = zip(f, f.dropFirst()).map(apart)
                guard let k = jumps.indices.max(by: { jumps[$0] < jumps[$1] }), jumps[k] > 0.04 else { continue }
                let at = (ts[k] + ts[k + 1]) / 2
                worst = max(worst, abs(at - s.start))
                XCTAssertLessThan(abs(at - s.start), 0.04 + dt / 2, "\(st.id): the cut at \(s.start) shows at \(at)")
            }
            // Sample frames to look at: the opening title, the drop, a transition and the ending.
            var looks: [(String, Double)] = [("title", (e.plan.titleSpan?.lowerBound ?? 0) + 0.9)]
            if let h = shots.first(where: { $0.hero }) { looks.append(("drop", h.start + h.duration * 0.6)) }
            if let tr = shots.dropFirst().first(where: { $0.transition.overlaps }) { looks.append(("transition-\(tr.transition.rawValue)", tr.start)) }
            looks.append(("end", e.plan.total - 0.4))
            for (name, t) in looks { attach(try await image(out, at: min(d - 0.05, t)), "reel-\(st.id)-\(name)") }
            report.append("\(st.id): \(String(format: "%.1f", d)) s, \(shots.count) shots, \(e.plan.fps) fps, made in \(String(format: "%.1f", took)) s, worst cut \(Int(worst * 1000)) ms")
            try? FileManager.default.removeItem(at: out)
        }
        print("DIAG|reels\n" + report.joined(separator: "\n"))
    }

    // MARK: trailer

    private func trailer(_ urls: [URL], tone: Trailer.Tone, shape: ReelShape = .tall, short: Bool = false, name: String) async throws -> (URL, Double) {
        let started = Date()
        let made = await Trailer.make(urls, title: "The Test", lines: [], shape: shape, short: short, tone: tone)
        let out = try XCTUnwrap(made, "\(name): \(Trailer.lastProblem ?? BeatReel.lastProblem ?? "no trailer")")
        return (out, Date().timeIntervalSince(started))
    }

    private func checkTrailer(_ out: URL, short: Bool, name: String, shape: ReelShape = .tall) async throws {
        let ps = Trailer.parts(short: short)
        let asset = AVURLAsset(url: out)
        let d = try await asset.load(.duration).seconds
        XCTAssertEqual(d, ps.last!.end, accuracy: 0.4, "\(name): length")
        let au = try await asset.loadTracks(withMediaType: .audio)
        XCTAssertFalse(au.isEmpty, "\(name): no sound")
        // A card is black with bright words; every shot part shows the clips, never black, never washed out.
        let card = try XCTUnwrap(ps.first { $0.kind == .card })
        let cp = try await frames(out, at: [card.start + card.length / 2])[0]
        let cc = colour(cp)
        XCTAssertLessThan(cc.lo, 0.05, "\(name): the card isn't black"); XCTAssertGreaterThan(cc.hi, 0.0, "")
        XCTAssertGreaterThan((0..<cp.h).flatMap { y in (0..<cp.w).map { luma(cp, x: $0, y: y) } }.max() ?? 0, 0.6, "\(name): the card has no words")
        for p in ps where !p.isCard {
            let f = try await frames(out, at: [p.start + p.length * 0.5])[0]
            let c = colour(f)
            XCTAssertGreaterThan(c.hi - c.lo, 0.2, "\(name): \(p.kind) is flat (\(c))")
            if shape != .wide { XCTAssertGreaterThan(edgeBands(f), 0.03, "\(name): a black bar in \(p.kind)") }
        }
        for p in ps { attach(try await image(out, at: min(d - 0.05, p.start + p.length * (p.isCard ? 0.5 : 0.45))), "\(name)-\(p.kind.rawValue)-\(Int(p.start))") }
    }

    func testATrailerFromOneClip() async throws {
        let (out, took) = try await trailer([try sample("smp-reel-portrait", "mov")], tone: .heartwarming, name: "trailer-one-clip")
        try await checkTrailer(out, short: false, name: "trailer-one-clip")
        print("DIAG|trailer one clip made in \(String(format: "%.1f", took)) s, voice \(Trailer.voiceUsed)")
        XCTAssertLessThan(took, 600, "a 31 s trailer took \(took) s")
    }

    func testATrailerFromTwoClipsInEveryTone() async throws {
        let clips = [try sample("smp-reel-family", "mov"), try sample("smp-reel-wide60", "mp4")]
        for tone in Trailer.Tone.allCases {
            let (out, took) = try await trailer(clips, tone: tone, short: true, name: "trailer-\(tone.rawValue)")
            try await checkTrailer(out, short: true, name: "trailer-\(tone.rawValue)")
            print("DIAG|trailer \(tone.rawValue) (16 s, 2 clips) made in \(String(format: "%.1f", took)) s, voice \(Trailer.voiceUsed)")
        }
    }

    func testATrailerFromPhotosOnly() async throws {
        var urls: [URL] = []
        for n in ["smp-face-1", "smp-plainface-2", "smp-face-3"] {
            let img = try XCTUnwrap(UIImage(contentsOfFile: try sample(n, "jpg").path))
            let made = await BeatReel.clip(from: img)
            urls.append(try XCTUnwrap(made, "a photo didn't become a clip"))
        }
        let (out, _) = try await trailer(urls, tone: .funny, shape: .wide, name: "trailer-photos")
        try await checkTrailer(out, short: false, name: "trailer-photos", shape: .wide)
        // Wide has the 2.39 frame: dark bands top and bottom, the picture between.
        let f = try await frames(out, at: [Trailer.parts().first { $0.kind == .slow }!.start + 1])[0]
        XCTAssertLessThan(luma(f, x: f.w / 2, y: 1), 0.05); XCTAssertGreaterThan(colour(f).hi, 0.3)
    }

    func testATrailerFromALongClip() async throws {
        let long = await SampleAssets.movie(seconds: 45, size: CGSize(width: 640, height: 360))
        let (out, took) = try await trailer([try XCTUnwrap(long)], tone: .sporty, name: "trailer-long-clip")
        try await checkTrailer(out, short: false, name: "trailer-long-clip")
        print("DIAG|trailer long clip made in \(String(format: "%.1f", took)) s")
    }

    func testANoClipTrailerSaysWhatToDo() async {
        let made = await Trailer.make([], title: "", lines: [])
        XCTAssertNil(made)
        XCTAssertEqual(Trailer.lastProblem, "Add a clip or a photo first.")
    }

    func testTheNarratorWritesFromTheClipsAndKeepsATrailersPace() async throws {
        let s = Trailer.subject(["baby", "carpet", "toy"], faces: 1)
        XCTAssertEqual(s.who, "one tiny hero"); XCTAssertEqual(s.place, "the living room")
        for tone in Trailer.Tone.allCases {
            let lines = Trailer.templateLines(tone, who: s.who, place: s.place)
            XCTAssertEqual(lines.count, 3)
            for l in lines { XCTAssertLessThanOrEqual(l.split(separator: " ").count, 16, "\(tone): too long to say on a card: \(l)") }
        }
        XCTAssertNotEqual(Trailer.templateLines(.funny, who: "x", place: nil), Trailer.templateLines(.dark, who: "x", place: nil))
        XCTAssertEqual(Trailer.phrases("They said the park was safe. They were wrong…", pause: 0.4).count, 2)
        let line = "Every champion starts somewhere."
        guard Trailer.voice(for: line) != nil else { throw XCTSkip("no speech voice on this machine") }
        for tone in [Trailer.Tone.dramatic, .sporty] {
            let v = await Trailer.narrate(line, tone: tone)
            guard !v.isEmpty else { throw XCTSkip("the speech service gave nothing here") }
            let wpm = Trailer.pace(words: 4, samples: v.count)
            print("DIAG|narrator \(tone.rawValue): \(Trailer.voiceUsed), \(Int(wpm)) words a minute")
            XCTAssertGreaterThan(wpm, 60); XCTAssertLessThan(wpm, 220)
        }
    }
}
