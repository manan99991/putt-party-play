import CoreImage
import UIKit

/// On a billboard — the finished clip playing on a real advertising screen: New York, a desert highway, a Tokyo crossing
/// or a bus stop. Each place is a bundled photo with its screen cut out exactly (a mask, so curved screens work too), one
/// photo for tall videos and one for wide. The clip is laid behind the photo in the screen's own perspective and a little
/// larger than the opening, so it always meets the frame: there is no edge for a black line to show at. The clip's own
/// colours then light the street. Drawn on the phone; nothing downloaded.
enum BillboardFX {
    struct Plate { let asset: String, aspect: CGFloat, quad: [CGPoint] }

    /// The corners (top left, top right, bottom right, bottom left) are shares of the photo, measured from the top left,
    /// of the smallest four-sided shape in the screen's perspective that covers the whole opening.
    static let places: [String: [Plate]] = [
        "billboard": [
            plate("billboard-newyork-tall", 1080, 1440, (0.2440, 0.1181), (0.7771, 0.2457), (0.8066, 0.6421), (0.2051, 0.6172)),
            plate("billboard-newyork-wide", 1536, 864, (0.1503, 0.0750), (0.8460, 0.0972), (0.8563, 0.7629), (0.1426, 0.7558)),
        ],
        "billboard-highway": [
            plate("billboard-highway-tall", 864, 1536, (0.1045, 0.3880), (0.8701, 0.3449), (0.8762, 0.5897), (0.0972, 0.6056)),
            plate("billboard-highway-wide", 1536, 864, (0.2621, 0.1942), (0.8149, 0.1035), (0.8203, 0.6305), (0.2553, 0.6529)),
        ],
        "billboard-tokyo": [
            plate("billboard-tokyo-tall", 864, 1536, (0.1751, 0.0827), (0.8028, 0.0774), (0.8102, 0.7194), (0.1690, 0.7167)),
            plate("billboard-tokyo-wide", 1536, 864, (0.2580, 0.1470), (0.7523, 0.1470), (0.7595, 0.6111), (0.2507, 0.6111)),
        ],
        "billboard-busstop": [
            plate("billboard-busstop-tall", 864, 1536, (0.2344, 0.2431), (0.7717, 0.2498), (0.7753, 0.7962), (0.2297, 0.8050)),
            plate("billboard-busstop-wide", 1536, 864, (0.1972, 0.2386), (0.8266, 0.2398), (0.8293, 0.7882), (0.1945, 0.7882)),
        ],
    ]
    private static func plate(_ a: String, _ w: CGFloat, _ h: CGFloat, _ c: (Double, Double)...) -> Plate {
        Plate(asset: a, aspect: w / h, quad: c.map { CGPoint(x: $0.0, y: $0.1) })
    }

    /// Where a photo is drawn on a `size` canvas: filling it, and slid so its screen stays in shot. y points up.
    static func drawn(_ p: Plate, on size: CGSize) -> CGRect {
        let w = max(size.width, size.height * p.aspect), h = w / p.aspect
        let cx = p.quad.map(\.x).reduce(0, +) / 4, cy = 1 - p.quad.map(\.y).reduce(0, +) / 4
        return CGRect(x: min(0, max(size.width - w, size.width / 2 - cx * w)), y: min(0, max(size.height - h, size.height / 2 - cy * h)), width: w, height: h)
    }
    /// The screen's corners on the canvas (y up), and how much of the screen is in shot (0…1).
    static func corners(_ p: Plate, on size: CGSize) -> [CGPoint] {
        let r = drawn(p, on: size)
        return p.quad.map { CGPoint(x: r.minX + $0.x * r.width, y: r.minY + (1 - $0.y) * r.height) }
    }
    static func inShot(_ p: Plate, on size: CGSize) -> CGFloat {
        let q = corners(p, on: size), xs = q.map(\.x), ys = q.map(\.y)
        let box = CGRect(x: xs.min()!, y: ys.min()!, width: xs.max()! - xs.min()!, height: ys.max()! - ys.min()!)
        let seen = box.intersection(CGRect(origin: .zero, size: size))
        return seen.isNull ? 0 : seen.width * seen.height / max(1, box.width * box.height)
    }
    /// The photo that shows the most of its screen on this shape of video (the closer shape when both show all of it).
    static func best(_ id: String, for size: CGSize) -> Plate? {
        let a = size.width / max(1, size.height)
        return places[id]?.max { x, y in
            let sx = (inShot(x, on: size) * 100).rounded(), sy = (inShot(y, on: size) * 100).rounded()
            return sx != sy ? sx < sy : abs(log(x.aspect / a)) > abs(log(y.aspect / a))
        }
    }

