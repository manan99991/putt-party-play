import PDFKit
import UIKit

/// Is this page nothing but typed words and lines, every one of them to be seen? Only then does Redact take it over as it is, once something in
/// the file is hidden. Anything that could hold more than it shows (a picture, a layer, notes to itself, words that are invisible, covered,
/// outside the page or written over) makes it unsure, and an unsure page is made afresh as a picture. 24 Dec.
enum PDFPlain {
    /// Layers can be switched off, and what is on them isn't seen.
    static func layers(_ doc: PDFDocument) -> Bool {
        guard let c = doc.documentRef?.catalog else { return true }
        var d: CGPDFDictionaryRef?; return CGPDFDictionaryGetDictionary(c, "OCProperties", &d)
    }

    /// Where each letter of `page.string` stands, as the page is shown (from the bottom). PDFKit's own answer doesn't count the line breaks that
    /// are in the string, so asked plainly it slips by one letter with every line (seen 24 Dec: "two sets" came apart as "two s" and "ets").
    /// Both ways of counting are tried and the one that keeps words together is taken, should a later iPhone count differently.
    static func letters(_ page: PDFPage, _ s: NSString) -> [CGRect] {
        let turn = page.transform(for: .mediaBox); var breaks = 0, plain: [CGRect] = [], skipped: [CGRect] = []
        plain.reserveCapacity(s.length); skipped.reserveCapacity(s.length)
        for i in 0..<s.length {
            let c = s.character(at: i), cut = c == 10 || c == 13
            plain.append(cut ? .zero : page.characterBounds(at: i).applying(turn))
            if cut { breaks += 1; skipped.append(.zero) } else { skipped.append(breaks == 0 ? plain[i] : page.characterBounds(at: i - breaks).applying(turn)) }
        }
        guard breaks > 0 else { return plain }
        return apart(plain, s) < apart(skipped, s) ? plain : skipped
    }
    /// How many letters have no place, or stand far from the letter before them in the same word.
    static func apart(_ b: [CGRect], _ s: NSString) -> Int {
        var n = 0, last: CGRect?
        for i in 0..<s.length {
            guard let u = UnicodeScalar(s.character(at: i)), !CharacterSet.whitespacesAndNewlines.contains(u) else { last = nil; continue }
            let r = b[i]; guard r.width > 0, r.height > 0 else { n += 1; last = nil; continue }
            if let l = last { let far = max(l.height, l.width, r.height, r.width); if abs(r.midY - l.midY) > far || abs(r.midX - l.midX) > far * 2 { n += 1 } }
            last = r
        }
        return n
    }

    static func page(_ page: PDFPage) -> Bool {
        guard let raw = page.pageRef, let d = raw.dictionary else { return false }
        let media = page.bounds(for: .mediaBox), crop = page.bounds(for: .cropBox)
        guard abs(media.minX - crop.minX) < 0.5, abs(media.minY - crop.minY) < 0.5, abs(media.width - crop.width) < 0.5, abs(media.height - crop.height) < 0.5 else { return false }
        for k in ["Metadata", "PieceInfo", "Thumb", "AF"] { var o: CGPDFObjectRef?; if CGPDFDictionaryGetObject(d, k, &o) { return false } }
        guard page.annotations.allSatisfy({ $0.type == "Link" }), bag(d), scan(raw, media) else { return false }
        return seen(page)
    }

