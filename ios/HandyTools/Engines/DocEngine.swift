import UIKit
import PDFKit
import Vision
import CoreImage
import CoreImage.CIFilterBuiltins
import CoreText
import PencilKit

/// The document engine behind Scan: page cleanup (enhance / grayscale / black-and-white), rotation,
/// ink + stamps (signature, typed text), OCR, and PDF output with a real invisible text layer so the
/// result is searchable and selectable in every PDF reader — the thing Notes/Files scans never give you.
enum DocEngine {

    // MARK: model

    enum Filter: Int, CaseIterable { case color, enhance, gray, bw
        var title: String { L(["Original", "Enhance", "Grayscale", "Black & white"][rawValue]) } }

    enum PageSize: Int, CaseIterable { case auto, letter, a4
        var title: String { L(["Auto", "US Letter", "A4"][rawValue]) }
        var points: CGSize? { switch self { case .auto: return nil; case .letter: return CGSize(width: 612, height: 792); case .a4: return CGSize(width: 595, height: 842) } } }

    /// Something laid on a page: a saved signature image or a typed line. Position and size are
    /// normalized to the page so they survive different preview sizes.
    struct Stamp: Identifiable, Equatable, @unchecked Sendable {
        enum Kind: Equatable { case text(String), signature(UIImage) }
        let id = UUID()
        var kind: Kind
        var center: CGPoint = CGPoint(x: 0.5, y: 0.5)   // normalized 0–1
        var width: CGFloat = 0.35                        // fraction of page width
        var color: UIColor = .black
    }

    struct Page: Identifiable, @unchecked Sendable {
        let id = UUID()
        var source: UIImage              // upright, as captured/imported
        var rotation = 0                 // quarter turns clockwise
        var photo: UIImage?              // the whole photo the page was cut from
        var edges: PageFlatten.Quad?     // where it was cut
        var filter: Filter = .enhance
        var ink = PKDrawing()
        var inkCanvas = CGSize.zero      // canvas size `ink` was drawn in (points)
        var stamps: [Stamp] = []
        var ocr: [OCRLine]? = nil        // cached recognition of the cleaned page

        /// Cleaned + rotated, no ink/stamps — what the user sees under the overlays.
        var cleaned: UIImage { DocEngine.clean(source, filter: filter).rotated(quarterTurns: rotation) }
    }

    /// `lean`: how far the line falls over the page's width when the photo was taken at an angle (0 = level).
    struct OCRLine { let text: String; let box: CGRect; var lean: CGFloat = 0 }   // box normalized, top-left origin
    /// How far the whole page leans, from its longer lines; 0 when it's as good as level.
    static func lean(_ lines: [OCRLine]) -> CGFloat {
        let long = lines.filter { $0.box.width > 0.12 }.map(\.lean).sorted()
        let m = long.count >= 3 ? long[long.count / 2] : 0, own = abs(m) > 0.004 && abs(m) < 0.4 ? m : 0
        return slope(lines, own) ?? own
    }
    /// The reader often gives level boxes for writing that isn't: then a table's rows show the angle themselves. The slope at which the most pieces
    /// stand side by side, when that is clearly more than at `own`; nil when it isn't. (24 Dec: a table photographed 2 degrees off lost its columns.)
    static func slope(_ lines: [OCRLine], _ own: CGFloat) -> CGFloat? {
        guard lines.count >= 6, lines.count <= 400 else { return nil }
        let tall = lines.map(\.box.height).sorted()[lines.count / 4], near = tall * 0.35; guard near > 0 else { return nil }
        var pairs: [(dx: CGFloat, dy: CGFloat)] = []
        for i in lines.indices { for j in lines.indices where lines[j].box.minX > lines[i].box.maxX - 0.005 {
            let dx = lines[j].box.midX - lines[i].box.midX, dy = lines[j].box.midY - lines[i].box.midY; if abs(dy) <= 0.16 * dx + near { pairs.append((dx, dy)) }
        } }
        guard pairs.count >= 4 else { return nil }
        func score(_ s: CGFloat) -> CGFloat { var t: CGFloat = 0; for p in pairs { let d = (p.dy - s * p.dx) / near; if abs(d) < 1 { t += 1 - d * d } }; return t }
        var best = own, top = score(own)
        let was = max(top, score(0)); top = was
        for k in -75...75 { let s = CGFloat(k) * 0.002, v = score(s); if v > top { top = v; best = s } }
        return top >= was * 1.2 + 1 ? best : nil
    }

