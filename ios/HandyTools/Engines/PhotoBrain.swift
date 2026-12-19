import CoreImage
import CoreImage.CIFilterBuiltins
import CoreGraphics

/// The photo/video brain: it reads what a shot actually is (how dark, how flat, how clipped, what colour cast,
/// how much contrast) and decides what a pro would change — white balance, black/white point, a shadow-and-highlight
/// tone curve, local contrast, vibrance, denoise and sharpening. Then it applies those decisions with Core Image.
///
/// This is deliberately split in two:
///   • `stats` reads the picture and `decide` chooses the fix — both pure, general (never tuned to one photo), and
///     unit-tested; they are the twin of the Android `PhotoBrain` and the off-device Python reference.
///   • `apply` pushes the pixels with real on-device filters.
/// The old "Pro finish" leaned on `autoAdjustmentFilters`, which barely moves an already-finished JPEG — so Pro looked
/// no better than the stock shot. This replaces that with measured, scene-aware work that is visibly better.
enum PhotoBrain {

    /// One shared GPU context for reading the small stats copy (allocating a CIContext per shot is wasteful).
    static let sharedContext = CIContext(options: [.useSoftwareRenderer: false])

    /// The brain reasons entirely in the display (sRGB / gamma) domain: `readStats` measures the rendered sRGB bytes
    /// and `decide` is tuned against the sRGB-domain Android/Python references. But Core Image runs its filters in a
    /// *linear-light* working space by default, so a levels stretch or tone curve derived from sRGB statistics is
    /// applied to linearised values — which, for a dark shot (scale ≈ 16, bias ≈ −0.8), crushes the frame to black.
    /// Baking the brain's output through a context whose working space IS sRGB makes the tonal maths operate on the
    /// same gamma-encoded values the brain measured and decided on, so the result matches intent (and the references).
    /// GPU when available, CPU otherwise — correct on device and deterministic on the CI simulator alike.
    static let gammaContext = CIContext(options: [.workingColorSpace: CGColorSpace(name: CGColorSpace.sRGB)!])

    /// The kind of shot the brain is tuning for. Its own enum (not SceneSense's) so the brain stays a small,
    /// dependency-light engine the share extension can compile too. SceneSense maps its live scene onto this.
    enum Scene: String, CaseIterable {
        case sunset, stars, night, portrait, group, pet, food, document, snowBeach, backlit, action, landscape, closeup, indoor, everyday
    }

    /// What the brain reads from a shot (all 0…1 on luminance, plus the mean of each channel over the mid-tones).
    struct Stats: Equatable {
        var black = 0.0        // 1st-percentile luminance — the real black point
        var white = 1.0        // 99th-percentile luminance — the real white point
        var mean = 0.5
        var shadowClip = 0.0   // share crushed to black
        var highClip = 0.0     // share blown to white
        var rms = 0.0          // spread of luminance (contrast)
        var mr = 0.5, mg = 0.5, mb = 0.5   // mid-tone channel means (for the colour cast)
    }

    /// What the brain decides to do. Applied in this order.
    struct Params: Equatable {
        var wbR = 1.0, wbG = 1.0, wbB = 1.0
        var levBlack = 0.0, levWhite = 1.0, levOutLo = 0.0, levOutHi = 1.0
        var curve: [Double] = [0, 0.25, 0.5, 0.75, 1]   // 5 points at x = 0, .25, .5, .75, 1
        var clarity = 0.0, vibrance = 0.0, denoise = 0.0, sharpen = 0.0
    }

    // MARK: read (pure)

    private static func clamp(_ v: Double, _ lo: Double, _ hi: Double) -> Double { v < lo ? lo : v > hi ? hi : v }

