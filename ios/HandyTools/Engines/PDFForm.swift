import UIKit
import PDFKit

/// Fill a PDF's real form fields — text boxes, checkboxes and dropdowns — on device. The answers go
/// into the fields themselves, so the filled file still works as a form in Preview, Acrobat or a browser.
enum PDFForm {
    enum Kind: Equatable { case text, checkbox, choice }

    struct Field: Identifiable, Equatable {
        let id: String          // "page-index" — stable for one file
        let page: Int
        let name: String        // the field's own label, or a friendly fallback
        let kind: Kind
        var value: String       // text / chosen option; "1" or "" for a checkbox
        let options: [String]
        let multiline: Bool
    }

    /// Every fillable field in reading order (page, then top-to-bottom). Empty for a PDF without a form.
    static func fields(_ data: Data) -> [Field] {
        guard let doc = PDFDocument(data: data), !doc.isLocked else { return [] }
        var out: [Field] = []
        for p in 0..<doc.pageCount {
            guard let page = doc.page(at: p) else { continue }
            var pageFields: [(CGRect, Field)] = []
            for (i, a) in page.annotations.enumerated() {
                guard let kind = kind(of: a) else { continue }
                let raw = (a.fieldName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                let name = raw.isEmpty ? "\(kind == .checkbox ? "Checkbox" : "Field") \(out.count + pageFields.count + 1)" : raw
                let value: String
                switch kind {
                case .checkbox: value = a.buttonWidgetState == .onState ? "1" : ""
                case .text, .choice: value = a.widgetStringValue ?? ""
                }
                pageFields.append((a.bounds, Field(id: "\(p)-\(i)", page: p, name: name, kind: kind, value: value,
                                                   options: a.choices ?? [], multiline: a.isMultiline)))
            }
            // Top of the page first (PDF y grows upward), then left to right.
            pageFields.sort { abs($0.0.maxY - $1.0.maxY) > 4 ? $0.0.maxY > $1.0.maxY : $0.0.minX < $1.0.minX }
            out += pageFields.map(\.1)
        }
        return out
    }

    /// Write `values` (field id → value; "1"/"" for checkboxes) into the form. Fields not mentioned keep
    /// what they had. Nil if the PDF can't be read or is locked.
    static func fill(_ data: Data, values: [String: String]) -> Data? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        for p in 0..<doc.pageCount {
            guard let page = doc.page(at: p) else { continue }
            for (i, a) in page.annotations.enumerated() {
                guard let kind = kind(of: a), let v = values["\(p)-\(i)"] else { continue }
                switch kind {
                case .checkbox: a.buttonWidgetState = v.isEmpty ? .offState : .onState
                case .text, .choice: a.widgetStringValue = v
                }
            }
        }
        return doc.dataRepresentation()
    }

    // MARK: flat forms (printed lines, no fields)

    /// A blank on a page that only looks like a form: what it asks for, and where the answer goes (0…1, from the top left).
    struct Blank: Equatable { let label: String; let page: Int; let box: CGRect }

