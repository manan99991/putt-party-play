import XCTest
import PDFKit
@testable import HandyTools

/// A printed form without real boxes is filled on its own lines; and a hiding step that hid nothing says so, whichever way it was run.
final class StrengthFormTests: XCTestCase {
    private func flat() -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)).pdfData { c in
            c.beginPage(); let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 14)]
            for (i, l) in ["Membership application", "First name: ______________________", "Last name:", "Email: _________________   Phone: ______________", "Address: ________________________________________", "Please fill in every line and return it to the office.", "Fee: 20 dollars", "Signature: ____________________"].enumerated() {
                (l as NSString).draw(at: CGPoint(x: 60, y: 60 + CGFloat(i) * 48), withAttributes: a)
            }
        }
    }
    func testThePrintedBlanksAreFound() {
        let b = PDFForm.blanks(flat()), names = b.map { $0.label.lowercased() }
        for w in ["first name", "last name", "email", "phone", "address"] { XCTAssertTrue(names.contains(w), "\(w) wasn't found: \(names)") }
        XCTAssertFalse(names.contains { $0.contains("fee") || $0.contains("sign") || $0.contains("please") }, "not blanks: \(names)")
        XCTAssertTrue(PDFForm.fields(flat()).isEmpty, "the test's form must have no real fields")
    }
    func testEachAnswerIsOnItsOwnLine() throws {
        let data = flat(), b = PDFForm.blanks(data)
        var me = MyDetails(); me.first = "Maria"; me.last = "Lindqvist"; me.email = "maria@example.com"; me.phone = "312 555 0142"; me.street = "48 Harbour Street"
        let made = try XCTUnwrap(PDFForm.type(data, blanks: b, answers: b.map { me.value(for: $0.label) ?? "" }))
        let page = try XCTUnwrap(PDFDocument(data: made)?.page(at: 0)), lines = DocEngine.recognize(DocEngine.renderPage(page, maxWidth: 1700))
        func row(_ w: String) -> CGFloat? { lines.first { $0.text.lowercased().contains(w) }?.box.midY }
        for (label, answer) in [("first name", "maria"), ("last name", "lindqvist"), ("email", "maria@example"), ("phone", "0142"), ("address", "harbour")] {
            let a = try XCTUnwrap(row(label), "\(label) is gone"), z = try XCTUnwrap(row(answer), "\(answer) isn't on the page: \(lines.map(\.text))")
            XCTAssertEqual(a, z, accuracy: 0.02, "\(answer) isn't on the \(label) line")
        }
    }

    // MARK: hiding

    private func card(_ lines: [String]) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; let size = CGSize(width: 1200, height: 700)
        return UIGraphicsImageRenderer(size: size, format: f).image { c in UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 100, y: 100 + CGFloat(i) * 120), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 60), .foregroundColor: UIColor.black]) } }
    }
    private let hide = Chain(id: "h", name: "H", steps: [ChainStep(block: .hideSensitive)])
    func testHidingNothingSaysSo() async {
        let r = await ChainRunner.runReport(hide, input: .image(card(["Garden party", "on Sunday"])))
        XCTAssertTrue(r.completed); XCTAssertEqual(r.lines.map(\.mark), [.ranEmpty]); XCTAssertNotNil(r.caution)
        let t = await ChainRunner.runTelling(hide, input: .image(card(["Garden party"]))); XCTAssertNotNil(t.caution)
    }
    func testHidingSomethingDoesNot() async {
        let r = await ChainRunner.runReport(hide, input: .image(card(["Garden party", "Call 312 555 0199"])))
        XCTAssertEqual(r.lines.map(\.mark), [.ran]); XCTAssertNil(r.caution)
    }
    func testOnEveryPageOneFindIsEnough() async throws {
        let pdf = DocEngine.pdf(images: [card(["Minutes"]), card(["Call 312 555 0199"])], ocr: [nil, nil], options: .init()), none = DocEngine.pdf(images: [card(["Minutes"]), card(["Agenda"])], ocr: [nil, nil], options: .init())
        let each = Chain(id: "e", name: "E", steps: [ChainStep(block: .hideSensitive, each: true)])
        let a = await ChainRunner.runReport(each, input: .file(try XCTUnwrap(pdf), ext: "pdf")), b = await ChainRunner.runReport(each, input: .file(try XCTUnwrap(none), ext: "pdf"))
        XCTAssertNil(a.caution); XCTAssertNotNil(b.caution)
    }
    func testAVideoWithNothingPrivateIsNotCalledHidden() async throws {
        let film = await SampleAssets.movie(seconds: 2, size: CGSize(width: 640, height: 360))
        let r = await Scrubber.cleaned(try XCTUnwrap(film)); let plain = try XCTUnwrap(r); XCTAssertFalse(plain.found)
    }
}
