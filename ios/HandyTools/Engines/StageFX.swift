import CoreImage
import UIKit

/// Put me in a scene/place (Manan, Dec: the finished clip "in an actual billboard… as if they are seeing an ad on the
/// billboard", and more — a mirror, the beach, Times Square, a cinema screen, a TV, a phone in a hand, a framed photo on
/// the wall, a stadium jumbotron, a magazine cover, a hologram). The whole finished clip is placed onto a surface inside a
/// scene drawn on the phone, in real perspective, lit by the scene — it reads as part of the place, not a flat paste.
/// Nothing is downloaded.
///
/// 22 Dec: every place but the hologram is a photo now, placed by `BillboardFX`; the drawn versions are gone.
///
/// The off-device reference (`tools/effects-ref/stages.py`) proves every scene composites the clip and animates, on
/// portrait and landscape input. These are the exact same geometry constants (y flipped for Core Image's y-up space).
enum StageFX {
    struct Scene: Identifiable, Equatable { let id: String, name: String, emoji: String }

    /// The scenes, in the order the Scene tab shows them. Billboard first (the original), then the set.
    static let scenes: [Scene] = [
        Scene(id: "billboard", name: "New York billboard", emoji: "🗽"),
        Scene(id: "billboard-highway", name: "Highway billboard", emoji: "🛣️"),
        Scene(id: "billboard-tokyo", name: "Tokyo big screen", emoji: "🏙️"),
        Scene(id: "billboard-busstop", name: "Bus stop poster", emoji: "🚏"),
        Scene(id: "mirror", name: "In a mirror", emoji: "🪞"),
        Scene(id: "beach", name: "At the beach", emoji: "🏝️"),
        Scene(id: "cinema", name: "On the big screen", emoji: "🎦"),
        Scene(id: "tv", name: "On the TV", emoji: "📺"),
        Scene(id: "phone", name: "On a phone", emoji: "📱"),
        Scene(id: "frame", name: "Framed on the wall", emoji: "🖼️"),
        Scene(id: "jumbotron", name: "On the jumbotron", emoji: "🏟️"),
        Scene(id: "magazine", name: "Magazine cover", emoji: "📔"),
        Scene(id: "hologram", name: "As a hologram", emoji: "👾"),
    ]
    /// The drawn "Times Square" (until Dec 2026) is the photo of New York now; a draft saved with it opens on that.
    private static func current(_ id: String) -> String { id == "timessquare" ? "billboard" : id }
    static func scene(_ id: String?) -> Scene? { id.flatMap { i in scenes.first { $0.id == current(i) } } }

    // MARK: - Entry

