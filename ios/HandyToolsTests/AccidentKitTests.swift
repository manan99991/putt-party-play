import XCTest
import PDFKit
@testable import HandyTools

/// Car Accident Kit: the other driver's details from the licence barcode (AAMVA) and the insurance card's text.
final class AccidentKitTests: XCTestCase {
    private let aamva = "@\n\u{1E}\rANSI 636014080102DL00410288ZC03290034DLDAQD1234562\nDCSSAMPLE\nDDEN\nDACJOHN\nDDFN\nDADQUINCY\nDDGN\nDCAC\nDCBNONE\nDCDNONE\nDBD08312013\nDBB08311977\nDBA08312022\nDBC1\nDAU064 IN\nDAYBRO\nDAG2570 24TH STREET\nDAIANYTOWN\nDAJCA\nDAK958220000  \nDCF00/00/0000NNNAN/ANFD/YY\nDCGUSA\n"

    func testTheLicenceBarcodeGivesNameNumberAndAddress() {
        let d = AccidentKit.licence(fromBarcode: aamva)
        XCTAssertEqual(d?.licence, "D1234562")
        XCTAssertEqual(d?.name, "John Quincy Sample")
        XCTAssertEqual(d?.state, "CA")
        XCTAssertEqual(d?.address, "2570 24th Street, Anytown, CA, 95822")
        XCTAssertEqual(d?.birth, "08/31/1977")
    }

    func testOtherBarcodesAreNotLicences() {
        XCTAssertNil(AccidentKit.licence(fromBarcode: "https://example.com/boarding-pass"))
    }

    func testInsuranceCardText() {
        let t = "GEICO\nAUTOMOBILE INSURANCE IDENTIFICATION CARD\nPolicy Number: 4012-55-21-88\nEffective 06/01/2026"
        let i = AccidentKit.insurance(fromText: t)
        XCTAssertEqual(i.insurer, "GEICO")
        XCTAssertEqual(i.policy, "4012-55-21-88")
    }

    func testInsurerNamesAreWholeWords() {
        XCTAssertEqual(AccidentKit.insurance(fromText: "Model Series 3 sedan").insurer, "", "Erie is not in series")
    }

    func testPlateFromTheBackOfACar() {
        XCTAssertEqual(AccidentKit.plate(fromText: "ILLINOIS\nLAND OF LINCOLN\nBK7 4421\nDEALER"), "BK74421")
    }

    func testTheReportIsAPDF() {
        var r = AccidentKit.Report(); r.other.name = "John Sample"; r.photos = [UIImage(systemName: "car")!]
        let d = AccidentKit.pdf(r)
        XCTAssertEqual(String(data: d.prefix(4), encoding: .ascii), "%PDF")
    }

    // MARK: the report itself