    /// `clip` is the finished frame (upright, its corner at zero, `size` big). Returns the same size.
    static func wrap(_ id: String, _ clip: CIImage, t: Double, size: CGSize) -> CIImage {
        guard let p = best(id, for: size), let front = street(p, size) else { return clip }
        let rect = CGRect(origin: .zero, size: size)
        let q = corners(p, on: size)
        // Cover-crop the clip to the screen's shape (never squished), then lay it in the screen's perspective.
        let across = (hypot(q[1].x - q[0].x, q[1].y - q[0].y) + hypot(q[2].x - q[3].x, q[2].y - q[3].y)) / 2
        let down = (hypot(q[3].x - q[0].x, q[3].y - q[0].y) + hypot(q[2].x - q[1].x, q[2].y - q[1].y)) / 2
        let shape = max(0.05, across / max(1, down))
        var cw = size.width, ch = size.height
        if cw / ch > shape { cw = ch * shape } else { ch = cw / shape }
        let fitted = clip.cropped(to: CGRect(x: (size.width - cw) / 2, y: (size.height - ch) / 2, width: cw, height: ch))
            .applyingFilter("CIPerspectiveTransform", parameters: [
                "inputTopLeft": CIVector(cgPoint: q[0]), "inputTopRight": CIVector(cgPoint: q[1]),
                "inputBottomRight": CIVector(cgPoint: q[2]), "inputBottomLeft": CIVector(cgPoint: q[3]),
            ]).cropped(to: rect)
        // The light the screen throws on the street: the clip's own colours, spread wide. Blurred small, it costs little.
        let k: CGFloat = 0.125
        let light = fitted.composited(over: CIImage(color: .black).cropped(to: rect))
            .transformed(by: CGAffineTransform(scaleX: k, y: k)).clampedToExtent()
            .applyingGaussianBlur(sigma: Double(min(size.width, size.height) * k) * 0.13)
            .transformed(by: CGAffineTransform(scaleX: 1 / k, y: 1 / k)).cropped(to: rect)
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0.32, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0.32, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: 0.32, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
            ])
        let lit = VideoFX.screen(light, over: front.scene).cropped(to: rect)
        return fitted.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: lit, kCIInputMaskImageKey: front.opening]).cropped(to: rect)
    }

    /// The photo and its opening, drawn once per place and size.
    private final class Street { let scene, opening: CIImage; init(_ s: CIImage, _ o: CIImage) { scene = s; opening = o } }
    private static let cache: NSCache<NSString, Street> = { let c = NSCache<NSString, Street>(); c.countLimit = 6; return c }()
    private static func street(_ p: Plate, _ size: CGSize) -> Street? {
        let key = "\(p.asset)-\(Int(size.width))x\(Int(size.height))" as NSString
        if let s = cache.object(forKey: key) { return s }
        guard let a = UIImage(named: p.asset)?.cgImage, let m = UIImage(named: p.asset + "-mask")?.cgImage else { return nil }
        let r = drawn(p, on: size), rect = CGRect(origin: .zero, size: size)
        func placed(_ cg: CGImage) -> CGImage? {
            let ci = CIImage(cgImage: cg)
            return VideoFX.context.createCGImage(ci.transformed(by: CGAffineTransform(scaleX: r.width / ci.extent.width, y: r.height / ci.extent.height)
                .concatenating(CGAffineTransform(translationX: r.minX, y: r.minY))), from: rect)
        }
        guard let scene = placed(a), let opening = placed(m) else { return nil }
        let s = Street(CIImage(cgImage: scene), CIImage(cgImage: opening))
        cache.setObject(s, forKey: key)
        return s
    }
}
