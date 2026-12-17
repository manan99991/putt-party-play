import CoreImage
import UIKit

/// On a billboard — the finished clip placed onto a real-world billboard in a street scene, so it reads as an advert
/// playing on the panel in the shot (Manan, Dec: "the video in an actual billboard… as if they are seeing an ad on the
/// billboard"). Drawn on the phone with Core Image: a procedural dusk street, the clip fitted onto the panel with real
/// perspective (not a flat paste), and the panel's own light spilling onto the scene. Nothing is downloaded.
///
/// The off-device reference (`tools/effects-ref/billboard.py`) proves this recipe on made-up media.
enum BillboardFX {
    /// `clip` is the finished frame (upright, its corner at zero, `size` big). Returns the same size.
    static func wrap(_ clip: CIImage, t: Double, size: CGSize) -> CIImage {
        let W = size.width, H = size.height
        let rect = CGRect(origin: .zero, size: size)
        let short = min(W, H)

        var out = scene(size: size, t: t)

        // Panel corners (Core Image coords: origin bottom-left, y up). A slight tilt so the clip really takes the
        // panel's perspective rather than sitting flat on it.
        let top = H * 0.80, bot = H * 0.52
        let tl = CGPoint(x: W * 0.30, y: top)
        let tr = CGPoint(x: W * 0.72, y: top - H * 0.03)
        let br = CGPoint(x: W * 0.72, y: bot - H * 0.03)
        let bl = CGPoint(x: W * 0.30, y: bot)

        // Dark billboard frame behind the panel, and a pole under it.
        let frameColor = CIImage(color: CIColor(red: 0.06, green: 0.06, blue: 0.08))
        let frameRect = CGRect(x: W * 0.26, y: bot - H * 0.05, width: W * 0.50, height: (top - bot) + H * 0.10)
        out = frameColor.cropped(to: frameRect).composited(over: out)
        let pole = CGRect(x: W * 0.485, y: 0, width: W * 0.03, height: bot - H * 0.03)
        out = CIImage(color: CIColor(red: 0.08, green: 0.08, blue: 0.10)).cropped(to: pole).composited(over: out)

        // Fit the clip to the panel with perspective.
        let fitted = clip.applyingFilter("CIPerspectiveTransform", parameters: [
            "inputTopLeft": CIVector(cgPoint: tl), "inputTopRight": CIVector(cgPoint: tr),
            "inputBottomRight": CIVector(cgPoint: br), "inputBottomLeft": CIVector(cgPoint: bl),
        ]).cropped(to: rect)
        out = fitted.composited(over: out)

        // Panel light spills onto the scene around it (a lit screen at dusk).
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