    /// Fonts and colours only: no pictures, drawings, patterns, layers or masks, used or not.
    private static func bag(_ page: CGPDFDictionaryRef) -> Bool {
        func dict(_ d: CGPDFDictionaryRef, _ k: String) -> CGPDFDictionaryRef? { var x: CGPDFDictionaryRef?; return CGPDFDictionaryGetDictionary(d, k, &x) ? x : nil }
        var d = page, res = dict(d, "Resources"), up = 0
        while res == nil, up < 20, let p = dict(d, "Parent") { d = p; res = dict(d, "Resources"); up += 1 }
        guard let res else { return true }       // nothing to draw with: an empty page
        for k in ["XObject", "Pattern", "Shading", "Properties"] { if let x = dict(res, k), CGPDFDictionaryGetCount(x) > 0 { return false } }
        var ok = true
        if let g = dict(res, "ExtGState") {
            CGPDFDictionaryApplyBlock(g, { _, o, _ in
                var s: CGPDFDictionaryRef?, m: CGPDFDictionaryRef?
                if CGPDFObjectGetValue(o, .dictionary, &s), let s, CGPDFDictionaryGetDictionary(s, "SMask", &m) { ok = false }
                return ok
            }, nil)
        }
        if let f = dict(res, "Font") {
            CGPDFDictionaryApplyBlock(f, { _, o, _ in
                var s: CGPDFDictionaryRef?, n: UnsafePointer<CChar>?
                if CGPDFObjectGetValue(o, .dictionary, &s), let s, CGPDFDictionaryGetName(s, "Subtype", &n), let n, String(cString: n) == "Type3" { ok = false }
                return ok
            }, nil)
        }
        return ok
    }

    private final class Pen {
        var unsure = false, ctm = CGAffineTransform.identity, line = CGAffineTransform.identity, lead: CGFloat = 0, mode = 0, shown = 0
        var kept: [(CGAffineTransform, CGFloat, Int)] = []
        let page: CGRect
        init(_ page: CGRect) { self.page = page.insetBy(dx: -1, dy: -1) }
        func show() { shown += 1; if mode > 2 || !page.contains(CGPoint.zero.applying(line.concatenating(ctm))) { unsure = true } }
        func next(_ x: CGFloat, _ y: CGFloat) { line = CGAffineTransform(translationX: x, y: y).concatenating(line) }
    }
    private static func pen(_ i: UnsafeMutableRawPointer?) -> Pen { Unmanaged<Pen>.fromOpaque(i!).takeUnretainedValue() }
    private static func numbers(_ s: CGPDFScannerRef, _ n: Int) -> [CGFloat]? {
        var out: [CGFloat] = []
        for _ in 0..<n { var v: CGPDFReal = 0; guard CGPDFScannerPopNumber(s, &v) else { return nil }; out.append(CGFloat(v)) }
        return out.reversed()
    }
    private static func matrix(_ s: CGPDFScannerRef) -> CGAffineTransform? { numbers(s, 6).map { CGAffineTransform(a: $0[0], b: $0[1], c: $0[2], d: $0[3], tx: $0[4], ty: $0[5]) } }

