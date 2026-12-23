import UIKit
import CoreGraphics
import Accelerate

/// Stitches a sequence of overlapping screenshots into one tall image. Works for content from ANY
/// app because the user takes the screenshots normally; we only align them — no OS lets a third-
/// party app auto-scroll other apps, and that's by design. The trick is (1) detect the fixed chrome
/// (status bar/header at top, nav bar/keyboard at bottom) so it appears once, and (2) find the
/// vertical overlap between each consecutive pair by sliding a grayscale strip and minimising error.
enum Stitcher {

    /// A long screenshot and what's known about its joins. `n` in the lists is the join between shot n and shot n + 1.
    struct Joined {
        var image: UIImage
        var seams: [CGFloat] = []           // where each join is, in pixels from the top
        var loose: [Int] = []               // the two shots share nothing: a part is probably missing
        var doubt: [Int] = []               // they fit in more than one place ("Message 3", "Message 5"): shown, and the person says which
        var shifts: [Int: Int] = [:]        // how far apart the two shots are, in pixels
        var others: [Int: [Int]] = [:]      // the other places a doubtful one fits
        var order: [Int] = []               // the shots as they were joined
    }

    struct Gray { let rows: Int; let width: Int; let px: [UInt8] }

    /// Result image (scale 1, pixel dimensions) or nil if nothing usable.
    static func stitch(_ images: [UIImage]) -> UIImage? { stitchWithSeams(images)?.image }

    /// The stitched image plus where each join is (pixels from the top), so the joins can be shown and checked.
    /// `loose`: the joins (1 = between shots 1 and 2) where the two shots share nothing, so a part of the page is probably
    /// missing there. `keepOrder`: the person put them in this order; it isn't worked out again over their choice.
    /// 23 Dec: shots are opened one at a time, so 30 fit where 12 did.
    /// `placed`: joins the person put right by hand, and those that were sure already: they're taken as they are.
    static func stitchWithSeams(_ images: [UIImage], keepOrder: Bool = false, placed: [Int: Int] = [:]) -> Joined? {
        guard !images.isEmpty else { return nil }
        if images.count == 1 { return Joined(image: images[0].normalizedUp(), order: [0]) }

        // Normalise all to the narrowest pixel width so columns line up.
        let targetW = images.map { $0.size.width * $0.scale }.min() ?? 0
        guard targetW > 10 else { return nil }
        var srcs = images
        var small: [Gray] = []
        for img in images { if Task.isCancelled { return nil }; small.append(autoreleasepool { grayscale(normalize(img, pixelWidth: targetW), width: 160) }) }
        guard small.allSatisfy({ $0.rows > 20 }) else { return nil }

        // The screenshots may have been picked in any order — infer the real top-to-bottom sequence
        // (each image's bottom content flows into the next image's top) before stitching.
        var tall = [Gray?](repeating: nil, count: images.count)
        func full(_ i: Int) -> Gray { if let t = tall[i] { return t }; let t = autoreleasepool { fullHeight(srcs[i], width: targetW) }; tall[i] = t; return t }
        let looks = small.map(Look.init)
        var fits: [[Join?]]?, made = Joined(image: UIImage(), order: Array(images.indices))
        if !keepOrder {
            let all = joins(looks, full)
            if Task.isCancelled { return nil }
            let order = sequence(all)
            made.order = order; srcs = order.map { images[$0] }; small = order.map { small[$0] }
            fits = order.map { i in order.map { j in all[i][j] } }
        }

        // Where each shot starts and stops, in its own pixels. Two shots are joined inside the part they both show, so whatever differs near
        // the edges (a message being typed, a button that comes and goes, "Today" over the chat) is left out of the join.
        let heights = srcs.map { ($0.size.height * targetW / max(1, $0.size.width)).rounded() }
        var from = [CGFloat](repeating: 0, count: srcs.count), to = heights, loose: [Int] = []
        for i in 1..<srcs.count {
            if Task.isCancelled { return nil }
            let k = heights[i - 1] / CGFloat(small[i - 1].rows)
            var j: Join?
            if let s = placed[i] { j = byHand(small[i - 1], small[i], shift: s, k: k) }
            else if let fits { j = fits[i - 1][i] } else { j = join(looks[i - 1], looks[i], { full(i - 1) }, { full(i) }) }
            if let j, let cut = seam(small[i - 1], j, after: Int((from[i - 1] / k).rounded(.up))) {
                to[i - 1] = (CGFloat(cut) * k).rounded(); from[i] = max(0, to[i - 1] - CGFloat(j.shift))
                made.shifts[i] = j.shift; if j.unsure { made.doubt.append(i); made.others[i] = j.others }
                print("DIAG| join \(i): \(j.shift) px apart, rows \(j.rows), off by \(j.err), also \(j.others)")
            } else {
                if placed[i] == nil { loose.append(i) }
                let header = min(commonTop(small[i - 1], small[i]), small[i].rows / 4), footer = min(commonBottom(small[i - 1], small[i]), small[i - 1].rows / 4)
                to[i - 1] = max(from[i - 1], heights[i - 1] - CGFloat(footer) * k); from[i] = CGFloat(header) * heights[i] / CGFloat(small[i].rows)
                made.shifts[i] = placed[i] ?? Int(to[i - 1] - from[i])
            }
        }

        // Compose at full resolution.
        var pieces: [(UIImage, CGRect)] = []
        var totalH: CGFloat = 0
        for (i, img) in srcs.enumerated() {
            let h = max(0, to[i] - from[i])
            guard h > 0 else { continue }
            pieces.append((img, CGRect(x: 0, y: from[i], width: targetW, height: h)))
            totalH += h
        }
        guard totalH > 0, !Task.isCancelled, let out = compose(pieces: pieces, width: targetW, height: totalH) else { return nil }
        let k = CGFloat(out.cgImage?.height ?? 0) / totalH      // a very long page is drawn smaller: the marks move with it
        var seams: [CGFloat] = [], y: CGFloat = 0
        for p in pieces.dropLast() { y += p.1.height; seams.append(y * k) }
        made.image = out; made.seams = seams; made.loose = loose
        return made
    }

