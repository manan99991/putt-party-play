import UIKit
import CoreGraphics

/// Stitches a sequence of overlapping screenshots into one tall image. Works for content from ANY
/// app because the user takes the screenshots normally; we only align them — no OS lets a third-
/// party app auto-scroll other apps, and that's by design. The trick is (1) detect the fixed chrome
/// (status bar/header at top, nav bar/keyboard at bottom) so it appears once, and (2) find the
/// vertical overlap between each consecutive pair by sliding a grayscale strip and minimising error.
enum Stitcher {

    struct Gray { let rows: Int; let width: Int; let px: [UInt8] }

    /// Result image (scale 1, pixel dimensions) or nil if nothing usable.
    static func stitch(_ images: [UIImage]) -> UIImage? { stitchWithSeams(images)?.image }

    /// The stitched image plus where each join is (pixels from the top), so the joins can be shown and checked.
    /// `loose`: the joins (1 = between shots 1 and 2) where the two shots share nothing, so a part of the page is probably
    /// missing there. `keepOrder`: the person put them in this order; it isn't worked out again over their choice.
    /// 23 Dec: shots are opened one at a time, so 30 fit where 12 did.
    static func stitchWithSeams(_ images: [UIImage], keepOrder: Bool = false) -> (image: UIImage, seams: [CGFloat], loose: [Int])? {
        guard !images.isEmpty else { return nil }
        if images.count == 1 { return (images[0].normalizedUp(), [], []) }

        // Normalise all to the narrowest pixel width so columns line up.
        let targetW = images.map { $0.size.width * $0.scale }.min() ?? 0
        guard targetW > 10 else { return nil }
        var srcs = images
        var small: [Gray] = []
        for img in images { if Task.isCancelled { return nil }; small.append(autoreleasepool { grayscale(normalize(img, pixelWidth: targetW), width: 160) }) }
        guard small.allSatisfy({ $0.rows > 20 }) else { return nil }

        // The screenshots may have been picked in any order — infer the real top-to-bottom sequence
        // (each image's bottom content flows into the next image's top) before stitching.
        if !keepOrder {
            let order = inferOrder(small)
            srcs = order.map { images[$0] }
            small = order.map { small[$0] }
        }

        // Fixed chrome from the first pair (clamped so a giant identical region can't eat the content).
        let header = min(commonTop(small[0], small[1]), small[0].rows / 4)
        let footer = min(commonBottom(small[0], small[1]), small[0].rows / 4)

        // Per-pair overlap in small-image rows.
        var skipTop: [Int] = [], loose: [Int] = []
        for i in 1..<small.count {
            if Task.isCancelled { return nil }
            let L = bestOverlap(small[i - 1], small[i], header: header, footer: footer)
            if L == 0 { loose.append(i) }
            skipTop.append(header + L)
        }

        // Compose at full resolution.
        var pieces: [(UIImage, CGRect)] = []
        var totalH: CGFloat = 0
        for (i, img) in srcs.enumerated() {
            let fullH = (img.size.height * targetW / max(1, img.size.width)).rounded()
            let rowScale = fullH / CGFloat(small[i].rows)
            let top: CGFloat = i == 0 ? 0 : CGFloat(skipTop[i - 1]) * rowScale
            let bottom: CGFloat = i == srcs.count - 1 ? fullH : fullH - CGFloat(footer) * rowScale
            let h = max(0, bottom - top)
            guard h > 0 else { continue }
            pieces.append((img, CGRect(x: 0, y: top, width: targetW, height: h)))
            totalH += h
        }
        guard totalH > 0, !Task.isCancelled, let out = compose(pieces: pieces, width: targetW, height: totalH) else { return nil }
        let k = CGFloat(out.cgImage?.height ?? 0) / totalH      // a very long page is drawn smaller: the marks move with it
        var seams: [CGFloat] = [], y: CGFloat = 0
        for p in pieces.dropLast() { y += p.1.height; seams.append(y * k) }
        return (out, seams, loose)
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
        let rows = max(1, Int((CGFloat(cg.height) * CGFloat(width) / CGFloat(cg.width)).rounded()))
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

    /// How much there is to compare on each row, added up from the top, so any stretch is one subtraction: what's printed on
    /// it, or for a row of one plain colour how far that is from the page's own background (an empty row of the page counts 0).
    private static func ink(_ g: Gray) -> [Int] {
        var out = [0], counts = [Int](repeating: 0, count: 256); out.reserveCapacity(g.rows + 1); var sum = 0
        g.px.withUnsafeBufferPointer { p in
            for v in p { counts[Int(v)] += 1 }
            let paper = counts.indices.max { counts[$0] < counts[$1] } ?? 255
            for r in 0..<g.rows {
                let o = r * g.width; var t = 0, d = 0
                for x in 0..<g.width { t += Int(p[o + x]) }
                let mean = t / max(1, g.width)
                for x in 0..<g.width { d += abs(Int(p[o + x]) - mean) }
                let printed = d * 10 / max(1, g.width)
                sum += printed < 10 ? abs(mean - paper) * 10 : printed; out.append(sum)
            }
        }
        return out
    }

    /// Best vertical overlap of A's bottom content against B's top content: the overlap length in rows and how badly it
    /// fits, 0 to 100 and over: the difference measured against how much is printed there. 23 Dec: the bare difference let two
    /// different pages of text on white pass as the same (most of both is white), so shots were joined over a missing part and
    /// put in the wrong order. A blank stretch proves nothing and is never the best fit. (err == Int.max: nothing to compare.)
    static func overlapFit(_ a: Gray, _ b: Gray, header: Int, footer: Int) -> (len: Int, err: Int) {
        let aEnd = a.rows - footer           // exclusive end of A's content
        let bStart = header                  // start of B's content
        let maxL = min(aEnd - header, b.rows - footer - bStart) - 2
        guard maxL >= 12 else { return (0, Int.max) }
        let inkA = ink(a), inkB = ink(b)
        var bestL = 0, best = Double.infinity
        var L = maxL
        while L >= 12 {
            let printed = Double(inkA[aEnd] - inkA[aEnd - L] + inkB[bStart + L] - inkB[bStart]) / 20 / Double(L) + 1
            let short = 1 + 6 / Double(L)      // a few rows alike by chance count for less than a long stretch
            var err = 0
            let step = max(1, L / 48)       // sample rows for speed
            var count = 0
            var r = 0
            while r < L {
                err += rowDiff(a, aEnd - L + r, b, bStart + r); count += 1
                if count > 6, (Double(err) / Double(count) + 1) / printed * short > best * 1.5 { break }   // early out
                r += step
            }
            let fit = (Double(err) / Double(count) + 1) / printed * short
            if fit < best { best = fit; bestL = L }
            L -= 1
        }
        return (bestL, Int(min(1_000_000, best * 100)))
    }

    /// A fit good enough to be the same stretch of page seen twice. Measured on made-up pages, light, dark and faint: the same
    /// stretch gives 44 at most, two different pages 54 at least.
    static let convincing = 48

    /// Overlap length (in rows) between A's bottom content and B's top content; 0 if none convincing.
    static func bestOverlap(_ a: Gray, _ b: Gray, header: Int, footer: Int) -> Int {
        let f = overlapFit(a, b, header: header, footer: footer)
        return f.err < convincing ? f.len : 0
    }

    /// Infer the top-to-bottom order of screenshots supplied in ANY order. For a scroll sequence each
    /// image's bottom content overlaps the next image's top, so we score every ordered pair "i sits
    /// directly above j" and greedily chain from the image that nothing convincingly sits above.
    static func inferOrder(_ small: [Gray]) -> [Int] {
        let n = small.count
        if n <= 1 { return Array(0..<n) }
        let threshold = convincing
        // err[i][j] = how well i's bottom flows into j's top (lower is better). 4 Dec: the shared bars are left out of
        // the comparison. Leaving them in (as before) put j's status and app bars against i's page content, which
        // swamped the real match, so two shots could come out in the wrong order and be joined with no overlap.
        var err = Array(repeating: Array(repeating: Int.max, count: n), count: n)
        for i in 0..<n { for j in 0..<n where i != j {
            let h = min(commonTop(small[i], small[j]), small[i].rows / 4)
            let f = min(commonBottom(small[i], small[j]), small[i].rows / 4)
            err[i][j] = overlapFit(small[i], small[j], header: h, footer: f).err
        } }
        // Start at the image least likely to have anything above it (worst best-incoming score).
        var start = 0, worstIncoming = -1
        for j in 0..<n {
            var bestIn = Int.max
            for i in 0..<n where i != j { bestIn = min(bestIn, err[i][j]) }
            if bestIn > worstIncoming { worstIncoming = bestIn; start = j }
        }
        var used = [Bool](repeating: false, count: n)
        var order = [start]; used[start] = true
        var cur = start
        while true {
            var next = -1, bestE = threshold
            for j in 0..<n where !used[j] { if err[cur][j] < bestE { bestE = err[cur][j]; next = j } }
            if next == -1 { break }
            order.append(next); used[next] = true; cur = next
        }
        // Anything with no convincing overlap (unrelated shots) keeps its original relative order.
        for j in 0..<n where !used[j] { order.append(j) }
        return order
    }
}
