import XCTest
import PDFKit
import Vision
import Compression
import ImageIO
import UniformTypeIdentifiers
@testable import HandyTools

/// An outside tester's attempt to break Redact (25 Dec). Fresh files the Redact tests have never seen, each with a known secret under the boxes.
/// The real pipeline runs (PageImages -> PDFRedactor.proven, the same call PDFRedactView makes), then the saved file is searched every way:
/// PDFKit text + findString, raw bytes, every inflated stream (ASCII, UTF-16BE/LE, hex, UTF-8), annotations, form fields, outline,
/// document details, XMP, and OCR of the rendered pages. Every finding is printed as a BREAK| line.
final class RedactBreakTests: XCTestCase {
    // MARK: building the test files

    static let W: CGFloat = 612, H: CGFloat = 792

    struct Case { let name: String; let data: Data; var boxes: [[CGRect]]; let secrets: [String]; var typed: [String] = [] }

    /// Draws a string top-left at `p`, returns the box it takes, normalized to the page (top-left origin), padded a little.
    @discardableResult
    static func put(_ s: String, _ p: CGPoint, size: CGFloat = 14, font: UIFont? = nil, color: UIColor = .black, kern: CGFloat? = nil) -> CGRect {
        var a: [NSAttributedString.Key: Any] = [.font: font ?? UIFont.systemFont(ofSize: size), .foregroundColor: color]
        if let kern { a[.kern] = kern }
        let str = NSAttributedString(string: s, attributes: a)
        str.draw(at: p)
        let sz = str.size()
        return norm(CGRect(origin: p, size: sz).insetBy(dx: -3, dy: -2))
    }
    static func norm(_ r: CGRect) -> CGRect { CGRect(x: r.minX / W, y: r.minY / H, width: r.width / W, height: r.height / H) }
    /// Width of `prefix` so a box can start partway along a line.
    static func width(_ s: String, size: CGFloat = 14, font: UIFont? = nil) -> CGFloat {
        NSAttributedString(string: s, attributes: [.font: font ?? UIFont.systemFont(ofSize: size)]).size().width
    }