    // MARK: compose

    /// Paint the computed pieces into one tall image. A long stitch can be 10–30k px tall, and
    /// UIGraphicsImageRenderer (GPU-backed) silently returns a BLANK image past ~10k px on many
    /// devices — the "one long white image" bug. We composite into a CPU CGBitmapContext instead,
    /// which is limited only by memory (up to 32,767 px/side), on an opaque white background so any
    /// gap is white rather than transparent. Longer than that, the whole page is drawn smaller: at 32,000 px tall, not the
    /// 16,000 it used to be, so 20 screens are still readable.
    static func compose(pieces: [(UIImage, CGRect)], width: CGFloat, height: CGFloat) -> UIImage? {
        guard width > 0, height > 0, !pieces.isEmpty else { return nil }
        let maxSide: CGFloat = 32_000, budget: CGFloat = 40_000_000
        for k in [min(1, maxSide / height, maxSide / width, (budget / (width * height)).squareRoot()), min(1, 16_000 / height, (24_000_000 / (width * height)).squareRoot())] {
            let w = Int((width * k).rounded()), h = Int((height * k).rounded())
            guard w > 0, h > 0,
                  let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { continue }
            ctx.interpolationQuality = .high
            ctx.setFillColor(red: 1, green: 1, blue: 1, alpha: 1)
            ctx.fill(CGRect(x: 0, y: 0, width: CGFloat(w), height: CGFloat(h)))
            // CGContext counts y from the bottom and draws each image upright in that space. Flipping the whole
            // context (as this did until 25 Nov) put every piece upside down — Manan's long screenshot read upside
            // down. Keep the context as it is and place each piece measured from the top instead.
            var y: CGFloat = 0
            for (img, src) in pieces {
                if Task.isCancelled { return nil }
                autoreleasepool {
                    let whole = Int(img.size.width * img.scale) == Int(width) && img.imageOrientation == .up ? img : normalize(img, pixelWidth: width)
                    if let cg = whole.cgImage?.cropping(to: src) {
                        ctx.draw(cg, in: CGRect(x: 0, y: CGFloat(h) - (y + src.height) * k, width: CGFloat(w), height: src.height * k))
                    }
                }
                y += src.height
            }
            if let cg = ctx.makeImage() { return UIImage(cgImage: cg) }
        }
        return nil
    }

    // MARK: helpers

