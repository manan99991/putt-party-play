import UIKit
import NaturalLanguage

/// A photo of a sign, a menu or a page with the translation on it, where the words stand: same places, same colours, near the same size.
/// The lines are put together into the sentences they belong to first, so a sentence over three lines is translated as one.
enum PhotoTranslate {
    struct Piece: Equatable { var text: String; var box: CGRect; var line: CGFloat; var centred = false }      // box: normalized, top left first; line: height of one line

    /// Lines that stand under each other, equally high and close, are one piece.
    static func pieces(_ lines: [DocEngine.OCRLine]) -> [Piece] {
        var out: [(p: Piece, last: CGRect, first: CGRect)] = []
        for l in lines.sorted(by: { abs($0.box.minY - $1.box.minY) > 0.004 ? $0.box.minY < $1.box.minY : $0.box.minX < $1.box.minX }) {
            let t = l.text.trimmingCharacters(in: .whitespacesAndNewlines); guard !t.isEmpty else { continue }
            let near = out.lastIndex { o in
                let gap = l.box.minY - o.last.maxY, h = o.last.height
                let sameLeft = abs(l.box.minX - o.last.minX) < h * 0.9, sameMid = abs(l.box.midX - o.last.midX) < h * 0.7
                let alike = abs(l.box.height - h) < h * 0.35
                // A price or a number of its own isn't part of a sentence.
                return gap > -h * 0.5 && gap < h * 0.7 && alike && (sameLeft || sameMid) && !lone(t) && !lone(o.p.text)
            }
            if let i = near {
                let sameLeft = abs(l.box.minX - out[i].last.minX) < out[i].last.height * 0.4
                out[i].p.text = WordFile.joined(out[i].p.text, t); out[i].p.box = out[i].p.box.union(l.box); out[i].last = l.box
                out[i].p.centred = !sameLeft && abs(l.box.midX - out[i].first.midX) < l.box.height * 0.7
            } else { out.append((Piece(text: t, box: l.box, line: l.box.height), l.box, l.box)) }
        }
        return out.map(\.p)
    }
    private static func lone(_ t: String) -> Bool { !t.contains { $0.isLetter } }