    /// The page's own drawing orders, read through: every word is written visibly and begins inside the page, and nothing is drawn that isn't a line or a word.
    private static func scan(_ page: CGPDFPage, _ media: CGRect) -> Bool {
        guard let t = CGPDFOperatorTableCreate() else { return false }
        defer { CGPDFOperatorTableRelease(t) }
        for op in ["Do", "sh", "EI", "BI", "d0", "d1"] { CGPDFOperatorTableSetCallback(t, op) { _, i in PDFPlain.pen(i).unsure = true } }
        // A mark that carries words of its own ("read this instead") or belongs to a layer.
        for op in ["BDC", "DP"] {
            CGPDFOperatorTableSetCallback(t, op) { s, i in
                var d: CGPDFDictionaryRef?
                guard CGPDFScannerPopDictionary(s, &d), let d else { PDFPlain.pen(i).unsure = true; return }
                for k in ["ActualText", "Alt", "E", "Contents", "OC"] { var o: CGPDFObjectRef?; if CGPDFDictionaryGetObject(d, k, &o) { PDFPlain.pen(i).unsure = true } }
            }
        }
        CGPDFOperatorTableSetCallback(t, "q") { _, i in let p = PDFPlain.pen(i); p.kept.append((p.ctm, p.lead, p.mode)) }
        CGPDFOperatorTableSetCallback(t, "Q") { _, i in let p = PDFPlain.pen(i); if let k = p.kept.popLast() { (p.ctm, p.lead, p.mode) = k } }
        CGPDFOperatorTableSetCallback(t, "cm") { s, i in let p = PDFPlain.pen(i); if let m = PDFPlain.matrix(s) { p.ctm = m.concatenating(p.ctm) } else { p.unsure = true } }
        CGPDFOperatorTableSetCallback(t, "BT") { _, i in PDFPlain.pen(i).line = .identity }
        CGPDFOperatorTableSetCallback(t, "Tm") { s, i in let p = PDFPlain.pen(i); if let m = PDFPlain.matrix(s) { p.line = m } else { p.unsure = true } }
        CGPDFOperatorTableSetCallback(t, "Td") { s, i in let p = PDFPlain.pen(i); if let n = PDFPlain.numbers(s, 2) { p.next(n[0], n[1]) } else { p.unsure = true } }
        CGPDFOperatorTableSetCallback(t, "TD") { s, i in let p = PDFPlain.pen(i); if let n = PDFPlain.numbers(s, 2) { p.lead = -n[1]; p.next(n[0], n[1]) } else { p.unsure = true } }
        CGPDFOperatorTableSetCallback(t, "T*") { _, i in let p = PDFPlain.pen(i); p.next(0, -p.lead) }
        CGPDFOperatorTableSetCallback(t, "TL") { s, i in let p = PDFPlain.pen(i); if let n = PDFPlain.numbers(s, 1) { p.lead = n[0] } else { p.unsure = true } }
        CGPDFOperatorTableSetCallback(t, "Tr") { s, i in let p = PDFPlain.pen(i); if let n = PDFPlain.numbers(s, 1) { p.mode = Int(n[0]) } else { p.unsure = true } }
        for op in ["Tj", "TJ"] { CGPDFOperatorTableSetCallback(t, op) { _, i in PDFPlain.pen(i).show() } }
        for op in ["'", "\""] { CGPDFOperatorTableSetCallback(t, op) { _, i in let p = PDFPlain.pen(i); p.next(0, -p.lead); p.show() } }
        let content = CGPDFContentStreamCreateWithPage(page); defer { CGPDFContentStreamRelease(content) }
        let p = Pen(media), s = CGPDFScannerCreate(content, t, Unmanaged.passUnretained(p).toOpaque()); defer { CGPDFScannerRelease(s) }
        return withExtendedLifetime(p) { CGPDFScannerScan(s) } && !p.unsure
    }

    /// Every letter of the page's own text leaves a mark where it stands, and no two words stand in the same place.
    private static func seen(_ page: PDFPage) -> Bool {
        guard let s = page.string as NSString? else { return true }
        guard s.length <= 20_000, s.range(of: "\u{FFFD}").location == NSNotFound else { return false }
        let img = DocEngine.renderPage(page, maxWidth: 1600)
        guard let cg = img.cgImage else { return false }
        let w = cg.width, h = cg.height; var px = [UInt8](repeating: 0, count: w * h)
        guard let c = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return false }
        c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        let shown = PDFOverlay.displaySize(page), at = letters(page, s), kx = CGFloat(w) / shown.width, ky = CGFloat(h) / shown.height
        var word = CGRect.null, words: [CGRect] = []
        func end() { if !word.isNull { words.append(word) }; word = .null }
        for i in 0..<s.length {
            guard let u = UnicodeScalar(s.character(at: i)) else { return false }
            if CharacterSet.whitespacesAndNewlines.contains(u) || u.value == 0 { end(); continue }
            let b = at[i]
            guard b.width > 0.1, b.height > 0.1 else { return false }
            let x0 = max(0, Int(b.minX * kx)), x1 = min(w - 1, Int(b.maxX * kx)), y0 = max(0, Int((shown.height - b.maxY) * ky)), y1 = min(h - 1, Int((shown.height - b.minY) * ky))
            guard x0 <= x1, y0 <= y1 else { return false }
            var low = 255, high = 0
            for y in y0...y1 { for x in x0...x1 { let v = Int(px[y * w + x]); low = min(low, v); high = max(high, v) } }
            guard high - low >= 40 else { return false }
            word = word.union(b)
        }
        end()
        for (i, a) in words.enumerated() { for b in words[(i + 1)...] {
            let c = a.intersection(b); if !c.isNull, c.width * c.height > min(a.width * a.height, b.width * b.height) * 0.4 { return false }
        } }
        return true
    }
}
