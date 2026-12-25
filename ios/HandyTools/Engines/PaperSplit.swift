import UIKit
import Vision

/// Two receipts laid side by side, or a table of business cards, in ONE photo: which lines belong to which paper. Only cut when each side is
/// a whole paper of its own; one receipt's names and prices stand apart too, but only one of those sides says "total".
enum PaperSplit {
    enum Of { case receipt, card }
    /// Put between the papers' words when a photo held several, so the steps after "Read text" can take them one by one.
    static let gap = "\n\n\u{2060}\n"       // an unseen mark: a blank line someone typed is not a new paper

    struct Spot { let text: String; let box: CGRect }       // in points of the picture, top left origin

    /// The photo's papers as pictures of their own, in reading order. One picture (the photo itself) when it holds one paper.
    static func pieces(_ img: UIImage, ocr: [DocEngine.OCRLine], of kind: Of) -> [UIImage] {
        let whole = img.normalizedUp()
        guard ocr.count >= 6, let cg = whole.cgImage else { return [img] }
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        let spots = ocr.map { Spot(text: $0.text, box: CGRect(x: $0.box.minX * w, y: $0.box.minY * h, width: $0.box.width * w, height: $0.box.height * h)) }
        let groups = apart(spots, kind)
        guard groups.count > 1 else { return [img] }
        let tall = median(spots)
        return groups.compactMap { g in
            let r = g.dropFirst().reduce(g[0].box) { $0.union($1.box) }.insetBy(dx: -tall * 0.5, dy: -tall * 0.5).intersection(CGRect(x: 0, y: 0, width: w, height: h)).integral
            return cg.cropping(to: r).map { padded($0, by: tall) }
        }
    }
    /// Reads a photo that can hold several papers: each with its own picture and words. One when it's one.
    static func read(_ img: UIImage, of kind: Of) -> [(picture: UIImage, text: String)] {
        let (page, ocr) = ChainText.readPage(img)
        let all = several(in: img, page: page, ocr: ocr, of: kind)
        print("DIAG| papers: photo \(Int(img.size.width))x\(Int(img.size.height)), read \(Int(page.size.width))x\(Int(page.size.height)), \(ocr.count) lines, \(all.count) \(kind)")
        guard all.count > 1 else { return [(img, ChainText.documentText(ocr, on: page))] }
        return all.map { ($0, ChainText.documentText(DocEngine.recognize($0))) }.filter { !$0.text.isEmpty }
    }
    /// The papers on the page that was read; or, when the photo was cut to one paper and there is writing left outside it, on the whole
    /// photo. (23 Dec: the cut kept the upper of two receipts, and the lower one was gone before anything was read.)
    static func several(in img: UIImage, page: UIImage, ocr: [DocEngine.OCRLine], of kind: Of) -> [UIImage] {
        let here = pieces(page, ocr: ocr, of: kind)
        guard page !== img, rows(img) - rows(page) >= 3 else { return here }
        let all = pieces(img, ocr: DocEngine.recognize(img), of: kind)
        guard all.count > here.count else { return here }
        // On a screenshot the smaller pictures round the receipt are other people's: only papers about as wide as each other count there.
        if ChainText.looksLikeScreenshot(img), let wide = all.map(\.size.width).max(), all.contains(where: { $0.size.width < wide * 0.7 }) { return here }
        return all
    }
    private static func rows(_ i: UIImage) -> Int {
        guard let cg = i.normalizedUp().cgImage else { return 0 }
        let r = VNDetectTextRectanglesRequest(); return VNImageRequestHandler(cgImage: cg, orientation: .up).surely(r) ? (r.results ?? []).count : 0
    }
    /// The words of each paper in a text that "Read text" made.
    static func texts(_ t: String) -> [String] {
        let p = t.components(separatedBy: gap).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        return p.isEmpty ? [t] : p
    }

    static func apart(_ all: [Spot], _ kind: Of) -> [[Spot]] {
        split(all, least: kind == .receipt ? 8 : 6) { a, b, beside in kind == .receipt ? receipts(a, b, beside) : cards(a, b) }
    }

