import Foundation
import Compression

/// PNG made smaller while staying PNG (26 Dec, Manan: no file type silently left out). The same steps as Android's
/// PngQuant.kt: a palette of at most 256 colours by median cut (red, green, blue and transparency), Floyd–Steinberg
/// dithering, then an indexed PNG at the strongest deflate, trying row filters none and sub and keeping the smaller.
/// The caller checks it still looks the same (the same-picture bar) before offering it. Pure, so it's unit-tested.
enum PngQuant {
    /// RGBA pixels (4 bytes each, straight alpha), row by row.
    static func medianCut(_ rgba: [UInt8], count: Int, colours: Int = 256) -> [UInt32] {
        var hist: [Int: (n: Int, a: Int, r: Int, g: Int, b: Int)] = [:]
        let step = max(1, count / 400_000)
        var i = 0
        while i < count {
            let o = i * 4, r = Int(rgba[o]), g = Int(rgba[o + 1]), b = Int(rgba[o + 2]), a = Int(rgba[o + 3])
            let k = ((a >> 5) << 15) | ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)
            var e = hist[k] ?? (0, 0, 0, 0, 0); e.n += 1; e.a += a; e.r += r; e.g += g; e.b += b; hist[k] = e
            i += step
        }
        let all: [[Int]] = hist.values.map { [$0.a / $0.n, $0.r / $0.n, $0.g / $0.n, $0.b / $0.n, $0.n] }
        if all.count <= colours { return all.map(pack) }
        var boxes: [[[Int]]] = [all]
        while boxes.count < colours {
            var best = -1, bestScore = -1, bestCh = 0
            for (n, box) in boxes.enumerated() where box.count >= 2 {
                for ch in 0..<4 {
                    var lo = 255, hi = 0, cnt = 0
                    for p in box { lo = min(lo, p[ch]); hi = max(hi, p[ch]); cnt += p[4] }
                    let score = (hi - lo) * (ch == 0 ? 2 : 1) * cnt
                    if score > bestScore { bestScore = score; best = n; bestCh = ch }
                }
            }
            guard best >= 0, bestScore > 0 else { break }
            let box = boxes.remove(at: best).sorted { $0[bestCh] < $1[bestCh] }
            let total = box.reduce(0) { $0 + $1[4] }
            var acc = 0, cut = 1
            for (n, p) in box.enumerated() { acc += p[4]; if acc * 2 >= total { cut = min(max(1, n + 1), box.count - 1); break } }
            boxes.append(Array(box[..<cut])); boxes.append(Array(box[cut...]))
        }
        return boxes.map { box in
            var n = 0, a = 0, r = 0, g = 0, b = 0
            for p in box { n += p[4]; a += p[0] * p[4]; r += p[1] * p[4]; g += p[2] * p[4]; b += p[3] * p[4] }
            return pack([a / n, r / n, g / n, b / n])
        }
    }
    /// ARGB in a UInt32.
    private static func pack(_ p: [Int]) -> UInt32 {
        func c(_ v: Int) -> UInt32 { UInt32(min(255, max(0, v))) }
        return (c(p[0]) << 24) | (c(p[1]) << 16) | (c(p[2]) << 8) | c(p[3])
    }

    static func map(_ rgba: [UInt8], w: Int, h: Int, palette pal: [UInt32], dither: Bool = true) -> [UInt8] {
        var out = [UInt8](repeating: 0, count: w * h)
        var cache: [UInt32: Int] = [:]
        let pc = pal.map { [Int($0 >> 24), Int($0 >> 16 & 0xFF), Int($0 >> 8 & 0xFF), Int($0 & 0xFF)] }
        func nearest(_ v: [Int]) -> Int {
            let key = UInt32(v[0]) << 24 | UInt32(v[1]) << 16 | UInt32(v[2]) << 8 | UInt32(v[3])
            if let c = cache[key] { return c }
            var best = 0, bd = Int.max
            for (n, c) in pc.enumerated() {
                let da = c[0] - v[0], dr = c[1] - v[1], dg = c[2] - v[2], db = c[3] - v[3]
                let d = 2 * da * da + dr * dr + dg * dg + db * db
                if d < bd { bd = d; best = n; if d == 0 { break } }
            }
            if cache.count < 200_000 { cache[key] = best }
            return best
        }
        var cur = [[Float]](repeating: [Float](repeating: 0, count: w + 2), count: 4), next = cur
        for y in 0..<h {
            for x in 0..<w {
                let o = (y * w + x) * 4
                let ch = [Int(rgba[o + 3]), Int(rgba[o]), Int(rgba[o + 1]), Int(rgba[o + 2])]   // a, r, g, b
                let v = (0..<4).map { k in min(255, max(0, Int(Float(ch[k]) + (dither ? cur[k][x + 1] : 0)))) }
                let n = nearest(v)
                out[y * w + x] = UInt8(n)
                if dither {
                    for k in 0..<4 {
                        let e = Float(v[k] - pc[n][k])
                        cur[k][x + 2] += e * 7 / 16; next[k][x] += e * 3 / 16; next[k][x + 1] += e * 5 / 16; next[k][x + 2] += e / 16
                    }
                }
            }
            swap(&cur, &next); for k in 0..<4 { for i in next[k].indices { next[k][i] = 0 } }
        }
        return out
    }

    /// The colours the palette PNG shows, as RGBA, for the same-picture check.
    static func decode(_ idx: [UInt8], palette pal: [UInt32]) -> [UInt8] {
        var o = [UInt8](repeating: 0, count: idx.count * 4)
        for (i, n) in idx.enumerated() { let c = pal[Int(n)]; o[i * 4] = UInt8(c >> 16 & 0xFF); o[i * 4 + 1] = UInt8(c >> 8 & 0xFF); o[i * 4 + 2] = UInt8(c & 0xFF); o[i * 4 + 3] = UInt8(c >> 24) }
        return o
    }

    /// Same-picture check over all four channels, in dB.
    static func psnr(_ a: [UInt8], _ b: [UInt8]) -> Double {
        let n = min(a.count, b.count); guard n > 0 else { return 0 }
        var s = 0.0
        for i in 0..<n { let d = Double(Int(a[i]) - Int(b[i])); s += d * d }
        let mse = s / Double(n)
        return mse == 0 ? 99 : 10 * log10(255 * 255 / mse)
    }

    static func write(_ idx: [UInt8], w: Int, h: Int, palette pal: [UInt32]) -> Data? {
        var o = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
        let depth = pal.count <= 2 ? 1 : pal.count <= 4 ? 2 : pal.count <= 16 ? 4 : 8
        chunk(&o, "IHDR", be(w) + be(h) + Data([UInt8(depth), 3, 0, 0, 0]))
        var plte = Data(); for c in pal { plte += Data([UInt8(c >> 16 & 0xFF), UInt8(c >> 8 & 0xFF), UInt8(c & 0xFF)]) }
        chunk(&o, "PLTE", plte)
        if let last = pal.lastIndex(where: { $0 >> 24 != 255 }) { chunk(&o, "tRNS", Data(pal[...last].map { UInt8($0 >> 24) })) }
        let rowBytes = (w * depth + 7) / 8
        func rows(_ filter: UInt8) -> Data {
            var raw = [UInt8](repeating: 0, count: (rowBytes + 1) * h)
            var line = [UInt8](repeating: 0, count: rowBytes)
            for y in 0..<h {
                for i in line.indices { line[i] = 0 }
                for x in 0..<w {
                    let bit = x * depth, shift = 8 - depth - bit % 8
                    line[bit / 8] |= idx[y * w + x] << UInt8(shift)
                }
                let base = y * (rowBytes + 1); raw[base] = filter
                for i in 0..<rowBytes { raw[base + 1 + i] = filter == 1 && i > 0 ? line[i] &- line[i - 1] : line[i] }
            }
            return Data(raw)
        }
        guard let best = [rows(0), rows(1)].compactMap(zlib).min(by: { $0.count < $1.count }) else { return nil }
        chunk(&o, "IDAT", best)
        chunk(&o, "IEND", Data())
        return o
    }

    /// One call: palette PNG bytes for RGBA pixels, plus how alike it looks, in dB.
    static func encode(_ rgba: [UInt8], w: Int, h: Int) -> (png: Data, db: Double)? {
        guard w > 0, h > 0, rgba.count >= w * h * 4 else { return nil }
        let pal = medianCut(rgba, count: w * h)
        let idx = map(rgba, w: w, h: h, palette: pal)
        guard let png = write(idx, w: w, h: h, palette: pal) else { return nil }
        return (png, psnr(rgba, decode(idx, palette: pal)))
    }

    // MARK: Bytes

    private static func be(_ v: Int) -> Data { Data([UInt8(v >> 24 & 0xFF), UInt8(v >> 16 & 0xFF), UInt8(v >> 8 & 0xFF), UInt8(v & 0xFF)]) }
    private static func chunk(_ o: inout Data, _ type: String, _ d: Data) {
        let t = Data(type.utf8); o += be(d.count); o += t; o += d; o += be(Int(crc32(t + d)))
    }
    private static let crcTable: [UInt32] = (0..<256).map { n -> UInt32 in var c = UInt32(n); for _ in 0..<8 { c = c & 1 != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }; return c }
    static func crc32(_ d: Data) -> UInt32 { var c: UInt32 = 0xFFFFFFFF; for b in d { c = crcTable[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }; return c ^ 0xFFFFFFFF }
    static func adler32(_ d: Data) -> UInt32 { var a: UInt32 = 1, b: UInt32 = 0; for x in d { a = (a + UInt32(x)) % 65521; b = (b + a) % 65521 }; return b << 16 | a }
    /// zlib stream: Apple's raw deflate with the zlib header and Adler-32 around it.
    static func zlib(_ d: Data) -> Data? {
        let cap = d.count + d.count / 10 + 1024
        var out = [UInt8](repeating: 0, count: cap)
        let n = d.withUnsafeBytes { src -> Int in guard let sp = src.bindMemory(to: UInt8.self).baseAddress else { return 0 }; return compression_encode_buffer(&out, cap, sp, d.count, nil, COMPRESSION_ZLIB) }
        guard n > 0 else { return nil }
        var z = Data([0x78, 0xDA]); z += Data(out[..<n]); z += be(Int(adler32(d))); return z
    }
}