    /// The picture turned so its lines run level; nil when they do already (under a third of a degree).
    static func levelled(_ image: UIImage, _ lines: [OCRLine]) -> UIImage? {
        let m = lean(lines); guard m != 0, let cg = image.normalizedUp().cgImage else { return nil }
        let w = CGFloat(cg.width), h = CGFloat(cg.height), angle = atan(m * h / w); guard abs(angle) > 0.006 else { return nil }
        let size = CGSize(width: w * cos(angle) + h * abs(sin(angle)), height: h * cos(angle) + w * abs(sin(angle))), f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size)); c.cgContext.interpolationQuality = .high
            c.cgContext.translateBy(x: size.width / 2, y: size.height / 2); c.cgContext.rotate(by: -angle)
            UIImage(cgImage: cg).draw(in: CGRect(x: -w / 2, y: -h / 2, width: w, height: h))
        }
    }

    // MARK: cleanup

    nonisolated(unsafe) private static let ctx = CIContext(options: [.useSoftwareRenderer: false])

    static func clean(_ image: UIImage, filter: Filter) -> UIImage {
        guard filter != .color, let cg = image.normalizedUp().cgImage else { return image.normalizedUp() }
        var ci = CIImage(cgImage: cg)
        let enh = CIFilter.documentEnhancer(); enh.inputImage = ci; enh.amount = 1.0
        ci = enh.outputImage ?? ci
        if filter == .gray || filter == .bw {
            let cc = CIFilter.colorControls(); cc.inputImage = ci; cc.saturation = 0; cc.contrast = 1.15
            ci = cc.outputImage ?? ci
        }
        if filter == .bw {
            let th = CIFilter.colorThreshold(); th.inputImage = ci; th.threshold = 0.55
            ci = th.outputImage ?? ci
        }
        guard let out = ctx.createCGImage(ci, from: CGRect(origin: .zero, size: CGSize(width: cg.width, height: cg.height))) else { return image }
        return UIImage(cgImage: out)
    }

    // MARK: OCR

    /// Every piece of text on a photo, the way a careful person would read it:
    ///  • the photo the right way up (phone photos are often stored sideways with a "rotate" flag),
    ///  • small text kept (a dense whiteboard or schedule has lines far smaller than Vision's default minimum),
    ///  • a small or soft photo enlarged first,
    ///  • and when the first read is thin or unsure (glare, faint marker, handwriting), a second read on a
    ///    contrast-cleaned copy — tiled for big photos so every part is read at full size — whose new finds
    ///    are added where nothing was read before.
    static func recognize(_ image: UIImage) -> [OCRLine] {
        guard var cg = image.normalizedUp().cgImage else { return [] }
        let long = max(cg.width, cg.height)
        if long < 1600, let up = scaled(cg, by: min(3, 1600 / CGFloat(long))) { cg = up }
        // nil: no answer at all, which is not the same as no words.
        let first = pass(cg), silent = first == nil
        var found = first ?? []
        // 22 Dec: on the build Mac a page of clear type came back empty, with no error, right after another job had used
        // Vision. Asked again without guessing the language first, which is the one part of the read that can be skipped.
        if found.isEmpty, !silent { found = pass(cg, guessLanguage: false) ?? []; if !found.isEmpty { print("UPG| text found only on the second way: \(found.count) lines") } }
        // 23 Dec: when the careful reader gives nothing back, asking it the same way again doesn't help. The quicker finder says how many rows of writing there are; with fewer lines
        // than that, the page is read another way: the older model on the plain processor, then the quick reader. The fullest is kept.
        if found.count < 8, !Task.isCancelled {
            func look(_ c: CGImage) -> Int? {
                if blind { return 0 }
                let marks = VNDetectTextRectanglesRequest()
                return VNImageRequestHandler(cgImage: c, orientation: .up).surely(marks) ? Self.rows(of: (marks.results ?? []).map(\.boundingBox)) : nil
            }
            let seen = look(cg), looked = seen != nil, rows = seen ?? 0
            // Dim writing can hide from the finder too, so "no rows" is never taken as proof of an empty page: with nothing read, the
            // other ways are always tried, on the picture and then on its brightened copy.
            let enough = rows < 4 ? max(1, rows) : (rows + 1) / 2
            func tryWays(_ c: CGImage, _ name: String) {
                for way in [Way.plain, .quick] where found.count < enough && !Task.isCancelled {
                    // With everything silent so far, the other ways get a few seconds each: a page never waits a minute to hear nothing.
                    let more = pass(c, way: way, seconds: silent && !looked ? 4 : nil) ?? []
                    let sure = more.isEmpty ? 0 : more.map(\.1).reduce(0, +) / Float(more.count)
                    print("UPG| DIAG| \(looked ? "\(rows)" : "unknown") rows of writing, \(found.count) read; \(name) \(way): \(more.count), sure \(sure)")
                    // The quick reader's guesses aren't handed over as the page's words, least of all where no writing was seen.
                    if way == .quick, more.isEmpty || sure < (rows == 0 ? 0.5 : 0.4) { continue }
                    if more.count > found.count { found = more }
                }
            }
            tryWays(cg, "as it is,")
            if found.isEmpty, looked, let clean = enhanced(cg) { tryWays(clean, "brightened,") }
        }
        let sure = found.isEmpty ? 0 : found.map(\.1).reduce(0, +) / Float(found.count)
        if found.count < 12 || sure < 0.75, !(silent && found.isEmpty) {
            var extra: [(OCRLine, Float)] = []
            if let clean = enhanced(cg) {
                extra += pass(clean) ?? []
                if max(clean.width, clean.height) >= 1800 { extra += tiles(clean) }
            }
            for (l, c) in extra where !found.contains(where: { overlap($0.0.box, l.box) > 0.3 }) { found.append((l, c)) }
        }
        return found.map(\.0)
    }

    /// How many rows the pieces of writing stand in: pieces beside each other are one line of text.
    static func rows(of boxes: [CGRect]) -> Int {
        var mids: [CGFloat] = []
        for b in boxes.sorted(by: { $0.midY < $1.midY }) where mids.last.map({ b.midY - $0 > max(0.008, b.height * 0.6) }) ?? true { mids.append(b.midY) }
        return mids.count
    }

    /// The ways to read a page, best first.
    enum Way: String { case careful, plain, quick }
    /// Tests only: these ways find nothing, as when the reader has worn down.
    nonisolated(unsafe) static var worn: Set<Way> = []
    /// Tests only: the finder of rows sees no writing.
    nonisolated(unsafe) static var blind = false

    private static func pass(_ cg: CGImage, again: Bool = true, guessLanguage: Bool = true, way: Way = .careful, seconds: Double? = nil) -> [(OCRLine, Float)]? {
        if worn.contains(way) { return [] }
        let req = VNRecognizeTextRequest()
        req.recognitionLevel = way == .quick ? .fast : .accurate
        if way == .plain {
            if let older = VNRecognizeTextRequest.supportedRevisions.filter({ $0 < req.revision }).max(), older >= VNRecognizeTextRequestRevision2 { req.revision = older }
            req.usePlainProcessor()
        }
        req.usesLanguageCorrection = true
        req.minimumTextHeight = 0.008
        if #available(iOS 16.0, *) { req.automaticallyDetectsLanguage = guessLanguage && way == .careful }
        do { try VNImageRequestHandler(cgImage: cg, orientation: .up).look([req], seconds: seconds) } catch is VNImageRequestHandler.NoAnswer {
            print("UPG| text reading (\(way)): no answer"); return nil      // asking again the same way would only wait again
        } catch {
            // The phone's text reader can fail for a moment when much else is using it; that isn't a page with no words.
            print("UPG| text reading failed\(again ? ", trying once more" : " twice"): \(error)")
            guard again else { return [] }
            Thread.sleep(forTimeInterval: 0.3)
            return pass(cg, again: false, guessLanguage: guessLanguage, way: way, seconds: seconds)
        }
        return (req.results ?? []).compactMap { obs in
            guard let top = obs.topCandidates(1).first, !top.string.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            let b = obs.boundingBox
            return (OCRLine(text: top.string, box: CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height),
                            lean: b.width > 0.02 ? ((1 - obs.topRight.y) - (1 - obs.topLeft.y)) / max(0.02, obs.topRight.x - obs.topLeft.x) : 0), top.confidence)
        }
    }

    /// 2×2 overlapping tiles, each read at full size; boxes mapped back to the whole photo.
    private static func tiles(_ cg: CGImage) -> [(OCRLine, Float)] {
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        var out: [(OCRLine, Float)] = []
        for (tx, ty) in [(0.0, 0.0), (0.45, 0.0), (0.0, 0.45), (0.45, 0.45)] as [(CGFloat, CGFloat)] {
            let r = CGRect(x: tx * w, y: ty * h, width: 0.55 * w, height: 0.55 * h).integral
            guard let piece = cg.cropping(to: r) else { continue }
            for (l, c) in pass(piece) ?? [] {
                let b = l.box
                // Drop pieces cut by the tile edge; the neighbouring tile or the full read has them whole.
                if (b.minX < 0.01 && tx > 0) || (b.maxX > 0.99 && tx == 0) || (b.minY < 0.01 && ty > 0) || (b.maxY > 0.99 && ty == 0) { continue }
                out.append((OCRLine(text: l.text, box: CGRect(x: tx + b.minX * 0.55, y: ty + b.minY * 0.55, width: b.width * 0.55, height: b.height * 0.55), lean: l.lean), c))
            }
        }
        return out
    }

    /// Grey, evened out and sharpened: faint marker, glare and shadows read better.
    private static func enhanced(_ cg: CGImage) -> CGImage? {
        let ci = CIImage(cgImage: cg)
        let mono = ci.applyingFilter("CIColorControls", parameters: [kCIInputSaturationKey: 0, kCIInputContrastKey: 1.6])
        let even = mono.applyingFilter("CIHighlightShadowAdjust", parameters: ["inputHighlightAmount": 0.25, "inputShadowAmount": 0.6])
        let sharp = even.applyingFilter("CISharpenLuminance", parameters: [kCIInputSharpnessKey: 0.6])
        return ctx.createCGImage(sharp, from: ci.extent)
    }

    private static func scaled(_ cg: CGImage, by f: CGFloat) -> CGImage? {
        guard f > 1.05 else { return cg }
        let ci = CIImage(cgImage: cg).applyingFilter("CILanczosScaleTransform", parameters: [kCIInputScaleKey: f, kCIInputAspectRatioKey: 1])
        return ctx.createCGImage(ci, from: ci.extent.integral)
    }

    private static func overlap(_ a: CGRect, _ b: CGRect) -> CGFloat {
        let i = a.intersection(b); guard !i.isNull, i.width > 0, i.height > 0 else { return 0 }
        return (i.width * i.height) / min(a.width * a.height, b.width * b.height)
    }

    static func text(_ lines: [OCRLine]) -> String { lines.map(\.text).joined(separator: "\n") }

    // MARK: render

    /// Final flattened page: cleaned + rotated image with ink and stamps burned in.
    static func render(_ page: Page) -> UIImage {
        let base = page.cleaned
        let size = CGSize(width: base.size.width * base.scale, height: base.size.height * base.scale)
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: size, format: fmt).image { c in
            base.draw(in: CGRect(origin: .zero, size: size))
            if page.inkCanvas.width > 0, !page.ink.bounds.isEmpty {
                let s = size.width / page.inkCanvas.width
                let img = page.ink.image(from: CGRect(origin: .zero, size: page.inkCanvas), scale: s)
                img.draw(in: CGRect(origin: .zero, size: size))
            }
            for st in page.stamps { draw(st, in: size, context: c.cgContext) }
        }
    }

    static func draw(_ st: Stamp, in size: CGSize, context cg: CGContext) {
        let w = st.width * size.width
        switch st.kind {
        case .signature(let img):
            let h = w * img.size.height / max(1, img.size.width)
            img.draw(in: CGRect(x: st.center.x * size.width - w / 2, y: st.center.y * size.height - h / 2, width: w, height: h))
        case .text(let s):
            let fs = fontSize(for: s, width: w)
            let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: fs, weight: .regular), .foregroundColor: st.color]
            let sz = (s as NSString).size(withAttributes: attrs)
            (s as NSString).draw(at: CGPoint(x: st.center.x * size.width - sz.width / 2, y: st.center.y * size.height - sz.height / 2), withAttributes: attrs)
        }
    }

    /// Font size so `s` spans about `width` points.
    static func fontSize(for s: String, width: CGFloat) -> CGFloat {
        let probe = (s as NSString).size(withAttributes: [.font: UIFont.systemFont(ofSize: 100)])
        return max(6, 100 * width / max(1, probe.width))
    }

    // MARK: PDF

    struct PDFOptions { var searchable = true; var pageSize: PageSize = .auto; var maxWidth: CGFloat = 1600; var quality: CGFloat = 0.8 }

    /// Multi-page PDF. With `searchable`, each page gets an invisible text layer positioned over the
    /// recognized words, so find/select/copy work in Preview, Acrobat, Chrome and mail clients.
    static func pdf(_ pages: [Page], options: PDFOptions) -> Data? {
        guard !pages.isEmpty else { return nil }
        guard let (rendered, ocr) = ready(pages, searchable: options.searchable) else { return nil }
        return pdf(images: rendered, ocr: ocr, options: options)
    }

    /// Every page cleaned and read. nil once Stop is tapped.
    private static func ready(_ pages: [Page], searchable: Bool) -> ([UIImage], [[OCRLine]?])? {
        var pics: [UIImage] = [], ocr: [[OCRLine]?] = []
        for p in pages {
            if Task.isCancelled { return nil }
            let img = autoreleasepool { render(p) }
            pics.append(img); ocr.append(searchable ? (p.ocr ?? recognize(img)) : nil)
        }
        return (pics, ocr)
    }

    static func pdf(images: [UIImage], ocr: [[OCRLine]?], options: PDFOptions) -> Data? {
        let first = images.first.map { pageRect(for: $0, size: options.pageSize) } ?? CGRect(x: 0, y: 0, width: 612, height: 792)
        let fmt = UIGraphicsPDFRendererFormat()
        fmt.documentInfo = [kCGPDFContextCreator as String: "Tenzy Scan"]
        return UIGraphicsPDFRenderer(bounds: first, format: fmt).pdfData { ctx in
            for (i, img) in images.enumerated() {
                let box = pageRect(for: img, size: options.pageSize)
                ctx.beginPage(withBounds: box, pageInfo: [:])
                let small = img.resized(maxDimension: options.maxWidth)
                let jpegBacked = small.jpegData(compressionQuality: options.quality).flatMap(UIImage.init(data:)) ?? small
                let dest = fit(img.size, in: box.insetBy(dx: options.pageSize == .auto ? 0 : 18, dy: options.pageSize == .auto ? 0 : 18))
                jpegBacked.draw(in: dest)
                if let lines = ocr[i] { drawInvisible(lines, in: dest, on: ctx.cgContext) }
            }
        }
    }

    private static func pageRect(for img: UIImage, size: PageSize) -> CGRect {
        if let p = size.points { return CGRect(origin: .zero, size: p) }
        let w: CGFloat = 612
        return CGRect(x: 0, y: 0, width: w, height: (w * img.size.height / max(1, img.size.width)).rounded())
    }

    private static func fit(_ s: CGSize, in r: CGRect) -> CGRect {
        let k = min(r.width / s.width, r.height / s.height)
        let w = s.width * k, h = s.height * k
        return CGRect(x: r.midX - w / 2, y: r.midY - h / 2, width: w, height: h)
    }

    /// Core Text with text-drawing-mode "invisible": zero pixels, but the glyphs are in the content
    /// stream exactly where the words sit, so selection and search line up with the image.
    static func drawInvisible(_ lines: [OCRLine], in dest: CGRect, on cg: CGContext) {
        for l in lines where !l.text.isEmpty {
            let r = CGRect(x: dest.minX + l.box.minX * dest.width, y: dest.minY + l.box.minY * dest.height,
                           width: l.box.width * dest.width, height: l.box.height * dest.height)
            let fs = max(2, r.height * 0.8)
            let attr = NSAttributedString(string: l.text, attributes: [.font: UIFont.systemFont(ofSize: fs)])
            let line = CTLineCreateWithAttributedString(attr)
            var asc: CGFloat = 0, desc: CGFloat = 0
            let w = CGFloat(CTLineGetTypographicBounds(line, &asc, &desc, nil))
            guard w > 0 else { continue }
            cg.saveGState()
            cg.setTextDrawingMode(.invisible)
            cg.textMatrix = .identity
            cg.translateBy(x: r.minX, y: r.maxY - desc)
            cg.scaleBy(x: r.width / w, y: -1)
            CTLineDraw(line, cg)
            cg.restoreGState()
        }
    }

    /// Re-encode with a quality/size ladder until under `targetBytes`, keeping the text layer.
    static func pdfUnder(_ pages: [Page], targetBytes: Int, base: PDFOptions) -> Data? {
        guard let (rendered, ocr) = ready(pages, searchable: base.searchable) else { return nil }
        let ladder: [(CGFloat, CGFloat)] = [(1600, 0.8), (1400, 0.6), (1200, 0.5), (1000, 0.4), (800, 0.35), (640, 0.3), (480, 0.25)]
        for (w, q) in ladder {
            if Task.isCancelled { return nil }
            var o = base; o.maxWidth = min(o.maxWidth, w); o.quality = q
            if let d = pdf(images: rendered, ocr: ocr, options: o), d.count <= targetBytes { return d }
        }
        return nil
    }

    /// One PDF page as a picture, the way a reader shows it. 21 Dec: every tool drew pages its own way and none turned a
    /// page that is stored sideways with a "rotate" flag (most scanners do that), so such pages came out cut off and a
    /// signature landed somewhere else. PDFKit's own thumbnail knows about the flag and about a page whose corner isn't 0,0.
    static func renderPage(_ page: PDFPage, maxWidth: CGFloat, maxScale: CGFloat = 3) -> UIImage {
        let b = page.bounds(for: .mediaBox), shown = PDFOverlay.displaySize(page)
        let scale = min(maxScale, maxWidth / max(1, shown.width))
        let size = CGSize(width: max(1, (shown.width * scale).rounded()), height: max(1, (shown.height * scale).rounded()))
        let plain = page.rotation % 360 == 0 && b.origin == .zero
        let turned = plain ? nil : page.thumbnail(of: size, for: .mediaBox)
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: size, format: fmt).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
            if let turned { turned.draw(in: CGRect(origin: .zero, size: size)); return }
            c.cgContext.translateBy(x: 0, y: size.height); c.cgContext.scaleBy(x: scale, y: -scale)
            page.draw(with: .mediaBox, to: c.cgContext)
        }
    }

    /// Pages from an existing PDF, rendered crisp enough to re-OCR (capped width). Every page is in memory at once (about
    /// 13 MB each): only for a tool that really keeps them all. To show or read pages, use `PageImages`.
    static func importPDF(_ url: URL, maxWidth: CGFloat = 1600) -> [UIImage] {
        let access = url.startAccessingSecurityScopedResource(); defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let doc = PDFDocument(url: url), !doc.isLocked else { return [] }
        return (0..<doc.pageCount).compactMap { i in autoreleasepool { doc.page(at: i).map { renderPage($0, maxWidth: maxWidth) } } }
    }

    /// A PDF rebuilt from pictures of its pages, one page at a time so a long one never fills the memory.
    static func rebuilt(_ data: Data, maxWidth: CGFloat, searchable: Bool, read: ([OCRLine]) -> Void = { _ in }, progress: ((Double) -> Void)? = nil,
                        paint: (Int, CGSize, CGContext) -> Void = { _, _, _ in }) -> Data? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        let out = PDFDocument()
        var opts = PDFOptions(); opts.searchable = searchable; opts.maxWidth = maxWidth
        for i in 0..<doc.pageCount {
            let ok: Bool = autoreleasepool {
                guard let page = doc.page(at: i) else { return false }
                let clean = renderPage(page, maxWidth: maxWidth)
                let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
                let img = UIGraphicsImageRenderer(size: clean.size, format: fmt).image { c in clean.draw(at: .zero); paint(i, clean.size, c.cgContext) }
                let lines = searchable ? recognize(img) : nil
                if let lines { read(lines) }
                guard let one = pdf(images: [img], ocr: [lines], options: opts),
                      let made = PDFDocument(data: one)?.page(at: 0), let copy = made.copy() as? PDFPage else { return false }
                out.insert(copy, at: out.pageCount)
                return true
            }
            // A page that couldn't be made must not be dropped without a word: the person would send a short document.
            guard ok, !Task.isCancelled else { return nil }
            progress?(Double(i + 1) / Double(doc.pageCount))
        }
        return out.dataRepresentation()
    }

    /// Pull the text out of a PDF for the PDF → text converter: the embedded text layer when the PDF
    /// has one (fast and exact), otherwise OCR each rendered page so even a scanned PDF yields text.
    static func pdfText(_ data: Data, only: [Int]? = nil, progress: ((Double) -> Void)? = nil) -> String {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0 else { return "" }
        // Page by page: a contract with typed pages and two scanned ones came back without the scanned ones (24 Dec). A page with next to nothing typed
        // on it (a number, a stamp) is looked at as a picture too. Every page, however many: "Read the PDF's words" stopped at 20.
        let typed = (0..<doc.pageCount).map { (doc.page(at: $0)?.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
        let wanted = (only ?? Array(0..<doc.pageCount)).filter { typed.indices.contains($0) }
        if wanted.count == typed.count, typed.allSatisfy({ $0.count >= 20 }), let s = doc.string?.trimmingCharacters(in: .whitespacesAndNewlines) { return s }
        var out: [String] = []
        for (n, i) in wanted.enumerated() {
            if Task.isCancelled { return "" }
            if typed[i].count >= 20 { out.append(typed[i]); progress?(Double(n + 1) / Double(wanted.count)); continue }
            guard let page = doc.page(at: i) else { continue }
            let seen = autoreleasepool { TableGrid.bands(recognize(renderPage(page, maxWidth: 1600))).map { $0.map(\.text).joined(separator: "  ") }.joined(separator: "\n") }
            let t = seen.count > typed[i].count ? seen : typed[i]
            if !t.isEmpty { out.append(t) }
            progress?(Double(n + 1) / Double(wanted.count))
        }
        return out.joined(separator: "\n\n")
    }

    /// Render each page of a PDF to a standalone image for the PDF → image converter. Returns the
    /// encoded bytes per page — JPEG by default (small, universal) or PNG when `png` is set — using the
    /// same crisp, white-backed rasterization as `importPDF`. Empty only if the PDF can't be read.
    /// Which pages to convert: every page, the one on screen, or a from–to range (1-based, clamped, never empty).
    static func pageIndexes(all: Bool, current: Int, from: Int, to: Int, count: Int) -> [Int] {
        guard count > 0 else { return [] }
        if all { return Array(0..<count) }
        let a = max(1, min(from, to, count)), b = min(count, max(from, to, 1))
        return Array((a - 1)...(b - 1))
    }

    /// Image sizes by what the pictures are for. Width in pixels of a US Letter / A4 page.
    static let imageSizes: [(label: String, width: CGFloat)] = [("Small, for email", 1000), ("Sharp, for sharing", 1600), ("For printing (300 dpi)", 2550)]

    static func pdfToImages(_ data: Data, png: Bool = false, maxWidth: CGFloat = 1600, quality: CGFloat = 0.9, only: [Int]? = nil, progress: ((Double) -> Void)? = nil) -> [Data] {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0 else { return [] }
        var out: [Data] = []
        let wanted = (only ?? Array(0..<doc.pageCount)).filter { $0 >= 0 && $0 < doc.pageCount }
        for (n, i) in wanted.enumerated() {
            if Task.isCancelled { return [] }
            // One page's bitmap at a time: at 300 dpi a long document otherwise filled the memory.
            autoreleasepool {
                guard let page = doc.page(at: i) else { return }
                let img = renderPage(page, maxWidth: maxWidth, maxScale: 4.5)
                if let d = png ? img.pngData() : img.jpegData(compressionQuality: quality) { out.append(d) }
            }
            progress?(Double(n + 1) / Double(wanted.count))
        }
        return out
    }

    /// Too long or too heavy for the share sheet's small memory: over 25 pages or 15 MB.
    static func needsTheApp(_ u: URL) -> Bool {
        let bytes = (try? u.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
        return bytes > 15_000_000 || (PDFDocument(url: u)?.pageCount ?? 0) > 25
    }

    /// True redaction (see PDFRedactor). `boxes[i]` are the regions to hide on page i, normalized top-left (0...1). nil only if the
    /// PDF can't be read, or Stop was tapped.
    static func redact(_ data: Data, boxes: [[CGRect]], hidden: [String] = [], progress: ((Double) -> Void)? = nil) -> Data? {
        PDFRedactor.redact(data, boxes: boxes, hidden: hidden, progress: progress)
    }

    /// The pages under each other in one tall picture, to send as one thing. More pages than fit in a picture that every phone opens
    /// (16,000 dots high) go on in a next one; none is left out.
    static func longPictures(_ data: Data, png: Bool = false, width: CGFloat = 1000, only: [Int]? = nil, tallest: CGFloat = 16_000, progress: ((Double) -> Void)? = nil) -> [Data] {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return [] }
        let wanted = (only ?? Array(0..<doc.pageCount)).filter { $0 >= 0 && $0 < doc.pageCount }
        var groups: [[(page: Int, height: CGFloat)]] = [], used: CGFloat = 0
        for i in wanted {
            guard let p = doc.page(at: i) else { return [] }
            let s = PDFOverlay.displaySize(p), h = (width * s.height / max(1, s.width)).rounded()
            if groups.isEmpty || used + h > tallest { groups.append([(i, h)]); used = h } else { groups[groups.count - 1].append((i, h)); used += h }
        }
        var out: [Data] = [], done = 0
        for g in groups {
            if Task.isCancelled { return [] }
            let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1; fmt.opaque = true
            let one: Data? = autoreleasepool {
                let img = UIGraphicsImageRenderer(size: CGSize(width: width, height: g.reduce(0) { $0 + $1.height }), format: fmt).image { c in
                    UIColor.white.setFill(); c.fill(c.format.bounds)
                    var y: CGFloat = 0
                    for one in g {
                        autoreleasepool { if let p = doc.page(at: one.page) { renderPage(p, maxWidth: width, maxScale: 6).draw(in: CGRect(x: 0, y: y, width: width, height: one.height)) } }
                        y += one.height
                        if y < c.format.bounds.height { UIColor(white: 0.82, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: y - 1, width: width, height: 2)) }
                        done += 1; progress?(Double(done) / Double(wanted.count))
                    }
                }
                return png ? img.pngData() : img.jpegData(compressionQuality: 0.9)
            }
            guard let one else { return [] }
            out.append(one)
        }
        return out
    }

    // MARK: annotate

    /// A mark laid on a page. Every place is normalized top-left (0...1) to the page, so a mark drawn at one preview size lands in the
    /// same place in the file.
    struct Annotation: Equatable, @unchecked Sendable {
        enum Kind: Equatable {
            case highlight(CGRect), underline(CGRect), strike(CGRect)
            case stroke(points: [CGPoint], width: CGFloat)          // width: fraction of the page's width
            case arrow(from: CGPoint, to: CGPoint, width: CGFloat)
            case box(CGRect, width: CGFloat)
            case note(String, at: CGPoint, size: CGFloat)           // at: top left of the words; size: letter height, fraction of the page's width
        }
        var kind: Kind
        var color: UIColor
    }

    /// Marks put on a PDF for good. 24 Dec: every page used to become a picture first, so a sharp contract came out soft and its words were
    /// guessed again. The page is now carried over as it is and the marks are drawn on top, inside the page (not a layer a reader can
    /// switch off). A scanned page without words of its own gets them, so it can be searched. nil if the PDF can't be read.
    static func annotate(_ data: Data, marks: [[Annotation]], progress: ((Double) -> Void)? = nil) -> Data? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        let n = doc.pageCount
        return PDFOverlay.rewrite(data) { i, size, cg in
            autoreleasepool {
                if let page = doc.page(at: i), PDFSearchable.letters(page) < 20 {
                    drawInvisible(PDFSearchable.missing(page), in: CGRect(origin: .zero, size: size), on: cg)
                }
                for m in (i < marks.count ? marks[i] : []) { paint(m, in: size, context: cg) }
            }
            progress?(Double(i + 1) / Double(n))
        }
    }

    /// Paint one mark on a page of `size`, top left first. The same drawing is used on screen and in the file.
    static func paint(_ m: Annotation, in size: CGSize, context cg: CGContext) {
        func at(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x * size.width, y: p.y * size.height) }
        func full(_ r: CGRect) -> CGRect { CGRect(x: r.minX * size.width, y: r.minY * size.height, width: r.width * size.width, height: r.height * size.height) }
        cg.saveGState(); defer { cg.restoreGState() }
        cg.setStrokeColor(m.color.cgColor); cg.setLineCap(.round); cg.setLineJoin(.round)
        switch m.kind {
        case .highlight(let r):
            cg.setBlendMode(.multiply)   // yellow × black text ≈ black (text survives); × white ≈ yellow
            cg.setFillColor(m.color.withAlphaComponent(0.4).cgColor); cg.fill(full(r))
        case .underline(let r), .strike(let r):
            let f = full(r), y: CGFloat
            if case .underline = m.kind { y = f.maxY + f.height * 0.04 } else { y = f.midY + f.height * 0.06 }
            cg.setLineWidth(max(size.width * 0.0018, f.height * 0.09)); cg.move(to: CGPoint(x: f.minX, y: y)); cg.addLine(to: CGPoint(x: f.maxX, y: y)); cg.strokePath()
        case .stroke(let pts, let w):
            guard pts.count > 1 else { return }
            cg.setLineWidth(max(0.5, w * size.width)); cg.move(to: at(pts[0])); pts.dropFirst().forEach { cg.addLine(to: at($0)) }; cg.strokePath()
        case .arrow(let a, let b, let w):
            let from = at(a), to = at(b), line = max(0.5, w * size.width), turn = atan2(to.y - from.y, to.x - from.x)
            let head = min(max(line * 4.5, size.width * 0.018), hypot(to.x - from.x, to.y - from.y) * 0.6)
            cg.setLineWidth(line); cg.move(to: from); cg.addLine(to: to)
            for side in [CGFloat.pi * 0.82, -CGFloat.pi * 0.82] { cg.move(to: to); cg.addLine(to: CGPoint(x: to.x + cos(turn + side) * head, y: to.y + sin(turn + side) * head)) }
            cg.strokePath()
        case .box(let r, let w):
            cg.setLineWidth(max(0.5, w * size.width)); cg.stroke(full(r))
        case .note(let words, let p, let s):
            let o = at(p), f = UIFont.systemFont(ofSize: max(4, s * size.width), weight: .semibold)
            UIGraphicsPushContext(cg); defer { UIGraphicsPopContext() }
            (words as NSString).draw(with: CGRect(x: o.x, y: o.y, width: max(20, size.width - o.x - size.width * 0.02), height: max(20, size.height - o.y)),
                                     options: [.usesLineFragmentOrigin], attributes: [.font: f, .foregroundColor: m.color], context: nil)
        }
    }

    /// New marks with the ones already there. Marking the same words twice doesn't make them darker (four times over, yellow came out brown):
    /// a highlight that meets one of the same colour on its line becomes one with it.
    static func with(_ new: [Annotation], on old: [Annotation]) -> [Annotation] {
        var out = old
        for var m in new {
            if case .highlight(var r) = m.kind {
                out.removeAll { o in
                    guard case .highlight(let q) = o.kind, o.color == m.color, q.insetBy(dx: -0.002, dy: 0).intersects(r), min(q.maxY, r.maxY) - max(q.minY, r.minY) > 0.6 * max(q.height, r.height) else { return false }
                    r = r.union(q); return true
                }
                m.kind = .highlight(r)
            }
            out.append(m)
        }
        return out
    }

    /// A finger's sweep laid on the lines of writing it went over, the way marking words works in every reader: from where it began to the end of
    /// that line, whole lines between, and up to where it ended. No writing there: just the box that was drawn.
    static func onLines(from a: CGPoint, to b: CGPoint, lines: [OCRLine]) -> [CGRect] {
        let (top, end) = a.y <= b.y ? (a, b) : (b, a)
        let swept = CGRect(x: min(a.x, b.x), y: top.y, width: abs(a.x - b.x), height: end.y - top.y)
        let hit = lines.filter { l in
            let r = l.box; guard r.maxX > swept.minX, r.minX < swept.maxX else { return false }
            return (top.y >= r.minY && top.y <= r.maxY) || (end.y >= r.minY && end.y <= r.maxY) || (r.midY > top.y && r.midY < end.y)
        }.sorted { $0.box.midY < $1.box.midY }
        guard let first = hit.first, let last = hit.last else { return swept.width > 0.01 && swept.height > 0.004 ? [swept] : [] }
        // One row of writing (also when it came in pieces): from finger to finger.
        if last.box.midY - first.box.midY < first.box.height * 0.6 {
            return hit.compactMap { l in let x = max(l.box.minX, swept.minX), e = min(l.box.maxX, swept.maxX); return e - x > 0.004 ? CGRect(x: x, y: l.box.minY, width: e - x, height: l.box.height) : nil }
        }
        return hit.compactMap { l in
            let isFirst = abs(l.box.midY - first.box.midY) < first.box.height * 0.6, isLast = abs(l.box.midY - last.box.midY) < last.box.height * 0.6
            let x = isFirst ? max(l.box.minX, top.x) : l.box.minX, e = isLast ? min(l.box.maxX, end.x) : l.box.maxX
            return e - x > 0.004 ? CGRect(x: x, y: l.box.minY, width: e - x, height: l.box.height) : nil
        }
    }

    /// Split a finished PDF into the given 1-based inclusive page ranges ("1-3", "4", "5-").
    static func split(_ data: Data, ranges spec: String) -> [Data] {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0 else { return [] }
        let n = doc.pageCount
        var parts: [ClosedRange<Int>] = []
        for piece in spec.split(separator: ",") {
            let t = piece.trimmingCharacters(in: .whitespaces)
            if t.isEmpty { continue }
            if t.contains("-") {
                let bits = t.split(separator: "-", omittingEmptySubsequences: false).map { Int($0.trimmingCharacters(in: .whitespaces)) }
                let lo = bits.first?.flatMap { $0 } ?? 1, hi = (bits.count > 1 ? bits[1] : nil) ?? n
                if lo >= 1, hi <= n, lo <= hi { parts.append(lo...hi) }
            } else if let p = Int(t), p >= 1, p <= n { parts.append(p...p) }
        }
        if parts.isEmpty { parts = (1...n).map { $0...$0 } }   // "each page separately"
        return parts.compactMap { r in
            let d = PDFDocument()
            for p in r { if let pg = doc.page(at: p - 1) { d.insert(pg, at: d.pageCount) } }
            return d.dataRepresentation()
        }
    }

    // MARK: saved signature

    private static let sigKey = "tenzy.scan.signature.png"
    static var savedSignature: UIImage? {
        get {
            // Kept in the App Group so a tool run from the share sheet can sign too. A signature saved before
            // that move is copied across the first time it is read.
            let g = AppGroup.defaults
            if g.data(forKey: sigKey) == nil, let old = UserDefaults.standard.data(forKey: sigKey) { g.set(old, forKey: sigKey) }
            guard let img = g.data(forKey: sigKey).flatMap(UIImage.init(data:)) else { return nil }
            // A blank signature saved by the old dark-mode bug (white ink): drop it so the person is asked to sign again.
            if inkCoverage(img) < 0.004 { clearSignature(); return nil }
            return img
        }
    }
    /// Trim a PencilKit drawing to its ink and keep it as a transparent PNG.
    static func saveSignature(_ drawing: PKDrawing) -> UIImage? {
        // A dot or a stray tap isn't a signature.
        guard !drawing.strokes.isEmpty, drawing.bounds.width >= 30 || drawing.bounds.height >= 30 else { return nil }
        let b = drawing.bounds.insetBy(dx: -8, dy: -8)
        // Render in light mode: in dark mode PencilKit draws black ink as white, which saved an invisible signature.
        var img = UIImage()
        UITraitCollection(userInterfaceStyle: .light).performAsCurrent { img = drawing.image(from: b, scale: 3) }
        guard inkCoverage(img) > 0.004 else { return nil }   // never keep a blank one
        AppGroup.defaults.set(img.pngData(), forKey: sigKey)
        return img
    }
    /// Keep a signature drawn or typed on the pad (any pen colour). nil for a blank or a dot.
    static func saveSignature(image img: UIImage) -> UIImage? {
        guard max(img.size.width, img.size.height) >= 40, visibleInk(img) > 0.004 else { return nil }
        AppGroup.defaults.set(img.pngData(), forKey: sigKey)
        return img
    }
    /// Share of the picture covered by ink of any colour.
    static func visibleInk(_ img: UIImage) -> Double {
        guard let cg = img.cgImage else { return 0 }
        let w = min(cg.width, 300), h = max(1, Int(Double(cg.height) * Double(w) / Double(max(cg.width, 1))))
        var buf = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &buf, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return 0 }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var n = 0
        for i in stride(from: 3, to: buf.count, by: 4) where buf[i] > 100 { n += 1 }
        return Double(n) / Double(w * h)
    }
    /// Share of the picture that is dark, visible ink (not white, not see-through).
    static func inkCoverage(_ img: UIImage) -> Double {
        guard let cg = img.cgImage else { return 0 }
        let w = min(cg.width, 300), h = max(1, Int(Double(cg.height) * Double(w) / Double(max(cg.width, 1))))
        var buf = [UInt8](repeating: 0, count: w * h * 4)
        guard let ctx = CGContext(data: &buf, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return 0 }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        var dark = 0
        for i in stride(from: 0, to: buf.count, by: 4) where buf[i + 3] > 100 {
            let a = Double(buf[i + 3]) / 255
            let lum = (Double(buf[i]) + Double(buf[i + 1]) + Double(buf[i + 2])) / 3 / max(a, 0.01)
            if lum < 140 { dark += 1 }
        }
        return Double(dark) / Double(w * h)
    }

    static func clearSignature() { UserDefaults.standard.removeObject(forKey: sigKey); AppGroup.defaults.removeObject(forKey: sigKey) }
}

