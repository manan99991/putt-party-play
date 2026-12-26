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

    /// Every pixel to its palette colour, with Floyd–Steinberg dithering. 26 Dec (owner: under a second on a 12 MP picture):
    /// raw buffers, whole-number error rows, and a 2^18-entry lookup from a pixel's 5-5-5-3 bit colour to its nearest
    /// palette entry, filled the first time each colour is met, so the nearest search runs once per colour, not per pixel.
    static func map(_ rgba: [UInt8], w: Int, h: Int, palette pal: [UInt32], dither: Bool = true) -> [UInt8] {
        var out = [UInt8](repeating: 0, count: w * h)
        let pa = pal.map { Int32($0 >> 24) }, pr = pal.map { Int32($0 >> 16 & 0xFF) }, pg = pal.map { Int32($0 >> 8 & 0xFF) }, pb = pal.map { Int32($0 & 0xFF) }
        var lut = [Int16](repeating: -1, count: 1 << 18)
        let stride = w + 2
        var e0 = [Int32](repeating: 0, count: stride * 4), e1 = [Int32](repeating: 0, count: stride * 4)   // errors x16, a r g b interleaved
        rgba.withUnsafeBufferPointer { src in out.withUnsafeMutableBufferPointer { dst in lut.withUnsafeMutableBufferPointer { lt in
            pa.withUnsafeBufferPointer { PA in pr.withUnsafeBufferPointer { PR in pg.withUnsafeBufferPointer { PG in pb.withUnsafeBufferPointer { PB in
            let n = PA.count
            var cur = e0, nxt = e1
            for y in 0..<h {
                cur.withUnsafeMutableBufferPointer { C in nxt.withUnsafeMutableBufferPointer { N in
                for x in 0..<w {
                    let o = (y * w + x) * 4, e = (x + 1) * 4
                    var v = (Int32(src[o + 3]), Int32(src[o]), Int32(src[o + 1]), Int32(src[o + 2]))
                    if dither {
                        v.0 = min(255, max(0, v.0 + C[e] >> 4)); v.1 = min(255, max(0, v.1 + C[e + 1] >> 4))
                        v.2 = min(255, max(0, v.2 + C[e + 2] >> 4)); v.3 = min(255, max(0, v.3 + C[e + 3] >> 4))
                    }
                    let key = Int(v.0 >> 5) << 15 | Int(v.1 >> 3) << 10 | Int(v.2 >> 3) << 5 | Int(v.3 >> 3)
                    var best = Int(lt[key])
                    if best < 0 {
                        var bd = Int32.max; best = 0
                        // The bucket's middle colour stands for the bucket.
                        let ca = Int32(key >> 15) << 5 | 16, cr = Int32(key >> 10 & 31) << 3 | 4, cg = Int32(key >> 5 & 31) << 3 | 4, cb = Int32(key & 31) << 3 | 4
                        for i in 0..<n {
                            let da = PA[i] - ca, dr = PR[i] - cr, dg = PG[i] - cg, db = PB[i] - cb
                            let d = 2 * da * da + dr * dr + dg * dg + db * db
                            if d < bd { bd = d; best = i }
                        }
                        lt[key] = Int16(best)
                    }
                    dst[y * w + x] = UInt8(best)
                    if dither {
                        let q = (v.0 - PA[best], v.1 - PR[best], v.2 - PG[best], v.3 - PB[best])
                        C[e + 4] += q.0 * 7; N[e - 4] += q.0 * 3; N[e] += q.0 * 5; N[e + 4] += q.0
                        C[e + 5] += q.1 * 7; N[e - 3] += q.1 * 3; N[e + 1] += q.1 * 5; N[e + 5] += q.1
                        C[e + 6] += q.2 * 7; N[e - 2] += q.2 * 3; N[e + 2] += q.2 * 5; N[e + 6] += q.2
                        C[e + 7] += q.3 * 7; N[e - 1] += q.3 * 3; N[e + 3] += q.3 * 5; N[e + 7] += q.3
                    }
                }
                } }
                swap(&cur, &nxt)
                for i in 0..<nxt.count { nxt[i] = 0 }
            }
            e0 = cur; e1 = nxt
            } } } }
        } } }
        return out
    }

    /// Palette from a smaller copy (the palette doesn't need every pixel), then every pixel mapped.
    static func sample(_ rgba: [UInt8], w: Int, h: Int, longest: Int = 800) -> [UInt8] {
        let k = max(1, max(w, h) / longest)
        guard k > 1 else { return rgba }
        var s = [UInt8](); s.reserveCapacity((w / k + 1) * (h / k + 1) * 4)
        var y = 0
        while y < h { var x = 0; while x < w { let o = (y * w + x) * 4; s.append(contentsOf: rgba[o..<o + 4]); x += k }; y += k }
        return s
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
        let small = sample(rgba, w: w, h: h)
        let pal = medianCut(small, count: small.count / 4)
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
