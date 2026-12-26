import XCTest
import PDFKit
import UIKit
@testable import HandyTools

/// The PDF tools' finished files, opened and read back: what stayed, what went, and that nothing hidden came along.
final class WowPDFTests: XCTestCase {

    // MARK: files to work on

    /// A PDF written by hand, so that every hiding place is known: page 1 has a name in its text, in invisible text, in a picture, in a shared drawing,
    /// in a link, in a note, in a form field; the file has it in its title, its contents list and an attachment. All pages share one bag of pictures.
    /// Page 2 shows only its own picture. Page 3 has a bag of its own.
    static func trap() -> Data {
        func stream(_ d: String, _ s: String) -> String { "<< \(d) /Length \(s.utf8.count) >>\nstream\n\(s)\nendstream" }
        func pic(_ w: Int, _ h: Int, _ c: String) -> String { stream("/Type /XObject /Subtype /Image /Width \(w) /Height \(h) /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /ASCIIHexDecode", String(repeating: c, count: w * h) + ">") }
        let objects = [
            "<< /Type /Catalog /Pages 2 0 R /Outlines 16 0 R /AcroForm << /Fields [12 0 R] >> /Names << /EmbeddedFiles << /Names [(SECRETFILE.txt) 18 0 R] >> >> >>",
            "<< /Type /Pages /Kids [3 0 R 4 0 R 5 0 R] /Count 3 /MediaBox [0 0 600 800] /Resources << /Font << /F1 6 0 R >> /XObject << /Im1 7 0 R /Im2 8 0 R /Fm 9 0 R >> >> >>",
            "<< /Type /Page /Parent 2 0 R /Contents 13 0 R /Annots [10 0 R 11 0 R 12 0 R] >>",
            "<< /Type /Page /Parent 2 0 R /Contents 14 0 R >>",
            "<< /Type /Page /Parent 2 0 R /Contents 15 0 R /Resources << /Font << /F1 6 0 R >> >> /Annots [20 0 R] >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
            pic(37, 11, "40"), pic(23, 13, "A0"),
            stream("/Type /XObject /Subtype /Form /BBox [0 0 600 800] /Resources << /Font << /F1 6 0 R >> >>", "BT /F1 20 Tf 60 600 Td (SECRETFORM drawing) Tj ET"),
            "<< /Type /Annot /Subtype /Link /Rect [60 690 300 720] /Border [0 0 0] /A << /S /URI /URI (https://example.com/SECRETLINK) >> >>",
            "<< /Type /Annot /Subtype /Text /Rect [400 700 420 720] /Contents (SECRETNOTE) /T (SECRETWRITER) >>",
            "<< /Type /Annot /Subtype /Widget /FT /Tx /T (field) /V (SECRETVALUE) /Rect [60 300 300 330] /DA (/F1 12 Tf 0 g) /P 3 0 R >>",
            stream("", "BT /F1 24 Tf 60 700 Td (Owner SECRETNAME lives here) Tj ET BT 3 Tr /F1 12 Tf 60 500 Td (SECRETHIDDEN) Tj ET BT 0 Tr /F1 30 Tf 60 120 Td (Visible words stay) Tj ET q 200 0 0 60 60 400 cm /Im1 Do Q /Fm Do"),
            stream("", "BT /F1 24 Tf 60 700 Td (Page two stays) Tj ET q 200 0 0 60 60 400 cm /Im2 Do Q"),
            stream("", "BT /F1 24 Tf 60 700 Td (Third page mentions nothing) Tj ET"),
            "<< /Type /Outlines /First 17 0 R /Last 17 0 R /Count 1 >>",
            "<< /Title (SECRETCHAPTER) /Parent 16 0 R /Dest [3 0 R /Fit] >>",
            "<< /Type /Filespec /F (SECRETFILE.txt) /EF << /F 19 0 R >> >>",
            stream("/Type /EmbeddedFile", "SECRETATTACHED"),
            "<< /Type /Annot /Subtype /Link /Rect [60 690 300 720] /Border [0 0 0] /A << /S /URI /URI (https://example.com/fine) >> >>",
            "<< /Title (SECRETTITLE) /Author (SECRETAUTHOR) >>",
        ]
        var out = "%PDF-1.5\n", at: [Int] = []
        for (i, o) in objects.enumerated() { at.append(out.utf8.count); out += "\(i + 1) 0 obj\n\(o)\nendobj\n" }
        let x = out.utf8.count
        out += "xref\n0 \(objects.count + 1)\n0000000000 65535 f \n" + at.map { String(format: "%010d 00000 n \n", $0) }.joined()
        out += "trailer\n<< /Size \(objects.count + 1) /Root 1 0 R /Info \(objects.count) 0 R >>\nstartxref\n\(x)\n%%EOF\n"
        return Data(out.utf8)
    }

