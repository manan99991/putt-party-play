import Foundation
import PDFKit
import UIKit

/// "Make this a doc": a PDF, a scan, a photo of a page or plain words as a Word file whose text can be edited. Paragraphs, headings, bold and page
/// breaks are kept; pictures and exact layout are not, and the page says so. Made on the phone, opened by Word, Pages and Google Docs.
enum WordFromAnything {
    struct Line: Equatable, Sendable { var text: String; var x: Double; var y: Double; var h: Double; var right: Double; var bold = false }
    struct Block: Equatable, Sendable { enum Kind: Sendable { case heading, body, newPage }; var kind: Kind; var text: String; var bold = false }

    /// Lines of one page → paragraphs: a line that runs to the right edge goes on in the next one; a gap, an indent or a short line ends it.
    static func paragraphs(_ lines: [Line]) -> [Block] {
        guard !lines.isEmpty else { return [] }
        let hs = lines.map(\.h).sorted(), usual = hs[hs.count / 2], right = lines.map(\.right).max() ?? 1, left = lines.map(\.x).min() ?? 0
        var out: [Block] = []; var last: Line?
        for l in lines {
            let t = l.text.trimmingCharacters(in: .whitespacesAndNewlines); guard !t.isEmpty else { continue }
            let head = l.h > usual * 1.25 && t.count < 120
            if let p = last, var b = out.last, b.kind == (head ? .heading : .body), l.y - p.y < max(p.h, l.h) * 2.1, l.y > p.y,
               p.right > left + (right - left) * 0.82, !head, l.x - left < (right - left) * 0.03 || l.x <= p.x + 0.005, !startsItem(t), l.bold == p.bold {
                // A word cut at the end of the line is put back together.
                b.text = b.text.hasSuffix("-") && t.first?.isLowercase == true ? String(b.text.dropLast()) + t : joins(b.text, t) + t
                out[out.count - 1] = b
            } else { out.append(Block(kind: head ? .heading : .body, text: t, bold: l.bold)) }
            last = l
        }
        return out
    }
    private static func startsItem(_ t: String) -> Bool { t.range(of: #"^([-•*·–▪☐□]|\(?\d{1,3}[.)]|[a-z][.)])\s"#, options: .regularExpression) != nil }
    private static func joins(_ a: String, _ b: String) -> String { (a.unicodeScalars.last?.value ?? 0) > 0x2E80 && (b.unicodeScalars.first?.value ?? 0) > 0x2E80 ? a : a + " " }

    /// The Word file itself.
    static func docx(_ blocks: [Block]) -> Data? {
        func run(_ t: String, _ style: String) -> String { "<w:r>\(style.isEmpty ? "" : "<w:rPr>\(style)</w:rPr>")<w:t xml:space=\"preserve\">\(XLSXWriter.escape(clean(t)))</w:t></w:r>" }
        let body = blocks.map { b -> String in
            switch b.kind {
            case .newPage: return "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>"
            case .heading: return "<w:p><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>\(run(b.text, ""))</w:p>"
            case .body: return "<w:p>" + b.text.components(separatedBy: "\n").map { run($0, b.bold ? "<w:b/>" : "") }.joined(separator: "<w:r><w:br/></w:r>") + "</w:p>"
            }
        }.joined()
        let ns = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"", top = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        let files = [
            ("[Content_Types].xml", "\(top)<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>"),
            ("_rels/.rels", "\(top)<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>"),
            ("word/_rels/document.xml.rels", "\(top)<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"),
            ("word/styles.xml", "\(top)<w:styles \(ns)><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Yu Gothic\" w:cs=\"Mangal\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"264\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style><w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"80\"/><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr></w:style></w:styles>"),
            ("word/document.xml", "\(top)<w:document \(ns)><w:body>\(body)<w:sectPr><w:pgSz w:w=\"12240\" w:h=\"15840\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>")]
        return try? ZipWriter.zip(files.map { ZipWriter.Item(name: $0.0, data: Data($0.1.utf8)) }, keepPaths: true).get()
    }
    /// Signs a Word file may not hold at all.
    private static func clean(_ s: String) -> String { String(String.UnicodeScalarView(s.unicodeScalars.filter { $0.value >= 32 || $0 == "\t" })) }

    // MARK: from what was given

    /// The Word file for this item, or nil when there are no words in it. `progress` is per page.
    static func make(_ p: ChainPayload, name: String?, progress: @escaping @Sendable (Double) -> Void = { _ in }) async -> URL? {
        let blocks: [Block]
        switch p {
        case .text(let t): blocks = t.components(separatedBy: "\n\n").map { Block(kind: .body, text: $0.trimmingCharacters(in: .newlines)) }.filter { !$0.text.isEmpty }
        case .file(let d, "pdf"): blocks = await pdf(d, progress)
        default:
            guard let img = await OffPool.run({ ToolHandoff.image(p) }) else { return nil }
            blocks = await read(img)
        }
        guard blocks.contains(where: { $0.kind != .newPage }) else { return nil }
        let stem = name.map { ($0 as NSString).deletingPathExtension } ?? L("Document")
        return await OffPool.run { docx(blocks).flatMap { ShareTemp.write($0, name: stem, ext: "docx") } }
    }
    private static func read(_ img: UIImage) async -> [Block] {
        await OffPool.run { paragraphs(ChainText.readPage(img).ocr.sorted { $0.box.minY < $1.box.minY }.map { Line(text: $0.text, x: $0.box.minX, y: $0.box.minY, h: $0.box.height, right: $0.box.maxX) }) }
    }
    private static func pdf(_ d: Data, _ progress: @escaping @Sendable (Double) -> Void) async -> [Block] {
        guard let doc = PDFDocument(data: d), !doc.isLocked else { return [] }
        let held = Carried(v: doc), n = doc.pageCount; var out: [Block] = []
        for i in 0..<n {
            if Task.isCancelled { return [] }
            let typed = await OffPool.run { () -> [Line]? in
                guard let page = held.v.page(at: i), (page.string ?? "").filter(\.isLetter).count >= 12, let all = page.selection(for: page.bounds(for: .cropBox)) else { return nil }
                let box = page.bounds(for: .cropBox)
                return all.selectionsByLine().compactMap { s in
                    guard let t = s.string, !t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
                    let b = s.bounds(for: page), f = s.attributedString?.attribute(.font, at: 0, effectiveRange: nil) as? UIFont
                    return Line(text: t, x: (b.minX - box.minX) / box.width, y: 1 - (b.maxY - box.minY) / box.height, h: (f.map { Double($0.pointSize) * 1.2 } ?? Double(b.height)) / box.height, right: (b.maxX - box.minX) / box.width, bold: f?.fontDescriptor.symbolicTraits.contains(.traitBold) ?? false)
                }
            }
            if i > 0 { out.append(Block(kind: .newPage, text: "")) }
            if let typed { out += paragraphs(typed) }
            else if let img = await OffPool.run({ () -> Carried<UIImage>? in
                guard let page = held.v.page(at: i) else { return nil }
                let b = page.bounds(for: .cropBox), k = 2200 / max(b.width, b.height); return Carried(v: page.thumbnail(of: CGSize(width: b.width * k, height: b.height * k), for: .cropBox))
            }) { out += await read(img.v) }
            progress(Double(i + 1) / Double(n))
        }
        return out
    }
}
