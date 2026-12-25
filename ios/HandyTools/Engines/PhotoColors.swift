import CoreGraphics
import simd

/// The main colours of a photo with how much of it each one is, and the colour right where someone taps.
enum PhotoColors {
    struct Swatch: Identifiable, Equatable { let name: String; let hex: String; let share: Double; var id: String { hex + name } }
    /// Every colour that is at least 2% of the picture, biggest first, each everyday name once.
    static func main(_ cg: CGImage, most: Int = 8) -> [Swatch] {
        let k = 96.0 / Double(max(cg.width, cg.height)), w = max(1, Int(Double(cg.width) * k)), h = max(1, Int(Double(cg.height) * k))
        guard let p = pixels(cg, w, h) else { return [] }
        var by: [String: (n: Int, sum: SIMD3<Float>)] = [:], seen = 0
        for i in stride(from: 0, to: p.count, by: 4) where p[i + 3] > 127 {
            let c = SIMD3<Float>(Float(p[i]), Float(p[i + 1]), Float(p[i + 2])) / 255, n = ColorVision.name(r: c.x, g: c.y, b: c.z).name
            let old = by[n] ?? (0, .zero); by[n] = (old.n + 1, old.sum + c); seen += 1
        }
        guard seen > 0 else { return [] }
        return by.map { n, v in let a = v.sum / Float(v.n); return Swatch(name: n, hex: ColorVision.name(r: a.x, g: a.y, b: a.z).hex, share: Double(v.n) / Double(seen)) }
            .filter { $0.share >= 0.02 }.sorted { $0.share != $1.share ? $0.share > $1.share : $0.name < $1.name }.prefix(most).map { $0 }
    }
    /// A small patch round a point (0…1 from the top left).
    static func at(_ x: Double, _ y: Double, in cg: CGImage) -> SIMD3<Float>? {
        let r = max(2, Double(min(cg.width, cg.height)) * 0.012), box = CGRect(x: x * Double(cg.width) - r, y: y * Double(cg.height) - r, width: 2 * r, height: 2 * r).integral
        guard let c = cg.cropping(to: box), let p = pixels(c, 8, 8) else { return nil }
        var s = SIMD3<Float>.zero, n: Float = 0
        for i in stride(from: 0, to: p.count, by: 4) where p[i + 3] > 127 { s += SIMD3(Float(p[i]), Float(p[i + 1]), Float(p[i + 2])) / 255; n += 1 }
        return n > 0 ? s / n : nil
    }
    private static func pixels(_ cg: CGImage, _ w: Int, _ h: Int) -> [UInt8]? {
        var p = [UInt8](repeating: 0, count: w * h * 4)
        let ok = p.withUnsafeMutableBytes { b -> Bool in
            guard let s = CGColorSpace(name: CGColorSpace.sRGB), let c = CGContext(data: b.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: s, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            c.interpolationQuality = .medium; c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h)); return true
        }
        return ok ? p : nil
    }
}