extension UIImage {
    /// Rotate by quarter turns clockwise, re-rasterizing so `.cgImage` is upright.
    func rotated(quarterTurns: Int) -> UIImage {
        let q = ((quarterTurns % 4) + 4) % 4
        guard q != 0 else { return self }
        let src = normalizedUp()
        let w = src.size.width * src.scale, h = src.size.height * src.scale
        let out = (q % 2 == 1) ? CGSize(width: h, height: w) : CGSize(width: w, height: h)
        let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
        return UIGraphicsImageRenderer(size: out, format: fmt).image { c in
            let cg = c.cgContext
            cg.translateBy(x: out.width / 2, y: out.height / 2)
            cg.rotate(by: CGFloat(q) * .pi / 2)
            src.draw(in: CGRect(x: -w / 2, y: -h / 2, width: w, height: h))
        }
    }
}

/// Several PDFs made in one go, joined into one file in order. Used wherever a tool hands back 2+ PDFs (the run
/// screen for every ready-made and built tool, and the Share sheet), so the person can choose one PDF or many.
enum PDFMerge {
    /// True when every file is a PDF that can be joined (2 or more, none locked with a password).
    static func canMerge(_ urls: [URL]) -> Bool {
        guard urls.count > 1, urls.allSatisfy({ $0.pathExtension.lowercased() == "pdf" }) else { return false }
        return urls.allSatisfy { u in PDFDocument(url: u).map { !$0.isLocked && $0.pageCount > 0 } ?? false }
    }