    /// Read the shot from a small RGBA copy (top-left origin, 4 bytes/pixel). Pure and testable.
    static func stats(_ rgba: [UInt8], w: Int, h: Int) -> Stats {
        guard w > 0, h > 0, rgba.count >= w * h * 4 else { return Stats() }
        var lum = [Double](repeating: 0, count: w * h)
        var shadowN = 0, highN = 0
        var mr = 0.0, mg = 0.0, mb = 0.0, midN = 0
        for i in 0..<(w * h) {
            let r = Double(rgba[i * 4]) / 255, g = Double(rgba[i * 4 + 1]) / 255, b = Double(rgba[i * 4 + 2]) / 255
            let l = 0.299 * r + 0.587 * g + 0.114 * b
            lum[i] = l
            if l < 2.0 / 255 { shadowN += 1 }
            if l > 253.0 / 255 { highN += 1 }
            if l > 0.15 && l < 0.9 { mr += r; mg += g; mb += b; midN += 1 }
        }
        let n = Double(w * h)
        let mean = lum.reduce(0, +) / n
        let variance = lum.reduce(0) { $0 + ($1 - mean) * ($1 - mean) } / n
        let sorted = lum.sorted()
        func pct(_ p: Double) -> Double { sorted[min(sorted.count - 1, max(0, Int(p * Double(sorted.count - 1))))] }
        let mids = midN > 16 ? Double(midN) : n
        if midN <= 16 {   // no clear mid-tones: fall back to the whole-frame channel means
            mr = 0; mg = 0; mb = 0
            for i in 0..<(w * h) { mr += Double(rgba[i * 4]) / 255; mg += Double(rgba[i * 4 + 1]) / 255; mb += Double(rgba[i * 4 + 2]) / 255 }
        }
        return Stats(black: pct(0.01), white: pct(0.99), mean: mean,
                     shadowClip: Double(shadowN) / n, highClip: Double(highN) / n,
                     rms: variance.squareRoot(), mr: mr / mids, mg: mg / mids, mb: mb / mids)
    }

    // MARK: decide (pure) — mirrors photobrain_ref.py and PhotoBrain.kt exactly

    static func decide(_ s: Stats, scene: Scene) -> Params {
        var p = Params()
        // white balance: neutralise a mid-tone cast, gently; keep a scene's intended warmth
        let gr = s.mr > 1e-4 ? s.mg / s.mr : 1.0
        let gb = s.mb > 1e-4 ? s.mg / s.mb : 1.0
        let castStrength: Double = {
            switch scene {
            case .sunset: return 0.25
            case .food: return 0.6
            default: return 0.85
            }
        }()
        p.wbR = clamp(1.0 + (gr - 1.0) * castStrength, 0.82, 1.18)
        p.wbG = 1.0
        p.wbB = clamp(1.0 + (gb - 1.0) * castStrength, 0.82, 1.18)

        // levels: pull the real black/white point to near 0…1, expanding a flat range; never crush a full one
        let span = s.white - s.black
        if span < 0.86 && span > 0.02 {
            p.levBlack = s.black; p.levWhite = s.white; p.levOutLo = 0.004
            p.levOutHi = (scene == .snowBeach || scene == .backlit) ? 0.98 : 0.996
        } else {
            p.levBlack = 0; p.levWhite = 1; p.levOutLo = 0; p.levOutHi = 1
        }

        // tone curve: lift shadows, hold highlights
        let dark = max(0.0, 0.46 - s.mean) / 0.46
        var shadowLift: Double = {
            switch scene {
            case .night: return 0.55
            case .stars: return 0.5
            case .backlit: return 0.6
            case .indoor: return 0.35
            default: return 0.0
            }
        }()
        shadowLift = clamp(max(shadowLift, dark * 0.5), 0.0, 0.7)
        var highlightPull = s.highClip * 3.0
        if scene == .snowBeach || scene == .backlit || scene == .sunset { highlightPull = max(highlightPull, 0.25) }
        highlightPull = clamp(highlightPull, 0.0, 0.5)
        p.curve = [
            0.0,
            clamp(0.25 + 0.20 * shadowLift, 0, 1),
            clamp(0.5 + 0.05 * shadowLift - 0.02 * highlightPull, 0, 1),
            clamp(0.75 - 0.12 * highlightPull, 0, 1),
            1.0,
        ]

        // local contrast, vibrance, denoise, sharpen: scene-chosen with sane defaults
        switch scene {
        case .landscape: p.clarity = 0.5
        case .snowBeach, .backlit, .closeup: p.clarity = 0.45
        case .document: p.clarity = 0.6
        case .food: p.clarity = 0.35
        case .sunset: p.clarity = 0.3
        default: p.clarity = 0.3
        }
        switch scene {
        case .food, .sunset: p.vibrance = 0.45
        case .landscape: p.vibrance = 0.4
        case .snowBeach, .closeup: p.vibrance = 0.35
        case .pet: p.vibrance = 0.3
        case .portrait, .group: p.vibrance = 0.12
        case .document: p.vibrance = 0.0
        default: p.vibrance = 0.25
        }
        switch scene {
        case .night, .stars: p.denoise = 0.9
        case .indoor, .backlit: p.denoise = 0.4
        default: p.denoise = 0.15
        }
        p.denoise = clamp(max(p.denoise, dark * 0.6), 0.0, 1.0)
        switch scene {
        case .document: p.sharpen = 0.7
        case .landscape, .closeup: p.sharpen = 0.5
        case .pet: p.sharpen = 0.45
        case .portrait: p.sharpen = 0.25
        case .group: p.sharpen = 0.3
        default: p.sharpen = 0.4
        }
        return p
    }