    /// Re-render to scale 1 at the given pixel width, preserving aspect.
    static func normalize(_ img: UIImage, pixelWidth w: CGFloat) -> UIImage {
        let pw = img.size.width * img.scale, ph = img.size.height * img.scale
        let h = (ph * (w / pw)).rounded()
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: fmt).image { _ in
            img.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
        }
    }

    /// Downsample to `width` px grayscale for fast comparison.
    static func grayscale(_ img: UIImage, width: Int) -> Gray {
        guard let cg = img.cgImage else { return Gray(rows: 0, width: 0, px: []) }
        return grayscale(cg, width: width, rows: max(1, Int((CGFloat(cg.height) * CGFloat(width) / CGFloat(cg.width)).rounded())))
    }
    private static func grayscale(_ cg: CGImage, width: Int, rows: Int) -> Gray {
        var buf = [UInt8](repeating: 0, count: rows * width)
        buf.withUnsafeMutableBytes { raw in
            guard let ctx = CGContext(data: raw.baseAddress, width: width, height: rows, bitsPerComponent: 8, bytesPerRow: width,
                                      space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return }
            ctx.interpolationQuality = .medium
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: rows))
        }
        return Gray(rows: rows, width: width, px: buf)
    }

    @inline(__always) static func rowDiff(_ a: Gray, _ ra: Int, _ b: Gray, _ rb: Int) -> Int {
        let w = min(a.width, b.width)
        var s = 0
        let oa = ra * a.width, ob = rb * b.width
        for x in 0..<w { s += abs(Int(a.px[oa + x]) - Int(b.px[ob + x])) }
        return s / max(1, w)
    }

    /// Rows from the top that are (nearly) identical in both — the status bar / header.
    static func commonTop(_ a: Gray, _ b: Gray) -> Int {
        var n = 0
        while n < min(a.rows, b.rows), rowDiff(a, n, b, n) < 8 { n += 1 }
        // A phone screenshot's status bar (the clock, battery) changes between shots, so "identical rows" stopped at
        // the clock and the app's own header under it (the email's subject bar) was stitched into the middle of the
        // page (25 Nov). On phone screenshots, step over the status bar and keep looking for the shared header.
        let band = statusBand(a)
        guard band > 0, a.rows == b.rows, n < band else { return n }
        var m = band
        while m < min(a.rows, b.rows), rowDiff(a, m, b, m) < 8 { m += 1 }
        return m
    }

    /// The status-bar rows of a full-screen phone screenshot (tall, about 9:19.5), or 0 for anything else.
    static func statusBand(_ g: Gray) -> Int {
        let ratio = Double(g.rows) / Double(max(1, g.width))
        return (1.9...2.3).contains(ratio) ? Int((Double(g.rows) * 0.065).rounded(.up)) : 0
    }

    /// Rows from the bottom that are (nearly) identical — the nav bar / keyboard.
    static func commonBottom(_ a: Gray, _ b: Gray) -> Int {
        var n = 0
        while n < min(a.rows, b.rows), rowDiff(a, a.rows - 1 - n, b, b.rows - 1 - n) < 8 { n += 1 }
        return n
    }

    // MARK: the part two shots share

    /// 23 Dec, from the Android check: two overlapping chat screenshots "shared nothing" and the messages came twice. The old measure needed
    /// the bottom of one shot to be the top of the next, right up to bars that were the same in both; a message being typed, or two lines of
    /// overlap, was enough to miss it. Now the shared part is looked for at every distance, by the strokes of the letters rather than the
    /// colour of the bubbles, and it may stop short of the bars. Measured on 220 made-up pairs (chats and articles, light, dark and faint,
    /// 30% to 80% scrolled, with and without things over the chat): all found at the right pixel, and no two different pages taken for one.
    struct Join { var shift: Int; var rows: Range<Int>; var err: Float; var others: [Int] = []; var unsure = false }        // shift in pixels: row r of the upper shot is row r - shift of the lower one

    /// A shot made ready for comparing: each row softened with its neighbours (a scroll seldom ends on a whole row), its strokes, and both
    /// again in a quarter of the columns for a first look.
    struct Look {
        static let cols = 160, few = 40
        let rows: Int; var tone: [Float], edge: [Float], tone4: [Float], edge4: [Float], print: [Float]
        init(_ g: Gray) {
            let w = min(Self.cols, g.width), C = Self.cols, F = Self.few; rows = g.rows
            tone = [Float](repeating: 0, count: rows * C); edge = tone; tone4 = [Float](repeating: 0, count: rows * F); edge4 = tone4; print = [Float](repeating: 0, count: rows)
            guard w == C, rows > 2 else { return }
            var raw = [Float](repeating: 0, count: rows * C); vDSP_vfltu8(g.px, 1, &raw, 1, vDSP_Length(rows * C))
            raw.withUnsafeBufferPointer { p in tone.withUnsafeMutableBufferPointer { t in edge.withUnsafeMutableBufferPointer { e in
                tone4.withUnsafeMutableBufferPointer { t4 in edge4.withUnsafeMutableBufferPointer { e4 in
                    for r in 0..<rows {
                        let up = max(0, r - 1) * C, at = r * C, down = min(rows - 1, r + 1) * C; var sum: Float = 0
                        for x in 0..<C { t[at + x] = (p[up + x] + 2 * p[at + x] + p[down + x]) / 4 }
                        for x in 0..<(C - 1) { let d = abs(t[at + x + 1] - t[at + x]); e[at + x] = d; sum += d }
                        print[r] = sum / Float(C)
                        for x in 0..<F { let o = at + x * 4; t4[r * F + x] = (t[o] + t[o + 1] + t[o + 2] + t[o + 3]) / 4; e4[r * F + x] = (e[o] + e[o + 1] + e[o + 2] + e[o + 3]) / 4 }
                    }
                } }
            } } }
            // Nothing printed anywhere, only bands of colour: then the colour is what there is to go by.
            if print.filter({ $0 > 0.6 }).count < 20 {
                var counts = [Int](repeating: 0, count: 256); for v in g.px { counts[Int(v)] += 1 }
                let paper = Float(counts.indices.max { counts[$0] < counts[$1] } ?? 255)
                for r in 0..<rows { var sum: Float = 0; for x in 0..<C { sum += abs(tone[r * C + x] - paper) }; print[r] = min(12, sum / Float(C) / 3) }
            }
        }
    }

    /// Mean difference of each of `n` rows, a's from `shift` down against b's from the top.
    private static func rowDiffs(_ a: [Float], _ b: [Float], cols: Int, shift: Int, n: Int) -> [Float] {
        var d = [Float](repeating: 0, count: n * cols), out = [Float](repeating: 0, count: n)
        a.withUnsafeBufferPointer { pa in b.withUnsafeBufferPointer { pb in vDSP_vsub(pb.baseAddress!, 1, pa.baseAddress! + shift * cols, 1, &d, 1, vDSP_Length(n * cols)) } }
        d.withUnsafeBufferPointer { p in for r in 0..<n { vDSP_svemg(p.baseAddress! + r * cols, 1, &out[r], vDSP_Length(cols)) } }
        var k = 1 / Float(cols); vDSP_vsmul(out, 1, &k, &out, 1, vDSP_Length(n)); return out
    }

    /// How convincingly the two are the same page `shift` rows apart: print that agrees counts for it, print that doesn't counts against it, and
    /// blank paper says nothing. The stretch has to reach from near the top of the lower shot to near the bottom of the upper one.
    private static func fit(_ a: Look, _ b: Look, shift: Int, gain k: Float, quick: Bool) -> (score: Float, from: Int, to: Int, poor: Float) {
        let n = min(a.rows - shift, b.rows), most = a.rows * 24 / 100, none: (Float, Int, Int, Float) = (-1, 0, 0, 9)
        guard n >= 8 else { return none }
        let e = quick ? rowDiffs(a.edge4, b.edge4, cols: Look.few, shift: shift, n: n) : rowDiffs(a.edge, b.edge, cols: Look.cols, shift: shift, n: n)
        let t = quick ? rowDiffs(a.tone4, b.tone4, cols: Look.few, shift: shift, n: n) : rowDiffs(a.tone, b.tone, cols: Look.cols, shift: shift, n: n)
        let kE: Float = quick ? 1.35 : 1
        var sum = [Float](repeating: 0, count: n + 1), cost = sum, gain = sum
        for r in 0..<n {
            let g = min(12, (a.print[shift + r] + b.print[r]) / 2 * k), c = max(e[r] * k * kE, t[r] * k * 0.35)
            sum[r + 1] = sum[r] + g - 1.25 * c - 0.15; cost[r + 1] = cost[r] + c; gain[r + 1] = gain[r] + g
        }
        var best: Float = -1, i = 0, j = 0, low = 0, seen = 0
        for J in max(8, n - most)...n {
            let last = min(J - 8, min(most, n))
            while seen <= last { if sum[seen] < sum[low] { low = seen }; seen += 1 }
            if sum[J] - sum[low] > best { best = sum[J] - sum[low]; i = low; j = J }
        }
        guard best > 0, j > i else { return none }
        return (best, i + shift, j + shift, (cost[j] - cost[i] + 1.5) / max(1, gain[j] - gain[i]) * (1 + 6 / Float(j - i)))
    }
    /// The same stretch of page scores 21 at least when there's a line or two of it; two different pages 12 at most.
    static let convincing: Float = 17

    /// Where the lower shot carries on from the upper one, or nil when they share nothing. Messages that are alike all but a number fit at
    /// several distances: those are settled at full size, where only the true one agrees to the pixel.
    static func join(_ a: Look, _ b: Look, _ fullA: () -> Gray, _ fullB: () -> Gray) -> Join? {
        guard a.rows > 24, b.rows > 24 else { return nil }
        let printed = (a.print + b.print).filter { $0 > 0.6 }.sorted(), k: Float = printed.count < 20 ? 1 : min(6, max(1, 9 / printed[printed.count * 3 / 4]))
        var first: [(score: Float, poor: Float, shift: Int)] = []
        for s in 0..<(a.rows - 12) {
            if s % 32 == 0, Task.isCancelled { return nil }
            let f = fit(a, b, shift: s, gain: k, quick: true); if f.score > convincing * 0.4 { first.append((f.score, f.poor, s)) }
        }
        let tries = Set(first.sorted { $0.score > $1.score }.prefix(14).map(\.shift) + first.sorted { $0.poor < $1.poor }.prefix(14).map(\.shift))
        var good = tries.map { s in (fit: fit(a, b, shift: s, gain: k, quick: false), shift: s) }.filter { $0.fit.score >= convincing }.sorted { $0.fit.poor < $1.fit.poor }
        guard let least = good.first?.fit.poor else { return nil }
        good = Array(good.filter { $0.fit.poor <= least * 6 + 0.3 }.prefix(12))
        let A = fullA(), B = fullB(); guard A.width == B.width, A.rows > a.rows / 2, B.rows > 0 else { return nil }
        // Only the small pictures to go by: what fits best there is the answer.
        if A.rows == a.rows, let g = good.first { return Join(shift: g.shift, rows: g.fit.from..<g.fit.to, err: g.fit.poor) }
        let size = Double(A.rows) / Double(a.rows); var found: [Join] = []
        A.px.withUnsafeBufferPointer { pa in B.px.withUnsafeBufferPointer { pb in
            let w = A.width
            for g in good {
                let rows = Array(stride(from: Int(Double(g.fit.from) * size) + 4, to: min(A.rows, Int(Double(g.fit.to) * size) - 4), by: 3))
                guard rows.count >= 8 else { continue }
                var strokes = 0; for r in rows { let o = r * w; for x in 1..<w { strokes += abs(Int(pa[o + x]) - Int(pa[o + x - 1])) } }
                var best: Join?
                let print = Float(strokes) / Float(rows.count * w) + 0.2
                for s in max(0, Int((Double(g.shift) - 1) * size) - 1)...(Int((Double(g.shift) + 1) * size) + 1) {
                    var off = 0, n = 0
                    for r in rows where r - s >= 0 && r - s < B.rows { let o = r * w, q = (r - s) * w; for x in 0..<w { off += abs(Int(pa[o + x]) - Int(pb[q + x])) }; n += 1 }
                    guard n >= 8 else { continue }
                    let err = (Float(off) / Float(n * w) + 0.05) / print * (1 + 20 / Float(n))
                    if err < best?.err ?? .infinity { best = Join(shift: s, rows: g.fit.from..<g.fit.to, err: err) }
                }
                if let best { found.append(best) }
            }
        } }
        // Two pages that only look alike in places ("Line 12", "Line 34") are far off at full size; a true join, even of squeezed copies, isn't.
        found.sort { $0.err < $1.err }
        guard var best = found.first, best.err < 0.45 else { return nil }
        // Another place that fits nearly as well: messages alike but for a number, in a copy too squeezed to tell them apart. (The true place is
        // at least three times better in a clean screenshot, and no more than a third better in such a copy.) It isn't guessed: the person is asked.
        for o in found.dropFirst() where o.err < best.err * (best.err > 0.1 ? 3 : 2) && ([best.shift] + best.others).allSatisfy({ abs($0 - o.shift) > Int(size * 2) }) { best.others.append(o.shift) }
        // And a copy squeezed so hard that even the best place is far off, or only a line or two is there to go by: shown too.
        best.unsure = !best.others.isEmpty || best.err > 0.25 || (best.err > 0.1 && best.rows.count < 40)
        return best
    }

    /// A join where the person put it: anywhere the two then lie over each other, between the bars.
    private static func byHand(_ a: Gray, _ b: Gray, shift: Int, k: CGFloat) -> Join? {
        let s = Int((CGFloat(shift) / k).rounded()), header = min(commonTop(a, b), b.rows / 4), footer = min(commonBottom(a, b), a.rows / 4)
        let lo = max(0, s + header), hi = min(a.rows - footer, s + b.rows)
        return hi > lo ? Join(shift: shift, rows: lo..<hi, err: 0) : nil
    }

    /// The row to join at: the emptiest one near the middle of the shared part, below where the upper shot itself begins.
    private static func seam(_ g: Gray, _ j: Join, after: Int) -> Int? {
        let lo = max(j.rows.lowerBound, after + 1), hi = min(j.rows.upperBound - 1, g.rows - 1)
        guard lo <= hi else { return nil }
        func busy(_ r: Int) -> Int { let o = r * g.width; var a = 255, b = 0; for x in 0..<g.width { a = min(a, Int(g.px[o + x])); b = max(b, Int(g.px[o + x])) }; return (b - a) / 8 }
        let mid = (lo + hi) / 2
        return (lo...hi).min { (busy($0), abs($0 - mid)) < (busy($1), abs($1 - mid)) }
    }

    /// A shot in 160 columns and every one of its rows.
    private static func fullHeight(_ img: UIImage, width: CGFloat) -> Gray {
        let whole = Int(img.size.width * img.scale) == Int(width) && img.imageOrientation == .up ? img : normalize(img, pixelWidth: width)
        guard let cg = whole.cgImage else { return Gray(rows: 0, width: 0, px: []) }
        return grayscale(cg, width: Look.cols, rows: cg.height)
    }

    /// Every pair, "i sits directly above j".
    private static func joins(_ looks: [Look], _ full: (Int) -> Gray) -> [[Join?]] {
        looks.indices.map { i in looks.indices.map { j in i == j || Task.isCancelled ? nil : join(looks[i], looks[j], { full(i) }, { full(j) }) } }
    }

    /// Infer the top-to-bottom order of screenshots supplied in ANY order: from the image that nothing convincingly sits above, on to
    /// whichever carries on from it best.
    static func inferOrder(_ small: [Gray]) -> [Int] { sequence(joins(small.map(Look.init), { small[$0] })) }

    static func sequence(_ fits: [[Join?]]) -> [Int] {
        let n = fits.count
        if n <= 1 { return Array(0..<n) }
        func err(_ i: Int, _ j: Int) -> Float { fits[i][j]?.err ?? .infinity }
        // Start at the image least likely to have anything above it (worst best-incoming score).
        var start = 0, worstIncoming: Float = -1
        for j in 0..<n {
            let bestIn = (0..<n).filter { $0 != j }.map { err($0, j) }.min() ?? .infinity
            if bestIn > worstIncoming { worstIncoming = bestIn; start = j }
        }
        var used = [Bool](repeating: false, count: n), order = [start]; used[start] = true
        while let next = (0..<n).filter({ !used[$0] && err(order[order.count - 1], $0) < .infinity }).min(by: { err(order[order.count - 1], $0) < err(order[order.count - 1], $1) }) { order.append(next); used[next] = true }
        // Anything with no convincing overlap (unrelated shots) keeps its original relative order.
        for j in 0..<n where !used[j] { order.append(j) }
        return order
    }
}