    /// Place the finished `clip` (upright, corner at zero, `size` big) into the scene `id`. Returns the same size.
    static func wrap(_ id: String, _ clip: CIImage, t: Double, size: CGSize) -> CIImage {
        let id = current(id)
        if BillboardFX.places[id] != nil { return BillboardFX.wrap(id, clip, t: t, size: size) }
        let rect = CGRect(origin: .zero, size: size)
        guard let built = cached(id, size) else { return clip }
        let W = size.width, H = size.height

        // The clip, cover-cropped to the panel's aspect (never squished) and perspective-fit to the panel.
        let placed = place(clip, into: built.quad, flip: built.flip, size: size)
        var fitted = placed
        if let tint = built.tint {
            fitted = fitted.applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: CGFloat(tint.0), y: 0, z: 0, w: 0),
                "inputGVector": CIVector(x: 0, y: CGFloat(tint.1), z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: CGFloat(tint.2), w: 0),
                "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
            ]).cropped(to: rect)
        }

        var out: CIImage
        if built.scan {
            // Hologram: translucent over the dark room, additive glow (emissive), moving scan-lines.
            let scanned = fitted.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: scanlines(t: t, size: size)]).cropped(to: rect)
            let bg = CIImage(cgImage: built.bg)
            let body = scanned.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0.78)])
            out = body.composited(over: bg).cropped(to: rect)
            out = VideoFX.screen(scanned.applyingFilter("CIColorMatrix", parameters: ["inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0.4)]).cropped(to: rect), over: out)
        } else {
            out = fitted.composited(over: CIImage(cgImage: built.bg)).cropped(to: rect)
        }

        // Scene light: the lit panel spills a soft glow of its own light onto the scene around it.
        let center = CGPoint(x: (built.quad[0].x + built.quad[2].x) / 2, y: (built.quad[0].y + built.quad[2].y) / 2)
        if let glow = VideoFX.gradient(center, min(W, H) * 0.6, built.glow, 0.26) {
            out = VideoFX.screen(glow.cropped(to: rect), over: out)
        }
        // Occluders (a hand in front of the phone, the magazine masthead) sit on top of the clip.
        if let occ = built.occ { out = CIImage(cgImage: occ).composited(over: out).cropped(to: rect) }
        return out.cropped(to: rect)
    }

    // MARK: - Placement

    /// Cover-crop `clip` (extent = `size` rect) to the panel aspect and perspective-fit it to the panel quad (TL,TR,BR,BL).
    private static func place(_ clip: CIImage, into q: [CGPoint], flip: Bool, size: CGSize) -> CIImage {
        let W = size.width, H = size.height, rect = CGRect(origin: .zero, size: size)
        let pw = hypot(q[1].x - q[0].x, q[1].y - q[0].y), ph = hypot(q[3].x - q[0].x, q[3].y - q[0].y)
        let aspect = max(0.05, pw / max(1, ph))
        var cw = W, ch = H
        if W / H > aspect { cw = H * aspect } else { ch = W / aspect }
        let x0 = (W - cw) / 2, y0 = (H - ch) / 2
        let cropped = clip.cropped(to: CGRect(x: x0, y: y0, width: cw, height: ch))
        let tl = q[0], tr = q[1], br = q[2], bl = q[3]
        return cropped.applyingFilter("CIPerspectiveTransform", parameters: [
            "inputTopLeft": CIVector(cgPoint: flip ? tr : tl), "inputTopRight": CIVector(cgPoint: flip ? tl : tr),
            "inputBottomRight": CIVector(cgPoint: flip ? bl : br), "inputBottomLeft": CIVector(cgPoint: flip ? br : bl),
        ]).cropped(to: rect)
    }

    private static func scanlines(t: Double, size: CGSize) -> CIImage {
        let rect = CGRect(origin: .zero, size: size)
        let w = max(1.5, Double(min(size.width, size.height)) / 260)
        let shift = CGFloat((t * 40).truncatingRemainder(dividingBy: Double(w * 2)))
        return (CIFilter(name: "CIStripesGenerator", parameters: [
            "inputCenter": CIVector(x: 0, y: shift), "inputColor0": CIColor(red: 1, green: 1, blue: 1),
            "inputColor1": CIColor(red: 0.6, green: 0.6, blue: 0.6), "inputWidth": w, "inputSharpness": 0.2,
        ])?.outputImage ?? CIImage(color: .white)).cropped(to: rect)
    }

    // MARK: - Scene cache (built once per id+size; per-frame work stays a handful of composites)

    private final class Built {
        let bg: CGImage                       // the static scene (walls, frame, stand, crowd, baked spill)
        let occ: CGImage?                     // occluders with alpha, on top of the clip
        let quad: [CGPoint]                   // panel corners TL,TR,BR,BL in Core Image (y-up) points
        let flip: Bool
        let tint: (Double, Double, Double)?
        let scan: Bool
        let glow: (Double, Double, Double)
        init(bg: CGImage, occ: CGImage?, quad: [CGPoint], flip: Bool, tint: (Double, Double, Double)?, scan: Bool, glow: (Double, Double, Double)) {
            self.bg = bg; self.occ = occ; self.quad = quad; self.flip = flip; self.tint = tint; self.scan = scan; self.glow = glow
        }
    }
    private static let cache = NSCache<NSString, Built>()
    private static func cached(_ id: String, _ size: CGSize) -> Built? {
        let key = "\(id)-\(Int(size.width))x\(Int(size.height))" as NSString
        if let hit = cache.object(forKey: key) { return hit }
        guard let built = build(id, size) else { return nil }
        cache.setObject(built, forKey: key)
        return built
    }

    // MARK: - Drawing primitives (y-down fractions, converted to y-up here; identical to stages.py)

    /// A point from a y-down fraction (as in stages.py) to Core Image's y-up space.
    private static func P(_ x: Double, _ y: Double, _ s: CGSize) -> CGPoint { CGPoint(x: CGFloat(x) * s.width, y: CGFloat(1 - y) * s.height) }
    /// A rectangular panel from y-down fractions (y0 is the top), as TL,TR,BR,BL in y-up points.
    private static func rq(_ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double, _ s: CGSize) -> [CGPoint] {
        [P(x0, y0, s), P(x1, y0, s), P(x1, y1, s), P(x0, y1, s)]
    }
    private static func col(_ c: (Double, Double, Double), _ a: Double = 1) -> CIColor { CIColor(red: c.0, green: c.1, blue: c.2, alpha: a) }

    /// Fill a quad (any 4 points) with a colour; transparent outside. Composited over `base`. The 1×1 colour image's
    /// extent corners (TL=(0,1), TR=(1,1), BR=(1,0), BL=(0,0)) map to the quad.
    private static func fill(_ base: CIImage, _ q: [CGPoint], _ c: CIColor, _ rect: CGRect) -> CIImage {
        CIImage(color: c).cropped(to: CGRect(x: 0, y: 0, width: 1, height: 1))
            .applyingFilter("CIPerspectiveTransform", parameters: [
                "inputTopLeft": CIVector(cgPoint: q[0]), "inputTopRight": CIVector(cgPoint: q[1]),
                "inputBottomRight": CIVector(cgPoint: q[2]), "inputBottomLeft": CIVector(cgPoint: q[3]),
            ])
            .cropped(to: rect).composited(over: base).cropped(to: rect)
    }

    /// A vertical gradient, top colour to bottom colour, at `size`.
    private static func vgrad(_ top: (Double, Double, Double), _ bot: (Double, Double, Double), _ s: CGSize) -> CIImage {
        let rect = CGRect(origin: .zero, size: s)
        return CIFilter(name: "CILinearGradient", parameters: [
            "inputPoint0": CIVector(x: 0, y: s.height), "inputPoint1": CIVector(x: 0, y: 0),
            "inputColor0": col(top), "inputColor1": col(bot),
        ])?.outputImage?.cropped(to: rect) ?? CIImage(color: col(top)).cropped(to: rect)
    }

    // MARK: - The scenes (geometry identical to stages.py)

    private static func build(_ id: String, _ s: CGSize) -> Built? {
        let rect = CGRect(origin: .zero, size: s), W = s.width, H = s.height
        var bg = CIImage(color: .black).cropped(to: rect)
        let occ: CIImage? = nil, flip = false
        var scan = false
        var tint: (Double, Double, Double)? = nil
        var glow: (Double, Double, Double) = (0.9, 0.92, 1.0)
        var quad: [CGPoint] = rq(0.2, 0.1, 0.8, 0.8, s)

        switch id {
        case "hologram":
            bg = vgrad((0.01, 0.02, 0.05), (0.02, 0.05, 0.10), s)
            bg = fill(bg, rq(0.40, 0.90, 0.60, 0.96, s), col((0.10, 0.30, 0.40)), rect)
            if let cone = VideoFX.gradient(P(0.5, 0.95, s), max(W, H) * 0.5, (0.2, 0.8, 1.0), 0.25) { bg = VideoFX.screen(cone.cropped(to: rect), over: bg) }
            quad = rq(0.22, 0.14, 0.78, 0.80, s)
            tint = (0.45, 0.95, 1.15); scan = true; glow = (0.3, 0.9, 1.0)

        default: return nil
        }

        let ctx = VideoFX.context
        guard let bgCG = ctx.createCGImage(bg, from: rect) else { return nil }
        let occCG = occ.flatMap { ctx.createCGImage($0, from: rect) }
        return Built(bg: bgCG, occ: occCG, quad: quad, flip: flip, tint: tint, scan: scan, glow: glow)
    }
}