    // MARK: apply (Core Image)

    /// Apply the decided params to an image with real on-device filters, cropped back to its own frame.
    static func apply(_ img: CIImage, _ p: Params) -> CIImage {
        let e = img.extent
        var out = img
        // 1. white balance (per-channel gain)
        let wb = CIFilter.colorMatrix()
        wb.inputImage = out
        wb.rVector = CIVector(x: CGFloat(p.wbR), y: 0, z: 0, w: 0)
        wb.gVector = CIVector(x: 0, y: CGFloat(p.wbG), z: 0, w: 0)
        wb.bVector = CIVector(x: 0, y: 0, z: CGFloat(p.wbB), w: 0)
        out = wb.outputImage ?? out
        // 2. levels (scale + bias so [black,white] maps to [outLo,outHi]), then clamp to valid range
        let span = max(1e-3, p.levWhite - p.levBlack)
        let scale = (p.levOutHi - p.levOutLo) / span
        let bias = p.levOutLo - p.levBlack * scale
        if abs(scale - 1) > 0.001 || abs(bias) > 0.001 {
            let lv = CIFilter.colorMatrix()
            lv.inputImage = out
            lv.rVector = CIVector(x: CGFloat(scale), y: 0, z: 0, w: 0)
            lv.gVector = CIVector(x: 0, y: CGFloat(scale), z: 0, w: 0)
            lv.bVector = CIVector(x: 0, y: 0, z: CGFloat(scale), w: 0)
            lv.biasVector = CIVector(x: CGFloat(bias), y: CGFloat(bias), z: CGFloat(bias), w: 0)
            out = lv.outputImage ?? out
            let clamp = CIFilter.colorClamp()
            clamp.inputImage = out
            clamp.minComponents = CIVector(x: 0, y: 0, z: 0, w: 0)
            clamp.maxComponents = CIVector(x: 1, y: 1, z: 1, w: 1)
            out = clamp.outputImage ?? out
        }
        // 3. tone curve (shadow lift / highlight hold)
        let tc = CIFilter.toneCurve()
        tc.inputImage = out
        tc.point0 = CGPoint(x: 0, y: p.curve[0])
        tc.point1 = CGPoint(x: 0.25, y: p.curve[1])
        tc.point2 = CGPoint(x: 0.5, y: p.curve[2])
        tc.point3 = CGPoint(x: 0.75, y: p.curve[3])
        tc.point4 = CGPoint(x: 1, y: p.curve[4])
        out = tc.outputImage ?? out
        // 4. clarity (wide, soft unsharp mask lifts local contrast without halos)
        if p.clarity > 0 {
            let cl = CIFilter.unsharpMask()
            cl.inputImage = out
            cl.radius = Float(max(6, min(e.width, e.height) * 0.03))
            cl.intensity = Float(p.clarity)
            out = cl.outputImage ?? out
        }
        // 5. vibrance (boosts the muted colours more than the already-saturated ones)
        if p.vibrance > 0 {
            let v = CIFilter.vibrance()
            v.inputImage = out
            v.amount = Float(p.vibrance)
            out = v.outputImage ?? out
        }
        // 6. denoise (stronger when the frame was dark — noise lives in the shadows we just lifted)
        if p.denoise > 0 {
            let nr = CIFilter.noiseReduction()
            nr.inputImage = out
            nr.noiseLevel = Float(p.denoise * 0.03)
            nr.sharpness = 0.4
            out = nr.outputImage ?? out
        }
        // 7. detail sharpen (small radius)
        if p.sharpen > 0 {
            let sh = CIFilter.sharpenLuminance()
            sh.inputImage = out
            sh.sharpness = Float(p.sharpen)
            out = sh.outputImage ?? out
        }
        out = out.cropped(to: e)
        // Bake in the sRGB (gamma) working space so the levels/tone-curve maths above — all derived from sRGB-domain
        // stats — act on the display values they were computed for, not on Core Image's default linear light.
        return baked(out, extent: e)
    }

