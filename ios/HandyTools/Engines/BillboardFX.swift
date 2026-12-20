import CoreImage
import UIKit

/// On a billboard — the finished clip placed onto a real billboard screen in an iconic Times Square night scene, so it
/// reads as a real advert playing on the panel (Manan, Dec: "the video in an actual billboard… the best one of the
/// internet"). The street scene is a bundled photoreal image (`billboard-scene`); the clip is mapped onto the panel's
/// exact screen with real perspective and the screen's own light spilling into the shot. If the asset is ever missing,
/// it falls back to the old procedural street so the tool never blanks.
enum BillboardFX {
    // Screen quad measured from the bundled Times Square image, as top-left-origin fractions of ITS size
    // (not the output canvas). Anchored to the drawn plate below so the video fills the whole screen at any aspect.
    private static let quad = (tl: (0.249, 0.124), tr: (0.771, 0.252), br: (0.801, 0.638), bl: (0.214, 0.613))

    /// `clip` is the finished frame (upright, its corner at zero, `size` big). Returns the same size.
    static func wrap(_ clip: CIImage, t: Double, size: CGSize) -> CIImage {
        guard let plate = plateImage() else { return legacyWrap(clip, t: t, size: size) }
        let W = size.width, H = size.height
        let rect = CGRect(origin: .zero, size: size)
        let ex = plate.extent
        guard ex.width > 0, ex.height > 0 else { return legacyWrap(clip, t: t, size: size) }

        // Cover-scale the plate to the canvas and centre it. Keep the drawn plate's rect so the screen
        // quad can ride WITH the plate — the bug was measuring the quad against the canvas, so a portrait
        // video cropped the plate and left black edges around the screen.
        let s = max(W / ex.width, H / ex.height)
        let sw = ex.width * s, sh = ex.height * s
        let ox = (W - sw) / 2, oy = (H - sh) / 2          // drawn-plate origin in canvas (CI y-up)
        let bg = plate.transformed(by: CGAffineTransform(translationX: -ex.minX, y: -ex.minY)
                    .concatenating(CGAffineTransform(scaleX: s, y: s))
                    .concatenating(CGAffineTransform(translationX: ox, y: oy)))
                    .cropped(to: rect)
        var out = bg

        // Top-left fraction OF THE PLATE → Core Image point on the drawn plate.
        func p(_ f: (Double, Double)) -> CGPoint { CGPoint(x: ox + CGFloat(f.0) * sw, y: oy + (1 - CGFloat(f.1)) * sh) }
        let tl = p(quad.tl), tr = p(quad.tr), br = p(quad.br), bl = p(quad.bl)

        // Cover-crop the clip to the screen's aspect (fills the panel exactly, never squished), then map it on.
        let pw = hypot(tr.x - tl.x, tr.y - tl.y), pht = hypot(bl.x - tl.x, bl.y - tl.y)
        let aspect = max(0.05, pw / max(1, pht))
        var cw = W, ch = H
        if W / H > aspect { cw = H * aspect } else { ch = W / aspect }
        let cx = (W - cw) / 2, cy = (H - ch) / 2
        let covered = clip.cropped(to: CGRect(x: cx, y: cy, width: cw, height: ch))
        let fitted = covered.applyingFilter("CIPerspectiveTransform", parameters: [
            "inputTopLeft": CIVector(cgPoint: tl), "inputTopRight": CIVector(cgPoint: tr),
            "inputBottomRight": CIVector(cgPoint: br), "inputBottomLeft": CIVector(cgPoint: bl),
        ]).cropped(to: rect)
        out = fitted.composited(over: out)

        // The lit screen spills light into the scene around it.
        let center = CGPoint(x: (tl.x + br.x) / 2, y: (tl.y + br.y) / 2)
        if let glow = VideoFX.gradient(center, min(W, H) * 0.55, (0.85, 0.9, 1.0), 0.20) {
            out = VideoFX.screen(glow.cropped(to: rect), over: out)
        }
        return out.cropped(to: rect)
    }

