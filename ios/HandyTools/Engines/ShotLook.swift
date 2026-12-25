import Foundation

/// The sums behind Cleaner's "Similar shots" and "Blurry": how sharp a photo is, and whether two photos taken within a minute show the
/// same thing. Plain numbers in, so it's tested on any machine. Limits measured on 48 real pictures (24 Dec): none of them sharp came out
/// blurry, 47 of 48 were found once blurred; a moved camera or a small zoom stays "similar".
enum ShotLook {
    static let side = 48, long = 512, blurryUnder = 0.35, similarOver = 0.88, minute = 60.0

    /// 0 (no edge anywhere) to 4. The sharpest of 8 x 8 tiles counts, so a portrait with a soft background is sharp. nil: nothing in it to
    /// judge by (a wall, a dark room), which is never called blurry.
    static func sharpness(_ g: [UInt8], w: Int, h: Int) -> Double? {
        guard w >= 24, h >= 24, g.count == w * h else { return nil }
        let t = 8, iw = w - 2, ih = h - 2
        var best: Double?
        for ty in 0..<t { for tx in 0..<t {
            let x0 = tx * iw / t, x1 = (tx + 1) * iw / t, y0 = ty * ih / t, y1 = (ty + 1) * ih / t
            var lo = 255, hi = 0, bins = [Int](repeating: 0, count: 1021), n = 0
            for y in y0..<(y1 + 2) { for x in x0..<(x1 + 2) { let v = Int(g[y * w + x]); lo = min(lo, v); hi = max(hi, v) } }
            guard hi - lo >= 24 else { continue }
            for y in (y0 + 1)..<(y1 + 1) { for x in (x0 + 1)..<(x1 + 1) {
                let i = y * w + x
                bins[abs(4 * Int(g[i]) - Int(g[i - 1]) - Int(g[i + 1]) - Int(g[i - w]) - Int(g[i + w]))] += 1; n += 1
            } }
            var left = max(1, n / 100), k = 1020
            while k > 0 { left -= bins[k]; if left <= 0 { break }; k -= 1 }
            best = max(best ?? 0, Double(k) / Double(hi - lo))
        } }
        return best
    }
    static func isBlurry(_ sharpness: Double?) -> Bool { sharpness.map { $0 < blurryUnder } ?? false }

    /// The 48 x 48 picture compared, each square the average of the pixels under it (as the limits were measured). Drawing a photo
    /// straight down to 48 x 48 skips pixels: a small move of the camera then scored 0.82 instead of 0.9 (24 Dec, on the Mac).
    static func small(_ g: [UInt8], w: Int, h: Int) -> [UInt8] {
        guard w > 0, h > 0, g.count == w * h else { return [] }
        return (0..<(side * side)).map { i in
            let y0 = (i / side) * h / side, y1 = max(y0 + 1, (i / side + 1) * h / side), x0 = (i % side) * w / side, x1 = max(x0 + 1, (i % side + 1) * w / side)
            var t = 0; for y in y0..<y1 { for x in x0..<x1 { t += Int(g[y * w + x]) } }
            return UInt8(t / ((y1 - y0) * (x1 - x0)))
        }
    }
    /// How much of a picture its lines of text cover (each line's share of the picture, 0…1), counted at most once over.
    /// A page found in a photo counts as paper when it's a real part of the picture but not the whole frame, and has words on it.
    static func isPage(area: Double, lines: Int) -> Bool { area > 0.15 && area < 0.95 && lines >= 2 }
    static func textShare(_ boxes: [Double]) -> Double { min(1, boxes.reduce(0, +)) }

    /// How alike two small grey pictures (48 x 48) are, up to 1, at the best small move and zoom of the camera.
    static func alike(_ a: [UInt8], _ b: [UInt8]) -> Double {
        guard a.count == side * side, b.count == a.count else { return 0 }
        let fa = a.map(Float.init), fb = b.map(Float.init)
        // Full size, 5% and 10% closer either way: with only 10%, a 5% zoom fell between and a second shot from the same spot scored 0.79 (25 Dec).
        return Double(([match(fa, fb)] + [0.95, 0.9].flatMap { z in [match(closer(fa, z), fb), match(fa, closer(fb, z))] }).max() ?? 0)
    }
    /// The middle part (`z` of the width), back at full size.
    private static func closer(_ a: [Float], _ z: Float) -> [Float] {
        let n = side, k = Float(n) * z, o = (Float(n) - k) / 2
        return (0..<(n * n)).map { i in
            let y = o + (Float(i / n) + 0.5) * k / Float(n) - 0.5, x = o + (Float(i % n) + 0.5) * k / Float(n) - 0.5
            let y0 = min(n - 2, max(0, Int(y))), x0 = min(n - 2, max(0, Int(x))), fy = y - Float(y0), fx = x - Float(x0)
            return (a[y0 * n + x0] * (1 - fx) + a[y0 * n + x0 + 1] * fx) * (1 - fy) + (a[(y0 + 1) * n + x0] * (1 - fx) + a[(y0 + 1) * n + x0 + 1] * fx) * fy
        }
    }
    private static func match(_ a: [Float], _ b: [Float]) -> Float {
        let n = side; var best: Float = -1
        a.withUnsafeBufferPointer { a in b.withUnsafeBufferPointer { b in
            for dy in -6...6 { for dx in -6...6 {
                var sa: Float = 0, sb: Float = 0, aa: Float = 0, bb: Float = 0, ab: Float = 0, c: Float = 0
                for y in max(0, dy)..<(n + min(0, dy)) { for x in max(0, dx)..<(n + min(0, dx)) {
                    let p = a[y * n + x], q = b[(y - dy) * n + x - dx]
                    sa += p; sb += q; aa += p * p; bb += q * q; ab += p * q; c += 1
                } }
                let va = aa - sa * sa / c, vb = bb - sb * sb / c
                if va > c, vb > c { best = max(best, (ab - sa * sb / c) / (va * vb).squareRoot()) }
            } }
        } }
        return best
    }

    struct Shot: Equatable { var id: String; var time: Double; var small: [UInt8]; var wide: Double; var sharp: Double?; var favourite = false; var faces = 0.0 }
    /// Photos of the same thing, one after another: each within a minute of the one before, the same shape, and alike to the FIRST of the
    /// set, so a slow turn of the camera never becomes one long set. Newest set first; `apart`: pairs known to be exact copies aren't a set.
    static func sets(_ shots: [Shot], copies: Set<String> = []) -> [[Shot]] {
        var out: [[Shot]] = [], now: [Shot] = []
        func close() { if now.filter({ !copies.contains($0.id) }).count > 1 { out.append(now.filter { !copies.contains($0.id) }) }; now = [] }
        for s in shots.sorted(by: { $0.time < $1.time }) {
            if let first = now.first, let last = now.last, s.time - last.time <= minute, abs(s.wide - first.wide) < 0.02, alike(first.small, s.small) >= similarOver { now.append(s); continue }
            close(); now = [s]
        }
        close(); return out.reversed()
    }
    /// The one Tenzy would keep, and why. Only a mark: nothing is ticked.
    static func best(_ set: [Shot]) -> (id: String, why: String) {
        if let f = set.first(where: \.favourite) { return (f.id, "your favourite") }
        let sharpest = set.compactMap(\.sharp).max() ?? 1
        func score(_ s: Shot) -> Double { (s.sharp ?? 0) / max(0.01, sharpest) + 1.5 * s.faces }
        let b = set.max { score($0) < score($1) }!
        return (b.id, b.faces > 0 ? "the best faces" : "the sharpest")
    }
}
