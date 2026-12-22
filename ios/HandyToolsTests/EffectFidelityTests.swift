import XCTest
import AVFoundation
import CoreImage
import SceneKit
@testable import HandyTools

/// 21 Dec: the photo effects judged against the photo that went in. Every photo is four flat colours, one per corner, saved
/// turned on its side with a "rotate me" note the way an iPhone saves a portrait, so a style that turns, mirrors, bleaches
/// or hides a photo fails here. (The older tests only asked that a frame wasn't one flat colour, and passed while every
/// second photo in Whoosh came to rest upside down and white came out grey.)
final class EffectFidelityTests: XCTestCase {
    typealias RGB = (Int, Int, Int)
    private let corners: [RGB] = [(200, 70, 60), (70, 150, 80), (60, 90, 180), (220, 190, 80)]   // top left, top right, bottom left, bottom right

    private func sideways(_ size: CGSize = CGSize(width: 900, height: 1200)) -> UIImage {
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        func ui(_ c: RGB) -> UIColor { UIColor(red: CGFloat(c.0) / 255, green: CGFloat(c.1) / 255, blue: CGFloat(c.2) / 255, alpha: 1) }
        // Stored a quarter turn anticlockwise; `.right` tells the reader to turn it back.
        let stored = UIGraphicsImageRenderer(size: CGSize(width: size.height, height: size.width), format: fmt).image { c in
            c.cgContext.translateBy(x: 0, y: size.width); c.cgContext.rotate(by: -.pi / 2)
            let w = size.width / 2, h = size.height / 2
            for (i, k) in corners.enumerated() { ui(k).setFill(); c.fill(CGRect(x: CGFloat(i % 2) * w, y: CGFloat(i / 2) * h, width: w, height: h)) }
        }
        return UIImage(cgImage: stored.cgImage!, scale: 1, orientation: .right)
    }

    private func pixels(_ cg: CGImage) -> (px: [UInt8], w: Int, h: Int) {
        let w = 180, h = max(1, 180 * cg.height / cg.width)
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let ctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        return (px, w, h)
    }

    /// Where each corner colour shows in a picture: its share of the frame and its middle (y down).
    private func find(_ cg: CGImage, within d: Int) -> [(share: Double, x: Double, y: Double)] {
        let (px, w, h) = pixels(cg)
        return corners.map { c in
            var n = 0.0, sx = 0.0, sy = 0.0
            for y in 0..<h { for x in 0..<w {
                let o = (y * w + x) * 4
                if abs(Int(px[o]) - c.0) <= d, abs(Int(px[o + 1]) - c.1) <= d, abs(Int(px[o + 2]) - c.2) <= d { n += 1; sx += Double(x); sy += Double(y) }
            } }
            return (n / Double(w * h), n > 0 ? sx / n : 0, n > 0 ? sy / n : 0)
        }
    }

    private func assertUpright(_ cg: CGImage, within d: Int, share: Double = 0.02, _ what: String) {
        let f = find(cg, within: d)
        for i in 0..<4 { XCTAssertGreaterThan(f[i].share, share, "\(what): corner \(i) isn't there in its own colour") }
        XCTAssertLessThan(f[0].y, f[2].y, "\(what): upside down"); XCTAssertLessThan(f[1].y, f[3].y, "\(what): upside down")
        XCTAssertLessThan(f[0].x, f[1].x, "\(what): mirrored"); XCTAssertLessThan(f[2].x, f[3].x, "\(what): mirrored")
    }

