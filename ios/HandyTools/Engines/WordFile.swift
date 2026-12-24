import UIKit
import PDFKit

/// A PDF as a Word document that can be worked on (24 Dec): its words put back together into paragraphs, with headings, lists and tables, page
/// after page. Typed pages give their own words; scanned ones are read. Pictures and the exact layout stay in the PDF, and the page says so.
enum WordFile {
    struct Line { var text: String; var box: CGRect; var size: CGFloat; var bold = false }      // box: normalized, top left first; size: points
    enum Block: Equatable {
        case text(String, size: CGFloat, bold: Bool, heading: Int, bullet: Bool)
        case table([[String]])
    }

    static func make(_ data: Data, only: [Int]? = nil, progress: ((Double) -> Void)? = nil) -> (data: Data, words: Int)? {
        guard let doc = PDFDocument(data: data), doc.pageCount > 0, !doc.isLocked else { return nil }
        let wanted = (only ?? Array(0..<doc.pageCount)).filter { $0 >= 0 && $0 < doc.pageCount }
        var pages: [[Block]] = []
        for (n, i) in wanted.enumerated() {
            if Task.isCancelled { return nil }
            pages.append(autoreleasepool { doc.page(at: i).map(blocks) ?? [] })
            progress?(Double(n + 1) / Double(wanted.count))
        }
        let words = pages.joined().reduce(0) { n, b in
            switch b { case .text(let t, _, _, _, _): return n + t.split(separator: " ").count
                       case .table(let r): return n + r.joined().reduce(0) { $0 + $1.split(separator: " ").count } }
        }
        guard words > 0, let first = wanted.first.flatMap({ doc.page(at: $0) }) else { return nil }
        return file(pages, paper: PDFOverlay.displaySize(first)).map { ($0, words) }
    }

    /// One page's blocks, in reading order.
    static func blocks(_ page: PDFPage) -> [Block] {
        let shown = PDFOverlay.displaySize(page)
        let typed = PDFSearchable.letters(page) >= 20
        let lines = typed ? own(page, shown) : []
        if !lines.isEmpty { return blocks(lines, cells: cells(page, shown), read: false) }
        let seen = DocEngine.recognize(DocEngine.renderPage(page, maxWidth: 2000))
        let rows = TableGrid.bands(seen).map { band in
            Line(text: band.map(\.text).joined(separator: " "), box: band.dropFirst().reduce(band[0].box) { $0.union($1.box) }, size: (band.map(\.box.height).max() ?? 0.02) * shown.height * 0.8)
        }
        return blocks(rows, cells: seen, read: true)
    }

    private static func own(_ page: PDFPage, _ shown: CGSize) -> [Line] {
        let turn = page.transform(for: .mediaBox)
        guard let all = page.selection(for: page.bounds(for: .mediaBox)) else { return [] }
        return all.selectionsByLine().compactMap { s in
            let r = s.bounds(for: page).applying(turn)
            guard let t = s.string?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty, r.width > 0.5, r.height > 0.5 else { return nil }
            let a = s.attributedString, font = (a?.length ?? 0) > 0 ? a?.attribute(.font, at: 0, effectiveRange: nil) as? UIFont : nil
            return Line(text: t, box: CGRect(x: r.minX / shown.width, y: 1 - r.maxY / shown.height, width: r.width / shown.width, height: r.height / shown.height),
                        size: font?.pointSize ?? r.height * 0.8, bold: font?.fontDescriptor.symbolicTraits.contains(.traitBold) ?? false)
        }
    }