    /// The pages of every file, in order, as one PDF written next to them. Nil if any file can't be read.
    static func merge(_ urls: [URL], name: String) -> URL? {
        let out = PDFDocument()
        for u in urls {
            guard let doc = PDFDocument(url: u), !doc.isLocked else { return nil }
            for i in 0..<doc.pageCount { if let p = doc.page(at: i)?.copy() as? PDFPage { out.insert(p, at: out.pageCount) } }
        }
        guard out.pageCount > 0, let dir = urls.first?.deletingLastPathComponent() else { return nil }
        let safe = name.replacingOccurrences(of: "/", with: "-").trimmingCharacters(in: .whitespaces)
        let url = dir.appendingPathComponent((safe.isEmpty ? "Combined" : safe) + ".pdf")
        guard out.write(to: url) else { return nil }
        return url
    }

    static func pageCount(_ url: URL) -> Int { PDFDocument(url: url)?.pageCount ?? 0 }
}

/// A PDF's pages as pictures, made one at a time when asked for and only a few kept, so opening a 300-page PDF is
/// instant and never fills the memory. Used exactly like an array of pictures.
struct PageImages: RandomAccessCollection, @unchecked Sendable {
    private final class Store {
        var doc: PDFDocument?, drawn = 0; let data: Data?, fixed: [UIImage], width: CGFloat, cache = NSCache<NSNumber, UIImage>(), lock = NSLock()
        init(doc: PDFDocument?, data: Data?, fixed: [UIImage], width: CGFloat, keep: Int) { self.doc = doc; self.data = data; self.fixed = fixed; self.width = width; cache.countLimit = keep }
    }
    private let store: Store
    let count: Int
    var startIndex: Int { 0 }
    var endIndex: Int { count }

