import XCTest
import CoreImage
import CoreGraphics
@testable import HandyTools

/// The photo/video brain must make a shot measurably better than the stock frame — brighter when it's dark, more
/// contrast when it's flat, sharper when it's soft — and must not wreck an already-good photo. These assert the real
/// numbers (exposure, dynamic range, variance of the Laplacian) on made-up scenes, never a real photo. They are the
/// on-device twin of tools' Python proof (brain_ref/prove.py) and the Android PhotoBrainTest.
final class PhotoBrainTests: XCTestCase {
    let ctx = CIContext(options: [.useSoftwareRenderer: true])

    // MARK: make-believe scenes (deterministic)

    /// An image built from a per-pixel closure returning (r,g,b) in 0…1.
    private func image(_ w: Int, _ h: Int, _ f: (Int, Int) -> (Double, Double, Double)) -> CIImage {
        var px = [UInt8](repeating: 0, count: w * h * 4)
        for y in 0..<h { for x in 0..<w {
            let (r, g, b) = f(x, y)
            let i = (y * w + x) * 4
            px[i] = UInt8(max(0, min(255, r * 255))); px[i + 1] = UInt8(max(0, min(255, g * 255)))
            px[i + 2] = UInt8(max(0, min(255, b * 255))); px[i + 3] = 255
        } }
        let cs = CGColorSpace(name: CGColorSpace.sRGB)!
        let cg = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                           space: cs, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!.makeImage()!
        return CIImage(cgImage: cg)
    }

    /// A gradient sky + a textured subject block with fine detail lines — a stand-in "scene".
    private func base(scale: Double = 1, subjectMul: Double = 1) -> CIImage {
        image(128, 128) { x, y in
            let fy = Double(y) / 128
            var (r, g, b) = (0.55 - 0.15 * fy, 0.6 - 0.1 * fy, 0.68 - 0.05 * fy)
            if (45...100).contains(y) && (35...95).contains(x) {
                (r, g, b) = (0.42 * subjectMul, 0.38 * subjectMul, 0.33 * subjectMul)
                if y % 3 == 0 { r *= 0.6; g *= 0.6; b *= 0.6 }   // fine detail
            }
            return (r * scale, g * scale, b * scale)
        }
    }

    // MARK: metrics