    private func folder() -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent("acc-\(UUID().uuidString)"); try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u }
    private func filled(photos: Int = 3, notes: String = "He pulled out from the side road.") -> AccidentKit.Report {
        var r = AccidentKit.Report(); r.other.name = "John Sample"; r.other.plate = "BK74421"; r.other.policy = "4012-55"; r.witness = "Mia 555 0101"; r.place = "Oak St and 3rd"; r.notes = notes
        r.photos = (0..<photos).map { _ in SampleAssets.photo() }; return r
    }
    /// What the report says, with line ends as spaces (a phrase may be split over two lines).
    private func words(_ u: URL) -> String { (PDFDocument(url: u)?.string ?? "").split(whereSeparator: \.isWhitespace).joined(separator: " ") }

    func testALongAccountIsWholeAndEveryPhotoIsIn() throws {
        let long = (1...260).map { "Sentence number \($0) about what happened at the crossing." }.joined(separator: " ") + " THE VERY END"
        let m = try AccidentKit.write(filled(photos: 5, notes: long), to: folder()).get()
        let doc = try XCTUnwrap(PDFDocument(url: m.url)), text = words(m.url)
        XCTAssertEqual(m.photos, 5); XCTAssertEqual(m.leftOut, 0); XCTAssertFalse(m.withoutPhotos)
        for w in ["John Sample", "BK74421", "4012-55", "Mia 555 0101", "Oak St and 3rd", "Sentence number 1 ", "Sentence number 130 ", "THE VERY END"] { XCTAssertTrue(text.contains(w), "\(w) isn't in the report") }
        let facts = doc.pageCount - 3; XCTAssertGreaterThanOrEqual(facts, 2, "a long account takes more than a page")
        for i in 0..<3 { XCTAssertTrue(PDFPixels.isPicture(doc.page(at: facts + i)), "photo page \(i + 1) is blank") }
        XCTAssertLessThan(try Data(contentsOf: m.url).count, 6_000_000, "small enough to email")
    }
    /// The phone is nearly full: smaller photos first, then the facts alone. Never nothing while something fits.
    func testWhenThereIsNoRoomItGetsSmaller() throws {
        func full(until n: Int) -> AccidentKit.Writer { var tries = 0; return { r, u, draw in tries += 1; if tries <= n { throw NSError(domain: NSCocoaErrorDomain, code: NSFileWriteOutOfSpaceError) }; try r.writePDF(to: u, withActions: draw) } }
        let smaller = try AccidentKit.write(filled(), to: folder(), writer: full(until: 2)).get(); XCTAssertEqual(smaller.photos, 3); XCTAssertFalse(smaller.withoutPhotos)
        let bare = try AccidentKit.write(filled(), to: folder(), writer: full(until: 3)).get()
        XCTAssertTrue(bare.withoutPhotos); XCTAssertEqual(bare.leftOut, 3); XCTAssertTrue(words(bare.url).contains("John Sample"))
        let f = folder(); guard case .failure(let p) = AccidentKit.write(filled(), to: f, writer: full(until: 99)) else { return XCTFail("made from nothing") }
        XCTAssertEqual(p, .noSpace); XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: f.path), [], "half a report was left behind")
        guard case .failure(let q) = AccidentKit.write(filled(), to: folder(), writer: { _, _, _ in throw NSError(domain: "x", code: 1) }) else { return XCTFail() }
        XCTAssertEqual(q, .cantWrite); XCTAssertNotEqual(p.words, q.words)
        // A file that was written but can't be read isn't a report.
        guard case .failure = AccidentKit.write(filled(), to: folder(), writer: { _, u, _ in try Data("half".utf8).write(to: u) }) else { return XCTFail("a broken file passed for a report") }
        // A real folder that can't be written to.
        guard case .failure = AccidentKit.write(filled(), to: URL(fileURLWithPath: "/no/such/place")) else { return XCTFail() }
    }
    func testAPhotoThatCantBeUsedIsCounted() throws {
        var r = filled(photos: 2); r.photos.insert(UIImage(), at: 1)
        let m = try AccidentKit.write(r, to: folder()).get(); XCTAssertEqual(m.photos, 2); XCTAssertEqual(m.leftOut, 1)
    }
    func testTheTextSaysTheSame() {
        let t = AccidentKit.text(filled()); for w in ["John Sample", "BK74421", "4012-55", "Mia 555 0101", "Oak St and 3rd", "side road"] { XCTAssertTrue(t.contains(w), w) }
    }
    /// Closed in the middle, by a call or by the phone: all of it is there again. Starting over can be undone.
    func testWhatWasFilledInIsKept() throws {
        let d = AccidentDraft(folder: folder().appendingPathComponent("now")), r = filled(photos: 2), names = ["a.jpg", "b.jpg"]
        XCTAssertNil(d.load()); d.save(r, names: names)
        let back = try XCTUnwrap(d.load()); XCTAssertEqual(back.0.other, r.other); XCTAssertEqual(back.0.notes, r.notes); XCTAssertEqual(back.0.photos.count, 2); XCTAssertEqual(back.1, names)
        var one = r; one.photos.removeFirst(); d.save(one, names: ["b.jpg"]); XCTAssertEqual(d.load()?.1, ["b.jpg"])
        XCTAssertFalse(d.canBringBack); d.startOver(); XCTAssertNil(d.load()); XCTAssertTrue(d.canBringBack)
        d.bringBack(); XCTAssertEqual(d.load()?.0.other.name, "John Sample")
    }
}

private enum PDFPixels {
    /// More than a few shades: a photo was drawn, not an empty page.
    static func isPicture(_ p: PDFPage?) -> Bool {
        guard let cg = p?.thumbnail(of: CGSize(width: 60, height: 80), for: .mediaBox).cgImage else { return false }
        var px = [UInt8](repeating: 0, count: 60 * 80 * 4)
        px.withUnsafeMutableBytes { b in CGContext(data: b.baseAddress, width: 60, height: 80, bitsPerComponent: 8, bytesPerRow: 240, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)?.draw(cg, in: CGRect(x: 0, y: 0, width: 60, height: 80)) }
        return Set(stride(from: 0, to: px.count, by: 4).map { px[$0] / 16 }).count > 4
    }
}
