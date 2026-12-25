import Foundation
import Photos
import UIKit

/// The parts of Long Screenshot around the stitching: finding the screenshots you just took while
/// scrolling, and turning a tall result into PDF pages. The deciding is pure and unit-tested.
enum StitchExtras {
    /// How many shots one long screenshot may be made of.
    static let most = 30

    /// The part of a long picture round a join, the join in the middle, to look at up close.
    static func around(_ img: UIImage, _ y: CGFloat) -> UIImage? {
        guard let cg = img.cgImage else { return nil }
        let w = CGFloat(cg.width), half = w * 0.42, mid = min(max(half, y), max(half, CGFloat(cg.height) - half))
        return cg.cropping(to: CGRect(x: 0, y: mid - half, width: w, height: half * 2).integral.intersection(CGRect(x: 0, y: 0, width: w, height: CGFloat(cg.height)))).map { UIImage(cgImage: $0) }
    }

    /// How many of the newest screenshots belong to one scrolling run: each taken within `maxGap`
    /// seconds of the next. `newestFirst` are their dates. Capped at `limit`; 0 when there are none.
    static func burstCount(_ newestFirst: [Date], maxGap: TimeInterval = 90, limit: Int = StitchExtras.most) -> Int {
        guard !newestFirst.isEmpty else { return 0 }
        var n = 1
        while n < min(limit, newestFirst.count), newestFirst[n - 1].timeIntervalSince(newestFirst[n]) <= maxGap { n += 1 }
        return n
    }

    /// The screenshots of your latest scrolling run, oldest first (top of the page first).
    static func latestRun(limit: Int = StitchExtras.most) async -> [UIImage] {
        let o = PHFetchOptions()
        o.predicate = NSPredicate(format: "(mediaSubtype & %d) != 0", Int(PHAssetMediaSubtype.photoScreenshot.rawValue))
        o.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        o.fetchLimit = limit
        let r = PHAsset.fetchAssets(with: .image, options: o)
        var assets: [PHAsset] = []
        r.enumerateObjects { a, _, _ in assets.append(a) }
        let n = burstCount(assets.map { $0.creationDate ?? .distantPast }, limit: limit)
        var out: [UIImage] = []
        for a in assets.prefix(n).reversed() { if let img = await full(a) { out.append(img) } }
        return out
    }

    private static func full(_ a: PHAsset) async -> UIImage? {
        await PhotoFetch.picture(a, size: PHImageManagerMaximumSize)
    }

    /// Page cuts down a tall image: each page as tall as `pageHeight`, the last one shorter.
    static func pageSlices(height: CGFloat, pageHeight: CGFloat) -> [CGRect] {
        guard height > 0, pageHeight > 0 else { return [] }
        var out: [CGRect] = [], y: CGFloat = 0
        while y < height - 0.5 { let h = min(pageHeight, height - y); out.append(CGRect(x: 0, y: y, width: 1, height: h)); y += h }
        return out
    }

    /// Where to cut a tall page into sheets: at an empty line near each sheet's end, so no line of text is cut through.
    /// 23 Dec: it cut at the exact height, which left half a line at the bottom of one page and half at the top of the next.
    static func cuts(_ cg: CGImage, pageHeight: CGFloat) -> [CGRect] {
        let H = CGFloat(cg.height), g = Stitcher.grayscale(UIImage(cgImage: cg), width: 80)
        guard H > 0, pageHeight > 0, g.rows > 0 else { return [] }
        let k = H / CGFloat(g.rows)
        func busy(_ r: Int) -> Int {
            let row = g.px[(r * g.width)..<((r + 1) * g.width)]
            return Int(row.max() ?? 0) - Int(row.min() ?? 0)
        }
        var out: [CGRect] = [], y: CGFloat = 0
        while H - y > pageHeight + 0.5 {
            let last = min(g.rows - 1, Int((y + pageHeight) / k)), from = max(Int(y / k) + 1, last - Int(pageHeight * 0.25 / k))
            var best = last, least = Int.max, r = last
            while r > from { let b = max(busy(r), busy(r - 1)); if b < least { least = b; best = r }; if b < 6 { break }; r -= 1 }
            let cut = min(y + pageHeight, max(y + 1, (CGFloat(best) * k).rounded(.down)))
            out.append(CGRect(x: 0, y: y, width: 1, height: cut - y)); y = cut
        }
        out.append(CGRect(x: 0, y: y, width: 1, height: H - y))
        return out
    }

    /// The tall image as a PDF, cut into pages shaped like A4 so it prints and reads like a document.
    static func pdf(_ img: UIImage) -> Data? {
        guard let cg = img.cgImage else { return nil }
        let w = CGFloat(cg.width)
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let scale = page.width / w
        return UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            for s in cuts(cg, pageHeight: (w * 1.414).rounded()) {
                if Task.isCancelled { return }
                guard let piece = cg.cropping(to: CGRect(x: 0, y: s.minY, width: w, height: s.height)) else { continue }
                ctx.beginPage()
                UIImage(cgImage: piece).draw(in: CGRect(x: 0, y: 0, width: page.width, height: s.height * scale))
            }
        }
    }

    /// Faces and personal numbers (phone, email, card, account, plates) hidden across a long screenshot. Read in
    /// phone-screen-sized slices so small chat text is still found; returns the covered image and how many.
    static func hidePersonal(_ img: UIImage) -> (image: UIImage, hidden: Int)? {
        guard let cg = img.normalizedUp().cgImage else { return nil }
        let W = CGFloat(cg.width), H = CGFloat(cg.height)
        let sliceH = max(200, W * 2.0)
        var rects: [CGRect] = []
        var y: CGFloat = 0
        while y < H {
            let h = min(sliceH, H - y)
            if let piece = cg.cropping(to: CGRect(x: 0, y: y, width: W, height: h)) {
                let hits = Scrubber.detect(UIImage(cgImage: piece))
                guard hits.missed.isEmpty else { return nil }      // a part nobody looked at is never called hidden
                for r in hits.faces + hits.text.filter(\.personal).map(\.rect) {
                    rects.append(CGRect(x: r.minX, y: (y + r.minY * h) / H, width: r.width, height: r.height * h / H))
                }
            }
            y += sliceH * 0.9            // a little overlap so nothing on a slice edge is missed
        }
        guard let data = Scrubber.render(UIImage(cgImage: cg), rects: rects, style: .block), let out = UIImage(data: data) else { return nil }
        return (out, Scrubber.mergeFaces(rects).count)
    }
}