    private func pixels(_ img: CIImage) -> ([Double], Int, Int) {
        let e = img.extent
        let w = min(128, Int(e.width)), h = min(128, Int(e.height))
        var px = [UInt8](repeating: 0, count: w * h * 4)
        ctx.render(img, toBitmap: &px, rowBytes: w * 4, bounds: CGRect(x: e.minX, y: e.minY, width: CGFloat(w), height: CGFloat(h)),
                   format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
        var lum = [Double](repeating: 0, count: w * h)
        for i in 0..<(w * h) { lum[i] = (0.299 * Double(px[i*4]) + 0.587 * Double(px[i*4+1]) + 0.114 * Double(px[i*4+2])) / 255 }
        return (lum, w, h)
    }
    private func mean(_ img: CIImage) -> Double { let (l, _, _) = pixels(img); return l.reduce(0, +) / Double(l.count) }
    private func dynRange(_ img: CIImage) -> Double {
        let (l, _, _) = pixels(img); let s = l.sorted()
        return s[Int(0.99 * Double(s.count - 1))] - s[Int(0.01 * Double(s.count - 1))]
    }
    private func sharpness(_ img: CIImage) -> Double {
        let (l, w, h) = pixels(img); var lap = [Double](); lap.reserveCapacity(w * h)
        for y in 1..<(h-1) { for x in 1..<(w-1) {
            lap.append(-4 * l[y*w+x] + l[(y-1)*w+x] + l[(y+1)*w+x] + l[y*w+x-1] + l[y*w+x+1])
        } }
        let m = lap.reduce(0, +) / Double(lap.count)
        return lap.reduce(0) { $0 + ($1 - m) * ($1 - m) } / Double(lap.count)
    }

    // MARK: proofs

    func testDarkNightShotComesBackBrighter() {
        let dark = base(scale: 0.16)
        let out = PhotoBrain.enhance(dark, scene: .night, context: ctx)
        XCTAssertGreaterThan(mean(out), mean(dark) + 0.12, "a dark night shot must come back clearly brighter")
    }

    func testFlatShotGainsContrast() {
        let flat = image(128, 128) { x, y in let v = 0.42 + (Double(x) / 128 - 0.5) * 0.18; return (v, v, v + 0.02) }
        let out = PhotoBrain.enhance(flat, scene: .landscape, context: ctx)
        XCTAssertGreaterThan(dynRange(out), dynRange(flat) + 0.12, "a flat, hazy shot must gain real dynamic range")
    }

    func testSoftShotComesBackSharper() {
        let soft = base().applyingGaussianBlur(sigma: 2).cropped(to: base().extent)
        let out = PhotoBrain.enhance(soft, scene: .closeup, context: ctx)
        XCTAssertGreaterThan(sharpness(out), sharpness(soft) * 1.1, "clarity + sharpen must recover a soft frame's detail")
    }

    func testAlreadyGoodShotIsNotWrecked() {
        // Full-range, neutral, already-sharp: the brain must leave it essentially intact (no over-processing).
        let good = image(128, 128) { x, y in
            var v = Double(y) / 128
            if (30...110).contains(x) && (30...110).contains(y) { v = (y % 2 == 0) ? 0.2 : 0.75 }
            return (v, v, v)
        }
        let out = PhotoBrain.enhance(good, scene: .everyday, context: ctx)
        XCTAssertGreaterThan(dynRange(out), dynRange(good) - 0.05, "an already-good shot keeps its dynamic range")
        XCTAssertLessThan(abs(mean(out) - mean(good)), 0.2, "an already-good shot's exposure barely moves")
    }

    // MARK: the decision brain is pure and sensible

    func testDecideLiftsShadowsWhenDarkAndLeavesAFullRangeAlone() {
        let darkStats = PhotoBrain.Stats(black: 0.0, white: 0.35, mean: 0.08, shadowClip: 0.1, highClip: 0, rms: 0.05, mr: 0.1, mg: 0.1, mb: 0.1)
        let dp = PhotoBrain.decide(darkStats, scene: .night)
        XCTAssertGreaterThan(dp.curve[1], 0.25, "a dark shot's tone curve lifts the shadows")
        XCTAssertLessThan(dp.levBlack, 0.01, "a near-black shot keeps its black point for the curve to lift, not crush")
        XCTAssertGreaterThan(dp.denoise, 0.3, "a dark shot denoises the shadows it lifts")

        let fullStats = PhotoBrain.Stats(black: 0.01, white: 0.99, mean: 0.5, shadowClip: 0, highClip: 0, rms: 0.3, mr: 0.5, mg: 0.5, mb: 0.5)
        let fp = PhotoBrain.decide(fullStats, scene: .everyday)
        XCTAssertEqual(fp.levBlack, 0, "a full-range shot is not stretched")
        XCTAssertEqual(fp.levWhite, 1, "a full-range shot is not stretched")
    }

    func testDecideNeutralisesAColourCast() {
        // A warm/orange cast: more red than blue in the mid-tones → wb pulls red down, blue up.
        let warm = PhotoBrain.Stats(black: 0.05, white: 0.9, mean: 0.5, shadowClip: 0, highClip: 0, rms: 0.2, mr: 0.6, mg: 0.5, mb: 0.38)
        let p = PhotoBrain.decide(warm, scene: .everyday)
        XCTAssertLessThan(p.wbR, 1.0, "a warm cast pulls red down")
        XCTAssertGreaterThan(p.wbB, 1.0, "a warm cast pushes blue up")
    }

    // MARK: multi-frame stacking (the low-light foundation)

    func testStackingSeveralFramesCutsNoise() {
        // Two frames of a flat grey, noised in opposite directions: the mean is the clean grey (less spread).
        let a = image(64, 64) { x, _ in (x % 2 == 0) ? (0.6, 0.6, 0.6) : (0.4, 0.4, 0.4) }
        let b = image(64, 64) { x, _ in (x % 2 == 0) ? (0.4, 0.4, 0.4) : (0.6, 0.6, 0.6) }
        let merged = PhotoBrain.mergeMean([a, b])
        let m = try! XCTUnwrap(merged)
        let (lm, _, _) = pixels(m)
        let mm = lm.reduce(0, +) / Double(lm.count)
        let spread = lm.reduce(0) { $0 + abs($1 - mm) } / Double(lm.count)
        XCTAssertLessThan(spread, 0.06, "averaging opposite-noise frames lands on the clean mid-grey")
        XCTAssertEqual(mm, 0.5, accuracy: 0.05)
    }
}