    /// Render `img` through the gamma (sRGB) working-space context and hand back a CIImage of the result, so every
    /// downstream context sees an already-correct, display-domain image. Falls back to the lazy image if the render
    /// cannot produce a bitmap (keeps the pipeline working rather than dropping the frame).
    private static func baked(_ img: CIImage, extent e: CGRect) -> CIImage {
        guard e.width >= 1, e.height >= 1,
              let cg = gammaContext.createCGImage(img, from: e, format: .RGBA8,
                                                  colorSpace: CGColorSpace(name: CGColorSpace.sRGB)!)
        else { return img }
        return CIImage(cgImage: cg).transformed(by: CGAffineTransform(translationX: e.minX, y: e.minY))
    }

    // MARK: convenience

    /// Read, decide, apply — the whole brain on one image. `context` renders the small copy the stats come from.
    static func enhance(_ img: CIImage, scene: Scene, context: CIContext) -> CIImage {
        apply(img, decide(readStats(img, context: context), scene: scene))
    }

    /// Stats from a CIImage by rendering a small RGBA copy (64 px long edge is plenty for percentiles and the cast).
    static func readStats(_ img: CIImage, context: CIContext) -> Stats {
        let e = img.extent
        guard e.width > 0, e.height > 0 else { return Stats() }
        let k = 64.0 / max(e.width, e.height)
        let w = max(1, Int((e.width * k).rounded())), h = max(1, Int((e.height * k).rounded()))
        let small = img.transformed(by: CGAffineTransform(scaleX: CGFloat(k), y: CGFloat(k)))
            .transformed(by: CGAffineTransform(translationX: -e.minX * CGFloat(k), y: -e.minY * CGFloat(k)))
        var rgba = [UInt8](repeating: 0, count: w * h * 4)
        context.render(small, toBitmap: &rgba, rowBytes: w * 4, bounds: CGRect(x: 0, y: 0, width: w, height: h),
                       format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
        return stats(rgba, w: w, h: h)
    }

    // MARK: multi-frame (pure) — the low-light answer: stack frames so noise averages out

    /// The mean of several frames of the same scene. Averaging N frames cuts random noise by ~√N, so a dark shot
    /// that would be grainy from one frame comes back clean — the foundation of night mode. Frames must share a size.
    /// Returns nil for an empty list. Pure Core Image, so it is tested on made-up frames.
    static func mergeMean(_ frames: [CIImage]) -> CIImage? {
        guard let first = frames.first else { return nil }
        if frames.count == 1 { return first }
        let e = first.extent
        var acc = first
        for (i, f) in frames.enumerated() where i > 0 {
            let a = scale(acc, by: Double(i) / Double(i + 1))
            let b = scale(f.cropped(to: e), by: 1.0 / Double(i + 1))
            let add = CIFilter.additionCompositing()
            add.inputImage = a; add.backgroundImage = b
            acc = add.outputImage?.cropped(to: e) ?? acc
        }
        // The weighted additions sum the frames' alpha to N while leaving the (premultiplied) RGB at the true mean;
        // force the alpha back to 1 so the baked copy reads as a clean opaque frame (RGB == the mean), not a frame
        // darkened by an N-times alpha. Averaging in the gamma domain lands opposite-noise frames on the mid-grey.
        return baked(acc.settingAlphaOne(in: e), extent: e)
    }

    private static func scale(_ img: CIImage, by k: Double) -> CIImage {
        let f = CIFilter.colorMatrix()
        f.inputImage = img
        let v = CGFloat(k)
        f.rVector = CIVector(x: v, y: 0, z: 0, w: 0)
        f.gVector = CIVector(x: 0, y: v, z: 0, w: 0)
        f.bVector = CIVector(x: 0, y: 0, z: v, w: 0)
        // Keep alpha: the frames are opaque, so premultiplied RGB equals straight RGB and the weighted sum of RGB is the
        // true mean. (mergeMean forces alpha back to 1 after the additions; scaling alpha here would re-darken the RGB.)
        f.aVector = CIVector(x: 0, y: 0, z: 0, w: 1)
        return f.outputImage ?? img
    }
}
