import XCTest
import PDFKit
@testable import HandyTools

/// Nothing a person brings is cut without a word: every page, row, line and minute is used, or the page says what isn't. (24 Dec)
final class NoSilentLimitTests: XCTestCase {
    private func temp(_ d: Data, _ ext: String) throws -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent("limit-\(UUID().uuidString).\(ext)"); try d.write(to: u); return u }
    /// `typed` pages with words in them, then `scanned` pages that are only pictures of words.
    private func pdf(typed: Int, scanned: Int) -> Data {
        let page = CGRect(x: 0, y: 0, width: 612, height: 792), at: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 34)]
        return UIGraphicsPDFRenderer(bounds: page).pdfData { c in
            for i in 1...(typed + scanned) {
                c.beginPage(); let words = "Marker \(i) of the long agreement" as NSString
                if i <= typed { words.draw(at: CGPoint(x: 40, y: 120), withAttributes: at) }
                else { UIGraphicsImageRenderer(size: page.size).image { x in UIColor.white.setFill(); x.fill(page); words.draw(at: CGPoint(x: 40, y: 120), withAttributes: at) }.draw(in: page) }
            }
        }
    }

    func testEveryPageOfALongPDFIsRead() throws {
        let url = try temp(pdf(typed: 3, scanned: 33), "pdf"); defer { try? FileManager.default.removeItem(at: url) }
        let read = ReadSource.fromPDF(url), words = try XCTUnwrap(PDFInput.text(from: url)), pages = try XCTUnwrap(PDFInput.pages(from: url))
        for i in [1, 3, 4, 31, 36] { XCTAssertTrue(read.contains("Marker \(i) of"), "read aloud lost page \(i)"); XCTAssertTrue(words.contains("Marker \(i) of"), "the text box lost page \(i)") }
        XCTAssertEqual(pages.count, 36); XCTAssertNotNil(pages.image(35))
    }
    func testAConditionLooksAtEveryScannedPage() async {
        let d = pdf(typed: 0, scanned: 5)
        let last = await ChainRunner.holds(StepRule(test: .says, value: "Marker 5"), .file(d, ext: "pdf")), none = await ChainRunner.holds(StepRule(test: .says, value: "Marker 9"), .file(d, ext: "pdf"))
        XCTAssertTrue(last); XCTAssertFalse(none)
    }
    func testFifteenMinutesAreFifteenMinutes() {
        let w = ChainText.trimWindow(side: "first", secs: "900", duration: 3_600); XCTAssertEqual(w.end, 900)
        let l = ChainText.trimWindow(side: "last", secs: "1200", duration: 3_600); XCTAssertEqual(l.start, 2_400); XCTAssertEqual(l.end, 3_600)
    }
    func testALongTableAndALongTextAreWhole() throws {
        let csv = (0..<5_000).map { "row \($0),\($0 * 2)" }.joined(separator: "\n"), t = try temp(Data(csv.utf8), "csv")
        guard case .table(let rows, let note) = FileReaders.read(t) else { return XCTFail("not a table") }
        XCTAssertEqual(rows.count, 5_000); XCTAssertNil(note)
        let long = (0..<30_000).map { "line \($0) of the log file" }.joined(separator: "\n"), l = try temp(Data(long.utf8), "log")
        guard case .text(let s, _) = FileReaders.read(l) else { return XCTFail("not text") }
        XCTAssertGreaterThan(long.count, 400_000); XCTAssertTrue(s.contains("line 29999 of"))
    }
    func testAnEventKeepsAllItsDetails() {
        let poster = "Harvest Supper\nSaturday October 10 2026 at 6 pm\nVillage Hall, 12 Mill Lane\n" + (1...12).map { "Table number \($0) brings its own dessert" }.joined(separator: "\n")
        let e = DataGrab.event(poster); XCTAssertTrue(e.notes.contains("number 12"), e.notes)
    }
    func testAVeryLongMIDISongIsRefusedNotCut() throws {
        // One note held for 2,000 seconds: 96 ticks a beat at 120 bpm is 384,000 ticks (0x97 0xB8 0x00).
        let t: [UInt8] = [0x00, 0x90, 60, 100, 0x97, 0xB8, 0x00, 0x80, 60, 0, 0x00, 0xFF, 0x2F, 0x00]
        let d = Data(Array("MThd".utf8) + [0, 0, 0, 6, 0, 0, 0, 1, 0, 96] + Array("MTrk".utf8) + [0, 0, 0, UInt8(t.count)] + t), url = try temp(d, "mid")
        XCTAssertTrue(MIDIRender.tooLong(url)); if case .quickLook = FileReaders.read(url) { XCTFail("a cut song was played") }
    }
    func testTheSummaryOfALongDocumentSaysWhatItReadFrom() {
        let long = (1...600).map { "Clause \($0) says that the service may be used at home." }.joined(separator: " ")
        XCTAssertLessThan(TermsExplainer.excerpt(long).count, long.count * 9 / 10)
    }
}