    /// The pieces of each typed line that stand apart, for tables: a wide gap between two letters starts a new one.
    private static func cells(_ page: PDFPage, _ shown: CGSize) -> [DocEngine.OCRLine] {
        guard let words = page.string as NSString?, words.length > 0, words.length < 20_000 else { return [] }
        let turn = page.transform(for: .mediaBox)
        var out: [DocEngine.OCRLine] = [], text = "", box = CGRect.null
        func end() {
            let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
            if !t.isEmpty, !box.isNull { out.append(.init(text: t, box: CGRect(x: box.minX / shown.width, y: 1 - box.maxY / shown.height, width: box.width / shown.width, height: box.height / shown.height))) }
            text = ""; box = .null
        }
        for i in 0..<words.length {
            guard let u = UnicodeScalar(words.character(at: i)) else { continue }
            if u == "\n" || u == "\r" { end(); continue }
            if u == " " || u == "\t" { if !text.isEmpty { text += " " }; continue }
            let r = page.characterBounds(at: i).applying(turn)
            guard r.width > 0, r.height > 0 else { text.unicodeScalars.append(u); continue }
            if !box.isNull, r.minX - box.maxX > max(r.height, box.height) * 1.1 || abs(r.midY - box.midY) > box.height * 0.7 { end() }
            text.unicodeScalars.append(u); box = box.union(r)
        }
        end()
        return out
    }

    static func blocks(_ lines: [Line], cells: [DocEngine.OCRLine], read: Bool) -> [Block] {
        // A table first: three columns or more, with short cells (three columns of running text aren't one).
        if let g = TableGrid.grid(cells), g.rows.count >= 3, let top = g.rows.map(\.y.minY).min(), let end = g.rows.map(\.y.maxY).max() {
            let sizes = g.rows.flatMap(\.cells).filter { !$0.isEmpty }.map { $0.split(separator: " ").count }.sorted()
            if let mid = sizes.dropFirst(sizes.count / 2).first, mid <= 3 {
                return paragraphs(lines.filter { $0.box.midY < top }, read: read) + [.table(g.rows.map(\.cells))] + paragraphs(lines.filter { $0.box.midY > end }, read: read)
            }
        }
        return paragraphs(lines, read: read)
    }