    /// The bundled billboard photo as a CIImage (unscaled); `wrap` places it.
    private static func plateImage() -> CIImage? {
        guard let ui = UIImage(named: "billboard-scene"), let cg = ui.cgImage else { return nil }
        return CIImage(cgImage: cg)
    }

    // MARK: - Fallback (only if the bundled image is missing)

    private static func legacyWrap(_ clip: CIImage, t: Double, size: CGSize) -> CIImage {
        let W = size.width, H = size.height
        let rect = CGRect(origin: .zero, size: size)
        let short = min(W, H)
        var out = scene(size: size, t: t)
        let top = H * 0.80, bot = H * 0.52
        let tl = CGPoint(x: W * 0.30, y: top)
        let tr = CGPoint(x: W * 0.72, y: top - H * 0.03)
        let br = CGPoint(x: W * 0.72, y: bot - H * 0.03)
        let bl = CGPoint(x: W * 0.30, y: bot)
        let frameColor = CIImage(color: CIColor(red: 0.06, green: 0.06, blue: 0.08))
        let frameRect = CGRect(x: W * 0.26, y: bot - H * 0.05, width: W * 0.50, height: (top - bot) + H * 0.10)
        out = frameColor.cropped(to: frameRect).composited(over: out)
        let pole = CGRect(x: W * 0.485, y: 0, width: W * 0.03, height: bot - H * 0.03)
        out = CIImage(color: CIColor(red: 0.08, green: 0.08, blue: 0.10)).cropped(to: pole).composited(over: out)
        let fitted = clip.applyingFilter("CIPerspectiveTransform", parameters: [
            "inputTopLeft": CIVector(cgPoint: tl), "inputTopRight": CIVector(cgPoint: tr),
            "inputBottomRight": CIVector(cgPoint: br), "inputBottomLeft": CIVector(cgPoint: bl),
        ]).cropped(to: rect)
        out = fitted.composited(over: out)
        let panelCenter = CGPoint(x: (tl.x + br.x) / 2, y: (tl.y + br.y) / 2)
        if let glow = VideoFX.gradient(panelCenter, short * 0.6, (0.8, 0.85, 1.0), 0.28) {
            out = VideoFX.screen(glow.cropped(to: rect), over: out)
        }
        return out.cropped(to: rect)
    }

    /// A simple dusk street behind the billboard: a sky gradient, a darker ground, two side buildings. Core Image, at `size`.
    private static func scene(size: CGSize, t: Double) -> CIImage {
        let W = size.width, H = size.height
        let rect = CGRect(origin: .zero, size: size)
        let sky = CIFilter(name: "CILinearGradient", parameters: [
            "inputPoint0": CIVector(x: 0, y: H), "inputPoint1": CIVector(x: 0, y: H * 0.35),
            "inputColor0": CIColor(red: 0.20, green: 0.28, blue: 0.48), "inputColor1": CIColor(red: 0.58, green: 0.46, blue: 0.52),
        ])?.outputImage?.cropped(to: rect) ?? CIImage(color: .gray).cropped(to: rect)
        var out = sky
        let ground = CIImage(color: CIColor(red: 0.12, green: 0.12, blue: 0.14)).cropped(to: CGRect(x: 0, y: 0, width: W, height: H * 0.40))
        out = ground.composited(over: out)
        let building = CIColor(red: 0.16, green: 0.17, blue: 0.22)
        out = CIImage(color: building).cropped(to: CGRect(x: 0, y: H * 0.35, width: W * 0.16, height: H * 0.30)).composited(over: out)
        out = CIImage(color: building).cropped(to: CGRect(x: W * 0.84, y: H * 0.35, width: W * 0.16, height: H * 0.34)).composited(over: out)
        return out.cropped(to: rect)
    }
}
