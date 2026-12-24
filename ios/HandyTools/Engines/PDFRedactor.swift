import UIKit
import PDFKit
import Vision
import NaturalLanguage

/// Blacking out that really removes. A page with something hidden on it is drawn afresh as a picture with the black already in it, and that
/// picture is all that goes into the new file: not the page's words, pictures, links, notes, form values or hidden text. Its words are read again
/// from the blacked-out picture, so what can still be seen can still be searched.
///
/// 24 Dec: the other pages used to become pictures as well. They now go over as they are, with these taken off: the file's own details (author,
/// title, dates), its list of contents, notes, form values and attachments (none is ever copied), and links that name something hidden. A page
/// that carries more than it shows (many programs let all pages share one bag of pictures, so a hidden page's picture would travel along on a
/// page nobody touched) is made afresh too.
enum PDFRedactor {
    static func redact(_ data: Data, boxes: [[CGRect]], hidden: [String] = [], progress: ((Double) -> Void)? = nil) -> Data? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        let any = boxes.contains { !$0.isEmpty }
        // What is under the boxes in the page's own text, with whatever the caller knows of.
        var words = Set(hidden.map(RedactFinder.norm).filter { $0.count >= 4 })
        for i in 0..<min(boxes.count, doc.pageCount) where !boxes[i].isEmpty {
            guard let p = doc.page(at: i) else { continue }
            for w in under(p, boxes[i]) where w.count >= 4 { words.insert(w) }
        }
        guard let first = make(doc, boxes: boxes, words: words, all: false, progress: progress) else { return nil }
        // Read back: a hidden word in anything but a page's visible content means something came along that shouldn't. Then no page is trusted.
        if any, let inside = PDFInside.read(first), inside.said.contains(where: { s in let n = RedactFinder.norm(s); return words.contains { n.contains($0) } }) {
            print("UPG| redact: a hidden word came along inside the file; every page made afresh")
            return make(doc, boxes: boxes, words: words, all: true, progress: progress)
        }
        return first
    }

    private static func make(_ doc: PDFDocument, boxes: [[CGRect]], words: Set<String>, all: Bool, progress: ((Double) -> Void)?) -> Data? {
        let out = NSMutableData()
        var box = CGRect(x: 0, y: 0, width: 612, height: 792)
        guard let consumer = CGDataConsumer(data: out as CFMutableData), let ctx = CGContext(consumer: consumer, mediaBox: &box, [kCGPDFContextCreator as String: "Tenzy"] as CFDictionary) else { return nil }
        for i in 0..<doc.pageCount {
            if Task.isCancelled { return nil }
            let made: Bool = autoreleasepool {
                guard let page = doc.page(at: i) else { return false }
                let size = PDFOverlay.displaySize(page), mine = i < boxes.count ? boxes[i] : []
                var media = CGRect(origin: .zero, size: size)
                ctx.beginPDFPage([kCGPDFContextMediaBox as String: NSData(bytes: &media, length: MemoryLayout<CGRect>.size)] as CFDictionary)
                defer { ctx.endPDFPage() }
                if !all, mine.isEmpty, let raw = page.pageRef, !PDFInside.carriesMore(raw) {
                    PDFOverlay.carryLinks(page, index: i, of: doc, size: size, to: ctx, drop: { a in let n = RedactFinder.norm(a); return words.contains { n.contains($0) } })
                    ctx.saveGState()
                    if page.rotation % 360 != 0 || page.bounds(for: .mediaBox).origin != .zero {
                        ctx.concatenate(raw.getDrawingTransform(.mediaBox, rect: media, rotate: 0, preserveAspectRatio: true))
                    }
                    ctx.drawPDFPage(raw)
                    for a in page.annotations where a.shouldDisplay && a.type != "Popup" { a.draw(with: .mediaBox, in: ctx) }
                    ctx.restoreGState()
                    return true
                }
                // About 200 dots an inch: sharp on paper.
                let clean = DocEngine.renderPage(page, maxWidth: min(3400, max(1600, size.width * 200 / 72)), maxScale: 6)
                let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1; fmt.opaque = true
                let img = UIGraphicsImageRenderer(size: clean.size, format: fmt).image { c in
                    clean.draw(at: .zero); UIColor.black.setFill()
                    for b in mine { c.fill(CGRect(x: b.minX * clean.size.width, y: b.minY * clean.size.height, width: b.width * clean.size.width, height: b.height * clean.size.height).integral) }
                }
                guard let jpeg = img.jpegData(compressionQuality: 0.88), let src = CGDataProvider(data: jpeg as CFData),
                      let pic = CGImage(jpegDataProviderSource: src, decode: nil, shouldInterpolate: true, intent: .defaultIntent) else { return false }
                ctx.draw(pic, in: media)
                ctx.saveGState(); ctx.translateBy(x: 0, y: size.height); ctx.scaleBy(x: 1, y: -1)
                // Nothing that stands under a box is written down, whatever the reader thinks it saw at its edge.
                DocEngine.drawInvisible(DocEngine.recognize(img).filter { l in !mine.contains { RedactFinder.covered(l.box, by: $0) > 0.5 } }, in: media, on: ctx)
                ctx.restoreGState()
                return true
            }
            guard made else { return nil }
            progress?(Double(i + 1) / Double(doc.pageCount))
        }
        ctx.closePDF()
        return out as Data
    }

    /// The words of the page's own text under the boxes, plain (see RedactFinder.norm).
    static func under(_ page: PDFPage, _ boxes: [CGRect]) -> [String] {
        let shown = PDFOverlay.displaySize(page), back = page.transform(for: .mediaBox).inverted()
        return boxes.flatMap { b -> [String] in
            let r = CGRect(x: b.minX * shown.width, y: (1 - b.maxY) * shown.height, width: b.width * shown.width, height: b.height * shown.height).applying(back)
            return (page.selection(for: r)?.string ?? "").split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }.filter { !$0.isEmpty }
        }
    }

    // MARK: a word everywhere

    /// Where a word or a name stands on every page: in the page's own text, and in what the reader sees (scans, pictures). Whole words only, so
    /// "Ann" doesn't take a piece out of "Annual". nil for a page that couldn't be looked at.
    static func places(of term: String, in data: Data, progress: ((Double) -> Void)? = nil) -> [[CGRect]?] {
        let t = term.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let doc = PDFDocument(data: data), !doc.isLocked, t.count >= 2 else { return [] }
        var out = [[CGRect]?](repeating: [], count: doc.pageCount)
        for hit in doc.findString(t, withOptions: [.caseInsensitive, .diacriticInsensitive]) {
            for page in hit.pages {
                let i = doc.index(for: page); guard out.indices.contains(i) else { continue }
                if hit.numberOfTextRanges(on: page) > 0, let words = page.string as NSString? {
                    let r = hit.range(at: 0, on: page)
                    if r.location != NSNotFound, NSMaxRange(r) <= words.length, !whole(words, r) { continue }
                }
                let shown = PDFOverlay.displaySize(page), turn = page.transform(for: .mediaBox)
                for line in hit.selectionsByLine() where line.pages.contains(page) {
                    let r = line.bounds(for: page).applying(turn)
                    guard r.width > 0.5, r.height > 0.5 else { continue }
                    out[i]?.append(roomy(CGRect(x: r.minX / shown.width, y: 1 - r.maxY / shown.height, width: r.width / shown.width, height: r.height / shown.height)))
                }
            }
        }
        for i in 0..<doc.pageCount {
            if Task.isCancelled { return [] }
            autoreleasepool {
                guard let page = doc.page(at: i) else { out[i] = nil; return }
                guard let seen = places(of: t, on: DocEngine.renderPage(page, maxWidth: 2200)) else { if out[i]?.isEmpty != false { out[i] = nil }; return }
                for s in seen where !(out[i] ?? []).contains(where: { RedactFinder.covered(s, by: $0) > 0.6 }) { out[i]?.append(s) }
            }
            progress?(Double(i + 1) / Double(doc.pageCount))
        }
        return out
    }

    /// The same on one picture. The reader is asked where in its line the word stands; when it can't say, the whole line is taken.
    static func places(of term: String, on img: UIImage) -> [CGRect]? {
        guard let cg = img.normalizedUp().cgImage else { return nil }
        let req = VNRecognizeTextRequest()
        req.recognitionLevel = .accurate; req.usesLanguageCorrection = false; req.automaticallyDetectsLanguage = true; req.minimumTextHeight = 0.006
        var out: [CGRect] = []
        if (try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])) != nil, let read = req.results, !read.isEmpty {
            for line in read {
                guard let top = line.topCandidates(1).first else { continue }
                for r in ranges(of: term, in: top.string) {
                    let b = (try? top.boundingBox(for: r))?.boundingBox ?? line.boundingBox
                    out.append(roomy(CGRect(x: b.minX, y: 1 - b.maxY, width: b.width, height: b.height)))
                }
            }
            return out
        }
        guard let lines = RedactFinder.read(img) else { return nil }
        return lines.filter { !ranges(of: term, in: $0.text).isEmpty }.map { roomy($0.box) }
    }

    static func ranges(of term: String, in s: String) -> [Range<String.Index>] {
        var out: [Range<String.Index>] = [], from = s.startIndex
        while from < s.endIndex, let r = s.range(of: term, options: [.caseInsensitive, .diacriticInsensitive], range: from..<s.endIndex) {
            let before = r.lowerBound > s.startIndex ? s[s.index(before: r.lowerBound)] : " ", after = r.upperBound < s.endIndex ? s[r.upperBound] : " "
            if !joins(before, s[r.lowerBound]), !joins(s[s.index(before: r.upperBound)], after) { out.append(r) }
            from = r.upperBound
        }
        return out
    }
    private static func whole(_ s: NSString, _ r: NSRange) -> Bool {
        func ch(_ i: Int) -> Character { i >= 0 && i < s.length ? Character(UnicodeScalar(s.character(at: i)) ?? " ") : " " }
        return !joins(ch(r.location - 1), ch(r.location)) && !joins(ch(NSMaxRange(r) - 1), ch(NSMaxRange(r)))
    }
    /// Two letters (or two digits) that belong to one word. Chinese and Japanese have no spaces, so there every place counts.
    private static func joins(_ a: Character, _ b: Character) -> Bool {
        func wordy(_ c: Character) -> Bool { (c.isLetter || c.isNumber) && !(c.unicodeScalars.first.map { $0.value >= 0x2E80 } ?? false) }
        return wordy(a) && wordy(b)
    }
    private static func roomy(_ r: CGRect) -> CGRect { r.insetBy(dx: -0.004, dy: -r.height * 0.08).intersection(CGRect(x: 0, y: 0, width: 1, height: 1)) }

    // MARK: the proof

    /// What the finished file says. `under`: words still there beneath a box (must be none). `inside`: a hidden word in the file's unseen parts.
    /// `elsewhere`: hidden names and numbers that also stand on places nobody covered, with those places, ready to cover too.
    struct Verdict: Equatable {
        var checked = 0, under: [String] = [], inside: [String] = [], unread = 0
        var elsewhere: [Also] = []
        struct Also: Equatable { let term: String; let boxes: [Int: [CGRect]]; var pages: [Int] { boxes.keys.sorted() } }
        var clean: Bool { under.isEmpty && inside.isEmpty }
    }

    static func verify(_ out: Data, source: PageImages, boxes: [[CGRect]], typed: [String] = [], progress: ((Double) -> Void)? = nil) -> Verdict {
        var v = Verdict()
        guard let doc = PDFDocument(data: out) else { v.under = ["?"]; return v }
        var hidden = Set<String>(), telling = typed
        for (i, b) in boxes.enumerated() where !b.isEmpty && i < source.count {
            guard let lines = RedactFinder.read(source[i]) else { v.unread += 1; continue }
            let under = lines.filter { l in b.contains { RedactFinder.covered(l.box, by: $0) > 0.5 } }.map(\.text)
            for l in under { l.split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }.filter { $0.count >= 3 }.forEach { hidden.insert($0) } }
            telling += names(in: under)
            if let p = doc.page(at: i) { v.under += Self.under(p, b.map { $0.insetBy(dx: $0.width * 0.04, dy: $0.height * 0.15) }) }
        }
        v.checked = hidden.count
        if let inside = PDFInside.read(out) {
            let all = inside.said.map(RedactFinder.norm)
            v.inside = hidden.filter { w in w.count >= 4 && all.contains { $0.contains(w) } }.sorted()
        }
        var seen = Set<String>()
        let ask = telling.filter { seen.insert(RedactFinder.norm($0)).inserted }.prefix(12)
        for (n, t) in ask.enumerated() {
            if Task.isCancelled { return v }
            let found = places(of: t, in: out) { p in progress?((Double(n) + p) / Double(ask.count)) }
            var also: [Int: [CGRect]] = [:]
            for (i, r) in found.enumerated() { if let r, !r.isEmpty { also[i] = r } }
            if !also.isEmpty { v.elsewhere.append(.init(term: t, boxes: also)) }
        }
        return v
    }

    /// The people, places and companies in these lines, and numbers of four digits or more: what somebody hides because of what it says.
    static func names(in lines: [String]) -> [String] {
        var out: [String] = []
        for l in lines {
            let tag = NLTagger(tagSchemes: [.nameType]); tag.string = l
            tag.enumerateTags(in: l.startIndex..<l.endIndex, unit: .word, scheme: .nameType, options: [.omitWhitespace, .omitPunctuation, .joinNames]) { t, r in
                if t == .personalName || t == .organizationName || t == .placeName, l[r].count >= 3 { out.append(String(l[r])) }
                return true
            }
            if let re = try? NSRegularExpression(pattern: #"\b[A-Z]{0,3}\d[\d -]{2,}\d\b|\S+@\S+\.\w+"#) {
                for m in re.matches(in: l, range: NSRange(l.startIndex..., in: l)) { if let r = Range(m.range, in: l), l[r].filter(\.isNumber).count >= 4 || l[r].contains("@") { out.append(String(l[r])) } }
            }
        }
        return out
    }
}