    /// Typed pages, each drawn by `draw`.
    private func typed(_ pages: [(CGContext) -> Void], size: CGSize = CGSize(width: 612, height: 792)) -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size)).pdfData { c in for p in pages { c.beginPage(); p(c.cgContext) } }
    }
    private func put(_ s: String, _ x: CGFloat, _ y: CGFloat, _ size: CGFloat = 14, bold: Bool = false) {
        (s as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: [.font: bold ? UIFont.boldSystemFont(ofSize: size) : UIFont.systemFont(ofSize: size)])
    }
    private func scan(_ lines: [String]) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: 1240, height: 1754), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1240, height: 1754))
            for (i, l) in lines.enumerated() { put(l, 100, 160 + CGFloat(i) * 110, 46) }
        }
    }
    private func scanned(_ img: UIImage) throws -> Data {
        var o = DocEngine.PDFOptions(); o.searchable = false; o.maxWidth = 4000
        return try XCTUnwrap(DocEngine.pdf(images: [img], ocr: [nil], options: o))
    }
    private func words(_ d: Data, _ page: Int? = nil) throws -> String {
        let doc = try XCTUnwrap(PDFDocument(data: d))
        return page.map { doc.page(at: $0)?.string ?? "" } ?? doc.string ?? ""
    }
    /// Everything readable in a file, wherever it is.
    private func everything(_ d: Data) throws -> String {
        let i = try XCTUnwrap(PDFInside.read(d))
        return i.strings.joined(separator: " ") + i.notes.joined(separator: " ") + i.streams.map { String(decoding: $0, as: UTF8.self) }.joined(separator: " ") + String(decoding: d, as: UTF8.self) + (try words(d))
    }

    // MARK: Redact

    func testTheTrapFileReallyHoldsEverythingItShould() throws {
        let all = try everything(Self.trap())
        for s in ["NAME", "HIDDEN", "FORM", "LINK", "NOTE", "WRITER", "VALUE", "TITLE", "AUTHOR", "CHAPTER", "FILE", "ATTACHED"] { XCTAssertTrue(all.contains("SECRET" + s), "the test file lacks SECRET\(s), so it proves nothing") }
        XCTAssertTrue(try XCTUnwrap(PDFInside.read(Self.trap())).pictures.contains(CGSize(width: 37, height: 11)))
    }

    /// The box covers one line of page 1. Nothing else of that page may come along in any form, nor anything of the file's own details.
    func testRedactLeavesNothingBehindAnywhereInTheFile() throws {
        let box = CGRect(x: 0.05, y: 0.08, width: 0.9, height: 0.07)
        let out = try XCTUnwrap(DocEngine.redact(Self.trap(), boxes: [[box], [], []]))
        let all = try everything(out)
        XCTAssertFalse(all.contains("SECRETNAME")); XCTAssertFalse(all.contains("SECRETHIDDEN"), "invisible text came along")
        for s in ["LINK", "NOTE", "WRITER", "TITLE", "AUTHOR", "CHAPTER", "FILE", "ATTACHED"] { XCTAssertFalse(all.contains("SECRET" + s), "SECRET\(s) is still in the file") }
        let inside = try XCTUnwrap(PDFInside.read(out))
        // The form's value was printed on the page outside the box, so it may still be seen and found there, but the field that held it is gone.
        XCTAssertFalse(inside.strings.contains { $0.contains("SECRETVALUE") }, "the form value itself came along"); XCTAssertFalse(String(decoding: out, as: UTF8.self).contains("/AcroForm"))
        XCTAssertFalse(inside.pictures.contains(CGSize(width: 37, height: 11)), "page 1's own picture is still in the file: \(inside.pictures)")
        let doc = try XCTUnwrap(PDFDocument(data: out))
        XCTAssertEqual(doc.pageCount, 3); XCTAssertNil(doc.outlineRoot?.child(at: 0)); XCTAssertEqual(doc.page(at: 0)?.annotations.count, 0)
        // Page 2 shares its bag of pictures with page 1, so it was made afresh; page 3 is as it was.
        XCTAssertEqual(inside.pictures.count, 2, "\(inside.pictures)")
        XCTAssertTrue(try words(out, 2).contains("Third page mentions nothing"))
        XCTAssertEqual(doc.page(at: 2)?.annotations.compactMap { $0.url?.absoluteString }, ["https://example.com/fine"])
        // With a box over the printed value too, it's nowhere: not in the words, not in any opened part of the file. (Above it is still printed, and found.)
        XCTAssertTrue(all.contains("SECRETVALUE"), "the value is printed outside the box and should still be found, or the next line proves nothing")
        let more = CGRect(x: 0.05, y: 0.56, width: 0.6, height: 0.08), two = try XCTUnwrap(DocEngine.redact(Self.trap(), boxes: [[box, more], [], []]))
        XCTAssertFalse(try everything(two).contains("SECRETVALUE"), "the form's value is still in the file")
        // What can still be seen on page 1 can still be found. (The drawing next to the box is visible, so its words are too.)
        let seen = try words(out, 0); XCTAssertTrue(seen.lowercased().contains("visible words"), seen)
        let v = PDFRedactor.verify(out, source: try XCTUnwrap(PageImages(Self.trap())), boxes: [[box], [], []])
        XCTAssertTrue(v.clean, "\(v)"); XCTAssertGreaterThan(v.checked, 1)
    }

    func testTheProofCatchesAFileThatOnlyCoversTheWords() throws {
        let src = Self.trap(), box = CGRect(x: 0.05, y: 0.08, width: 0.9, height: 0.07)
        // A black box drawn on top, the way redacting goes wrong.
        let fake = try XCTUnwrap(PDFOverlay.rewrite(src) { i, s, c in if i == 0 { c.setFillColor(UIColor.black.cgColor); c.fill(CGRect(x: box.minX * s.width, y: box.minY * s.height, width: box.width * s.width, height: box.height * s.height)) } })
        let v = PDFRedactor.verify(fake, source: try XCTUnwrap(PageImages(src)), boxes: [[box]])
        XCTAssertFalse(v.clean, "words under a black box went unnoticed: \(v)")
    }

    // MARK: what untouched pages can hide

    /// A PDF written out by hand. `parts` begin at object 1, the catalogue.
    static func file(_ parts: [String]) -> Data {
        var out = "%PDF-1.6\n", at: [Int] = []
        for (i, o) in parts.enumerated() { at.append(out.utf8.count); out += "\(i + 1) 0 obj\n\(o)\nendobj\n" }
        let x = out.utf8.count
        out += "xref\n0 \(parts.count + 1)\n0000000000 65535 f \n" + at.map { String(format: "%010d 00000 n \n", $0) }.joined() + "trailer\n<< /Size \(parts.count + 1) /Root 1 0 R >>\nstartxref\n\(x)\n%%EOF\n"
        return Data(out.utf8)
    }
    static func stream(_ d: String, _ s: String) -> String { "<< \(d) /Length \(s.utf8.count) >>\nstream\n\(s)\nendstream" }
    /// Page 1 shows the name; page 2 is `page` with `content` (and more objects from number 8 on); page 3 is plainly typed.
    private func trapped(_ page: String, _ content: String, catalog: String = "", more: [String] = []) -> Data {
        Self.file(["<< /Type /Catalog /Pages 2 0 R \(catalog) >>", "<< /Type /Pages /Kids [3 0 R 4 0 R 9 0 R] /Count 3 /MediaBox [0 0 600 800] >>",
                   "<< /Type /Page /Parent 2 0 R /Resources << /Font << /F1 5 0 R >> >> /Contents 6 0 R >>", "<< /Type /Page /Parent 2 0 R /Contents 7 0 R \(page.contains("/Resources") ? "" : "/Resources << /Font << /F1 5 0 R >> >>") \(page) >>",
                   "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>", Self.stream("", "BT /F1 24 Tf 60 700 Td (Tenant Margaret Holloway) Tj ET"), Self.stream("", content),
                   Self.stream("", "BT /F1 24 Tf 60 700 Td (Third page is plain) Tj ET"), "<< /Type /Page /Parent 2 0 R /Resources << /Font << /F1 5 0 R >> >> /Contents 8 0 R >>"] + more)
    }
    func testAnUntouchedPageCannotSmuggleTheNameAlong() throws {
        let plain = "BT /F1 24 Tf 60 600 Td (Page two is here) Tj ET"
        let xmp = Self.stream("/Type /Metadata /Subtype /XML", "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><dc:creator>Margaret Holloway</dc:creator></x:xmpmeta>")
        let traps: [(String, Data)] = [
            ("a description of the page (XMP)", trapped("/Metadata 10 0 R", plain, more: [xmp])),
            ("another program's notes", trapped("/PieceInfo << /App << /LastModified (D:20260101) /Private (Margaret Holloway) >> >>", plain)),
            ("a layer that is off", trapped("/Resources << /Font << /F1 5 0 R >> /Properties << /MC0 10 0 R >> >>", plain + " /OC /MC0 BDC BT /F1 24 Tf 60 500 Td (Margaret Holloway) Tj ET EMC",
                                            catalog: "/OCProperties << /OCGs [10 0 R] /D << /OFF [10 0 R] /Order [10 0 R] >> >>", more: ["<< /Type /OCG /Name (Hidden) >>"])),
            ("invisible words", trapped("", plain + " BT 3 Tr /F1 24 Tf 60 500 Td (Margaret Holloway) Tj ET")),
            ("white on white", trapped("", plain + " BT 1 g /F1 24 Tf 60 500 Td (Margaret Holloway) Tj ET")),
            ("outside the cut", trapped("/CropBox [0 0 600 650]", plain + " BT /F1 24 Tf 60 720 Td (Margaret Holloway) Tj ET")),
            ("outside the page", trapped("", plain + " BT /F1 24 Tf 60 900 Td (Margaret Holloway) Tj ET")),
            ("under an old black box", trapped("", plain + " BT /F1 24 Tf 60 500 Td (Margaret Holloway) Tj ET 0 g 50 490 300 40 re f")),
            ("written over", trapped("", plain + " BT /F1 24 Tf 60 500 Td (Margaret Holloway) Tj ET 1 g 50 490 300 40 re f BT 0 g /F1 24 Tf 60 500 Td (Somebody Else Here) Tj ET")),
            ("words said instead", trapped("", "/Span << /ActualText (Margaret Holloway) >> BDC " + plain + " EMC")),
            ("a drawing with a description", trapped("/Resources << /Font << /F1 5 0 R >> /XObject << /Fm 10 0 R >> >>", plain + " /Fm Do", more: [Self.stream("/Type /XObject /Subtype /Form /BBox [0 0 600 800] /Metadata 11 0 R", "0 0 10 10 re f"), xmp])),
        ]
        let began = Date()
        for (name, src) in traps {
            XCTAssertTrue(try everything(src).contains("Margaret"), "\(name): not in the test file, so it proves nothing"); XCTAssertEqual(PDFDocument(data: src)?.pageCount, 3, name)
            let box = CGRect(x: 0.05, y: 0.08, width: 0.9, height: 0.07), imgs = try XCTUnwrap(PageImages(src, maxWidth: 2000))
            let made = try XCTUnwrap(PDFRedactor.proven(src, source: imgs, boxes: [[box], [], []], typed: ["Margaret Holloway"]), "\(name): no copy")
            let all = try everything(made.data)
            XCTAssertFalse(all.contains("Margaret"), "\(name): the name is still in the file"); XCTAssertFalse(all.contains("Holloway"), "\(name): half the name is still in the file")
            XCTAssertFalse(made.bare, "\(name): had to be made without words"); XCTAssertTrue(made.verdict.clean, "\(name): \(made.verdict)")
            let second = try words(made.data, 1); XCTAssertTrue(second.lowercased().contains("page two is here"), "\(name): \(second)")
            // The third page is plainly typed, so it goes over as it is, unless the file has layers.
            XCTAssertEqual(try XCTUnwrap(PDFInside.read(made.data)).pictures.count, name.contains("layer") ? 3 : 2, name)
            print("PROOF| trap: \(name): done after \(Int(Date().timeIntervalSince(began))) s")
        }
    }

    func testShortNamesCountAsWholeWords() throws {
        XCTAssertTrue(PDFRedactor.holds("ann", in: "https://x.com/Ann?id=1")); XCTAssertFalse(PDFRedactor.holds("ann", in: "Annual report")); XCTAssertTrue(PDFRedactor.holds("950", in: "rent-950.pdf")); XCTAssertFalse(PDFRedactor.holds("950", in: "19501"))
        let doc = try XCTUnwrap(PDFDocument(data: typed([{ _ in self.put("Rent for Ann Li is 950 a month", 60, 100, 20) }, { _ in self.put("The second page", 60, 100) }])))
        for (i, u) in ["https://example.com/Ann", "https://example.com/Annual"].enumerated() { let a = PDFAnnotation(bounds: CGRect(x: 60, y: 600 - i * 40, width: 100, height: 20), forType: .link, withProperties: nil); a.url = URL(string: u); doc.page(at: 1)?.addAnnotation(a) }
        let src = try XCTUnwrap(doc.dataRepresentation()), at = try ["Ann", "Li", "950"].flatMap { try XCTUnwrap(PDFRedactor.places(of: $0, in: src)[0]) }; XCTAssertGreaterThanOrEqual(at.count, 3)
        let out = try XCTUnwrap(PDFRedactor.proven(src, source: try XCTUnwrap(PageImages(src, maxWidth: 2000)), boxes: [at, []], typed: ["Ann", "Li", "950"]))
        XCTAssertEqual(PDFDocument(data: out.data)?.page(at: 1)?.annotations.compactMap { $0.url?.absoluteString }, ["https://example.com/Annual"]); XCTAssertTrue(out.verdict.clean, "\(out.verdict)")
        let left = try words(out.data, 0); for w in ["Ann", "950"] { XCTAssertFalse(left.components(separatedBy: CharacterSet.alphanumerics.inverted).contains(w), "\(w): \(left)") }
    }

    func testAWordHalfUnderABoxIsGoneWhole() throws {
        let src = typed([{ _ in self.put("Keys go to Margaret on Monday", 60, 100, 24) }]), imgs = try XCTUnwrap(PageImages(src, maxWidth: 2000))
        let w = try XCTUnwrap(PDFRedactor.places(of: "Margaret", in: src)[0]?.first)
        // The right half of the word; then its two halves under two boxes; then a line cut lengthways by two boxes, each a little less than half.
        let half = CGRect(x: w.midX, y: w.minY, width: w.width / 2, height: w.height), left = CGRect(x: w.minX, y: w.minY, width: w.width / 2, height: w.height)
        let top = CGRect(x: w.minX, y: w.minY, width: w.width, height: w.height * 0.48), low = CGRect(x: w.minX, y: w.minY + w.height * 0.5, width: w.width, height: w.height * 0.5)
        for (name, boxes) in [("half", [half]), ("two halves", [left, half]), ("above and below", [top, low])] {
            let out = try XCTUnwrap(PDFRedactor.proven(src, source: imgs, boxes: [boxes])), t = try words(out.data)
            XCTAssertFalse(try everything(out.data).contains("Margaret"), name); XCTAssertFalse(t.contains("Marg"), "\(name): \(t)"); XCTAssertFalse(t.contains("garet"), "\(name): \(t)")
            // Words clear of the black are found. "to", a space from the box, may be left out: a word goes back only when it stands clear by half its height.
            XCTAssertTrue(t.contains("Keys go") && t.contains("Monday"), "\(name): what can be seen should be found: \(t)"); XCTAssertTrue(out.verdict.clean)
        }
        XCTAssertEqual(PDFRedactor.share(CGRect(x: 0, y: 0, width: 1, height: 1), under: [CGRect(x: 0, y: 0, width: 0.5, height: 1), CGRect(x: 0.5, y: 0, width: 0.5, height: 1)]), 1, accuracy: 0.01)
    }

    /// Writing a seen word back must never carry a covered one along: the name right beside a kept word, touching it, and on a turned page.
    func testAWordWrittenBackNeverBringsTheNameAlong() throws {
        for (name, line, turned) in [("beside", "Keys go to Margaret on Monday", false), ("touching", "Keys go toMargaret on Monday", false), ("joined by a dash", "Keys go to-Margaret-on Monday", false), ("turned", "Keys go to Margaret on Monday", true)] {
            var src = typed([{ _ in self.put(line, 60, 100, 24) }])
            if turned, let d = PDFDocument(data: src) { d.page(at: 0)?.rotation = 90; src = try XCTUnwrap(d.dataRepresentation()) }
            let w = try XCTUnwrap(PDFRedactor.places(of: "Margaret", in: src)[0]?.first ?? PDFDocument(data: src)?.page(at: 0).flatMap { p in PDFRedactor.own(p).first { RedactFinder.norm($0.text).contains("margaret") }?.box }, name)
            let boxes = [CGRect(x: w.minX, y: w.minY, width: w.width, height: w.height * 0.48), CGRect(x: w.minX, y: w.minY + w.height * 0.5, width: w.width, height: w.height * 0.5)]
            let out = try XCTUnwrap(PDFRedactor.proven(src, source: try XCTUnwrap(PageImages(src, maxWidth: 2000)), boxes: [boxes]), name), t = try words(out.data).lowercased(), all = try everything(out.data).lowercased()
            for bit in ["margaret", "marg", "garet", "aret"] { XCTAssertFalse(t.contains(bit) || all.contains(bit), "\(name): \(bit) in \(t)") }
            XCTAssertTrue(out.verdict.clean, name); XCTAssertTrue(t.contains("monday"), "\(name): \(t)")
        }
    }

    /// The reader gives no answer at all: there is still a copy, only pictures, proven without reading.
    func testWhenNothingCanBeReadThereIsStillACleanCopy() throws {
        let src = Self.trap(), box = CGRect(x: 0.05, y: 0.08, width: 0.9, height: 0.07), imgs = try XCTUnwrap(PageImages(src, maxWidth: 1600))
        Scrubber.silent = { _ in true }; defer { Scrubber.silent = nil }
        let out = try XCTUnwrap(PDFRedactor.proven(src, source: imgs, boxes: [[box], [], []])); XCTAssertTrue(out.bare); XCTAssertGreaterThan(out.verdict.unread, 0)
        XCTAssertEqual(PDFDocument(data: out.data)?.pageCount, 3); XCTAssertEqual(try words(out.data).trimmingCharacters(in: .whitespacesAndNewlines), ""); XCTAssertFalse(try everything(out.data).contains("SECRET")); XCTAssertEqual(try XCTUnwrap(PDFInside.read(out.data)).pictures.count, 3)
        // And a file that isn't clean never passes for one.
        XCTAssertFalse(PDFRedactor.isBare(src, boxes: [[box]])); XCTAssertFalse(PDFRedactor.isBare(out.data, boxes: [[CGRect(x: 0.1, y: 0.4, width: 0.5, height: 0.1)]]), "a box that isn't black went unnoticed")
    }

    func testATypedNameIsFoundOnEveryPageAndIsGoneAfterwards() throws {
        let photo = scan(["Letter from the bank", "Dear Mr Smith,", "your card is ready"])
        let base = typed([{ _ in self.put("Contract with John Smith of Leeds", 60, 100); self.put("Signed by smith and Jones", 60, 160) }, { _ in self.put("Smithson and Sons agree", 60, 100) }])
        let src = try XCTUnwrap(PDFPages.merge(base, try scanned(photo)))
        let at = PDFRedactor.places(of: "Smith", in: src)
        XCTAssertEqual(at.count, 3)
        XCTAssertEqual(at[0]?.count, 2, "page 1: \(String(describing: at[0]))"); XCTAssertEqual(at[1]?.count, 0, "Smithson is another name"); XCTAssertEqual(at[2]?.count, 1, "the scan: \(String(describing: at[2]))")
        XCTAssertLessThan(at[0]?.first?.width ?? 1, 0.15, "only the word, not its line")
        let out = try XCTUnwrap(DocEngine.redact(src, boxes: at.map { $0 ?? [] }, hidden: ["Smith"]))
        XCTAssertTrue(PDFRedactor.places(of: "Smith", in: out).allSatisfy { $0?.isEmpty == true }, "the name can still be found")
        XCTAssertTrue(try words(out, 1).contains("Smithson and Sons agree"), "an untouched page changed")
        let seen = try words(out, 0); XCTAssertTrue(seen.contains("Contract"), "what can be seen can be searched: \(seen)")
    }

    func testANameLeftOnAnotherPageIsPointedOut() throws {
        let src = typed([{ _ in self.put("Tenant: Margaret Holloway", 60, 100) }, { _ in self.put("Keys go to Margaret Holloway on Monday", 60, 100) }])
        let one = try XCTUnwrap(PDFRedactor.places(of: "Margaret Holloway", in: src)[0])
        let out = try XCTUnwrap(DocEngine.redact(src, boxes: [one, []]))
        let v = PDFRedactor.verify(out, source: try XCTUnwrap(PageImages(src)), boxes: [one, []], typed: ["Margaret Holloway"])
        XCTAssertTrue(v.clean, "\(v)"); XCTAssertEqual(v.elsewhere.first?.pages, [1], "\(v)")
    }

    // MARK: Annotate

    func testMarksGoInAndThePageStaysAsSharpAsItWas() throws {
        let link = try XCTUnwrap(URL(string: "https://example.com/terms"))
        let src = typed([{ c in self.put("The rent is 1,250 a month.", 60, 100); self.put("Pay by the first.", 60, 140); c.setURL(link as CFURL, for: CGRect(x: 60, y: 640, width: 200, height: 20)) }, { _ in self.put("Second page", 60, 100) }])
        let made = try XCTUnwrap(DocEngine.annotate(src, marks: [[
            .init(kind: .highlight(CGRect(x: 0.09, y: 0.125, width: 0.3, height: 0.025)), color: .yellow), .init(kind: .underline(CGRect(x: 0.09, y: 0.175, width: 0.3, height: 0.025)), color: .red),
            .init(kind: .arrow(from: CGPoint(x: 0.8, y: 0.8), to: CGPoint(x: 0.5, y: 0.5), width: 0.006), color: .blue), .init(kind: .box(CGRect(x: 0.1, y: 0.6, width: 0.3, height: 0.1), width: 0.006), color: .red),
            .init(kind: .note("Ask about this", at: CGPoint(x: 0.5, y: 0.3), size: 0.026), color: .black)]]))
        let inside = try XCTUnwrap(PDFInside.read(made))
        XCTAssertTrue(inside.pictures.isEmpty, "a page became a picture: \(inside.pictures)")
        XCTAssertTrue(try words(made, 0).contains("The rent is 1,250 a month."), "the page's own words changed"); XCTAssertTrue(try words(made, 0).contains("Ask about this"))
        XCTAssertEqual(try words(made, 1).trimmingCharacters(in: .whitespacesAndNewlines), "Second page")
        XCTAssertLessThan(made.count, src.count + 60_000)
        let doc = try XCTUnwrap(PDFDocument(data: made)), before = try XCTUnwrap(PDFDocument(data: src))
        XCTAssertEqual(doc.page(at: 0)?.annotations.compactMap(\.url), [link], "the link went")
        let a = try XCTUnwrap(before.page(at: 0)?.annotations.first?.bounds), b = try XCTUnwrap(doc.page(at: 0)?.annotations.first?.bounds)
        XCTAssertEqual(a.midX, b.midX, accuracy: 2); XCTAssertEqual(a.midY, b.midY, accuracy: 2)
        let img = DocEngine.renderPage(try XCTUnwrap(doc.page(at: 0)), maxWidth: 1200)
        let yellow = try pixel(img, 0.38, 0.13), blue = try pixel(img, 0.65, 0.65)
        XCTAssertGreaterThan(yellow.0, yellow.2 + 40, "no highlight: \(yellow)"); XCTAssertGreaterThan(blue.2, blue.0 + 80, "no arrow: \(blue)")
    }

    func testTheListOfContentsAndLinksBetweenPagesStay() throws {
        // A file as other programs write it: three pages, a list of contents with a chapter in a chapter, and a link from page one to page two.
        let d = NSMutableData(); var box = CGRect(x: 0, y: 0, width: 612, height: 792); let c = try XCTUnwrap(CGContext(consumer: try XCTUnwrap(CGDataConsumer(data: d)), mediaBox: &box, nil))
        func entry(_ t: String, _ n: Int, _ kids: [[String: Any]] = []) -> [String: Any] { var e: [String: Any] = [kCGPDFOutlineTitle as String: t, kCGPDFOutlineDestination as String: n]; if !kids.isEmpty { e[kCGPDFOutlineChildren as String] = kids }; return e }
        for i in 0..<3 {
            c.beginPDFPage(nil); c.addDestination("p\(i)" as CFString, at: CGPoint(x: 0, y: 792)); UIGraphicsPushContext(c); c.saveGState(); c.translateBy(x: 0, y: 792); c.scaleBy(x: 1, y: -1); put(["One", "Two", "Three"][i], 60, 100); c.restoreGState(); UIGraphicsPopContext()
            if i == 0 { c.setDestination("p1" as CFString, for: CGRect(x: 60, y: 600, width: 100, height: 20)) }; c.endPDFPage()
        }
        CGPDFContextSetOutline(c, [kCGPDFOutlineChildren as String: [entry("Chapter three", 3, [entry("Part two", 2)])]] as CFDictionary); c.closePDF()
        let src = d as Data, doc = try XCTUnwrap(PDFDocument(data: src)); XCTAssertEqual(doc.outlineRoot?.child(at: 0)?.label, "Chapter three", "not in the test file, so it proves nothing"); XCTAssertNotNil(doc.page(at: 0)?.annotations.first { $0.type == "Link" })
        print("PROOF| outline kept when PDFKit saves: \(PDFDocument(data: doc.dataRepresentation() ?? Data())?.outlineRoot?.child(at: 0)?.label ?? "no")")
        let out = try XCTUnwrap(PDFOverlay.watermark(src, text: "DRAFT")), made = try XCTUnwrap(PDFDocument(data: out))
        for (e, name, n) in [(made.outlineRoot?.child(at: 0), "Chapter three", 2), (made.outlineRoot?.child(at: 0)?.child(at: 0), "Part two", 1)] {
            let e = try XCTUnwrap(e, name); XCTAssertEqual(e.label, name); XCTAssertEqual((e.destination ?? (e.action as? PDFActionGoTo)?.destination)?.page.map { made.index(for: $0) }, n, name)
        }
        let l = try XCTUnwrap(made.page(at: 0)?.annotations.first { $0.type == "Link" })
        XCTAssertEqual((l.destination ?? (l.action as? PDFActionGoTo)?.destination)?.page.map { made.index(for: $0) }, 1)
    }

    func testAHighlightLiesOnTheLinesTheFingerWentOver() {
        func l(_ y: CGFloat, _ x: CGFloat = 0.1, _ e: CGFloat = 0.9) -> DocEngine.OCRLine { .init(text: "words", box: CGRect(x: x, y: y, width: e - x, height: 0.02)) }
        let lines = [l(0.1), l(0.13), l(0.16), l(0.5, 0.1, 0.4)]
        let one = DocEngine.onLines(from: CGPoint(x: 0.3, y: 0.108), to: CGPoint(x: 0.6, y: 0.112), lines: lines)
        XCTAssertEqual(one.count, 1); XCTAssertEqual(one[0].minX, 0.3, accuracy: 0.001); XCTAssertEqual(one[0].maxX, 0.6, accuracy: 0.001); XCTAssertEqual(one[0].height, 0.02, accuracy: 0.001)
        let three = DocEngine.onLines(from: CGPoint(x: 0.5, y: 0.11), to: CGPoint(x: 0.4, y: 0.17), lines: lines)
        XCTAssertEqual(three.count, 3)
        XCTAssertEqual(three[0].minX, 0.5, accuracy: 0.001); XCTAssertEqual(three[1].width, 0.8, accuracy: 0.001); XCTAssertEqual(three[2].maxX, 0.4, accuracy: 0.001)
        XCTAssertEqual(DocEngine.onLines(from: CGPoint(x: 0.2, y: 0.7), to: CGPoint(x: 0.4, y: 0.75), lines: lines).count, 1, "no words there: the box as drawn")
    }

    func testMarkingTheSameWordsTwiceStaysYellow() {
        func h(_ x: CGFloat, _ e: CGFloat, _ y: CGFloat = 0.1, _ c: UIColor = .yellow) -> DocEngine.Annotation { .init(kind: .highlight(CGRect(x: x, y: y, width: e - x, height: 0.02)), color: c) }
        var m = DocEngine.with([h(0.1, 0.5)], on: []); for _ in 0..<4 { m = DocEngine.with([h(0.1, 0.5)], on: m) }; XCTAssertEqual(m.count, 1)
        XCTAssertEqual(DocEngine.with([h(0.4, 0.9)], on: m).count, 1); XCTAssertEqual(DocEngine.with([h(0.6, 0.9)], on: m).count, 2); XCTAssertEqual(DocEngine.with([h(0.1, 0.5, 0.13)], on: m).count, 2); XCTAssertEqual(DocEngine.with([h(0.1, 0.5, 0.1, .green)], on: m).count, 2)
        let box = DocEngine.Annotation(kind: .box(CGRect(x: 0.1, y: 0.1, width: 0.2, height: 0.1), width: 0.004), color: .yellow); XCTAssertEqual(DocEngine.with([box], on: m + [box]).count, 3)
    }

    // MARK: Make Searchable

    func testMakingSearchableLeavesThePagesAlone() async throws {
        let src = try XCTUnwrap(PDFPages.merge(typed([{ _ in for i in 0..<14 { self.put("This typed page has its own words already, line \(i + 1).", 60, 80 + CGFloat(i) * 30) } }]), try scanned(scan(["Invoice 4471", "Total due 318.40"]))))
        let before = try XCTUnwrap(PDFInside.read(src)).pictures
        let made = try await XCTUnwrapAsync(await PDFSearchable.make(src))
        XCTAssertEqual(try XCTUnwrap(PDFInside.read(made.data)).pictures, before, "a page was made into another picture")
        XCTAssertEqual(try words(made.data, 0), try words(src, 0)); XCTAssertEqual(made.left, 1)
        let second = try words(made.data, 1); XCTAssertTrue(second.contains("4471"), second)
        // Once more, reading every page: nothing is in twice.
        let again = try await XCTUnwrapAsync(await PDFSearchable.make(made.data, every: true))
        XCTAssertEqual(try words(again.data, 1).components(separatedBy: "4471").count, 2, "the words are in the file twice")
    }

    // MARK: Convert

    func testEveryLetterIsWhereItStands() throws {
        let src = typed([{ _ in for i in 0..<9 { self.put("Row \(i + 1) belongs to Quentin", 60, 80 + CGFloat(i) * 40) } }]), page = try XCTUnwrap(PDFDocument(data: src)?.page(at: 0)), s = try XCTUnwrap(page.string) as NSString
        let at = PDFPlain.letters(page, s); XCTAssertEqual(at.count, s.length); XCTAssertEqual(PDFPlain.apart(at, s), 0)
        let names = PDFRedactor.own(page).filter { $0.text == "Quentin" }; XCTAssertEqual(names.count, 9)
        for (i, n) in names.enumerated() { XCTAssertEqual(n.box.midY * 792, 80 + CGFloat(i) * 40 + 10, accuracy: 14, "row \(i + 1)"); XCTAssertLessThan(n.box.height * 792, 40, "row \(i + 1)") }
    }

    func testAPDFBecomesAWordDocumentThatHoldsTogether() throws {
        let long = "The tenant pays the rent on the first day of every month and keeps the flat in good order, and the landlord repairs what breaks within fourteen days."
        let src = typed([{ _ in
            self.put("Rental agreement", 60, 60, 28, bold: true)
            (long as NSString).draw(with: CGRect(x: 60, y: 120, width: 490, height: 100), options: .usesLineFragmentOrigin, attributes: [.font: UIFont.systemFont(ofSize: 13)], context: nil)
            self.put("• Keys: two sets", 60, 220, 13); self.put("• Deposit & fees < 500", 60, 245, 13)
            for (r, row) in [["Month", "Rent", "Paid"], ["January", "950", "yes"], ["February", "950", "no"], ["March", "975", "yes"]].enumerated() { for (c, t) in row.enumerated() { self.put(t, 60 + CGFloat(c) * 160, 320 + CGFloat(r) * 28, 13) } }
        }, { _ in self.put("Second page words", 60, 100) }])
        if let p = PDFDocument(data: src)?.page(at: 0) { let c = WordFile.cells(p, PDFOverlay.displaySize(p)); print("PROOF| word cells \(c.map { "\($0.text)@\(Int($0.box.minX * 612)),\(Int($0.box.midY * 792)),\(Int($0.box.width * 612))x\(Int($0.box.height * 792))" }) grid \(TableGrid.grid(c)?.rows.count ?? -1) string \(p.string ?? "")".replacingOccurrences(of: "\n", with: "⏎")) }
        let made = try XCTUnwrap(WordFile.make(src))
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("wow-\(UUID().uuidString).docx"); try made.data.write(to: u); defer { try? FileManager.default.removeItem(at: u) }
        let names = Given.Zip.names(in: u)
        for n in ["[Content_Types].xml", "_rels/.rels", "word/document.xml", "word/styles.xml", "word/_rels/document.xml.rels"] {
            XCTAssertTrue(names.contains(n), "\(names)")
            let p = XMLParser(data: try XCTUnwrap(Given.Zip.entryData(in: u, named: n))); XCTAssertTrue(p.parse(), "\(n) isn't proper XML: \(String(describing: p.parserError))")
        }
        let xml = try XCTUnwrap(Given.Zip.entryText(in: u, named: "word/document.xml")), text = try XCTUnwrap(Given.richOfficeText(u, ext: "docx"))
        XCTAssertTrue(text.contains(long), "the paragraph came apart: \(text)")
        XCTAssertTrue(xml.contains("Heading1") && xml.contains("Rental agreement")); XCTAssertTrue(text.contains("Deposit & fees < 500"))
        XCTAssertEqual(xml.components(separatedBy: "<w:tr>").count - 1, 4, "the table's rows"); XCTAssertEqual(xml.components(separatedBy: "<w:tc>").count - 1, 12)
        XCTAssertTrue(xml.contains("w:type=\"page\"")); XCTAssertTrue(text.contains("Second page words"))
        // Only the page asked for.
        let two = try XCTUnwrap(WordFile.make(src, only: [1])); XCTAssertEqual(two.words, 3)
        XCTAssertFalse(DocEngine.pdfText(src, only: [1]).contains("tenant")); XCTAssertTrue(DocEngine.pdfText(src, only: [1]).contains("Second page"))
        XCTAssertNil(WordFile.make(typed([{ _ in }])), "an empty page gives no document")
    }

    func testAScanBecomesAWordDocumentToo() throws {
        let made = try XCTUnwrap(WordFile.make(try scanned(scan(["Meeting on Friday", "Bring the signed form", "Room 214"]))))
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("wow-\(UUID().uuidString).docx"); try made.data.write(to: u); defer { try? FileManager.default.removeItem(at: u) }
        let t = try XCTUnwrap(Given.richOfficeText(u, ext: "docx")); XCTAssertTrue(t.contains("signed form") && t.contains("214"), t)
    }

    func testAllPagesInOneLongPictureWithNoneLeftOut() throws {
        let src = typed((1...5).map { n in { _ in self.put("Page number \(n)", 60, 380, 40) } })
        let one = DocEngine.longPictures(src, width: 600); XCTAssertEqual(one.count, 1)
        let img = try XCTUnwrap(UIImage(data: one[0])); XCTAssertEqual(img.size.width, 600); XCTAssertEqual(img.size.height, 5 * (600 * 792 / 612).rounded(), accuracy: 3)
        let read = DocEngine.text(DocEngine.recognize(img)); XCTAssertTrue(read.contains("1") && read.contains("5"), read)
        let parts = DocEngine.longPictures(src, width: 600, only: [0, 1, 2, 3], tallest: 1600); XCTAssertEqual(parts.count, 2)
    }

    // MARK: Organize Pages

    func testPagesMoveTogetherAndNewOnesGoWhereTheyShould() throws {
        let src = typed((1...5).map { n in { _ in self.put("Page \(n)", 60, 100) } }), plan = PDFPages.items(pageCount: 5)
        XCTAssertEqual(PDFPages.moved(plan, [3, 4], to: 0).map(\.index), [3, 4, 0, 1, 2]); XCTAssertEqual(PDFPages.moved(plan, [0, 2], to: 5).map(\.index), [1, 3, 4, 0, 2]); XCTAssertEqual(PDFPages.moved(plan, [1], to: 2).map(\.index), [0, 1, 2, 3, 4])
        let (data, more) = try XCTUnwrap(PDFPages.added(PDFPages.blank(CGSize(width: 612, height: 792)), to: src, plan: plan, after: 1))
        let pic = try XCTUnwrap(PDFPages.photos([scan(["Photo page"])]))
        let (all, both) = try XCTUnwrap(PDFPages.added(pic, to: data, plan: more, after: 0))
        let out = try XCTUnwrap(PDFPages.numbered(try XCTUnwrap(PDFPages.build(all, items: both)), .ofAll))
        let doc = try XCTUnwrap(PDFDocument(data: out)); XCTAssertEqual(doc.pageCount, 7)
        let t = (0..<7).map { (doc.page(at: $0)?.string ?? "").replacingOccurrences(of: "\n", with: " ") }
        XCTAssertTrue(t[0].contains("1 / 7") && !t[0].contains("Page"), "the photo first: \(t)"); XCTAssertTrue(t[1].contains("Page 1") && t[1].contains("2 / 7")); XCTAssertFalse(t[2].contains("Page"), "the blank one: \(t)"); XCTAssertTrue(t[6].contains("Page 5") && t[6].contains("7 / 7"))
        XCTAssertGreaterThan(try XCTUnwrap(PDFInside.read(out)).pictures.first?.width ?? 0, 1200, "the photo lost its size")
    }

    func testSplittingEverySoManyPagesKeepsThemAll() throws {
        let src = typed((1...5).map { n in { _ in self.put("Page \(n)", 60, 100) } })
        let urls = PDFPages.split(src, items: PDFPages.items(pageCount: 5), name: "Book", every: 2)
        XCTAssertEqual(urls.map(\.lastPathComponent), ["Book – pages 1-2.pdf", "Book – pages 3-4.pdf", "Book – page 5.pdf"])
        XCTAssertEqual(urls.compactMap { PDFDocument(url: $0)?.pageCount }, [2, 2, 1])
        XCTAssertTrue((PDFDocument(url: urls[1])?.string ?? "").contains("Page 4"))
    }

    private func pixel(_ img: UIImage, _ x: CGFloat, _ y: CGFloat) throws -> (Int, Int, Int) {
        let cg = try XCTUnwrap(img.normalizedUp().cgImage), one = try XCTUnwrap(cg.cropping(to: CGRect(x: CGFloat(cg.width) * x, y: CGFloat(cg.height) * y, width: 1, height: 1)))
        var p = [UInt8](repeating: 0, count: 4)
        CGContext(data: &p, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)?.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return (Int(p[0]), Int(p[1]), Int(p[2]))
    }
    private func XCTUnwrapAsync<T>(_ v: T?) async throws -> T { try XCTUnwrap(v) }
}