    /// The blanks of a flat or scanned form, read from its pages. 22 Dec: a form without fields only got "use Sign and type it yourself".
    static func blanks(_ data: Data, pages: Int = 20) -> [Blank] {
        guard let doc = PDFDocument(data: data), !doc.isLocked else { return [] }
        var out: [Blank] = []
        for p in 0..<min(pages, doc.pageCount) {
            if Task.isCancelled { return [] }
            guard let page = doc.page(at: p) else { continue }
            let (lines, rules) = autoreleasepool { () -> ([DocEngine.OCRLine], [CGRect]) in
                let pic = DocEngine.renderPage(page, maxWidth: 1700); return (DocEngine.recognize(pic), drawnLines(pic))
            }
            out += blanks(lines: lines, page: p, rules: rules)
        }
        return out
    }
    /// Pure: "Name: ________  Date: ____", "Email" with an empty line after it, "City ......". Signatures are left to Sign.
    /// `rules`: the lines drawn on the page to write on. The reader sees a long one as a single "_", so where they are is measured.
    static func blanks(lines: [DocEngine.OCRLine], page: Int = 0, rules: [CGRect] = []) -> [Blank] {
        // A label is a few words, then a colon or a drawn line; what follows must be a drawn line, nothing, or the next label.
        guard let rx = try? NSRegularExpression(pattern: #"(\p{L}[\p{L}\p{M}0-9 '’/()&.-]{0,40}?)\s*(?:[:：]\s*([_.…\-—]+)?|([_…]{2,}|\.{4,}))\s*(?=$|\p{L})"#) else { return [] }
        var out: [Blank] = []
        for l in lines {
            let t = l.text as NSString, n = CGFloat(max(1, t.length)), hits = rx.matches(in: l.text, range: NSRange(location: 0, length: t.length))
            func x(_ at: Int) -> CGFloat { l.box.minX + l.box.width * CGFloat(at) / n }
            // The drawn lines that belong to this piece of text: on its row, and before whatever stands next on that row.
            let next = lines.filter { $0.box.minX > l.box.minX + 0.01 && abs($0.box.midY - l.box.midY) < max($0.box.height, l.box.height) * 0.6 }.map(\.box.minX).min() ?? 1
            let mine = rules.filter { $0.midX > l.box.minX && $0.midX < next && $0.midY > l.box.midY - l.box.height * 0.1 && $0.midY < l.box.maxY + l.box.height * 0.5 }.sorted { $0.minX < $1.minX }
            for (i, m) in hits.enumerated() {
                let label = t.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
                guard label.count >= 2, label.split(separator: " ").count <= 6, label.range(of: #"(?i)\b(sign(ed|ature)?|initials)\b"#, options: .regularExpression) == nil else { continue }
                let end = NSMaxRange(m.range), drawn = m.range(at: 2).location != NSNotFound || m.range(at: 3).location != NSNotFound
                let from = x(NSMaxRange(m.range(at: 1)) + 1) + 0.008
                var to = i + 1 < hits.count ? x(hits[i + 1].range(at: 1).location) - 0.01 : drawn ? l.box.maxX : 0.94
                if i + 1 == hits.count, !drawn {
                    // Something printed after a colon is the answer, or not a question at all.
                    if end < t.length { continue }
                    // Up to whatever stands next on the same row.
                    for o in lines where o.box.minX > l.box.maxX - 0.005 && abs(o.box.midY - l.box.midY) < max(o.box.height, l.box.height) * 0.6 { to = min(to, o.box.minX - 0.01) }
                    // The drawn line may be read as a line of its own just beside it.
                    if let u = lines.first(where: { $0.box.minX > l.box.maxX - 0.005 && abs($0.box.midY - l.box.midY) < l.box.height && $0.text.range(of: #"^[_.…\-— ]+$"#, options: .regularExpression) != nil }) { to = max(to, u.box.maxX) }
                }
                if mine.count == hits.count {
                    out.append(Blank(label: label, page: page, box: CGRect(x: mine[i].minX + 0.004, y: l.box.minY, width: mine[i].width - 0.004, height: l.box.height))); continue
                }
                if drawn, to - from <= 0.07 { to = min(0.94, next - 0.01) }
                guard to - from > 0.07 else { continue }
                out.append(Blank(label: label, page: page, box: CGRect(x: from, y: l.box.minY, width: to - from, height: l.box.height)))
            }
        }
        return out
    }
    /// Every thin line drawn across at least a sixteenth of the page, 0…1 from the top left.
    static func drawnLines(_ img: UIImage) -> [CGRect] {
        let g = Stitcher.grayscale(img, width: Int(img.size.width * img.scale)), least = max(20, g.width / 16)
        guard g.rows > 0, g.width > 0 else { return [] }
        var open: [(x0: Int, x1: Int, y0: Int, y1: Int)] = [], out: [CGRect] = []
        func close(_ l: (x0: Int, x1: Int, y0: Int, y1: Int)) {
            if l.y1 - l.y0 < 9 { out.append(CGRect(x: Double(l.x0) / Double(g.width), y: Double(l.y0) / Double(g.rows), width: Double(l.x1 - l.x0) / Double(g.width), height: Double(l.y1 - l.y0 + 1) / Double(g.rows))) }
        }
        g.px.withUnsafeBufferPointer { px in
            for y in 0..<g.rows {
                var x = 0, runs: [(Int, Int)] = [], from = -1, last = -10
                let row = y * g.width
                while x <= g.width {
                    if x < g.width, px[row + x] < 170 { if from < 0 { from = x }; last = x }
                    else if from >= 0, x - last > 3 || x == g.width { if last - from >= least { runs.append((from, last)) }; from = -1 }
                    x += 1
                }
                var still: [(x0: Int, x1: Int, y0: Int, y1: Int)] = []
                for l in open {
                    if let k = runs.firstIndex(where: { $0.0 < l.x1 && $0.1 > l.x0 }) { still.append((min(l.x0, runs[k].0), max(l.x1, runs[k].1), l.y0, y)); runs.remove(at: k) } else { close(l) }
                }
                open = still + runs.map { ($0.0, $0.1, y, y) }
            }
        }
        open.forEach(close); return out
    }

    /// The answers typed onto the page, each on its own line and small enough to fit it.
    static func type(_ data: Data, blanks: [Blank], answers: [String]) -> Data? {
        guard let doc = PDFDocument(data: data), !doc.isLocked else { return nil }
        var stamps: [Int: [DocEngine.Stamp]] = [:]
        for (b, a) in zip(blanks, answers) {
            let s = a.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !s.isEmpty, let page = doc.page(at: b.page) else { continue }
            let size = PDFOverlay.displaySize(page), font = min(14, max(7, b.box.height * size.height * 0.82))
            let wide = (s as NSString).size(withAttributes: [.font: UIFont.systemFont(ofSize: font)]).width / max(1, size.width)
            let w = min(b.box.width, wide)
            stamps[b.page, default: []].append(DocEngine.Stamp(kind: .text(s), center: CGPoint(x: b.box.minX + w / 2, y: b.box.midY - b.box.height * 0.08), width: w, color: UIColor(red: 0.05, green: 0.1, blue: 0.45, alpha: 1)))
        }
        return stamps.isEmpty ? data : PDFOverlay.stamp(data, stamps: stamps)
    }

    private static func kind(of a: PDFAnnotation) -> Kind? {
        guard (a.type ?? "").contains("Widget") else { return nil }
        switch a.widgetFieldType {
        case .text: return .text
        case .choice: return .choice
        case .button: return a.widgetControlType == .checkBoxControl ? .checkbox : nil
        default: return nil
        }
    }
}