/// A PDF file taken apart: every text in it wherever it stands (details, notes, links, form values, names of attachments) and what its pages
/// are drawn from. Used to prove that nothing hidden came along.
enum PDFInside {
    struct All {
        var strings: [String] = []; var streams: [Data] = []; var pictures: [CGSize] = []
        /// Without the words every PDF writer puts in for itself.
        var said: [String] { strings.filter { s in !["Adobe", "Identity", "UCS", "Tenzy"].contains(s) && !s.hasPrefix("tenzy-page-") && !s.contains("Quartz PDFContext") } }
    }

    static func read(_ data: Data) -> All? {
        guard let src = CGDataProvider(data: data as CFData), let doc = CGPDFDocument(src) else { return nil }
        var out = All(), seen = Set<Int>(), todo: [CGPDFObjectRef] = []
        func open(_ d: CGPDFDictionaryRef) {
            guard seen.insert(unsafeBitCast(d, to: Int.self)).inserted else { return }
            CGPDFDictionaryApplyBlock(d, { _, o, _ in todo.append(o); return true }, nil)
        }
        if let c = doc.catalog { open(c) }
        if let i = doc.info { open(i) }
        while let o = todo.popLast() {
            switch CGPDFObjectGetType(o) {
            case .string:
                var s: CGPDFStringRef?
                if CGPDFObjectGetValue(o, .string, &s), let s, let t = CGPDFStringCopyTextString(s) { out.strings.append(t as String) }
            case .dictionary:
                var d: CGPDFDictionaryRef?
                if CGPDFObjectGetValue(o, .dictionary, &d), let d { open(d) }
            case .array:
                var a: CGPDFArrayRef?
                if CGPDFObjectGetValue(o, .array, &a), let a, seen.insert(unsafeBitCast(a, to: Int.self)).inserted {
                    for i in 0..<CGPDFArrayGetCount(a) { var x: CGPDFObjectRef?; if CGPDFArrayGetObject(a, i, &x), let x { todo.append(x) } }
                }
            case .stream:
                var st: CGPDFStreamRef?
                guard CGPDFObjectGetValue(o, .stream, &st), let st, seen.insert(unsafeBitCast(st, to: Int.self)).inserted, let d = CGPDFStreamGetDictionary(st) else { continue }
                open(d)
                if name(d, "Subtype") == "Image" {
                    var w: CGPDFInteger = 0, h: CGPDFInteger = 0
                    CGPDFDictionaryGetInteger(d, "Width", &w); CGPDFDictionaryGetInteger(d, "Height", &h); out.pictures.append(CGSize(width: w, height: h))
                } else { var f = CGPDFDataFormat.raw; if let x = CGPDFStreamCopyData(st, &f) { out.streams.append(x as Data) } }
            default: break
            }
        }
        return out
    }