    /// The photo again with `words[i]` written over piece i. nil, empty or unchanged words leave that place as it was.
    static func draw(_ photo: UIImage, _ pieces: [Piece], _ words: [String?]) -> UIImage {
        guard let cg = photo.normalizedUp().cgImage else { return photo }
        let size = CGSize(width: cg.width, height: cg.height), look = Look(cg)
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIImage(cgImage: cg).draw(in: CGRect(origin: .zero, size: size))
            for (i, p) in pieces.enumerated() {
                guard i < words.count, let w = words[i]?.trimmingCharacters(in: .whitespacesAndNewlines), !w.isEmpty, w != p.text else { continue }
                let r = CGRect(x: p.box.minX * size.width, y: p.box.minY * size.height, width: p.box.width * size.width, height: p.box.height * size.height)
                let row = p.line * size.height, (back, ink) = look.colours(p.box)
                let over = r.insetBy(dx: -row * 0.12, dy: -row * 0.1).intersection(CGRect(origin: .zero, size: size))
                back.setFill(); UIBezierPath(roundedRect: over, cornerRadius: row * 0.12).fill()
                let style = NSMutableParagraphStyle(); style.alignment = p.centred ? .center : .natural; style.lineBreakMode = .byWordWrapping
                func attributes(_ s: CGFloat) -> [NSAttributedString.Key: Any] { [.font: UIFont.systemFont(ofSize: s, weight: .semibold), .foregroundColor: ink, .paragraphStyle: style] }
                func room(_ s: CGFloat) -> CGSize { (w as NSString).boundingRect(with: CGSize(width: over.width, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], attributes: attributes(s), context: nil).size }
                // As big as it was; smaller only until it fits. A long word must fit in the width too.
                let longest = w.split(whereSeparator: { (c: Character) in c.isWhitespace }).max { $0.count < $1.count }.map(String.init) ?? w
                var s = max(6, row * 0.86)
                while s > 6 {
                    let need = room(s), one = (longest as NSString).size(withAttributes: attributes(s)).width
                    if need.height <= over.height * 1.04, one <= over.width { break }
                    s *= 0.94
                }
                let need = room(s)
                (w as NSString).draw(with: CGRect(x: over.minX, y: over.minY + max(0, (over.height - need.height) / 2), width: over.width, height: max(over.height, need.height)),
                                     options: [.usesLineFragmentOrigin, .usesFontLeading], attributes: attributes(s), context: nil)
            }
        }
    }

    /// The colours behind and of the writing, looked up in a small copy of the photo.
    private final class Look {
        private let w: Int, h: Int; private var px: [UInt8]
        init(_ cg: CGImage) {
            let k = min(1, 1400 / CGFloat(max(cg.width, cg.height)))
            w = max(1, Int(CGFloat(cg.width) * k)); h = max(1, Int(CGFloat(cg.height) * k)); px = [UInt8](repeating: 255, count: w * h * 4)
            let (w, h) = (w, h)
            px.withUnsafeMutableBytes { b in
                CGContext(data: b.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)?
                    .draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            }
        }
        private func at(_ x: Int, _ y: Int) -> (Double, Double, Double) { let i = (min(max(y, 0), h - 1) * w + min(max(x, 0), w - 1)) * 4; return (Double(px[i]), Double(px[i + 1]), Double(px[i + 2])) }
        private func middle(_ all: [(Double, Double, Double)]) -> (Double, Double, Double) {
            guard !all.isEmpty else { return (255, 255, 255) }
            let n = all.count / 2; return (all.map(\.0).sorted()[n], all.map(\.1).sorted()[n], all.map(\.2).sorted()[n])
        }
        static func light(_ c: (Double, Double, Double)) -> Double {
            func l(_ v: Double) -> Double { let x = v / 255; return x <= 0.03928 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4) }
            return 0.2126 * l(c.0) + 0.7152 * l(c.1) + 0.0722 * l(c.2)
        }
        func colours(_ box: CGRect) -> (UIColor, UIColor) {
            let x0 = Int(box.minX * CGFloat(w)), x1 = Int(box.maxX * CGFloat(w)), y0 = Int(box.minY * CGFloat(h)), y1 = Int(box.maxY * CGFloat(h))
            // Behind: the ring just around the words.
            var ring: [(Double, Double, Double)] = []
            for x in stride(from: x0 - 2, through: x1 + 2, by: max(1, (x1 - x0) / 60)) { ring.append(at(x, y0 - 2)); ring.append(at(x, y1 + 2)) }
            for y in stride(from: y0 - 2, through: y1 + 2, by: max(1, (y1 - y0) / 20)) { ring.append(at(x0 - 2, y)); ring.append(at(x1 + 2, y)) }
            let back = middle(ring)
            // The writing: what differs most from that inside the box.
            var inside: [(Double, (Double, Double, Double))] = []
            for y in stride(from: y0, through: y1, by: max(1, (y1 - y0) / 24)) { for x in stride(from: x0, through: x1, by: max(1, (x1 - x0) / 160)) {
                let c = at(x, y); inside.append((abs(c.0 - back.0) + abs(c.1 - back.1) + abs(c.2 - back.2), c))
            } }
            var ink = middle(inside.sorted { $0.0 > $1.0 }.prefix(max(1, inside.count / 12)).map(\.1))
            let a = Self.light(back), b = Self.light(ink)
            // Always readable: black or white when the photo's own colours are too close.
            if (max(a, b) + 0.05) / (min(a, b) + 0.05) < 4 { ink = a > 0.18 ? (17, 17, 17) : (255, 255, 255) }
            func ui(_ c: (Double, Double, Double)) -> UIColor { UIColor(red: c.0 / 255, green: c.1 / 255, blue: c.2 / 255, alpha: 1) }
            return (ui(back), ui(ink))
        }
    }
}

