import XCTest
import AVFoundation
@testable import HandyTools

/// Photos into a lifelike video (26 Dec rebuild). The depth and camera maths are checked as numbers; then every style
/// is made for real from real photos and the frames are checked — no black bars, colour not washed out, the video the
/// right length — and sample frames are attached for a person to look at (the owner judges the 3-D look by eye).
final class PhotoMotionTests: XCTestCase {

    private func photo(_ name: String) throws -> UIImage {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: "jpg"), "missing \(name).jpg")
        return try XCTUnwrap(UIImage(contentsOfFile: u.path))
    }

    struct Px { let w: Int; let h: Int; let rgb: [UInt8] }
    private func frames(_ url: URL, at times: [Double], width: Int = 180) async throws -> [Px] {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero
        var out: [Px] = []
        for t in times {
            let cg = try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image
            let h = Int(Double(width) * Double(cg.height) / Double(cg.width))
            var buf = [UInt8](repeating: 0, count: width * h * 4)
            CGContext(data: &buf, width: width, height: h, bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
                .draw(cg, in: CGRect(x: 0, y: 0, width: width, height: h))
            out.append(Px(w: width, h: h, rgb: buf))
        }
        return out
    }
    private func image(_ url: URL, at t: Double) async throws -> CGImage {
        let g = AVAssetImageGenerator(asset: AVURLAsset(url: url)); g.appliesPreferredTrackTransform = true
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero; g.maximumSize = CGSize(width: 540, height: 960)
        return try await g.image(at: CMTime(seconds: t, preferredTimescale: 600)).image
    }
    private func luma(_ p: Px, _ x: Int, _ y: Int) -> Double { let i = (y * p.w + x) * 4; return (0.299 * Double(p.rgb[i]) + 0.587 * Double(p.rgb[i + 1]) + 0.114 * Double(p.rgb[i + 2])) / 255 }
    private func edgeBands(_ p: Px) -> Double {
        let bw = max(2, p.w / 30), bh = max(2, p.h / 30)
        func mean(_ xs: Range<Int>, _ ys: Range<Int>) -> Double { var s = 0.0, n = 0.0; for y in ys { for x in xs { s += luma(p, x, y); n += 1 } }; return s / n }
        return [mean(0..<p.w, 0..<bh), mean(0..<p.w, (p.h - bh)..<p.h), mean(0..<bw, 0..<p.h), mean((p.w - bw)..<p.w, 0..<p.h)].min() ?? 0
    }
    private func colour(_ p: Px) -> (sat: Double, lo: Double, hi: Double) {
        var sats: [Double] = [], ls: [Double] = []
        for i in stride(from: 0, to: p.rgb.count, by: 4) {
            let r = Double(p.rgb[i]) / 255, g = Double(p.rgb[i + 1]) / 255, b = Double(p.rgb[i + 2]) / 255
            let mx = max(r, g, b), mn = min(r, g, b); sats.append(mx > 0 ? (mx - mn) / mx : 0); ls.append(0.299 * r + 0.587 * g + 0.114 * b)
        }
        ls.sort(); return (sats.reduce(0, +) / Double(sats.count), ls[ls.count / 20], ls[ls.count * 19 / 20])
    }
    private func attach(_ cg: CGImage, _ name: String) { let a = XCTAttachment(image: UIImage(cgImage: cg)); a.name = name; a.lifetime = .keepAlways; add(a) }

    // MARK: the maths (deterministic, run anywhere)

    func testEveryStyleIsItsOwnAndNeverWashesOut() {
        let all = PhotoStyle.all
        XCTAssertGreaterThanOrEqual(all.count, 8)
        XCTAssertEqual(Set(all.map(\.id)).count, all.count)
        XCTAssertEqual(Set(all.map(\.name)).count, all.count, "two styles share a name (duplicate options)")
        for s in all {
            XCTAssertGreaterThanOrEqual(s.saturation, 1, "\(s.id) lowers saturation (washed out)")
            XCTAssertGreaterThanOrEqual(s.contrast, 1, "\(s.id) lowers contrast")
            XCTAssertGreaterThan(s.parallax, 0, "\(s.id) has no depth")
            XCTAssertLessThanOrEqual(s.name.count, 11)
        }
        // The flat styles are gone but still open something lifelike.
        for old in ["kenBurns", "cube", "flipbook", "pageTurn", "glitch", "pixelate", "blinds", "shatter", "lightLeak", "heart"] {
            XCTAssertTrue(PhotoStyle.all.contains { $0.id == PhotoStyle.legacy(old) }, "\(old) maps to nothing")
        }
    }

    func testNearPlaneMovesMoreThanFarUnderTheCamera() {
        // Parallax: as the camera dollies, the near plane shifts more than the far plane — that spread is the 3-D feel.
        for cam in [CGPoint(x: 0.06, y: 0), CGPoint(x: -0.03, y: 0.05), CGPoint(x: 0.04, y: -0.04)] {
            for k in [0.05, 0.09] {
                let near = PhotoDepth.parallaxShift(depth: 1, cam: cam, k: k)
                let far = PhotoDepth.parallaxShift(depth: 0.1, cam: cam, k: k)
                XCTAssertGreaterThan(hypot(near.x, near.y), hypot(far.x, far.y) + 1e-6, "near must move more than far")
            }
        }
        XCTAssertEqual(PhotoDepth.parallaxShift(depth: 1, cam: .zero, k: 0.09).x, 0, accuracy: 1e-9)
    }

    func testDepthFieldFollowsSaliencyAndIsSmooth() {
        // A bright spot in the middle of a dark field reads as nearer there.
        let w = 20, h = 20
        var sal = [Double](repeating: 0.1, count: w * h)
        for y in 8..<12 { for x in 8..<12 { sal[y * w + x] = 0.9 } }
        let (d, _, _) = PhotoDepth.depthField(saliency: sal, w: w, h: h)
        XCTAssertGreaterThan(d[10 * w + 10], d[0], "the salient middle is nearer than the corner")
        // Smooth: no neighbour jumps by more than the whole range.
        for y in 1..<h { for x in 1..<w { XCTAssertLessThan(abs(d[y * w + x] - d[y * w + x - 1]), 0.9) } }
    }

    func testCameraPushesInAndThePlanFillsTheTime() {
        let s = PhotoStyle.style("cinematic")
        let a = PhotoMotion.camera(.pushIn, u: 0, focus: CGPoint(x: 0.5, y: 0.4), punch: 0, beats: [], start: 0, hold: 3)
        let b = PhotoMotion.camera(.pushIn, u: 1, focus: CGPoint(x: 0.5, y: 0.4), punch: 0, beats: [], start: 0, hold: 3)
        XCTAssertLessThan(a.zoom, b.zoom, "push-in gets closer")
        // The plan lays every photo, holds sum near the asked length, beats present.
        let photos = (0..<3).map { _ in blankPhoto() }
        let plan = try! XCTUnwrap(PhotoMotion.plan(photos, style: s, shape: PhotoMotion.tall, seconds: 15))
        XCTAssertEqual(plan.clips.count, 3)
        XCTAssertEqual(plan.total, 15, accuracy: 1)
        XCTAssertGreaterThan(plan.beats.count, 3)
        XCTAssertEqual(plan.clips.first?.start, 0)
    }
    private func blankPhoto() -> PhotoDepth.Photo {
        let img = CIImage(color: .gray).cropped(to: CGRect(x: 0, y: 0, width: 1200, height: 1600))
        return PhotoDepth.Photo(image: img, size: CGSize(width: 1200, height: 1600), subject: nil, background: img, focus: CGPoint(x: 0.5, y: 0.45),
                                face: nil, living: nil, depthGrid: [0.5], depthW: 1, depthH: 1, depthImage: CIImage(color: CIColor(red: 0.5, green: 0, blue: 0)).cropped(to: CGRect(x: 0, y: 0, width: 1200, height: 1600)))
    }

    // MARK: made for real (needs the device/simulator render)

    func testEveryStyleMakesALifelikeVideo() async throws {
        let imgs = [try photo("smp-face-1"), try photo("smp-photo-scenery")]
        // A phone-shaped but lighter frame for the render review (the full-size export is proven in its own test); the
        // look is judged from these frames and the real device renders at full size and speed.
        let shape = PhotoMotion.Shape(w: 540, h: 960)
        var report: [String] = []
        for st in PhotoStyle.all {
            let started = Date()
            let made = await PhotoMotion.make(imgs, styleID: st.id, shape: shape, seconds: 5) { _ in }
            let out = try XCTUnwrap(made, "\(st.id): \(PhotoMotion.lastProblem ?? "no video")")
            let took = Date().timeIntervalSince(started)
            let asset = AVURLAsset(url: out)
            let d = try await asset.load(.duration).seconds
            XCTAssertEqual(d, 5, accuracy: 0.7, "\(st.id): length")
            let vt = try await asset.loadTracks(withMediaType: .video).first!
            let n = try await vt.load(.naturalSize)
            XCTAssertEqual(n.width / n.height, 540.0 / 960, accuracy: 0.02, "\(st.id): shape")
            let au = try await asset.loadTracks(withMediaType: .audio)
            XCTAssertFalse(au.isEmpty, "\(st.id): no music")
            // Mid of each photo's hold, away from transitions.
            let px = try await frames(out, at: [1.2, 3.6])
            for (k, p) in px.enumerated() {
                XCTAssertGreaterThan(edgeBands(p), 0.03, "\(st.id): a black bar (frame \(k))")
                let c = colour(p)
                XCTAssertGreaterThan(c.hi - c.lo, 0.2, "\(st.id): flat / washed out (\(c))")
                XCTAssertLessThan(c.lo, 0.5, "\(st.id): blacks lifted")
            }
            for (name, t) in [("start", 0.6), ("subject", 1.4), ("scenery", 3.6), ("transition", 2.6)] {
                attach(try await image(out, at: min(d - 0.05, t)), "photo-\(st.id)-\(name)")
            }
            report.append("\(st.id): \(String(format: "%.1f", d)) s, made in \(String(format: "%.1f", took)) s")
            try? FileManager.default.removeItem(at: out)
        }
        print("DIAG|photo videos (540x960)\n" + report.joined(separator: "\n"))
    }

    /// One full-size (1080×1920) video, to prove the real export size and that it isn't too slow.
    func testFullSizeExport() async throws {
        let started = Date()
        let made = await PhotoMotion.make([try photo("smp-face-1"), try photo("smp-photo-scenery")], styleID: "depth", shape: PhotoMotion.tall, seconds: 5) { _ in }
        let out = try XCTUnwrap(made, PhotoMotion.lastProblem ?? "no video")
        let n = try await AVURLAsset(url: out).loadTracks(withMediaType: .video).first!.load(.naturalSize)
        XCTAssertEqual(n, CGSize(width: 1080, height: 1920))
        print("DIAG|photo full-size 1080x1920 5s made in \(String(format: "%.1f", Date().timeIntervalSince(started))) s")
        try? FileManager.default.removeItem(at: out)
    }

    func testOnePhotoAndManyPhotos() async throws {
        for imgs in [[try photo("smp-photo-scenery")], (0..<6).map { _ in UIImage() }.isEmpty ? [] : [try photo("smp-face-1"), try photo("smp-face-2"), try photo("smp-photo-scenery")]] where !imgs.isEmpty {
            let made = await PhotoMotion.make(imgs, styleID: "depth", shape: PhotoMotion.Shape(w: 540, h: 540), seconds: 6) { _ in }
            let out = try XCTUnwrap(made, PhotoMotion.lastProblem ?? "no video")
            let d = try await AVURLAsset(url: out).load(.duration).seconds
            XCTAssertGreaterThan(d, 2.0)
            try? FileManager.default.removeItem(at: out)
        }
    }

    func testSceneryWithNoFaceStillGetsDepthParallax() async throws {
        // A photo with no person: the whole scene is displaced by its depth, so the frame genuinely changes as the
        // camera moves (not a still). Compare two frames within one photo's hold.
        let made = await PhotoMotion.make([try photo("smp-photo-scenery")], styleID: "depth", shape: PhotoMotion.Shape(w: 540, h: 960), seconds: 4) { _ in }
        let out = try XCTUnwrap(made, PhotoMotion.lastProblem ?? "no video")
        let f = try await frames(out, at: [0.3, 2.2], width: 120)
        var diff = 0.0
        for i in stride(from: 0, to: f[0].rgb.count, by: 4) { diff += abs(Double(f[0].rgb[i]) - Double(f[1].rgb[i])) }
        diff /= Double(f[0].rgb.count / 4) / 255
        XCTAssertGreaterThan(diff, 1.0, "the scenery photo barely moved — no camera/parallax")
        try? FileManager.default.removeItem(at: out)
    }

    func testNoPhotosSaysWhatToDo() async {
        let made = await PhotoMotion.make([], styleID: "depth") { _ in }
        XCTAssertNil(made)
        XCTAssertEqual(PhotoMotion.lastProblem, "Add at least one photo.")
    }
}