    private static func name(_ d: CGPDFDictionaryRef, _ key: String) -> String? {
        var n: UnsafePointer<CChar>?
        return CGPDFDictionaryGetName(d, key, &n) ? n.map { String(cString: $0) } : nil
    }
    private static func dict(_ d: CGPDFDictionaryRef, _ key: String) -> CGPDFDictionaryRef? {
        var x: CGPDFDictionaryRef?; return CGPDFDictionaryGetDictionary(d, key, &x) ? x : nil
    }

    /// Does this page bring along pictures or drawings that it doesn't show itself?
    static func carriesMore(_ page: CGPDFPage) -> Bool {
        guard var d = page.dictionary else { return true }
        var bag = dict(d, "Resources"), up = 0
        while bag == nil, up < 20, let p = dict(d, "Parent") { d = p; bag = dict(d, "Resources"); up += 1 }
        guard let bag else { return false }
        let content = CGPDFContentStreamCreateWithPage(page)
        defer { CGPDFContentStreamRelease(content) }
        return more(content, bag, 0)
    }

    private final class Used { var names = Set<String>() }
    private static func more(_ content: CGPDFContentStreamRef, _ bag: CGPDFDictionaryRef, _ depth: Int) -> Bool {
        guard depth < 8 else { return true }
        guard let have = dict(bag, "XObject") else { return false }
        var all: [String: CGPDFStreamRef] = [:]
        CGPDFDictionaryApplyBlock(have, { k, o, _ in var s: CGPDFStreamRef?; if CGPDFObjectGetValue(o, .stream, &s), let s { all[String(cString: k)] = s }; return true }, nil)
        guard !all.isEmpty else { return false }
        guard let table = CGPDFOperatorTableCreate() else { return true }
        defer { CGPDFOperatorTableRelease(table) }
        CGPDFOperatorTableSetCallback(table, "Do") { scan, info in
            var n: UnsafePointer<CChar>?
            if CGPDFScannerPopName(scan, &n), let n, let info { Unmanaged<Used>.fromOpaque(info).takeUnretainedValue().names.insert(String(cString: n)) }
        }
        let used = Used()
        let scan = CGPDFScannerCreate(content, table, Unmanaged.passUnretained(used).toOpaque())
        defer { CGPDFScannerRelease(scan) }
        guard withExtendedLifetime(used, { CGPDFScannerScan(scan) }), Set(all.keys).isSubset(of: used.names) else { return true }
        for (_, s) in all {
            guard let d = CGPDFStreamGetDictionary(s), name(d, "Subtype") == "Form", let own = dict(d, "Resources") else { continue }
            let inner = CGPDFContentStreamCreateWithStream(s, own, content)
            defer { CGPDFContentStreamRelease(inner) }
            if more(inner, own, depth + 1) { return true }
        }
        return false
    }
}