    private var keep: URL? {
        guard let home = ProcessInfo.processInfo.environment["SIMULATOR_HOST_HOME"] else { return nil }
        let u = URL(fileURLWithPath: home).appendingPathComponent("tenzy-upgrade-renders")
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    private func save(_ img: UIImage, _ name: String) { if let keep { try? img.jpegData(compressionQuality: 0.8)?.write(to: keep.appendingPathComponent(name + ".jpg")) } }

    /// Every style, every photo, in the default tall video: at rest each photo is upright, unmirrored and its own colours.
    func testEveryStyleShowsEveryPhotoUprightInItsOwnColours() throws {
        let imgs = (0..<4).map { _ in sideways() }
        for style in Animate.Style.allCases where style != .boomerang {
            var s = Animate.Settings(); s.style = style
            let n = Animate.playCount(imgs.count, settings: s), tl = Animate.timeline(count: n, settings: s)
            for k in 0..<min(4, n) {
                // Every video opens with a third of a second of fade: the first photo is judged at the end of it.
                let t = Double(k) * (tl.hold + tl.trans) + (k == 0 ? max(tl.hold * 0.85, min(tl.hold * 0.98, 0.345)) : tl.hold * 0.85)
                let still = try XCTUnwrap(Animate.still(imgs, settings: s, at: t / tl.seconds, scale: 0.4)?.cgImage)
                // The film strip shows the photos beside this one too, so only the middle of the frame is this photo.
                let mine = style == .filmStrip ? still.cropping(to: CGRect(x: still.width * 15 / 100, y: 0, width: still.width * 70 / 100, height: still.height)) ?? still : still
                let before = testRun?.failureCount ?? 0
                assertUpright(mine, within: 22, "\(style.rawValue), photo \(k + 1)")
                if (testRun?.failureCount ?? 0) > before { save(UIImage(cgImage: still), "WRONG-\(style.rawValue)-\(k + 1)") }     // seen, not guessed at
            }
        }
    }

    /// The saved video, decoded again, still has the photo's colours: written with its colour standard named.
    func testTheSavedVideoKeepsThePhotosColours() async throws {
        var s = Animate.Settings(); s.style = .cube
        let made = await Animate.render([sideways(), sideways()], settings: s, scale: 0.5)
        let url = try XCTUnwrap(made)
        let gen = AVAssetImageGenerator(asset: AVURLAsset(url: url)); gen.requestedTimeToleranceBefore = .zero; gen.requestedTimeToleranceAfter = .zero
        assertUpright(try await gen.image(at: CMTime(seconds: 1.2, preferredTimescale: 600)).image, within: 26, "the cube's video")
    }

    /// Dust: every speck ends downwind and gone, none goes upwind, and neighbours travel together (a stream, not static).
    func testDustIsBlownDownwind() {
        var spread = 0.0, travel = 0.0, n = 0.0
        for i in 0..<20 { for j in 0..<20 {
            let u = (Float(i) + 0.5) / 20, v = (Float(j) + 0.5) / 20
            XCTAssertEqual(Stage3D.windblown(u, v, progress: 0, gust: 1, w: 1.2, h: 1.6).1, 1, "a speck left before the wind came")
            XCTAssertLessThan(Stage3D.windblown(u, v, progress: 1, gust: 1, w: 1.2, h: 1.6).1, 0.02, "a speck was left behind")
            for p in stride(from: Float(0.1), through: 1, by: 0.1) {
                let a = Stage3D.windblown(u, v, progress: p, gust: 1, w: 1.2, h: 1.6), b = Stage3D.windblown(u, v + 0.007, progress: p, gust: 1, w: 1.2, h: 1.6)
                XCTAssertGreaterThanOrEqual(a.0.x, 0, "a speck went upwind")
                spread += Double(abs(a.0.x - b.0.x)); travel += Double(a.0.x); n += 1
            }
        } }
        XCTAssertGreaterThan(travel / n, 0.15, "nothing is carried anywhere")
        XCTAssertLessThan(spread, travel * 0.35, "neighbours scatter like static")
    }

    /// A turning page never stops dead, bows up as it is lifted and lags as it falls, and ends flat.
    func testAPageTurnsLikePaper() {
        var last = -1.0
        for i in 0...40 { let a = Stage3D.pageTurn(Double(i) / 40).angle; XCTAssertGreaterThanOrEqual(a, last); last = a }
        XCTAssertGreaterThan(Stage3D.pageTurn(0.25).curl, 0.6); XCTAssertLessThan(Stage3D.pageTurn(0.8).curl, -0.3)
        XCTAssertEqual(Stage3D.pageTurn(1).angle, 1, accuracy: 1e-9); XCTAssertEqual(Stage3D.pageTurn(1).curl, 0, accuracy: 1e-9)
        var s = Animate.Settings(); s.style = .flipbook
        let tl = Animate.timeline(count: 8, settings: s)
        let end = Stage3D.pageProgress(0, phase: .move(k: 0, v: 1), timeline: tl), rest = Stage3D.pageProgress(0, phase: .hold(k: 1, u: 0), timeline: tl)
        XCTAssertEqual(end, rest, accuracy: 1e-9, "the page jumps between turning and resting"); XCTAssertLessThan(end, 0.95, "the page stops dead")
        XCTAssertEqual(Stage3D.pageProgress(0, phase: .hold(k: 1, u: 1), timeline: tl), 1, accuracy: 1e-9)
    }

    /// Every billboard, every video shape: the clip fills the opening right to the frame (no black edge), the right way up.
    func testEveryBillboardIsFilledToItsFrame() throws {
        for id in BillboardFX.places.keys.sorted() {
            for size in [CGSize(width: 360, height: 640), CGSize(width: 480, height: 600), CGSize(width: 480, height: 480), CGSize(width: 640, height: 360)] {
                let what = "\(id) \(Int(size.width))x\(Int(size.height))"
                let p = try XCTUnwrap(BillboardFX.best(id, for: size))
                XCTAssertGreaterThan(BillboardFX.inShot(p, on: size), 0.97, "\(what): the screen is cut off")
                let rect = CGRect(origin: .zero, size: size)
                func shot(_ c: CIImage) throws -> CGImage { try XCTUnwrap(VideoFX.context.createCGImage(BillboardFX.wrap(id, c, t: 0, size: size), from: rect)) }
                // The opening, read from the bundled mask itself: well inside it, right up to the edge, a white clip must be white.
                let white = pixels(try shot(CIImage(color: .white).cropped(to: rect)))
                let mask = try XCTUnwrap(UIImage(named: p.asset + "-mask")?.cgImage), r = BillboardFX.drawn(p, on: size)
                let ci = CIImage(cgImage: mask)
                let placed = ci.transformed(by: CGAffineTransform(scaleX: r.width / ci.extent.width, y: r.height / ci.extent.height)
                    .concatenating(CGAffineTransform(translationX: r.minX, y: r.minY)))
                let open = pixels(try XCTUnwrap(VideoFX.context.createCGImage(placed, from: rect)))
                // A magazine's own name and barcode are printed over the picture on purpose; everything beside them is still checked.
                func laid(_ k: CIColor) throws -> [UInt8]? { try BillboardFX.printed(p, on: size).map { pixels(try XCTUnwrap(VideoFX.context.createCGImage($0.composited(over: CIImage(color: k).cropped(to: rect)), from: rect))).px } }
                let black = try laid(.black), paper = try laid(.white)
                func isPrint(_ i: Int) -> Bool { guard let black, let paper else { return false }; return (0..<3).contains { black[i + $0] > 8 || paper[i + $0] < 247 } }
                XCTAssertLessThan(Double(stride(from: 0, to: open.px.count, by: 4).filter(isPrint).count) / Double(open.w * open.h), 0.16, "\(what): the print covers the picture")
                var inside = 0, dark = 0
                for i in stride(from: 0, to: open.px.count, by: 4) where open.px[i] > 250 && !isPrint(i) {
                    inside += 1; if white.px[i] < 235 || white.px[i + 1] < 235 || white.px[i + 2] < 235 { dark += 1 }
                }
                XCTAssertGreaterThan(Double(inside) / Double(open.w * open.h), 0.12, "\(what): the screen is tiny")
                XCTAssertLessThan(Double(dark) / Double(max(1, inside)), 0.002, "\(what): \(dark) dark pixels inside the screen")
                var clip = CIImage(cgImage: sideways(size).normalizedUp().cgImage!)
                clip = clip.transformed(by: CGAffineTransform(scaleX: size.width / clip.extent.width, y: size.height / clip.extent.height))
                let made = try shot(clip)
                assertUpright(made, within: 20, share: 0.01, what)
                if size.width == 360 || size.width == 640 { save(UIImage(cgImage: made), "\(id)-\(Int(size.width))") }
            }
        }
    }

    /// For a person to look at: one sheet per restyled effect, twelve moments across a change.
    func testKeepSheetsToLookAt() throws {
        guard keep != nil else { throw XCTSkip("nowhere to keep pictures here") }
        let imgs = (0..<3).map { i -> UIImage in
            let size = CGSize(width: 900, height: 1200)
            return UIGraphicsImageRenderer(size: size).image { c in
                let a = [UIColor.systemTeal, .systemOrange, .systemPurple][i], b = [UIColor.systemBlue, .systemPink, .systemIndigo][i]
                let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: [a.cgColor, b.cgColor] as CFArray, locations: [0, 1])!
                c.cgContext.drawLinearGradient(g, start: .zero, end: CGPoint(x: 0, y: size.height), options: [])
                UIColor.white.setFill(); c.cgContext.fillEllipse(in: CGRect(x: 560, y: 140, width: 180, height: 180))
                UIColor(red: 0.1, green: 0.4, blue: 0.2, alpha: 1).setFill(); c.cgContext.fillEllipse(in: CGRect(x: -200, y: 760, width: 1300, height: 1200))
                ("\(i + 1)" as NSString).draw(at: CGPoint(x: 110, y: 330), withAttributes: [.font: UIFont.systemFont(ofSize: 360, weight: .black), .foregroundColor: UIColor.white])
            }
        }
        for style in [Animate.Style.whoosh, .flipbook, .pageTurn, .cube, .dust, .zoomPulse, .glitch, .heart] {
            var s = Animate.Settings(); s.style = style
            let n = Animate.playCount(3, settings: s), tl = Animate.timeline(count: n, settings: s)
            let from = tl.hold * 0.8, to = tl.hold * 1.3 + tl.trans
            let cell = CGSize(width: 216, height: 384)
            let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1
            let sheet = UIGraphicsImageRenderer(size: CGSize(width: cell.width * 6, height: cell.height * 2), format: fmt).image { _ in
                for i in 0..<12 {
                    let t = from + (to - from) * Double(i) / 11
                    Animate.still(imgs, settings: s, at: t / tl.seconds, scale: 0.3)?
                        .draw(in: CGRect(x: CGFloat(i % 6) * cell.width, y: CGFloat(i / 6) * cell.height, width: cell.width, height: cell.height))
                }
            }
            save(sheet, "style-\(style.rawValue)")
        }
    }
}