    /// Cut at the widest empty strip, side by side first, then one above the other, as long as each side is a paper of its own; then again
    /// within each side.
    private static func split(_ all: [Spot], least: Int, two: ([Spot], [Spot], Bool) -> Bool) -> [[Spot]] {
        guard all.count >= least else { return [all] }
        let h = median(all)
        func cut(_ from: (CGRect) -> CGFloat, _ to: (CGRect) -> CGFloat, _ need: CGFloat, _ beside: Bool) -> ([Spot], [Spot])? {
            let s = all.sorted { from($0.box) < from($1.box) }
            var end = -CGFloat.greatestFiniteMagnitude, at: [(CGFloat, Int)] = []
            for (i, l) in s.enumerated() { if i > 0, from(l.box) - end >= need { at.append((from(l.box) - end, i)) }; end = max(end, to(l.box)) }
            for (_, i) in at.sorted(by: { $0.0 > $1.0 }) { let a = Array(s[..<i]), b = Array(s[i...]); if two(a, b, beside) { return (a, b) } }
            return nil
        }
        guard let (a, b) = cut(\.minX, \.maxX, h, true) ?? cut(\.minY, \.maxY, h * 1.6, false) else { return [all] }
        return split(a, least: least, two: two) + split(b, least: least, two: two)
    }
    private static func median(_ s: [Spot]) -> CGFloat { max(1, s.map(\.box.height).sorted()[s.count / 2]) }

    // MARK: receipts

    private static let total = try! NSRegularExpression(pattern: #"(?i)(?<!sub)(?<!sub )(?<!sub-)\btotal\b|\b(?:amount|balance) due\b"#)
    private static let sum = try! NSRegularExpression(pattern: #"\d+[.,]\d{2}\b"#)
    private static let day = try! NSRegularExpression(pattern: #"(?i)\d{1,4}[-/.]\d{1,2}[-/.]\d{1,4}|\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.? \d"#)
    private static func has(_ re: NSRegularExpression, _ s: String) -> Bool { re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil }
    private static func paid(_ l: [Spot]) -> String? {
        // The amount on the total's own row, wherever the reader put it.
        guard let t = l.last(where: { has(total, $0.text) }) else { return nil }
        for s in [t] + l.filter({ abs($0.box.midY - t.box.midY) < t.box.height * 0.6 }) { if let m = sum.firstMatch(in: s.text, range: NSRange(s.text.startIndex..., in: s.text)), let r = Range(m.range, in: s.text) { return String(s.text[r]) } }
        return nil
    }
    private static func receipts(_ a: [Spot], _ b: [Spot], _ beside: Bool) -> Bool {
        func whole(_ l: [Spot]) -> Bool { l.count >= 4 && l.contains { has(total, $0.text) } && l.contains { has(sum, $0.text) } }
        guard whole(a), whole(b) else { return false }
        // One above the other: a card slip under its own receipt has a total too, so both need their own day, and different money.
        return beside || (a.contains { has(day, $0.text) } && b.contains { has(day, $0.text) } && paid(a) != paid(b))
    }

    // MARK: business cards

    /// Two people: each side has a name of its own and the same kind of way to reach them (both an email, or both a number). One card's two
    /// columns never have that: the name is on one side only.
    private static func cards(_ a: [Spot], _ b: [Spot]) -> Bool {
        guard a.count >= 3, b.count >= 3 else { return false }
        let x = card(a), y = card(b)
        guard person(x.name), person(y.name), x.name.lowercased() != y.name.lowercased() else { return false }
        let mail = !x.emails.isEmpty && !y.emails.isEmpty && Set(x.emails.map { $0.lowercased() }).isDisjoint(with: y.emails.map { $0.lowercased() })
        return mail || (!x.phones.isEmpty && !y.phones.isEmpty && Set(x.phones) != Set(y.phones))
    }
    private static func card(_ l: [Spot]) -> DataGrab.Card { DataGrab.card(l.sorted { $0.box.minY < $1.box.minY }.map(\.text).joined(separator: "\n")) }
    private static func person(_ n: String) -> Bool {
        let w = n.split(separator: " "); return (2...5).contains(w.count) && !n.contains(where: \.isNumber) && n.range(of: #"(?i)\b(?:ltd|inc|llc|gmbh|co|corp|street|road|avenue|suite|floor)\b"#, options: .regularExpression) == nil
    }

    /// A little of the paper's own colour round it: words that touch the edge of a picture are read badly.
    private static func padded(_ cg: CGImage, by p: CGFloat) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let edge = ImageCorner.color(cg)
        return UIGraphicsImageRenderer(size: CGSize(width: CGFloat(cg.width) + 2 * p, height: CGFloat(cg.height) + 2 * p), format: f).image { c in
            edge.setFill(); c.fill(CGRect(x: 0, y: 0, width: CGFloat(cg.width) + 2 * p, height: CGFloat(cg.height) + 2 * p))
            UIImage(cgImage: cg).draw(at: CGPoint(x: p, y: p))
        }
    }
    private enum ImageCorner {
        static func color(_ cg: CGImage) -> UIColor {
            let strip = cg.cropping(to: CGRect(x: 0, y: 0, width: max(1, cg.width / 40), height: cg.height)) ?? cg
            guard let g = GrayPixels.read(strip, w: 1, h: 9)?.sorted() else { return .white }
            return UIColor(white: CGFloat(g[4]) / 255, alpha: 1)
        }
    }
}
