import AVFoundation
import CoreImage
import UIKit
import Vision

/// Reads a still photo into depth for the motion engine (26 Dec): a near plane (the subject, lifted off its background),
/// a far plane (the whole scene with the subject's place softly filled), a smooth depth field (what's near, what's far —
/// from the phone's own saliency, sharpened by the subject and sky), the face, and the sky/water region that may drift.
/// The subject lift uses the foreground-instance model on the phone and person segmentation on the simulator, so the
/// test rig still gets a real near plane and real parallax.
enum PhotoDepth {
    struct Photo: @unchecked Sendable {
        let image: CIImage           // upright, corner at zero
        let size: CGSize
        /// The subject (alpha), full-frame, nil when there's no clear subject.
        let subject: CIImage?
        /// The whole scene with the subject's place filled, for the plane behind the subject.
        let background: CIImage
        /// Where the subject's middle is (0…1), for face-aware camera moves.
        let focus: CGPoint
        let face: CGRect?
        /// The sky/water band that may drift (0…1 top-left), nil when there's none.
        let living: CGRect?
        /// A small depth grid (0 = far, 1 = near), row-major, for tests and the light.
        let depthGrid: [Double]
        let depthW: Int
        let depthH: Int
        /// The depth as a smooth full-frame image (depth in the red channel), to displace the scene for parallax.
        let depthImage: CIImage
    }

    static func read(_ cg: CGImage) -> Photo {
        let img = CIImage(cgImage: cg)
        let size = img.extent.size
        let saliency = saliencyGrid(cg)
        let (grid, gw, gh) = depthField(saliency: saliency.grid, w: saliency.w, h: saliency.h)
        let face = faceBox(cg)
        var subject = liftSubject(cg, img: img)
        // A face with no subject cut (simulator, or a model miss): the near plane is the person, found by segmentation.
        if subject == nil, let p = VideoFX.personMask(img), share(p) > 0.02, share(p) < 0.75 { subject = p }
        let focus = subjectCentre(subject) ?? face.map { CGPoint(x: $0.midX, y: $0.midY) } ?? nearestPoint(grid, gw, gh) ?? CGPoint(x: 0.5, y: 0.45)
        let background = fillBehind(img, subject: subject, size: size)
        let living = skyBand(saliency: saliency.grid, w: saliency.w, h: saliency.h, cg: cg)
        let depthImage = depthToImage(grid, w: gw, h: gh, size: size)
        return Photo(image: img, size: size, subject: subject, background: background, focus: focus, face: face,
                     living: living, depthGrid: grid, depthW: gw, depthH: gh, depthImage: depthImage)
    }

    // MARK: depth

    /// A depth field (0 far … 1 near) from saliency, with a gentle vertical bias (the ground a touch nearer, the sky
    /// farther) and smoothing so planes don't jump. Pure, so it's tested.
    static func depthField(saliency: [Double], w: Int, h: Int) -> (grid: [Double], w: Int, h: Int) {
        guard w > 1, h > 1, saliency.count == w * h else { return ([0.5], 1, 1) }
        let lo = saliency.min() ?? 0, hi = saliency.max() ?? 1
        let span = max(1e-4, hi - lo)
        var out = [Double](repeating: 0, count: w * h)
        for y in 0..<h {
            // The bottom of the frame reads a little nearer, the top a little farther (−0.12…+0.08).
            let bias = 0.08 - 0.20 * Double(y) / Double(h - 1)
            for x in 0..<w {
                let s = (saliency[y * w + x] - lo) / span
                out[y * w + x] = min(1, max(0, 0.15 + 0.7 * s + bias))
            }
        }
        // One box blur so the planes are smooth.
        return (smooth(out, w: w, h: h), w, h)
    }

    static func smooth(_ g: [Double], w: Int, h: Int) -> [Double] {
        var out = g
        for y in 0..<h { for x in 0..<w {
            var s = 0.0, n = 0.0
            for dy in -1...1 { for dx in -1...1 {
                let yy = y + dy, xx = x + dx
                if yy >= 0, yy < h, xx >= 0, xx < w { s += g[yy * w + xx]; n += 1 }
            } }
            out[y * w + x] = s / n
        } }
        return out
    }

    /// The parallax shift (in parts of the frame) of a plane at `depth` under a camera that has dollied by `cam`
    /// (parts of the frame) with strength `k`: near planes (depth→1) move with the camera and a bit more, far planes
    /// (depth→0) lag behind — so they separate. Pure.
    static func parallaxShift(depth: Double, cam: CGPoint, k: Double) -> CGPoint {
        let d = min(1, max(0, depth))
        // Far plane lags (0.6× the camera), near plane leads (1 + k). The spread between them is the 3-D feel.
        let f = (0.6 + (0.4 + k) * d)
        return CGPoint(x: cam.x * f, y: cam.y * f)
    }