/// The share sheet's small memory: what may run there stays small, and anything longer goes to the app. (24 Dec)
final class WowShareMemoryTests: XCTestCase {
    private func footprint() -> Double {
        var i = task_vm_info_data_t(), n = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let r = withUnsafeMutablePointer(to: &i) { $0.withMemoryRebound(to: integer_t.self, capacity: Int(n)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &n) } }
        return r == KERN_SUCCESS ? Double(i.phys_footprint) / 1_048_576 : 0
    }
    /// Scanned pages: each a full picture of 1654 x 2339 dots with grain, so nothing compresses away.
    private func scan(_ pages: Int) throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("scan-\(UUID().uuidString).pdf"), box = CGRect(x: 0, y: 0, width: 595, height: 842)
        try UIGraphicsPDFRenderer(bounds: box).writePDF(to: u) { c in
            for n in 0..<pages {
                autoreleasepool {
                    c.beginPage(); let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
                    let img = UIGraphicsImageRenderer(size: CGSize(width: 1654, height: 2339), format: f).image { g in
                        UIColor.white.setFill(); g.fill(CGRect(x: 0, y: 0, width: 1654, height: 2339))
                        var seed = UInt32(n + 1); for _ in 0..<4000 { seed = seed &* 1664525 &+ 1013904223; UIColor(white: CGFloat(seed % 90 + 160) / 255, alpha: 1).setFill(); g.fill(CGRect(x: Int(seed >> 8) % 1654, y: Int(seed >> 12) % 2339, width: 6, height: 6)) }
                        for l in 0..<24 { ("Page \(n + 1) line \(l + 1) paid to Margaret Holloway" as NSString).draw(at: CGPoint(x: 150, y: 180 + l * 80), withAttributes: [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black]) }
                    }
                    if let j = img.jpegData(compressionQuality: 0.74), let small = UIImage(data: j) { small.draw(in: box) }
                }
            }
        }
        return u
    }
    func testLongPapersGoToTheAppAndTheLongestAllowedStaysSmall() async throws {
        let long = try scan(100), most = try scan(25); defer { try? FileManager.default.removeItem(at: long); try? FileManager.default.removeItem(at: most) }
        XCTAssertTrue(DocEngine.needsTheApp(long), "100 scanned pages are handed to Tenzy"); XCTAssertLessThan(try Data(contentsOf: most).count, 15_000_000, "the test file must be just under the limit"); XCTAssertFalse(DocEngine.needsTheApp(most))
        // What the share sheet offers for a PDF, each on the longest it takes. (Blacking out isn't offered there; that is the next test.)
        let d = try Data(contentsOf: most)
        for (name, step) in [("under 5 MB", ChainStep(block: .pdfShrink, settings: ["mb": "5"])), ("the first page", ChainStep(block: .pdfPages, settings: ["pages": "1"])), ("the words", ChainStep(block: .pdfText)), ("a password", ChainStep(block: .pdfLock, settings: ["password": "correct horse 12"]))] {
            let (more, r) = await highest { await ChainRunner.apply(step, to: .file(d, ext: "pdf")) }
            if case .failure(let e) = r { XCTFail("\(name): \(e)") }
            print("PROOF| share sheet, 25 scanned pages (\(d.count / 1_048_576) MB), \(name): \(Int(more)) MB more memory at its highest")
            XCTAssertLessThan(more, 90, "\(name): a share sheet is closed by iPhone at about 120 MB in all")
        }
    }
    private func highest<T: Sendable>(_ job: @escaping @Sendable () async -> T) async -> (Double, T) {
        let before = footprint(); nonisolated(unsafe) var top = before, going = true
        let watch = Task.detached { while going { top = max(top, self.footprint()); try? await Task.sleep(for: .milliseconds(20)) } }
        let out = await Task.detached(operation: job).value; going = false; await watch.value
        return (top - before, out)
    }
    /// Redact works in the app only. There a long file may take longer, but not more memory with every page.
    func testBlackingOutALongScanDoesNotFillTheMemory() async throws {
        var took: [Int: Double] = [:]
        for n in [8, 40] {
            let u = try scan(n); defer { try? FileManager.default.removeItem(at: u) }
            let d = try Data(contentsOf: u), boxes = [[CGRect]](repeating: [CGRect(x: 0.1, y: 0.05, width: 0.6, height: 0.04)], count: n)
            let (more, out) = await highest { PageImages(d, maxWidth: 2000).flatMap { PDFRedactor.proven(d, source: $0, boxes: boxes) }?.data }
            XCTAssertEqual(out.flatMap { PDFDocument(data: $0) }?.pageCount, n); took[n] = more - Double(d.count + (out?.count ?? 0)) / 1_048_576
            print("PROOF| redacting \(n) scanned pages (\(d.count / 1_048_576) MB in, \((out?.count ?? 0) / 1_048_576) MB out) took \(Int(more)) MB more memory at its highest")
        }
        XCTAssertLessThan(try XCTUnwrap(took[40]) - (try XCTUnwrap(took[8])), 60, "five times the pages must not take five times the memory")
    }
}
