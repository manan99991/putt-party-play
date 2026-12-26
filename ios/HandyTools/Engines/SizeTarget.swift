import UIKit
import ImageIO
import PDFKit
import AVFoundation
import UniformTypeIdentifiers

/// Hits an exact byte target. This exists because no OS lets you say "make this under 2 MB" —
/// you get all-or-nothing share-sheet compression, and an entire web of "compress-to-2MB" tools
/// grew up around that gap. One engine, three media types, shared by Fit It, Studio, Video, Scan
/// and Share-Ready. Everything runs on the phone.
enum SizeTarget {

    static let presets: [(label: String, bytes: Int)] = [
        ("10 MB", 10_000_000), ("5 MB", 5_000_000), ("2 MB", 2_000_000), ("1 MB", 1_000_000),
        ("500 KB", 500_000), ("200 KB", 200_000), ("50 KB", 50_000),
    ]

    /// "Where is it going?" — the common places a file has to fit, with their usual limit, so nobody has to
    /// know the number. Plain names; the limit is shown next to each.
    static let destinations: [(name: String, bytes: Int, icon: String)] = [
        ("Email (Gmail, iCloud, Yahoo)", 25_000_000, "envelope"),
        ("Outlook email", 20_000_000, "envelope.badge"),
        ("WhatsApp video", 16_000_000, "message"),
        ("Discord", 10_000_000, "bubble.left.and.bubble.right"),
        ("Job application", 5_000_000, "briefcase"),
        ("Most website forms", 2_000_000, "globe"),
        ("US visa photo (DS-160)", 240_000, "person.crop.square"),
        ("Small photo upload", 100_000, "photo"),
        ("Signature upload", 50_000, "signature"),
    ]

    static func format(_ bytes: Int) -> String {
        ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
    }

    /// Wraps a non-Sendable value so it can cross into a detached task. The value is only ever read
    /// on one task at a time, so this is safe.
    private struct Box<T>: @unchecked Sendable { let v: T }

    // MARK: Image — ALWAYS off the main thread (heavy re-encoding would otherwise freeze the UI).
    // Pre-shrink a large photo toward a size the target can plausibly hold, then binary-search JPEG
    // quality, stepping the resolution down only if quality alone can't get there.

    static func image(_ img: UIImage, targetBytes: Int) async -> Data? {
        let box = Box(v: img)
        return await Task.detached(priority: .userInitiated) { imageSync(box.v, targetBytes: targetBytes) }.value
    }

    static func imageSync(_ img: UIImage, targetBytes: Int) -> Data? { imageFit(img, targetBytes: targetBytes)?.data }

    /// What a fitted photo came out as: the file, its size in pixels and the JPEG quality used (0…1).
    struct ImageFit { let data: Data; let width: Int; let height: Int; let quality: CGFloat }

    /// Quality first. Keeps the full resolution and the best quality that fits; only when that would need a
    /// visibly blocky JPEG (below 70%) does it step the size down — gently, and only as far as it must. Every
    /// result is checked against the limit in real bytes, with a small margin so a site's own counting never tips it over.
    static func imageFit(_ img: UIImage, targetBytes: Int) -> ImageFit? {
        let limit = Int(Double(targetBytes) * 0.985)
        let upright = img.normalizedUp()
        let original = max(upright.size.width * upright.scale, upright.size.height * upright.scale)
        func encode(_ i: UIImage, _ q: CGFloat) -> Data? { autoreleasepool { i.jpegData(compressionQuality: q) } }
        func fit(_ i: UIImage, floor: CGFloat) -> ImageFit? {
            // Highest quality between `floor` and 92% that fits.
            guard let top = encode(i, 0.92) else { return nil }
            let px = (Int(i.size.width * i.scale), Int(i.size.height * i.scale))
            if top.count <= limit { return ImageFit(data: top, width: px.0, height: px.1, quality: 0.92) }
            guard let low = encode(i, floor), low.count <= limit else { return nil }
            var lo = floor, hi: CGFloat = 0.92, best = ImageFit(data: low, width: px.0, height: px.1, quality: floor)
            for _ in 0..<6 {
                let q = (lo + hi) / 2
                guard let d = encode(i, q) else { break }
                if d.count <= limit { best = ImageFit(data: d, width: px.0, height: px.1, quality: q); lo = q } else { hi = q }
            }
            return best
        }
        // 1. Full size, good quality.
        if let r = fit(upright, floor: 0.7) { return r }
        // 2. Jump close to the size the budget can hold at good quality (from one measurement), then step down gently.
        let probe = encode(upright, 0.8)?.count ?? 1
        var side = min(original, original * CGFloat((Double(limit) / Double(max(probe, 1))).squareRoot()) * 1.02)
        for _ in 0..<8 {
            let cur = upright.resized(maxDimension: max(320, side))
            if let r = fit(cur, floor: 0.7) { return r }
            if side <= 320 { break }
            side *= 0.88
        }
        // 3. A very small limit: accept a lower quality rather than fail.
        var cur = upright.resized(maxDimension: max(240, min(side, 1200)))
        for _ in 0..<8 {
            if let r = fit(cur, floor: 0.3) { return r }
            let longest = max(cur.size.width, cur.size.height) * cur.scale
            if longest < 160 { break }
            cur = cur.resized(maxDimension: longest * 0.75)
        }
        return nil
    }