    // MARK: subject

    static func liftSubject(_ cg: CGImage, img: CIImage) -> CIImage? {
        #if targetEnvironment(simulator)
        return nil
        #else
        let handler = VNImageRequestHandler(cgImage: cg)
        let req = VNGenerateForegroundInstanceMaskRequest()
        guard (try? handler.look([req])) != nil, let res = req.results?.first, !res.allInstances.isEmpty,
              let mask = try? res.generateScaledMaskForImage(forInstances: res.allInstances, from: handler) else { return nil }
        let m = CIImage(cvPixelBuffer: mask)
        guard m.extent.width > 1 else { return nil }
        let scaled = m.transformed(by: CGAffineTransform(scaleX: img.extent.width / m.extent.width, y: img.extent.height / m.extent.height))
        let s = share(scaled)
        return (s > 0.02 && s < 0.78) ? scaled : nil
        #endif
    }

    /// The scene with the subject's place filled (its surroundings pulled in and blurred), so the near plane can move
    /// without leaving a hole.
    static func fillBehind(_ img: CIImage, subject: CIImage?, size: CGSize) -> CIImage {
        let rect = CGRect(origin: .zero, size: size)
        guard let subject else { return img }
        // Grow the subject mask a little, blur the picture, and lay the blurred picture only where the subject was.
        let grown = subject.applyingFilter("CIMorphologyMaximum", parameters: [kCIInputRadiusKey: max(2.0, Double(min(size.width, size.height)) * 0.02)])
            .clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.01).cropped(to: rect)
        let blurred = img.clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.03).cropped(to: rect)
        return img.applyingFilter("CIBlendWithMask", parameters: [kCIInputBackgroundImageKey: blurred, kCIInputMaskImageKey: grown]).cropped(to: rect)
    }

    static func share(_ mask: CIImage) -> Double {
        let e = mask.extent
        guard e.width > 1, e.height > 1 else { return 0 }
        let avg = CIFilter(name: "CIAreaAverage", parameters: [kCIInputImageKey: mask, kCIInputExtentKey: CIVector(cgRect: e)])!.outputImage!
        var px = [UInt8](repeating: 0, count: 4)
        CIContext(options: [.workingColorSpace: NSNull()]).render(avg, toBitmap: &px, rowBytes: 4, bounds: CGRect(x: 0, y: 0, width: 1, height: 1), format: .RGBA8, colorSpace: nil)
        return Double(px[0]) / 255
    }

    static func subjectCentre(_ subject: CIImage?) -> CGPoint? {
        guard let subject else { return nil }
        let e = subject.extent
        guard e.width > 1 else { return nil }
        // The centroid: average x and y weighted by the mask (two 1-D area-averages of a ramped mask).
        func moment(_ axis: Bool) -> Double {
            let ramp = CIFilter(name: "CILinearGradient", parameters: [
                "inputPoint0": CIVector(x: 0, y: 0),
                "inputPoint1": CIVector(x: axis ? e.width : 0, y: axis ? 0 : e.height),
                "inputColor0": CIColor(red: 0, green: 0, blue: 0), "inputColor1": CIColor(red: 1, green: 1, blue: 1)])!.outputImage!.cropped(to: e)
            let weighted = subject.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: ramp])
            return avgRed(weighted, e) / max(1e-4, avgRed(subject, e))
        }
        let x = moment(true), y = moment(false)
        // Core Image y is up; return top-left.
        return CGPoint(x: x, y: 1 - y)
    }

    private static func avgRed(_ img: CIImage, _ e: CGRect) -> Double {
        let avg = CIFilter(name: "CIAreaAverage", parameters: [kCIInputImageKey: img, kCIInputExtentKey: CIVector(cgRect: e)])!.outputImage!
        var px = [UInt8](repeating: 0, count: 4)
        CIContext(options: [.workingColorSpace: NSNull()]).render(avg, toBitmap: &px, rowBytes: 4, bounds: CGRect(x: 0, y: 0, width: 1, height: 1), format: .RGBA8, colorSpace: nil)
        return Double(px[0]) / 255
    }

    // MARK: saliency, face, sky

    static func saliencyGrid(_ cg: CGImage) -> (grid: [Double], w: Int, h: Int) {
        let req = VNGenerateAttentionBasedSaliencyImageRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])
        guard let obs = req.results?.first, let pb = obs.pixelBuffer as CVPixelBuffer? else {
            // No saliency: a soft centre bias so the subject-less fallback still has a near middle.
            let w = 16, h = 16
            var g = [Double](repeating: 0, count: w * h)
            for y in 0..<h { for x in 0..<w { let dx = Double(x) / Double(w - 1) - 0.5, dy = Double(y) / Double(h - 1) - 0.5; g[y * w + x] = 1 - min(1, (dx * dx + dy * dy) * 2) } }
            return (g, w, h)
        }
        CVPixelBufferLockBaseAddress(pb, .readOnly); defer { CVPixelBufferUnlockBaseAddress(pb, .readOnly) }
        let w = CVPixelBufferGetWidth(pb), h = CVPixelBufferGetHeight(pb)
        let stride = CVPixelBufferGetBytesPerRow(pb)
        guard let base = CVPixelBufferGetBaseAddress(pb) else { return ([0.5], 1, 1) }
        let f = base.assumingMemoryBound(to: Float.self)
        let perPix = stride / MemoryLayout<Float>.size
        var g = [Double](repeating: 0, count: w * h)
        for y in 0..<h { for x in 0..<w { g[y * w + x] = Double(f[y * perPix + x]) } }
        return (g, w, h)
    }

    static func faceBox(_ cg: CGImage) -> CGRect? {
        let req = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, options: [:]).look([req])
        guard let f = (req.results ?? []).filter({ $0.confidence > 0.4 }).max(by: { $0.boundingBox.width < $1.boundingBox.width }) else { return nil }
        let b = f.boundingBox
        return CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height)
    }

    /// The sky/water band at the top: low saliency and bright or blue, spanning the width.
    static func skyBand(saliency: [Double], w: Int, h: Int, cg: CGImage) -> CGRect? {
        guard w > 1, h > 1 else { return nil }
        // How much of each row is low-saliency (background).
        let top = max(1, h / 2)
        var rows = 0
        for y in 0..<top {
            var low = 0
            for x in 0..<w where saliency[y * w + x] < 0.3 { low += 1 }
            if Double(low) / Double(w) > 0.75 { rows = y + 1 } else if rows > 0 { break }
        }
        guard rows >= 2 else { return nil }
        return CGRect(x: 0, y: 0, width: 1, height: Double(rows) / Double(h))
    }

    /// The depth grid as a smooth full-frame image, depth in red (0 far … 1 near), for parallax displacement.
    static func depthToImage(_ grid: [Double], w: Int, h: Int, size: CGSize) -> CIImage {
        guard w > 0, h > 0, grid.count == w * h else { return CIImage(color: CIColor(red: 0.5, green: 0, blue: 0)).cropped(to: CGRect(origin: .zero, size: size)) }
        var px = [UInt8](repeating: 0, count: w * h * 4)
        for i in 0..<(w * h) { let v = UInt8(min(255, max(0, grid[i] * 255))); px[i * 4] = v; px[i * 4 + 3] = 255 }
        let data = Data(px)
        let small = CIImage(bitmapData: data, bytesPerRow: w * 4, size: CGSize(width: w, height: h), format: .RGBA8, colorSpace: nil)
        // Vision's grid is top-left; Core Image is bottom-left, so flip, then scale up smoothly.
        let flipped = small.transformed(by: CGAffineTransform(scaleX: 1, y: -1).translatedBy(x: 0, y: -CGFloat(h)))
        return flipped.transformed(by: CGAffineTransform(scaleX: size.width / CGFloat(w), y: size.height / CGFloat(h)))
            .clampedToExtent().applyingGaussianBlur(sigma: Double(min(size.width, size.height)) * 0.02).cropped(to: CGRect(origin: .zero, size: size))
    }

    static func nearestPoint(_ grid: [Double], _ w: Int, _ h: Int) -> CGPoint? {
        guard w > 0, h > 0, grid.count == w * h, let i = grid.indices.max(by: { grid[$0] < grid[$1] }) else { return nil }
        return CGPoint(x: (Double(i % w) + 0.5) / Double(w), y: (Double(i / w) + 0.5) / Double(h))
    }

    /// The depth (0…1) at a point (0…1 top-left) of a photo. Pure.
    static func depthAt(_ p: Photo, _ x: Double, _ y: Double) -> Double {
        guard p.depthW > 0, p.depthH > 0 else { return 0.5 }
        let cx = min(p.depthW - 1, max(0, Int(x * Double(p.depthW))))
        let cy = min(p.depthH - 1, max(0, Int(y * Double(p.depthH))))
        return p.depthGrid[cy * p.depthW + cx]
    }
}