/// Which way to translate, worked out from the words themselves.
enum TranslateWay {
    static func code(_ s: String) -> String { Locale(identifier: s).language.languageCode?.identifier ?? s }

    /// The language the words are clearly in, or nil when they're too few to tell ("OK", a name).
    static func sure(_ text: String) -> String? {
        let letters = text.filter(\.isLetter)
        guard !letters.isEmpty else { return nil }
        let r = NLLanguageRecognizer(); r.processString(String(text.prefix(600)))
        guard let l = r.dominantLanguage, l != .undetermined, let p = r.languageHypotheses(withMaximum: 1)[l] else { return nil }
        // Its own script says it at once (日本語, हिन्दी); Latin letters need a few words.
        let own = letters.unicodeScalars.contains { $0.value >= 0x370 }
        return own ? (letters.count >= 2 && p > 0.6 ? l.rawValue : nil) : (letters.count >= 12 && p > 0.85 ? l.rawValue : nil)
    }

    /// `from` and `to` as picked, put right by what the words are. Written in the language you're translating into: the other way round. Written in a
    /// third one: from that one. `found` names the language that was used instead of the picked one.
    static func pick(_ text: String, from: String, to: String, offered: [String]) -> (from: String, to: String, found: String?) {
        guard let is_ = sure(text) else { return (from, to, nil) }
        let base = code(is_)
        if base == code(from) { return (from, to, nil) }
        if base == code(to) { return (to, from, to) }
        guard let known = offered.first(where: { $0 == is_ }) ?? offered.first(where: { code($0) == base }) else { return (from, to, nil) }
        return (known, to, known)
    }
}

/// What was translated before, kept on this phone: the last 200, and every one with a star.
@MainActor final class TranslateHistory: ObservableObject {
    struct Item: Codable, Identifiable, Equatable { var id = UUID(); var from: String; var to: String; var text: String; var result: String; var date = Date(); var star = false }
    static let shared = TranslateHistory()
    static let most = 200
    @Published private(set) var items: [Item] = []
    private let file: ListFile

    init(file url: URL? = nil) {
        file = ListFile(url ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("translations-kept.json"))
        read(); if file.locked { file.whenUnlocked { [weak self] in self?.read() } }
    }
    private func read() { if let d = file.read(), let was = try? SafeList.decode([Item].self, from: d) { items = ListFile.joined(was, items) } }
    private func save() {
        if file.locked { read() }
        file.write(try? JSONEncoder().encode(items))
    }
    func add(_ i: Item) {
        // The same again: moved to the top, with its star.
        let star = items.first { $0.text == i.text && $0.to == i.to }?.star ?? false
        items.removeAll { $0.text == i.text && $0.to == i.to }
        var n = i; n.star = star; items.insert(n, at: 0)
        var plain = 0; items = items.filter { x in if x.star { return true }; plain += 1; return plain <= Self.most }
        save()
    }
    func toggle(_ i: Item) { if let n = items.firstIndex(where: { $0.id == i.id }) { items[n].star.toggle(); save() } }
    func delete(_ i: Item) { AppBin.keep(.translation, title: String(i.text.prefix(60)), item: i); items.removeAll { $0.id == i.id }; save() }
    func restore(_ i: Item) { if !items.contains(where: { $0.id == i.id }) { items.append(i); items.sort { $0.date > $1.date }; save() } }
    func found(_ q: String) -> [Item] {
        let t = q.trimmingCharacters(in: .whitespaces)
        let all = t.isEmpty ? items : items.filter { $0.text.localizedStandardContains(t) || $0.result.localizedStandardContains(t) }
        return all.filter(\.star) + all.filter { !$0.star }
    }
}
