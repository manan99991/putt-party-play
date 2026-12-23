import UIKit
import Vision

/// Every panel of a comic drawn as one job (21 Dec, Manan: "process ALL photos in one go and show ONLY the final comic").
/// One look for the whole strip: Apple's cartoon only when it can draw every panel, otherwise Tenzy's comic ink on every
/// panel, never a mix. On the phone, nothing sent anywhere.
enum ComicPanels {
    struct Strip { let panels: [UIImage]; let cartoon: Bool }

    private static let queue = DispatchQueue(label: "tenzy.comic", qos: .userInitiated)
    typealias Artist = (UIImage, String) async -> UIImage?

    /// The panels in the photos' order, or nil if one couldn't be drawn. `artist` is Apple's drawing (nil for comic ink);
    /// it is asked for the panels in turn, and the first it can't draw settles it for the strip. `progress` only goes up.
    static func draw(_ photos: [UIImage], hints: [String] = [], artist: Artist?, progress: @escaping (Double) -> Void = { _ in }) async -> Strip? {
        guard !photos.isEmpty else { return nil }
        let n = Double(photos.count)
        var from = 0.0
        if let artist {
            var made: [UIImage] = []
            for (i, p) in photos.enumerated() {
                guard !Task.isCancelled, let img = await artist(p, i < hints.count ? hints[i] : "") else { break }
                made.append(img); from = 0.9 * Double(made.count) / n; progress(from)
            }
            if made.count == photos.count { progress(1); return Strip(panels: made, cartoon: true) }
        }
        // One after another on a queue of its own. 22 Dec: two at once on Swift's shared threads could freeze for good: finding
        // the faces blocks its thread while other threads do the work, and there are only as many as the phone has cores.
        var out = [UIImage?](repeating: nil, count: photos.count)
        for (i, p) in photos.enumerated() {
            guard !Task.isCancelled else { return nil }
            // waits: drawing on the phone itself; Vision inside it has its own limit
            out[i] = await withCheckedContinuation { done in
                queue.async { let img = autoreleasepool { ChainFun.art(p.normalizedUp(), style: "comic", long: 1100) }; done.resume(returning: img) }
            }
            progress(from + (1 - from) * Double(i + 1) / n)
        }
        let all = out.compactMap { $0 }
        return all.count == photos.count ? Strip(panels: all, cartoon: false) : nil
    }

    /// Four different shots from one photo, the way a comic tells it: the whole scene, the person, their face, then back
    /// out. Without a face, four framings of the picture. Each keeps the photo's shape.
    static func shots(_ photo: UIImage) -> [UIImage] {
        guard let cg = photo.normalizedUp().cgImage else { return [photo, photo, photo, photo] }
        let W = CGFloat(cg.width), H = CGFloat(cg.height)
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])
        let face = (req.results ?? []).max { $0.boundingBox.width < $1.boundingBox.width }.map { o -> CGRect in
            let b = o.boundingBox
            return CGRect(x: b.minX * W, y: (1 - b.maxY) * H, width: b.width * W, height: b.height * H)
        }
        return frames(size: CGSize(width: W, height: H), face: face).map { r in cg.cropping(to: r).map { UIImage(cgImage: $0) } ?? photo }
    }

    /// The four crops. Pure: inside the picture, its shape, and all different; the third has the whole face in it.
    static func frames(size: CGSize, face: CGRect?) -> [CGRect] {
        func crop(_ k: CGFloat, _ c: CGPoint) -> CGRect {
            let w = size.width * k, h = size.height * k
            return CGRect(x: min(size.width - w, max(0, c.x - w / 2)), y: min(size.height - h, max(0, c.y - h / 2)), width: w, height: h).integral
                .intersection(CGRect(origin: .zero, size: size))
        }
        let whole = CGRect(origin: .zero, size: size)
        guard let f = face, f.width > 0 else {
            let m = CGPoint(x: size.width / 2, y: size.height * 0.42)
            return [whole, crop(0.78, CGPoint(x: size.width * 0.38, y: m.y)), crop(0.6, m), crop(0.78, CGPoint(x: size.width * 0.62, y: size.height * 0.58))]
        }
        let c = CGPoint(x: f.midX, y: f.midY)
        let close = min(0.85, max(0.32, max(f.width / size.width, f.height / size.height) * 1.9))
        let mid = min(0.93, max(close + 0.08, (1 + close) / 2))
        return [whole, crop(mid, CGPoint(x: c.x, y: c.y + f.height * 0.8)), crop(close, c), crop((mid + close) / 2, CGPoint(x: c.x - f.width * 0.5, y: c.y))]
    }
}
