import UIKit
import PDFKit
import Vision
import NaturalLanguage

/// Blacking out that really removes. A page with something hidden on it is drawn afresh as a picture with the black already in it, and that
/// picture is all that goes into the new file: not the page's words, pictures, links, notes, form values or hidden text. Its words are read again
/// from the blacked-out picture, so what can still be seen can still be searched.
///
/// 24 Dec: the other pages used to become pictures as well. Now a page that is plainly typed, with nothing on it that can't be seen (PDFPlain),
/// goes over as it is; every other page is made afresh too. The file's own details (author, title, dates), its list of contents, notes, form
/// values and attachments are never copied, and a link that names something hidden is left off.
enum PDFRedactor {
    static func redact(_ data: Data, boxes: [[CGRect]], hidden: [String] = [], progress: ((Double) -> Void)? = nil) -> Data? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        // What is under the boxes in the page's own text, with whatever the caller knows of.
        var words = Set(hidden.flatMap { $0.split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) } + [RedactFinder.norm($0)] }.filter { $0.count >= 2 })
        for i in 0..<min(boxes.count, doc.pageCount) where !boxes[i].isEmpty {
            guard let p = doc.page(at: i) else { continue }
            for w in own(p) where share(w.box, under: boxes[i]) > touched { words.insert(RedactFinder.norm(w.text)) }
        }
        words = words.filter { $0.count >= 2 }
        guard let first = make(doc, data, boxes: boxes, words: words, all: false, text: true, progress: progress) else { return nil }
        // Read back: a hidden word in anything but a page's visible content means something came along that shouldn't. Then no page is trusted.
        if boxes.contains(where: { !$0.isEmpty }), let inside = PDFInside.read(first), !leaks(words, in: inside).isEmpty {
            print("UPG| redact: a hidden word came along inside the file; every page made afresh")
            return make(doc, data, boxes: boxes, words: words, all: true, text: true, progress: progress)
        }
        return first
    }

    /// The finished copy, only once it has been checked. When the check finds something, or can't read the page, the copy is made again with every
    /// page a picture and no words in it at all; that can be proven without reading. nil when even that doesn't hold: then there is nothing to send.
    struct Proven { let data: Data; let verdict: Verdict; let bare: Bool; let hidden: [String] }
    static func proven(_ data: Data, source: PageImages, boxes: [[CGRect]], typed: [String] = [], progress: ((Double) -> Void)? = nil) -> Proven? {
        var hidden = Set(typed)
        for (i, b) in boxes.enumerated() where !b.isEmpty && i < source.count { autoreleasepool { for l in read(source[i]) ?? [] { for w in l where share(w.box, under: b) > touched { hidden.insert(w.text) } } } }
        let known = hidden.sorted()
        var v = Verdict()
        if let out = redact(data, boxes: boxes, hidden: known, progress: { progress?($0 * 0.7) }) {
            if Task.isCancelled { return nil }
            v = verify(out, source: source, boxes: boxes, typed: typed) { progress?(0.7 + $0 * 0.2) }
            if v.clean, v.unread == 0 { return Proven(data: out, verdict: v, bare: false, hidden: known) }
        }
        guard !Task.isCancelled, let doc = PDFDocument(data: data), !doc.isLocked, let out = make(doc, data, boxes: boxes, words: [], all: true, text: false, progress: { progress?(0.9 + $0 * 0.1) }), isBare(out, boxes: boxes) else { return nil }
        v.under = []; v.inside = []
        return Proven(data: out, verdict: v, bare: true, hidden: known)
    }

    /// Nothing but pictures of the pages, with black where the boxes are: no words, links, details or notes anywhere in the file.
    static func isBare(_ d: Data, boxes: [[CGRect]]) -> Bool {
        guard var doc = PDFDocument(data: d), let inside = PDFInside.read(d), inside.said.isEmpty, inside.notes.isEmpty, doc.outlineRoot == nil else { return false }
        for i in 0..<doc.pageCount {
            renew(&doc, d, i)
            guard let p = doc.page(at: i), p.annotations.isEmpty, (p.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return false }
            guard i < boxes.count, !boxes[i].isEmpty else { continue }
            let ok: Bool = autoreleasepool {
                guard let cg = DocEngine.renderPage(p, maxWidth: 1000).cgImage else { return false }
                return boxes[i].allSatisfy { b in
                    [(0.5, 0.5), (0.15, 0.5), (0.85, 0.5), (0.5, 0.25), (0.5, 0.75)].allSatisfy { x, y in
                        guard let one = cg.cropping(to: CGRect(x: ((b.minX + b.width * x) * CGFloat(cg.width)).rounded(.down), y: ((b.minY + b.height * y) * CGFloat(cg.height)).rounded(.down), width: 1, height: 1)) else { return false }
                        var v: UInt8 = 255
                        CGContext(data: &v, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 1, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)?.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
                        return v < 60
                    }
                }
            }
            guard ok else { return false }
        }
        return true
    }

    /// An opened PDF keeps the pictures it has drawn. Opened again every few pages it lets go of them, so a long scan needs no more memory than a short one.
    private static func renew(_ doc: inout PDFDocument, _ data: Data, _ i: Int) {
        guard i > 0, i % 4 == 0 else { return }
        autoreleasepool { if let again = PDFDocument(data: data), !again.isLocked { doc = again } }
    }

    /// `text`: the words that can still be seen are written back, invisibly, so the copy can be searched.
    private static func make(_ whole: PDFDocument, _ data: Data, boxes: [[CGRect]], words: Set<String>, all: Bool, text: Bool, progress: ((Double) -> Void)?) -> Data? {
        let out = NSMutableData(), any = boxes.contains { !$0.isEmpty }, layers = any && PDFPlain.layers(whole)
        var doc = whole
        var box = CGRect(x: 0, y: 0, width: 612, height: 792)
        guard let consumer = CGDataConsumer(data: out as CFMutableData), let ctx = CGContext(consumer: consumer, mediaBox: &box, [kCGPDFContextCreator as String: "Tenzy"] as CFDictionary) else { return nil }
        for i in 0..<doc.pageCount {
            if Task.isCancelled { return nil }
            renew(&doc, data, i)
            let made: Bool = autoreleasepool {
                guard let page = doc.page(at: i) else { return false }
                let size = PDFOverlay.displaySize(page), drawn = i < boxes.count ? boxes[i] : []
                // A word that is mostly covered is covered whole: two boxes that nearly meet leave a thin line of it to be seen.
                let mine = drawn.isEmpty ? [] : drawn + own(page).map(\.box).filter { share($0, under: drawn) > 0.6 }
                var media = CGRect(origin: .zero, size: size)
                ctx.beginPDFPage([kCGPDFContextMediaBox as String: NSData(bytes: &media, length: MemoryLayout<CGRect>.size)] as CFDictionary)
                defer { ctx.endPDFPage() }
                if !all, mine.isEmpty, !layers, let raw = page.pageRef, PDFPlain.page(page) {
                    PDFOverlay.carryLinks(page, index: i, of: doc, size: size, to: ctx, drop: { a in words.contains { holds($0, in: a) } })
                    ctx.saveGState()
                    if page.rotation % 360 != 0 || page.bounds(for: .mediaBox).origin != .zero {
                        ctx.concatenate(raw.getDrawingTransform(.mediaBox, rect: media, rotate: 0, preserveAspectRatio: true))
                    }
                    ctx.drawPDFPage(raw)
                    ctx.restoreGState()
                    return true
                }
                // About 200 dots an inch: sharp on paper.
                let clean = DocEngine.renderPage(page, maxWidth: min(3400, max(1600, size.width * 200 / 72)), maxScale: 6)
                let k = CGSize(width: clean.size.width / size.width, height: clean.size.height / size.height)
                // What other readers don't show, because it lies outside the page's cut, isn't shown here either.
                let cut = page.bounds(for: .cropBox).intersection(page.bounds(for: .mediaBox)).applying(page.transform(for: .mediaBox))
                let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1; fmt.opaque = true
                let img = UIGraphicsImageRenderer(size: clean.size, format: fmt).image { c in
                    UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: clean.size))
                    c.cgContext.saveGState()
                    if !cut.isNull, !cut.isEmpty { c.cgContext.clip(to: CGRect(x: cut.minX * k.width, y: (size.height - cut.maxY) * k.height, width: cut.width * k.width, height: cut.height * k.height)) }
                    clean.draw(at: .zero)
                    c.cgContext.restoreGState()
                    UIColor.black.setFill()
                    for b in mine { c.fill(CGRect(x: b.minX * clean.size.width, y: b.minY * clean.size.height, width: b.width * clean.size.width, height: b.height * clean.size.height).integral) }
                }
                guard let jpeg = img.jpegData(compressionQuality: 0.88), let src = CGDataProvider(data: jpeg as CFData),
                      let pic = CGImage(jpegDataProviderSource: src, decode: nil, shouldInterpolate: true, intent: .defaultIntent) else { return false }
                ctx.draw(pic, in: media)
                guard text else { return true }
                ctx.saveGState(); ctx.translateBy(x: 0, y: size.height); ctx.scaleBy(x: 1, y: -1)
                // A word the reader joined to a bit of black may still be written back, but only as the page's own word, with its own place, and only
                // when that word stands clear of every black box by half its height on every side. Never what the reader made of it. Unsure: left out.
                let clear = own(page).filter { o in
                    let n = RedactFinder.norm(o.text), m = o.box.insetBy(dx: -o.box.height * 0.5, dy: -o.box.height * 0.5)
                    return n.count >= 1 && !words.contains(n) && !words.contains(where: { $0.contains(n) || n.contains($0) }) && !mine.contains { $0.intersects(m) }
                }
                DocEngine.drawInvisible((read(img) ?? []).flatMap { left($0, boxes: mine, words: words, clear: clear) }, in: media, on: ctx)
                ctx.restoreGState()
                return true
            }
            guard made else { return nil }
            progress?(Double(i + 1) / Double(doc.pageCount))
        }
        ctx.closePDF()
        return out as Data
    }

    /// A word a fifth or more of which is under black counts as hidden, whole: half a name gives the name away.
    static let touched: CGFloat = 0.2

    /// What of a line read from the finished picture may be written down: not a word that touches black, nor a hidden word the reader made up
    /// from what sticks out beside it.
    static func left(_ line: [DocEngine.OCRLine], boxes: [CGRect], words: Set<String>, clear: [DocEngine.OCRLine] = []) -> [DocEngine.OCRLine] {
        var out: [DocEngine.OCRLine] = [], run: [DocEngine.OCRLine] = []
        func end() { if !run.isEmpty { out.append(.init(text: run.map(\.text).joined(separator: " "), box: run.dropFirst().reduce(run[0].box) { $0.union($1.box) })) }; run = [] }
        for w in line {
            let n = RedactFinder.norm(w.text), near = boxes.contains { $0.insetBy(dx: -w.box.height * 1.5, dy: -w.box.height * 0.5).intersects(w.box) }
            if share(w.box, under: boxes) > 0.02, let o = clear.first(where: { RedactFinder.norm($0.text) == n && $0.box.intersects(w.box) }) { run.append(o); continue }
            if share(w.box, under: boxes) > 0.02 || words.contains(where: { h in h.count >= 4 ? n.contains(h) : near && n == h }) || (near && n.count >= 2 && words.contains { $0.count > n.count && ($0.hasPrefix(n) || $0.hasSuffix(n)) }) { end() } else { run.append(w) }
        }
        end()
        return out
    }

    /// How much of `a` lies under the boxes together: two boxes that each cover half of it cover all of it.
    static func share(_ a: CGRect, under boxes: [CGRect]) -> CGFloat {
        let near = boxes.filter { $0.intersects(a) }; guard !near.isEmpty, a.width > 0, a.height > 0 else { return 0 }
        var hit = 0
        for x in 0..<20 { for y in 0..<6 { let p = CGPoint(x: a.minX + a.width * (CGFloat(x) + 0.5) / 20, y: a.minY + a.height * (CGFloat(y) + 0.5) / 6); if near.contains(where: { $0.contains(p) }) { hit += 1 } } }
        return CGFloat(hit) / 120
    }

    /// Four letters or more: anywhere. Two or three ("Ann", "Li", "950"): as a word of its own, or "Annual" would count.
    static func holds(_ word: String, in s: String) -> Bool {
        if word.count >= 4 { return RedactFinder.norm(s).contains(word) }
        return s.lowercased().split { !$0.isLetter && !$0.isNumber }.contains { $0 == word }
    }
    static func leaks(_ words: Set<String>, in all: PDFInside.All) -> [String] {
        let said = all.said + all.notes
        return words.filter { w in w.count >= 2 && said.contains { holds(w, in: $0) } }.sorted()
    }

    /// The page's own words, each with its place as the page is shown.
    static func own(_ page: PDFPage) -> [DocEngine.OCRLine] {
        guard let s = page.string as NSString? else { return [] }
        let shown = PDFOverlay.displaySize(page), at = PDFPlain.letters(page, s)
        var out: [DocEngine.OCRLine] = [], text = "", box = CGRect.null
        func end() {
            if !text.isEmpty, !box.isNull { out.append(.init(text: text, box: CGRect(x: box.minX / shown.width, y: 1 - box.maxY / shown.height, width: box.width / shown.width, height: box.height / shown.height))) }
            text = ""; box = .null
        }
        for i in 0..<s.length {
            guard let u = UnicodeScalar(s.character(at: i)) else { text += (s.substring(with: s.rangeOfComposedCharacterSequence(at: i)) as String); continue }
            if CharacterSet.whitespacesAndNewlines.contains(u) { end(); continue }
            let b = at[i]; text.unicodeScalars.append(u); if b.width > 0, b.height > 0 { box = box.union(b) }
        }
        end()
        return out
    }

    /// The lines on a picture, word by word with each word's place. nil: there is writing, and no answer.
    static func read(_ img: UIImage) -> [[DocEngine.OCRLine]]? {
        if Scrubber.silent?(VNRecognizeTextRequest()) != true, let cg = img.normalizedUp().cgImage {
            let req = VNRecognizeTextRequest()
            req.recognitionLevel = .accurate; req.usesLanguageCorrection = false; req.automaticallyDetectsLanguage = true; req.minimumTextHeight = 0.006
            if (try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([req])) != nil, let read = req.results, !read.isEmpty {
                return read.compactMap { l -> [DocEngine.OCRLine]? in
                    guard let top = l.topCandidates(1).first else { return nil }
                    return pieces(top.string) { r in (try? top.boundingBox(for: r))?.boundingBox ?? nil }.map { t, b -> DocEngine.OCRLine in
                        let v = b ?? l.boundingBox; return .init(text: t, box: CGRect(x: v.minX, y: 1 - v.maxY, width: v.width, height: v.height))
                    }
                }
            }
        }
        // The other ways of reading give whole lines: each word gets its share of the line by its letters.
        return RedactFinder.read(img)?.map { l -> [DocEngine.OCRLine] in
            let n = CGFloat(max(1, l.text.count))
            return pieces(l.text) { r -> CGRect? in
                let from = CGFloat(l.text.distance(from: l.text.startIndex, to: r.lowerBound)), len = CGFloat(l.text.distance(from: r.lowerBound, to: r.upperBound))
                return CGRect(x: l.box.minX + l.box.width * from / n, y: l.box.minY, width: l.box.width * len / n, height: l.box.height)
            }.map { t, b -> DocEngine.OCRLine in .init(text: t, box: b ?? l.box) }
        }
    }
    private static func pieces(_ s: String, _ place: (Range<String.Index>) -> CGRect?) -> [(String, CGRect?)] {
        s.split(whereSeparator: \.isWhitespace).map { (String($0), place($0.startIndex..<$0.endIndex)) }
    }

    /// The words of the finished page's own text under the boxes, plain (see RedactFinder.norm).
    static func under(_ page: PDFPage, _ boxes: [CGRect]) -> [String] {
        let shown = PDFOverlay.displaySize(page), back = page.transform(for: .mediaBox).inverted()
        let picked = boxes.flatMap { b -> [String] in
            let r = CGRect(x: b.minX * shown.width, y: (1 - b.maxY) * shown.height, width: b.width * shown.width, height: b.height * shown.height).applying(back)
            return (page.selection(for: r)?.string ?? "").split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }
        }
        return Array(Set((picked + own(page).filter { share($0.box, under: boxes) > 0.3 }.map { RedactFinder.norm($0.text) }).filter { !$0.isEmpty })).sorted()
    }

    // MARK: a word everywhere

    /// Where a word or a name stands on every page: in the page's own text, and in what the reader sees (scans, pictures). Whole words only, so
    /// "Ann" doesn't take a piece out of "Annual". nil for a page that couldn't be looked at.
    static func places(of term: String, in data: Data, progress: ((Double) -> Void)? = nil) -> [[CGRect]?] {
        let t = term.trimmingCharacters(in: .whitespacesAndNewlines)
        guard var doc = PDFDocument(data: data), !doc.isLocked, t.count >= 2 else { return [] }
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
            renew(&doc, data, i)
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
        guard var doc = PDFDocument(data: out) else { v.under = ["?"]; return v }
        var hidden = Set<String>(), telling = typed
        for (i, b) in boxes.enumerated() where !b.isEmpty && i < source.count {
            // Read before and after: the finished page has to give an answer too.
            guard let lines = autoreleasepool(invoking: { read(source[i]) }) else { v.unread += 1; continue }
            let under = lines.map { $0.filter { share($0.box, under: b) > touched }.map(\.text).joined(separator: " ") }.filter { !$0.isEmpty }
            for l in under { l.split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }.filter { $0.count >= 2 }.forEach { hidden.insert($0) } }
            telling += names(in: under)
            if let p = doc.page(at: i) { v.under += Self.under(p, b.map { $0.insetBy(dx: $0.width * 0.04, dy: $0.height * 0.15) }) }
        }
        v.checked = hidden.count
        for t in typed { t.split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }.filter { $0.count >= 2 }.forEach { hidden.insert($0) } }
        if let inside = PDFInside.read(out) { v.inside = leaks(hidden, in: inside) } else { v.unread += 1 }
        var seen = Set<String>()
        let ask = telling.filter { seen.insert(RedactFinder.norm($0)).inserted }.prefix(12)
        // Each page is read once and every name looked for in it (24 Dec: it was read again for every name, minutes on a long contract).
        var also = [[Int: [CGRect]]](repeating: [:], count: ask.count)
        for i in 0..<(ask.isEmpty ? 0 : doc.pageCount) {
            if Task.isCancelled { return v }
            renew(&doc, out, i)
            autoreleasepool {
                guard let page = doc.page(at: i) else { return }
                let typedWords = [own(page)], seen = read(DocEngine.renderPage(page, maxWidth: 2200)) ?? []
                for (n, t) in ask.enumerated() {
                    var at = spots(of: t, in: typedWords)
                    for b in spots(of: t, in: seen) where !at.contains(where: { RedactFinder.covered(b, by: $0) > 0.6 }) { at.append(b) }
                    if !at.isEmpty { also[n][i] = at }
                }
            }
            progress?(Double(i + 1) / Double(doc.pageCount))
        }
        for (n, t) in ask.enumerated() where !also[n].isEmpty { v.elsewhere.append(.init(term: t, boxes: also[n])) }
        return v
    }

    /// Where a name stands among words that were read already: its words one after the other, whole.
    static func spots(of term: String, in lines: [[DocEngine.OCRLine]]) -> [CGRect] {
        let want = term.split(whereSeparator: \.isWhitespace).map { RedactFinder.norm(String($0)) }.filter { !$0.isEmpty }; guard !want.isEmpty else { return [] }
        var out: [CGRect] = []
        for l in lines {
            let have = l.map { RedactFinder.norm($0.text) }; guard have.count >= want.count else { continue }
            for i in 0...(have.count - want.count) where (0..<want.count).allSatisfy({ have[i + $0] == want[$0] || !ranges(of: want[$0], in: l[i + $0].text).isEmpty }) {
                out.append(roomy(l[i..<(i + want.count)].dropFirst().reduce(l[i].box) { $0.union($1.box) }))
            }
        }
        return out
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
        /// What stands in the file beside its pages: descriptions (XMP) of the file, a page, a picture or a font, and attached files.
        var notes: [String] = []
        /// Without the words every PDF writer puts in for itself.
        var said: [String] { strings.filter { s in !["Adobe", "Identity", "UCS", "Tenzy"].contains(s) && !s.hasPrefix("tenzy-page-") && !s.contains("Quartz PDFContext") && s.range(of: #"^D:\d{14}"#, options: .regularExpression) == nil } }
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
                } else { var f = CGPDFDataFormat.raw; if let x = CGPDFStreamCopyData(st, &f) {
                    let bytes = x as Data; out.streams.append(bytes)
                    if ["Metadata", "EmbeddedFile"].contains(name(d, "Type") ?? "") || name(d, "Subtype") == "XML" {
                        let wide = bytes.starts(with: [0xFE, 0xFF]) || bytes.starts(with: [0xFF, 0xFE])
                        out.notes.append(wide ? String(data: bytes, encoding: .utf16) ?? "" : String(decoding: bytes, as: UTF8.self))
                    }
                } }
            default: break
            }
        }
        return out
    }

    private static func name(_ d: CGPDFDictionaryRef, _ key: String) -> String? {
        var n: UnsafePointer<CChar>?
        return CGPDFDictionaryGetName(d, key, &n) ? n.map { String(cString: $0) } : nil
    }
}