    // MARK: PDF — first its pictures only, then whole pages at a descending (scale, quality) ladder until it fits.

    static func pdf(_ data: Data, targetBytes: Int) async -> Data? {
        await offMain { pdfSync(data, targetBytes: targetBytes) }
    }

    /// 23 Dec: every page used to become a picture at once, so the words could no longer be selected, and a page stored turned
    /// (most scanners) came out cut off. Now the pictures inside are made smaller first, with the text left as it is; when that
    /// isn't enough the pages are drawn, the right way up, with their words kept underneath while there's room for them.
    static func pdfSync(_ data: Data, targetBytes: Int) -> Data? {
        if data.count <= targetBytes { return data }
        guard let doc = Guarded.pdf(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        if let light = doc.dataRepresentation(options: [PDFDocumentWriteOption.saveImagesAsJPEGOption: true, PDFDocumentWriteOption.optimizeImagesForScreenOption: true]),
           light.count <= targetBytes, Guarded.pdf(data: light)?.pageCount == doc.pageCount { return light }
        // Pixels per point, JPEG quality. Ends around 24 dpi / q 0.3.
        let ladder: [(CGFloat, CGFloat)] = [(2.0, 0.8), (1.6, 0.7), (1.3, 0.6), (1.0, 0.55), (0.8, 0.5), (0.65, 0.45), (0.5, 0.4), (0.4, 0.35), (0.33, 0.3)]
        let words = (0..<doc.pageCount).map { i in autoreleasepool { doc.page(at: i).map(lines) ?? [] } }
        if words.contains(where: { !$0.isEmpty }) {
            for (scale, q) in ladder.prefix(6) {
                if Task.isCancelled { return nil }
                if let out = rerender(doc, scale: scale, quality: q, words: words), out.count <= targetBytes { return out }
            }
        }
        for (scale, q) in ladder {
            if Task.isCancelled { return nil }
            if let out = rerender(doc, scale: scale, quality: q, words: nil), out.count <= targetBytes { return out }
        }
        return nil
    }

    /// The page's own words, line by line, where a reader shows them.
    static func lines(_ page: PDFPage) -> [DocEngine.OCRLine] {
        let box = page.bounds(for: .mediaBox), shown = PDFOverlay.displaySize(page), t = page.transform(for: .mediaBox)
        guard shown.width > 0, shown.height > 0, let all = page.selection(for: box) else { return [] }
        return all.selectionsByLine().compactMap { s in
            let r = s.bounds(for: page).applying(t)
            guard let text = s.string?.trimmingCharacters(in: .whitespacesAndNewlines), !text.isEmpty, r.width > 0.5, r.height > 0.5 else { return nil }
            return DocEngine.OCRLine(text: text, box: CGRect(x: r.minX / shown.width, y: 1 - r.maxY / shown.height, width: r.width / shown.width, height: r.height / shown.height))
        }
    }

    private static func rerender(_ doc: PDFDocument, scale: CGFloat, quality: CGFloat, words: [[DocEngine.OCRLine]]?) -> Data? {
        guard doc.pageCount > 0 else { return nil }
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792))
        var drawn = 0
        let out = renderer.pdfData { ctx in
            for i in 0..<doc.pageCount {
                if Task.isCancelled { return }
                autoreleasepool {
                    guard let page = doc.page(at: i) else { return }
                    let bounds = CGRect(origin: .zero, size: PDFOverlay.displaySize(page))
                    guard bounds.width > 0, bounds.height > 0 else { return }
                    ctx.beginPage(withBounds: bounds, pageInfo: [:])
                    let raster = DocEngine.renderPage(page, maxWidth: max(1, bounds.width * scale), maxScale: scale)
                    // Draw the page as a JPEG-backed CGImage: the PDF then stores the compressed JPEG as-is.
                    // (Drawing a decoded UIImage made the PDF keep raw pixels — the "shrunk" file barely shrank.)
                    if let jd = raster.jpegData(compressionQuality: quality), let provider = CGDataProvider(data: jd as CFData),
                       let cg = CGImage(jpegDataProviderSource: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent) {
                        let c = ctx.cgContext
                        c.saveGState()
                        c.translateBy(x: 0, y: bounds.maxY); c.scaleBy(x: 1, y: -1)
                        c.draw(cg, in: bounds)
                        c.restoreGState()
                    } else {
                        raster.draw(in: bounds)
                    }
                    if let words, words.indices.contains(i) { DocEngine.drawInvisible(words[i], in: bounds, on: ctx.cgContext) }
                    drawn += 1
                }
            }
        }
        return drawn == doc.pageCount ? out : nil     // a page left out is never handed over as the whole document
    }

    // MARK: Video — derive a bitrate from the target and duration, transcode with AVAssetWriter, retry tighter if needed.

    /// Best-effort shrink. Returns the SMALLEST file it can make and whether it met the target —
    /// nil only when the source can't be transcoded at all. A caller can hand the result back either
    /// way: a 184 MB clip that only reaches 11 MB is still a real reduction, not a dead end. This is
    /// what the shrink tools should use so they never promise, fail, and block.
    static func videoBestEffort(url: URL, targetBytes: Int, progress: ((Double) -> Void)? = nil) async -> (url: URL, fits: Bool)? {
        // Small enough already isn't enough when the part that was cut off is still in the file.
        let was = url, url = await VideoEngine.withoutHidden(url) ?? was
        let asset = AVURLAsset(url: url)
        guard let duration = try? await asset.load(.duration).seconds, duration > 0 else { return nil }
        if let src = fileSize(url), src <= targetBytes {
            // Small enough as it is: a copy, without where and with what it was filmed, like every other result here. The person's own file isn't touched.
            let copy = VideoEngine.tempURL(url.pathExtension.isEmpty ? "mp4" : url.pathExtension)
            guard (try? FileManager.default.copyItem(at: url, to: copy)) != nil else { return (url, true) }
            FilmTrace.wipe(copy, all: false); return (copy, true)
        }
        // Longest source side, so we can shrink RELATIVE to it — an absolute cap bigger than the
        // source would never downscale, and very noisy content can't hit a small target at full res.
        var longest: CGFloat = 1920
        if let v = try? await asset.loadTracks(withMediaType: .video).first,
           let n = try? await v.load(.naturalSize) {
            longest = max(n.width, n.height, 2)
        }
        // Fast path: the phone's own export at a standard size, when Apple's estimate says it fits. It uses the
        // hardware encoder and handles HDR properly, so most videos are done in a fraction of their length.
        let audioBps = 96_000
        var videoBps = max(120_000, Int(Double(targetBytes) * 8.0 / duration) - audioBps)
        // 10 Dec, Manan's iPhone: a 25 s screen recording (1320×2868, 46 MB) to "under 16 MB" came back 296×640 and
        // 8.8 MB — the standard sizes overshoot their estimate, so the fast path fell to the smallest. The fast path is
        // only taken at a size the budget deserves; otherwise the bitrate-matched encode keeps the frame sharp.
        let carryEarly = (Double(videoBps) / (30 * 0.07) * 16 / 9).squareRoot()
        if let fast = await presetFit(asset, longest: longest, targetBytes: targetBytes, seconds: duration,
                                      minSide: min(longest, CGFloat(carryEarly) * 0.6)) { return (fast, true) }
        // Each retry both lowers the bitrate AND shrinks the frame relative to the source, so the
        // output always gets smaller (works for a 320p clip and a 4K clip alike). An absolute
        // bitrate ceiling still caps huge frames. Delegates to the one robust, bounded transcode.
        //
        // The ladder goes down to ~1/8 of the source's longest side on purpose: hard-to-compress
        // footage (noise, grain, confetti, fast motion) makes the H.264 encoder blow past a low
        // requested bitrate, so for those clips RESOLUTION is the only lever that actually shrinks
        // the file. Compressible clips hit the target in the first pass or two and never reach the
        // small steps; a near-incompressible 1080p clip needs them to land under an aggressive target.
        func bitrateCeiling(_ bps: Int) -> CGFloat { bps < 1_200_000 ? 960 : (bps < 3_000_000 ? 1440 : 3840) }
        // Start at a frame size this bitrate can actually carry (~0.07 bits per pixel at 30 fps), so most videos
        // fit on the FIRST pass instead of re-encoding a 4K clip at full size and then again smaller.
        let carry = (Double(videoBps) / (30 * 0.07) * 16 / 9).squareRoot()
        let start = min(1, max(0.13, CGFloat(carry) / longest))
        let shrink: [CGFloat] = [1.0, 0.7, 0.5, 0.35, 0.25, 0.18, 0.13].map { $0 * start }.filter { longest * $0 >= 160 }
        var pass = 0
        var best: URL?; var bestSize = Int.max
        for s in shrink {
            if Task.isCancelled { break }
            let cap = max(192, min(bitrateCeiling(videoBps), longest * s))   // never below ~192px
            let k = pass; pass += 1
            // One bar across passes: the first pass is most of the work; a later pass moves the rest of the way.
            let report: ((Double) -> Void)? = progress.map { p in { f in p(k == 0 ? f * 0.85 : 0.85 + 0.15 * (Double(k - 1) + f) / Double(max(1, shrink.count - 1))) } }
            if let out = await VideoEngine.transcodeH264(asset, maxDimension: cap, videoBps: videoBps, progress: report) {
                let sz = fileSize(out) ?? Int.max
                if sz <= targetBytes { if let b = best { try? FileManager.default.removeItem(at: b) }; return (out, true) }
                // Keep the smallest attempt as the fallback; a tighter frame next pass may still fit.
                if sz < bestSize { if let b = best { try? FileManager.default.removeItem(at: b) }; best = out; bestSize = sz }
                else { try? FileManager.default.removeItem(at: out) }
            }
            videoBps = Int(Double(videoBps) * 0.8)
        }
        // 23 Dec, from the Android check: a 15 MB video came back as 20 MB. One already packed tighter than this phone can is left as it is.
        if best != nil, let src = fileSize(url), bestSize >= src { try? FileManager.default.removeItem(at: best!); return (url, false) }
        if let best { return (best, false) }   // couldn't hit the target, but hand back the smallest we got
        return nil
    }

    /// Strict: the result only if it lands at or under the target, else nil. Used by Share-Ready and
    /// the size-target test, which need a hard "it fits" guarantee.
    /// The largest standard size whose estimated file fits the target, exported and checked. nil when none fits.
    private static func presetFit(_ asset: AVAsset, longest: CGFloat, targetBytes: Int, seconds: Double, minSide: CGFloat = 0) async -> URL? {
        let presets: [(String, CGFloat)] = [(AVAssetExportPreset1920x1080, 1920), (AVAssetExportPreset1280x720, 1280),
                                             (AVAssetExportPreset960x540, 960), (AVAssetExportPreset640x480, 640)]
        for (name, side) in presets where !Task.isCancelled && side <= max(640, longest) && side >= min(minSide, 1920) {
            guard let s = AVAssetExportSession(asset: asset, presetName: name), s.supportedFileTypes.contains(.mp4) else { continue }
            s.outputFileType = .mp4
            nonisolated(unsafe) let q = s
            let est = await Deadline.wait(for: .export, 20) { await withCheckedContinuation { (c: CheckedContinuation<Int64, Never>) in q.estimateOutputFileLength { len, _ in c.resume(returning: len) } } } ?? 0
            guard est > 0, est <= Int64(Double(targetBytes) * 0.9) else { continue }
            let out = VideoEngine.tempURL("mp4")
            s.outputURL = out; s.metadata = []; s.shouldOptimizeForNetworkUse = true
            guard await VideoEngine.run(s, seconds: seconds) else { return nil }   // stopped
            if let sz = fileSize(out), sz <= targetBytes { return out }
            try? FileManager.default.removeItem(at: out)   // the estimate was off — try the next size down
        }
        return nil
    }

    static func video(url: URL, targetBytes: Int, progress: ((Double) -> Void)? = nil) async -> URL? {
        guard let r = await videoBestEffort(url: url, targetBytes: targetBytes, progress: progress) else { return nil }
        if r.fits { return r.url }
        try? FileManager.default.removeItem(at: r.url)
        return nil
    }

    static func fileSize(_ url: URL) -> Int? {
        (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int) ?? nil
    }
}

// Kept in this file because the share sheet compiles it too.
/// Heavy work off the main thread that really ends when the job around it is stopped (a detached task on its own never
/// hears that): loops inside `work` see `Task.isCancelled`.
func offMain<T: Sendable>(_ work: @escaping @Sendable () async -> T) async -> T {
    let t = Task.detached(priority: .userInitiated) { await work() }
    return await withTaskCancellationHandler { await t.value } onCancel: { t.cancel() }
}