    static func paragraphs(_ lines: [Line], read: Bool) -> [Block] {
        guard !lines.isEmpty else { return [] }
        let left = lines.map(\.box.minX).min()!, right = lines.map(\.box.maxX).max()!
        // The size most letters have is the running text.
        let bySize = lines.flatMap { l in [CGFloat](repeating: l.size, count: max(1, l.text.count / 8)) }.sorted(), body = max(1, bySize[bySize.count / 2])
        let slack: CGFloat = read ? 0.35 : 0.12
        var out: [(text: String, line: Line, last: Line, bullet: Bool)] = []
        for l in lines {
            let dot = l.text.range(of: #"^\s*[•▪◦‣●○■·*–-]\s+"#, options: .regularExpression), numbered = l.text.range(of: #"^\s*\(?\d{1,3}[.)]\s+"#, options: .regularExpression) != nil
            let clean = dot.map { String(l.text[$0.upperBound...]) } ?? l.text
            if let p = out.last, dot == nil, !numbered, abs(l.size - p.last.size) < p.last.size * slack, l.bold == p.last.bold || read,
               l.box.minY - p.last.box.maxY < p.last.box.height * 0.9, l.box.minY > p.last.box.minY,
               p.last.box.maxX > right - (right - left) * 0.15 {
                out[out.count - 1].text = joined(p.text, clean); out[out.count - 1].last = l
            } else { out.append((clean, l, l, dot != nil)) }
        }
        return out.map { p in
            let big = p.line.size / body, short = p.text.count < 90 && !p.text.hasSuffix(".")
            let heading = !short || p.bullet ? 0 : big >= (read ? 1.7 : 1.45) ? 1 : big >= (read ? 1.45 : 1.15) || (!read && p.line.bold) ? 2 : 0
            return .text(p.text, size: read ? 0 : p.line.size, bold: p.line.bold, heading: heading, bullet: p.bullet)
        }
    }

    /// "govern-" + "ment" is one word; Chinese and Japanese lines join without a space.
    static func joined(_ a: String, _ b: String) -> String {
        guard let end = a.last, let next = b.first else { return a + b }
        if end == "-", a.dropLast().last?.isLetter == true, next.isLowercase { return String(a.dropLast()) + b }
        if let u = end.unicodeScalars.first, u.value >= 0x2E80, u.value < 0xAC00 { return a + b }
        return a + " " + b
    }

    // MARK: the file

    static func file(_ pages: [[Block]], paper: CGSize) -> Data? {
        func x(_ s: String) -> String {
            String(s.unicodeScalars.filter { $0.value >= 32 || $0 == "\t" }).replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;").replacingOccurrences(of: ">", with: "&gt;")
        }
        var body = ""
        for (n, blocks) in pages.enumerated() {
            for b in blocks {
                switch b {
                case .text(let t, let size, let bold, let heading, let bullet):
                    var pr = heading > 0 ? "<w:pStyle w:val=\"Heading\(heading)\"/>" : ""
                    if bullet { pr += "<w:ind w:left=\"360\" w:hanging=\"360\"/>" }
                    var rp = bold ? "<w:b/>" : ""
                    if size > 0 { let half = Int((min(max(size, 7), 48) * 2).rounded()); rp += "<w:sz w:val=\"\(half)\"/><w:szCs w:val=\"\(half)\"/>" }
                    body += "<w:p>\(pr.isEmpty ? "" : "<w:pPr>\(pr)</w:pPr>")<w:r>\(rp.isEmpty ? "" : "<w:rPr>\(rp)</w:rPr>")\(bullet ? "<w:t xml:space=\"preserve\">•</w:t><w:tab/>" : "")<w:t xml:space=\"preserve\">\(x(t))</w:t></w:r></w:p>"
                case .table(let rows):
                    let cols = max(1, rows.map(\.count).max() ?? 1), wide = Int(max(200, paper.width - 108) * 20) / cols
                    let side = ["top", "left", "bottom", "right", "insideH", "insideV"].map { "<w:\($0) w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"BFBFBF\"/>" }.joined()
                    body += "<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>\(side)</w:tblBorders></w:tblPr><w:tblGrid>" + String(repeating: "<w:gridCol w:w=\"\(wide)\"/>", count: cols) + "</w:tblGrid>"
                    for r in rows {
                        body += "<w:tr>" + (0..<cols).map { c in "<w:tc><w:tcPr><w:tcW w:w=\"\(wide)\" w:type=\"dxa\"/></w:tcPr><w:p><w:r><w:t xml:space=\"preserve\">\(x(r.indices.contains(c) ? r[c] : ""))</w:t></w:r></w:p></w:tc>" }.joined() + "</w:tr>"
                    }
                    body += "</w:tbl><w:p/>"
                }
            }
            if n < pages.count - 1 { body += "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>" }
        }
        let head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n", w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        let size = "<w:sectPr><w:pgSz w:w=\"\(Int(paper.width * 20))\" w:h=\"\(Int(paper.height * 20))\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr>"
        func style(_ n: Int, _ half: Int) -> String {
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading\(n)\"><w:name w:val=\"heading \(n)\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"80\"/><w:outlineLvl w:val=\"\(n - 1)\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"\(half)\"/></w:rPr></w:style>"
        }
        let styles = head + "<w:styles \(w)><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Arial\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>\(style(1, 36))\(style(2, 28))</w:styles>"
        let kind = "application/vnd.openxmlformats-officedocument.wordprocessingml", rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        let parts: [(String, String)] = [
            ("[Content_Types].xml", head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"\(kind).document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"\(kind).styles+xml\"/></Types>"),
            ("_rels/.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"\(rel)/officeDocument\" Target=\"word/document.xml\"/></Relationships>"),
            ("word/document.xml", head + "<w:document \(w)><w:body>\(body)\(size)</w:body></w:document>"),
            ("word/styles.xml", styles),
            ("word/_rels/document.xml.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"\(rel)/styles\" Target=\"styles.xml\"/></Relationships>"),
        ]
        guard case .success(let d) = ZipWriter.zip(parts.map { .init(name: $0.0, data: Data($0.1.utf8)) }, keepPaths: true) else { return nil }
        return d
    }
}