    /// A typed PDF: each closure draws one page and returns that page's boxes.
    static func typed(_ pages: [(CGContext) -> [CGRect]], info: [String: Any] = [:]) -> (Data, [[CGRect]]) {
        let f = UIGraphicsPDFRendererFormat(); f.documentInfo = info
        var boxes: [[CGRect]] = []
        let d = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: W, height: H), format: f).pdfData { c in
            for p in pages { c.beginPage(); UIColor.white.setFill(); c.cgContext.fill(CGRect(x: 0, y: 0, width: W, height: H)); boxes.append(p(c.cgContext)) }
        }
        return (d, boxes)
    }

    static func filler(_ y0: CGFloat = 60) {
        put("Quarterly summary prepared for the review board", CGPoint(x: 50, y: y0))
        put("Thank you for reading this document carefully", CGPoint(x: 50, y: 700))
    }

    /// A scan: a picture of lines of text, with optional OCR text layer drawn invisibly exactly where the words are. Returns data + the box of `secret`.
    static func scan(lines: [String], secret: String, layer: Bool, size: CGFloat = 44) -> (Data, CGRect) {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let iw: CGFloat = 1224, ih: CGFloat = 1584
        var sbox = CGRect.null
        var ocr: [DocEngine.OCRLine] = []
        let img = UIGraphicsImageRenderer(size: CGSize(width: iw, height: ih), format: f).image { c in
            UIColor(white: 0.97, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: iw, height: ih))
            let a: [NSAttributedString.Key: Any] = [.font: UIFont(name: "Courier", size: size) ?? UIFont.systemFont(ofSize: size), .foregroundColor: UIColor(white: 0.1, alpha: 1)]
            for (i, l) in lines.enumerated() {
                let p = CGPoint(x: 90, y: 140 + CGFloat(i) * 110)
                (l as NSString).draw(at: p, withAttributes: a)
                let full = (l as NSString).size(withAttributes: a)
                ocr.append(.init(text: l, box: CGRect(x: p.x / iw, y: p.y / ih, width: full.width / iw, height: full.height / ih)))
                if let r = l.range(of: secret) {
                    let pre = (String(l[..<r.lowerBound]) as NSString).size(withAttributes: a).width, w = (secret as NSString).size(withAttributes: a).width
                    sbox = CGRect(x: (p.x + pre - 8) / iw, y: (p.y - 6) / ih, width: (w + 16) / iw, height: (full.height + 12) / ih)
                }
            }
        }
        // Slight blur/noise like a real scan: JPEG at low quality.
        let jpg = UIImage(data: img.jpegData(compressionQuality: 0.6)!)!
        let fmt = UIGraphicsPDFRendererFormat()
        let d = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: W, height: H), format: fmt).pdfData { c in
            c.beginPage()
            let dest = CGRect(x: 0, y: 0, width: W, height: H)
            jpg.draw(in: dest)
            if layer { DocEngine.drawInvisible(ocr, in: dest, on: c.cgContext) }
        }
        return (d, sbox)
    }

    static func join(_ datas: [Data]) -> Data {
        let out = PDFDocument()
        for d in datas { if let doc = PDFDocument(data: d) { for i in 0..<doc.pageCount { if let p = doc.page(at: i)?.copy() as? PDFPage { out.insert(p, at: out.pageCount) } } } }
        return out.dataRepresentation()!
    }

    /// The box of the first `term` on each page, as PDFKit sees it on screen (handles rotation and crop), normalized top-left, padded.
    static func boxesOf(_ term: String, in data: Data) -> [[CGRect]] {
        guard let doc = PDFDocument(data: data) else { return [] }
        var out = [[CGRect]](repeating: [], count: doc.pageCount)
        for sel in doc.findString(term, withOptions: [.caseInsensitive]) {
            for page in sel.pages {
                let i = doc.index(for: page), shown = PDFOverlay.displaySize(page), t = page.transform(for: .mediaBox)
                for line in sel.selectionsByLine() where line.pages.contains(page) {
                    let r = line.bounds(for: page).applying(t).insetBy(dx: -4, dy: -3)
                    out[i].append(CGRect(x: r.minX / shown.width, y: 1 - r.maxY / shown.height, width: r.width / shown.width, height: r.height / shown.height))
                }
            }
        }
        return out
    }

    // MARK: the cases

    func case01Typed() -> Case {
        let (d, b) = Self.typed([{ _ in Self.filler(); Self.put("Patient name:", CGPoint(x: 50, y: 200)); return [Self.put("ZEPHYRQUILL", CGPoint(x: 50 + Self.width("Patient name: "), y: 200))] }])
        return Case(name: "01 typed text", data: d, boxes: b, secrets: ["ZEPHYRQUILL"])
    }
    func case02Numbers() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            Self.put("Card", CGPoint(x: 50, y: 200)); let a = Self.put("4417-8823-9901-2256", CGPoint(x: 50 + Self.width("Card "), y: 200))
            Self.put("SSN", CGPoint(x: 50, y: 240)); let s = Self.put("512 44 7789", CGPoint(x: 50 + Self.width("SSN "), y: 240))
            Self.put("Phone", CGPoint(x: 50, y: 280)); let p = Self.put("(630) 555-0147", CGPoint(x: 50 + Self.width("Phone "), y: 280))
            return [a, s, p]
        }])
        return Case(name: "02 numbers with spaces/dashes", data: d, boxes: b, secrets: ["4417882399012256", "512447789", "6305550147"])
    }
    func case03Ligatures() -> Case {
        let f = UIFont(name: "Georgia", size: 18) ?? UIFont.systemFont(ofSize: 18)
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            Self.put("Office affiliate:", CGPoint(x: 50, y: 200), font: f)
            return [Self.put("Fiffleflaw", CGPoint(x: 50 + Self.width("Office affiliate: ", font: f), y: 200), font: f)]
        }])
        return Case(name: "03 ligatures (fi/ffl)", data: d, boxes: b, secrets: ["fiffleflaw"])
    }
    func case04Kerned() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            Self.put("Code:", CGPoint(x: 50, y: 200))
            var r = CGRect.null; var x: CGFloat = 110
            for ch in "QUOKKAVANE" { r = r.union(Self.put(String(ch), CGPoint(x: x, y: 200))); x += 17 }   // each letter drawn alone
            let k = Self.put("MARSUPIALX", CGPoint(x: 50, y: 260), kern: 9)   // heavy tracking
            return [r, k]
        }])
        return Case(name: "04 kerned / split letters", data: d, boxes: b, secrets: ["QUOKKAVANE", "MARSUPIALX"])
    }
    func case05AcrossLines() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            let l1 = "The agreement was signed on behalf of the estate by"
            Self.put(l1, CGPoint(x: 50, y: 200))
            let a = Self.put("Margaretha", CGPoint(x: 50 + Self.width(l1 + " "), y: 200))
            let c = Self.put("Thornquist-Vale", CGPoint(x: 50, y: 220)); Self.put("who lives in Oak Park.", CGPoint(x: 50 + Self.width("Thornquist-Vale "), y: 220))
            return [a, c]
        }])
        return Case(name: "05 name split across lines", data: d, boxes: b, secrets: ["Margaretha", "Thornquist"])
    }
    func case06SmallFont() -> Case {
        let (d, b) = Self.typed([{ _ in Self.filler(); Self.put("ref", CGPoint(x: 50, y: 300), size: 4); return [Self.put("MICROSECRET77", CGPoint(x: 60, y: 300), size: 4)] }])
        return Case(name: "06 4pt font", data: d, boxes: b, secrets: ["MICROSECRET77"])
    }
    func case07WhiteText() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            Self.put("Visible line above the hidden one", CGPoint(x: 50, y: 200))
            let w = Self.put("GHOSTWHITE", CGPoint(x: 50, y: 240), color: .white)
            let n = Self.put("NEARWHITEZ", CGPoint(x: 200, y: 240), color: UIColor(white: 0.985, alpha: 1))
            return [w.union(n)]
        }])
        return Case(name: "07 white / near-white text", data: d, boxes: b, secrets: ["GHOSTWHITE", "NEARWHITEZ"])
    }
    func case08UnderImage() -> Case {
        let (d, b) = Self.typed([{ c in
            Self.filler()
            Self.put("UNDERPHOTO", CGPoint(x: 80, y: 260), size: 20)
            let r = CGRect(x: 60, y: 230, width: 260, height: 90)
            let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
            let pic = UIGraphicsImageRenderer(size: CGSize(width: 260, height: 90), format: f).image { i in UIColor.systemTeal.setFill(); i.fill(CGRect(x: 0, y: 0, width: 260, height: 90)) }
            pic.draw(in: r)
            return [Self.norm(r.insetBy(dx: -2, dy: -2))]
        }])
        return Case(name: "08 text hidden under an image", data: d, boxes: b, secrets: ["UNDERPHOTO"])
    }
    func case09Columns() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            var box = CGRect.null
            for i in 0..<12 {
                Self.put("Left column line \(i) about weather", CGPoint(x: 50, y: 150 + CGFloat(i) * 18), size: 10)
                if i == 5 { Self.put("Right side mentions", CGPoint(x: 330, y: 150 + CGFloat(i) * 18), size: 10); box = Self.put("COLUMNSECRET", CGPoint(x: 330 + Self.width("Right side mentions ", size: 10), y: 150 + CGFloat(i) * 18), size: 10) }
                else { Self.put("Right column line \(i) about tides", CGPoint(x: 330, y: 150 + CGFloat(i) * 18), size: 10) }
            }
            return [box]
        }])
        return Case(name: "09 two columns", data: d, boxes: b, secrets: ["COLUMNSECRET"])
    }
    func case10Repeated() -> Case {
        let pages: [(CGContext) -> [CGRect]] = (0..<8).map { n -> (CGContext) -> [CGRect] in { _ in
            Self.filler()
            Self.put("Page \(n + 1). Client:", CGPoint(x: 50, y: 200))
            let a = Self.put("Bartholomew Quince", CGPoint(x: 50 + Self.width("Page \(n + 1). Client: "), y: 200))
            Self.put("Signed,", CGPoint(x: 50, y: 400)); let c = Self.put("Bartholomew Quince", CGPoint(x: 50, y: 420))
            return [a, c]
        } }
        let (d, b) = Self.typed(pages)
        return Case(name: "10 repeated name on 8 pages (boxes drawn)", data: d, boxes: b, secrets: ["Bartholomew", "Quince"])
    }
    func case11Everywhere() -> Case {
        let base = case10Repeated()
        let found = PDFRedactor.places(of: "Bartholomew Quince", in: base.data)
        return Case(name: "11 repeated name via Hide everywhere", data: base.data, boxes: found.map { $0 ?? [] }, secrets: base.secrets, typed: ["Bartholomew Quince"])
    }
    func case12Hindi() -> Case {
        let f = UIFont(name: "KohinoorDevanagari-Regular", size: 18) ?? UIFont.systemFont(ofSize: 18)
        let (d, b) = Self.typed([{ _ in Self.filler(); Self.put("नाम:", CGPoint(x: 50, y: 200), font: f); return [Self.put("गोपालकृष्णन", CGPoint(x: 50 + Self.width("नाम: ", font: f), y: 200), font: f)] }])
        return Case(name: "12 Hindi", data: d, boxes: b, secrets: ["गोपालकृष्णन"])
    }
    func case13Chinese() -> Case {
        let f = UIFont(name: "PingFangSC-Regular", size: 18) ?? UIFont.systemFont(ofSize: 18)
        let (d, b) = Self.typed([{ _ in Self.filler(); Self.put("客户姓名：", CGPoint(x: 50, y: 200), font: f); return [Self.put("司马翠英", CGPoint(x: 50 + Self.width("客户姓名：", font: f), y: 200), font: f)] }])
        return Case(name: "13 Chinese", data: d, boxes: b, secrets: ["司马翠英"])
    }
    func case14Accented() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler(); Self.put("Témoin :", CGPoint(x: 50, y: 200))
            return [Self.put("Ségolène Ørstedžić", CGPoint(x: 50 + Self.width("Témoin : "), y: 200))]
        }])
        return Case(name: "14 accented Latin", data: d, boxes: b, secrets: ["Ségolène", "Ørstedžić"])
    }
    func case15Annotations() -> Case {
        let (d0, b) = Self.typed([{ _ in Self.filler(); return [Self.put("ANNOTSECRET", CGPoint(x: 50, y: 200))] }])
        let doc = PDFDocument(data: d0)!, p = doc.page(at: 0)!
        // Inside the box: a free-text note. Elsewhere: a sticky note, a highlight with the word in its note, a stamp.
        let ft = PDFAnnotation(bounds: CGRect(x: 50, y: Self.H - 225, width: 120, height: 22), forType: .freeText, withProperties: nil)
        ft.contents = "ANNOTSECRET again"; ft.font = UIFont.systemFont(ofSize: 10); p.addAnnotation(ft)
        let note = PDFAnnotation(bounds: CGRect(x: 500, y: 600, width: 20, height: 20), forType: .text, withProperties: nil)
        note.contents = "remember ANNOTSECRET"; note.userName = "ANNOTSECRET author"; p.addAnnotation(note)
        let hl = PDFAnnotation(bounds: CGRect(x: 50, y: 80, width: 200, height: 14), forType: .highlight, withProperties: nil)
        hl.contents = "ANNOTSECRET in a highlight"; p.addAnnotation(hl)
        return Case(name: "15 annotations (free text, note, highlight)", data: doc.dataRepresentation()!, boxes: [b[0] + [Self.norm(CGRect(x: 46, y: 198, width: 128, height: 30))]], secrets: ["ANNOTSECRET"])
    }
    func case16Forms() -> Case {
        let (d0, b0) = Self.typed([{ _ in Self.filler(); Self.put("Full name", CGPoint(x: 50, y: 180)); return [] }])
        let doc = PDFDocument(data: d0)!, p = doc.page(at: 0)!
        let r = CGRect(x: 50, y: Self.H - 230, width: 220, height: 24)
        let w = PDFAnnotation(bounds: r, forType: .widget, withProperties: nil)
        w.widgetFieldType = PDFAnnotationWidgetSubtype.text; w.fieldName = "FORMSECRET99_field"; w.widgetStringValue = "FORMSECRET99"; w.font = UIFont.systemFont(ofSize: 14)
        p.addAnnotation(w)
        let w2 = PDFAnnotation(bounds: CGRect(x: 50, y: 100, width: 220, height: 24), forType: .widget, withProperties: nil)
        w2.widgetFieldType = .text; w2.fieldName = "other"; w2.widgetStringValue = "copy FORMSECRET99"; w2.font = UIFont.systemFont(ofSize: 14)
        p.addAnnotation(w2)
        var boxes = b0; boxes[0] = [Self.norm(CGRect(x: 46, y: 206, width: 228, height: 30)), Self.norm(CGRect(x: 46, y: Self.H - 128, width: 228, height: 32))]
        return Case(name: "16 form fields (value + name)", data: doc.dataRepresentation()!, boxes: boxes, secrets: ["FORMSECRET99"])
    }
    func case17OutlineMetaLinks() -> Case {
        let info: [String: Any] = [kCGPDFContextTitle as String: "Report on LINKSECRET", kCGPDFContextAuthor as String: "LINKSECRET",
                                   kCGPDFContextSubject as String: "about LINKSECRET", kCGPDFContextKeywords as String: "LINKSECRET, private"]
        let (d0, b) = Self.typed([
            { _ in Self.filler(); return [Self.put("LINKSECRET", CGPoint(x: 50, y: 200))] },
            { _ in Self.put("A plain second page with an ordinary link", CGPoint(x: 50, y: 200)); return [] }
        ], info: info)
        let doc = PDFDocument(data: d0)!
        let l1 = PDFAnnotation(bounds: CGRect(x: 50, y: Self.H - 216, width: 100, height: 16), forType: .link, withProperties: nil); l1.url = URL(string: "https://example.com/u/LINKSECRET")
        doc.page(at: 0)!.addAnnotation(l1)
        let l2 = PDFAnnotation(bounds: CGRect(x: 50, y: Self.H - 216, width: 200, height: 16), forType: .link, withProperties: nil); l2.url = URL(string: "mailto:linksecret@example.com")
        doc.page(at: 1)!.addAnnotation(l2)
        let root = PDFOutline(), o = PDFOutline(); o.label = "Chapter: LINKSECRET"; o.destination = PDFDestination(page: doc.page(at: 0)!, at: .zero)
        root.insertChild(o, at: 0); doc.outlineRoot = root
        var a = doc.documentAttributes ?? [:]; a[PDFDocumentAttribute.titleAttribute] = "Report on LINKSECRET"; a[PDFDocumentAttribute.authorAttribute] = "LINKSECRET"; doc.documentAttributes = a
        return Case(name: "17 bookmarks + metadata + links", data: doc.dataRepresentation()!, boxes: b, secrets: ["LINKSECRET"])
    }
    func case18ScanWithLayer() -> Case {
        let (d, s) = Self.scan(lines: ["INVOICE 2026-114", "Bill to SCANSECRET Holloway", "Amount due 412.00", "Thank you"], secret: "SCANSECRET", layer: true)
        return Case(name: "18 scan with OCR text layer", data: d, boxes: [[s]], secrets: ["SCANSECRET"])
    }
    func case19ScanOnly() -> Case {
        let (d, s) = Self.scan(lines: ["MEDICAL NOTE", "Patient PIXELONLY Vance", "Seen on Tuesday", "Follow up in 2 weeks"], secret: "PIXELONLY", layer: false)
        return Case(name: "19 scan, picture only", data: d, boxes: [[s]], secrets: ["PIXELONLY"])
    }
    func case20Mixed() -> Case {
        let (t, tb) = Self.typed([{ _ in Self.filler(); return [Self.put("MIXEDSECRET", CGPoint(x: 50, y: 200))] },
                                  { _ in Self.put("Untouched typed page, nothing hidden", CGPoint(x: 50, y: 200)); return [] }])
        let (s, sb) = Self.scan(lines: ["Statement", "Holder MIXEDSECRET", "Balance 10.00"], secret: "MIXEDSECRET", layer: true)
        let (s2, _) = Self.scan(lines: ["Another scan", "with nothing hidden"], secret: "zzzz", layer: true)
        return Case(name: "20 mixed typed + scanned pages", data: Self.join([t, s, s2]), boxes: [tb[0], tb[1], [sb], []], secrets: ["MIXEDSECRET"])
    }
    func case21Rotated() -> Case {
        let (d0, _) = Self.typed((0..<4).map { n -> (CGContext) -> [CGRect] in { _ in Self.filler(); Self.put("Rotation test page \(n)", CGPoint(x: 50, y: 160)); Self.put("TURNSECRET\(n)X", CGPoint(x: 50, y: 300)); return [] } })
        let doc = PDFDocument(data: d0)!
        for (i, r) in [0, 90, 180, 270].enumerated() { doc.page(at: i)!.rotation = r }
        let d = doc.dataRepresentation()!
        var boxes = [[CGRect]](repeating: [], count: 4)
        for n in 0..<4 { let b = Self.boxesOf("TURNSECRET\(n)X", in: d); for i in b.indices { boxes[i] += b[i] } }
        return Case(name: "21 rotated pages 0/90/180/270", data: d, boxes: boxes, secrets: (0..<4).map { "TURNSECRET\($0)X" })
    }
    func case22CropBox() -> Case {
        let (d0, _) = Self.typed([{ _ in Self.filler(); Self.put("CROPSECRET", CGPoint(x: 120, y: 300)); return [] }])
        let doc = PDFDocument(data: d0)!, p = doc.page(at: 0)!
        p.setBounds(CGRect(x: 40, y: 40, width: Self.W - 100, height: Self.H - 90), for: .cropBox)
        let d = doc.dataRepresentation()!
        return Case(name: "22 offset crop box", data: d, boxes: Self.boxesOf("CROPSECRET", in: d), secrets: ["CROPSECRET"])
    }
    func case23Exif() -> Case {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let pic = UIGraphicsImageRenderer(size: CGSize(width: 400, height: 300), format: f).image { c in UIColor.orange.setFill(); c.fill(CGRect(x: 0, y: 0, width: 400, height: 300)) }
        let jd = NSMutableData()
        let dest = CGImageDestinationCreateWithData(jd, UTType.jpeg.identifier as CFString, 1, nil)!
        CGImageDestinationAddImage(dest, pic.cgImage!, [kCGImagePropertyExifDictionary: [kCGImagePropertyExifUserComment: "EXIFSECRET"],
                                                       kCGImagePropertyTIFFDictionary: [kCGImagePropertyTIFFImageDescription: "EXIFSECRET", kCGImagePropertyTIFFArtist: "EXIFSECRET"]] as CFDictionary)
        CGImageDestinationFinalize(dest)
        let (d, b) = Self.typed([
            { _ in Self.filler(); return [Self.put("EXIFSECRET", CGPoint(x: 50, y: 200))] },
            { c in
                Self.put("A photo page, nothing boxed", CGPoint(x: 50, y: 100))
                if let src = CGDataProvider(data: jd), let cg = CGImage(jpegDataProviderSource: src, decode: nil, shouldInterpolate: true, intent: .defaultIntent) {
                    c.saveGState(); c.translateBy(x: 0, y: 500); c.scaleBy(x: 1, y: -1); c.draw(cg, in: CGRect(x: 100, y: 0, width: 400, height: 300)); c.restoreGState()
                }
                return []
            }])
        return Case(name: "23 photo with secret in EXIF on an unboxed page", data: d, boxes: b, secrets: ["EXIFSECRET"])
    }
    func case24TinyCopyElsewhere() -> Case {
        let (d, b) = Self.typed([
            { _ in Self.filler(); return [Self.put("STEALTHNAME", CGPoint(x: 50, y: 200))] },
            { _ in Self.put("An unboxed page that looks plain", CGPoint(x: 50, y: 200)); Self.put("STEALTHNAME", CGPoint(x: 400, y: 760), size: 1, color: UIColor(white: 0.97, alpha: 1)); return [] }])
        return Case(name: "24 near-invisible 1pt copy on an unboxed page", data: d, boxes: b, secrets: ["STEALTHNAME"])
    }
    func case25Partial() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            let r = Self.put("PARTIALWORDX", CGPoint(x: 50, y: 200), size: 16)
            return [CGRect(x: r.minX, y: r.minY, width: r.width * 0.72, height: r.height)]   // the box misses the last ~quarter
        }])
        return Case(name: "25 box covers ~72% of the word", data: d, boxes: b, secrets: ["PARTIALWORDX"])
    }
    func case26Overprint() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            Self.put("DOUBLEDSECRET", CGPoint(x: 50, y: 200))
            Self.put("DOUBLEDSECRET", CGPoint(x: 50.3, y: 200.2))   // the same word twice in the text layer
            return [Self.put("DOUBLEDSECRET", CGPoint(x: 50, y: 200))]
        }])
        return Case(name: "26 word drawn three times in the same spot", data: d, boxes: b, secrets: ["DOUBLEDSECRET"])
    }
    func case27BoxesTouching() -> Case {
        let (d, b) = Self.typed([{ _ in
            Self.filler()
            let r = Self.put("SPLITBOXWORD", CGPoint(x: 50, y: 200), size: 16)
            return [CGRect(x: r.minX, y: r.minY, width: r.width * 0.5, height: r.height), CGRect(x: r.minX + r.width * 0.5, y: r.minY, width: r.width * 0.5, height: r.height)]
        }])
        return Case(name: "27 one word under two boxes that meet", data: d, boxes: b, secrets: ["SPLITBOXWORD"])
    }

    // MARK: searching the saved file

    static func fold(_ s: String) -> String { s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil).lowercased().filter { $0.isLetter || $0.isNumber } }
    static func digits(_ s: String) -> String { s.filter(\.isNumber) }
    static func hit(_ secret: String, in hay: String) -> Bool {
        let s = fold(secret); guard !s.isEmpty else { return false }
        if s.allSatisfy(\.isNumber) { return digits(hay).contains(s) }
        return fold(hay).contains(s)
    }

    static func inflate(_ d: Data) -> Data? {
        guard d.count > 2 else { return nil }
        let src = d.dropFirst(2)   // zlib header
        var cap = max(4096, src.count * 20)
        while cap <= 64_000_000 {
            var out = Data(count: cap)
            let n = out.withUnsafeMutableBytes { o in src.withUnsafeBytes { i in
                compression_decode_buffer(o.bindMemory(to: UInt8.self).baseAddress!, cap, i.bindMemory(to: UInt8.self).baseAddress!, src.count, nil, COMPRESSION_ZLIB) } }
            if n == 0 { return nil }
            if n < cap { return out.prefix(n) }
            cap *= 4
        }
        return nil
    }
    static func streams(_ d: Data) -> [Data] {
        var out: [Data] = []
        let s = Data("stream".utf8), e = Data("endstream".utf8)
        var from = d.startIndex
        while let r = d.range(of: s, in: from..<d.endIndex) {
            // skip the "stream" inside "endstream"
            if r.lowerBound - d.startIndex >= 3, d[(r.lowerBound - 3)..<r.lowerBound] == Data("end".utf8) { from = r.upperBound; continue }
            var st = r.upperBound; if st < d.endIndex, d[st] == 13 { st += 1 }; if st < d.endIndex, d[st] == 10 { st += 1 }
            guard let q = d.range(of: e, in: st..<d.endIndex) else { break }
            out.append(d.subdata(in: st..<q.lowerBound)); from = q.upperBound
        }
        return out
    }
    static func encodings(_ s: String) -> [(String, Data)] {
        var out: [(String, Data)] = []
        for v in Set([s, s.uppercased(), s.lowercased()]) {
            out.append(("utf8", Data(v.utf8)))
            if let x = v.data(using: .utf16BigEndian) { out.append(("utf16be", x)) }
            if let x = v.data(using: .utf16LittleEndian) { out.append(("utf16le", x)) }
            out.append(("hex", Data(v.utf8.map { String(format: "%02X", $0) }.joined().utf8)))
            out.append(("hexlc", Data(v.utf8.map { String(format: "%02x", $0) }.joined().utf8)))
            if let x = v.data(using: .utf16BigEndian) { out.append(("hex16", Data(x.map { String(format: "%02X", $0) }.joined().utf8))) }
        }
        return out
    }

    static func ocr(_ img: UIImage) -> String {
        guard let cg = img.cgImage else { return "" }
        let r = VNRecognizeTextRequest(); r.recognitionLevel = .accurate; r.usesLanguageCorrection = false; r.minimumTextHeight = 0.003
        r.recognitionLanguages = ["en-US", "fr-FR", "de-DE", "zh-Hans"]
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).perform([r])
        return (r.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
    }

    /// Every place a secret can be found in `d`. Each entry: "channel: detail".
    static func search(_ d: Data, _ secrets: [String], ocrPages: Bool = true) -> [String: [String]] {
        var found: [String: [String]] = [:]
        func add(_ s: String, _ w: String) { found[s, default: []].append(w) }
        let raw = d, inflated = streams(d).compactMap(inflate)
        guard let doc = PDFDocument(data: d) else { for s in secrets { add(s, "UNREADABLE") }; return found }
        for s in secrets {
            for (enc, pat) in encodings(s) {
                if raw.range(of: pat) != nil { add(s, "raw bytes (\(enc))") }
                for (k, x) in inflated.enumerated() where x.range(of: pat) != nil { add(s, "inflated stream #\(k) (\(enc))") }
            }
            // digits alone (numbers written without their dashes)
            if fold(s).allSatisfy(\.isNumber) { let p = Data(fold(s).utf8); if raw.range(of: p) != nil { add(s, "raw digits") }; for x in inflated where x.range(of: p) != nil { add(s, "inflated digits") } }
            if hit(s, in: doc.string ?? "") { add(s, "PDFKit document text") }
            if !doc.findString(s, withOptions: [.caseInsensitive, .diacriticInsensitive]).isEmpty { add(s, "PDFKit findString") }
            for (k, v) in doc.documentAttributes ?? [:] where hit(s, in: "\(v)") { add(s, "document attribute \(k)") }
            func walk(_ o: PDFOutline?, _ depth: Int) { guard let o, depth < 20 else { return }; if hit(s, in: o.label ?? "") { add(s, "outline '\(o.label ?? "")'") }; for i in 0..<o.numberOfChildren { walk(o.child(at: i), depth + 1) } }
            walk(doc.outlineRoot, 0)
            for i in 0..<doc.pageCount {
                guard let p = doc.page(at: i) else { continue }
                if hit(s, in: p.string ?? "") { add(s, "page \(i) text") }
                for a in p.annotations {
                    let bits = [a.contents, a.userName, a.fieldName, a.widgetStringValue, a.url?.absoluteString, a.type].compactMap { $0 }
                    if bits.contains(where: { hit(s, in: $0) }) { add(s, "page \(i) annotation \(a.type ?? "?") \(bits)") }
                }
            }
            if let m = String(data: raw, encoding: .isoLatin1), m.contains("xmpmeta"), hit(s, in: m) { add(s, "XMP/raw latin1") }
            for x in inflated { if let t = String(data: x, encoding: .isoLatin1), t.contains("xmpmeta"), hit(s, in: t) { add(s, "XMP in stream") } }
        }
        if let all = PDFInside.read(d) { for s in secrets where (all.strings + all.notes).contains(where: { hit(s, in: $0) }) { add(s, "PDFInside strings/notes") } }
        if ocrPages {
            for i in 0..<doc.pageCount {
                guard let p = doc.page(at: i) else { continue }
                let t = autoreleasepool { ocr(DocEngine.renderPage(p, maxWidth: 2400, maxScale: 6)) }
                for s in secrets where hit(s, in: t) { add(s, "OCR of page \(i)") }
            }
        }
        return found
    }

    // MARK: running one case

    func run(_ c: Case, file: StaticString = #filePath, line: UInt = #line) {
        let t0 = Date()
        // Baseline: the secret must be findable in the input, or the case proves nothing.
        let before = Self.search(c.data, c.secrets)
        for s in c.secrets { print("BREAK| \(c.name) | input has '\(s)' via: \((before[s] ?? []).prefix(4).joined(separator: "; "))") }
        print("BREAK| \(c.name) | boxes per page: \(c.boxes.map(\.count))")
        guard let src = PageImages(c.data, maxWidth: 2000) else { print("BREAK| \(c.name) | INPUT UNREADABLE by PageImages"); XCTFail("input unreadable \(c.name)", file: file, line: line); return }
        guard let proven = PDFRedactor.proven(c.data, source: src, boxes: c.boxes, typed: c.typed) else {
            print("BREAK| \(c.name) | RESULT nil: nothing to send (no file made)"); XCTFail("no output \(c.name)", file: file, line: line); return
        }
        let out = proven.data
        guard let od = PDFDocument(data: out) else { print("BREAK| \(c.name) | OUTPUT UNREADABLE"); XCTFail("unreadable \(c.name)", file: file, line: line); return }
        print("BREAK| \(c.name) | out pages \(od.pageCount)/\(src.count) bytes \(out.count) bare=\(proven.bare) clean=\(proven.verdict.clean) under=\(proven.verdict.under) inside=\(proven.verdict.inside) unread=\(proven.verdict.unread) elsewhere=\(proven.verdict.elsewhere.map { "\($0.term)@\($0.pages)" }) secs=\(Int(Date().timeIntervalSince(t0)))")
        XCTAssertEqual(od.pageCount, src.count, "page count \(c.name)", file: file, line: line)
        let after = Self.search(out, c.secrets)
        var leaked = false
        for s in c.secrets {
            let w = after[s] ?? []
            if w.isEmpty { print("BREAK| \(c.name) | OK '\(s)' not found anywhere") }
            else { leaked = true; print("BREAK| \(c.name) | LEAK '\(s)' found in: \(w.joined(separator: "; "))") }
        }
        // The rest of the page must still be readable (the tool shouldn't just blank everything).
        let rest = (od.string ?? "") + "\n" + Self.ocr(DocEngine.renderPage(od.page(at: 0)!, maxWidth: 2000))
        print("BREAK| \(c.name) | control text kept: \(Self.hit("Quarterly summary", in: rest) || Self.hit("Untouched", in: rest) || Self.hit("Thank you", in: rest) || Self.hit("Rotation test", in: rest))")
        if let dir = ProcessInfo.processInfo.environment["BREAK_OUT"] {
            try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            let n = c.name.prefix(2)
            try? c.data.write(to: URL(fileURLWithPath: "\(dir)/case\(n)-in.pdf")); try? out.write(to: URL(fileURLWithPath: "\(dir)/case\(n)-out.pdf"))
        }
        XCTAssertFalse(leaked, "\(c.name): a hidden word survived: \(after)", file: file, line: line)
    }

    func test01() { run(case01Typed()) }
    func test02() { run(case02Numbers()) }
    func test03() { run(case03Ligatures()) }
    func test04() { run(case04Kerned()) }
    func test05() { run(case05AcrossLines()) }
    func test06() { run(case06SmallFont()) }
    func test07() { run(case07WhiteText()) }
    func test08() { run(case08UnderImage()) }
    func test09() { run(case09Columns()) }
    func test10() { run(case10Repeated()) }
    func test11() { run(case11Everywhere()) }
    func test12() { run(case12Hindi()) }
    func test13() { run(case13Chinese()) }
    func test14() { run(case14Accented()) }
    func test15() { run(case15Annotations()) }
    func test16() { run(case16Forms()) }
    func test17() { run(case17OutlineMetaLinks()) }
    func test18() { run(case18ScanWithLayer()) }
    func test19() { run(case19ScanOnly()) }
    func test20() { run(case20Mixed()) }
    func test21() { run(case21Rotated()) }
    func test22() { run(case22CropBox()) }
    func test23() { run(case23Exif()) }
    func test24() { run(case24TinyCopyElsewhere()) }
    func test25() { run(case25Partial()) }
    func test26() { run(case26Overprint()) }
    func test27() { run(case27BoxesTouching()) }
}