    /// nil when the PDF can't be read, is locked or has no pages (see `PDFOpen.problem`).
    init?(_ data: Data, maxWidth: CGFloat = 1600, keep: Int = 4) {
        guard let d = PDFDocument(data: data), !d.isLocked, d.pageCount > 0 else { return nil }
        store = Store(doc: d, data: data, fixed: [], width: maxWidth, keep: keep); count = d.pageCount
    }
    init(images: [UIImage]) { store = Store(doc: nil, data: nil, fixed: images, width: 0, keep: 1); count = images.count }

    subscript(i: Int) -> UIImage {
        guard let data = store.data else { return store.fixed[i] }
        store.lock.lock(); defer { store.lock.unlock() }
        if let had = store.cache.object(forKey: i as NSNumber) { return had }
        // An opened PDF keeps the pictures of every page it has drawn; opened again now and then, it lets go of them.
        store.drawn += 1
        if store.drawn % 8 == 0 { autoreleasepool { if let again = PDFDocument(data: data), !again.isLocked { store.doc = again } } }
        let img = autoreleasepool { store.doc?.page(at: i).map { DocEngine.renderPage($0, maxWidth: store.width) } } ?? UIImage()
        store.cache.setObject(img, forKey: i as NSNumber)
        return img
    }
}

/// Why a PDF can't be opened, in words. The same everywhere, so no tool just stays as it was when handed a bad one.
enum PDFOpen {
    static func problem(_ data: Data?) -> String {
        guard let data, let d = PDFDocument(data: data) else { return "Couldn't open that PDF." }
        return d.isLocked ? "That PDF is password-locked — remove the password with Protect first." : "That PDF has no pages Tenzy can read."
    }
}
