import XCTest
import PDFKit
@testable import HandyTools

/// "Show it once" with real files: a before, an after made the ordinary way, and the steps really run on the before.
final class ShowOnceRunTests: XCTestCase {
    private func answer(_ a: ChainPayload, _ b: ChainPayload) async throws -> ShowOnce.Answer {
        switch await ShowOnce.work(before: a, after: b) {
        case .found(let x): return x
        case .none(let why): throw XCTSkipError.no(why)
        }
    }
    private enum XCTSkipError: Error { case no(String) }
    private func busy(_ w: Int, _ h: Int) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { c in
            var seed: UInt64 = 11
            func n() -> CGFloat { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return CGFloat(seed >> 40) / CGFloat(1 << 24) }
            for y in stride(from: 0, to: h, by: 8) { for x in stride(from: 0, to: w, by: 8) { UIColor(red: n(), green: n(), blue: n(), alpha: 1).setFill(); c.fill(CGRect(x: x, y: y, width: 8, height: 8)) } }
        }
    }
    private func pdf(_ pages: [String]) -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)).pdfData { c in
            for p in pages { c.beginPage(); (p as NSString).draw(in: CGRect(x: 50, y: 60, width: 500, height: 600), withAttributes: [.font: UIFont.systemFont(ofSize: 24)]) }
        }
    }

    func testAPhotoMadeSmaller() async throws {
        let big = try XCTUnwrap(busy(2400, 1800).jpegData(compressionQuality: 1)), small = try XCTUnwrap(busy(1200, 900).jpegData(compressionQuality: 0.4))
        let a = try await answer(.file(big, ext: "jpg"), .file(small, ext: "jpg"))
        XCTAssertEqual(a.chain.steps.map(\.block), [.shrinkImage])
        let limit = try XCTUnwrap(Double(a.chain.steps[0].settings["mb"] ?? "")) * 1_000_000
        guard case .file(let d, _)? = a.made else { return XCTFail("nothing was made") }
        XCTAssertLessThanOrEqual(Double(d.count), limit); XCTAssertNotNil(UIImage(data: d)); XCTAssertTrue(a.agrees)
    }
    func testAPhotoTurnedIntoAPNG() async throws {
        let a = try await answer(.file(try XCTUnwrap(busy(600, 400).jpegData(compressionQuality: 0.9)), ext: "jpg"), .file(try XCTUnwrap(busy(600, 400).pngData()), ext: "png"))
        XCTAssertEqual(a.chain.steps.map(\.block), [.convertImage])
        guard case .file(let d, let ext)? = a.made else { return XCTFail("nothing was made") }
        XCTAssertEqual(ext.lowercased(), "png"); XCTAssertEqual(Array(d.prefix(4)), [0x89, 0x50, 0x4E, 0x47]); XCTAssertTrue(a.agrees)
    }
    func testSomePagesOfAPDF() async throws {
        let a = try await answer(.file(pdf(["Monday report", "Tuesday report", "Wednesday report", "Thursday report"]), ext: "pdf"), .file(pdf(["Monday report", "Tuesday report", "Thursday report"]), ext: "pdf"))
        XCTAssertEqual(a.chain.steps.first?.block, .pdfPages); XCTAssertEqual(a.chain.steps.first?.settings["pages"], "1-2, 4")
        guard case .file(let d, _)? = a.made, let doc = PDFDocument(data: d) else { return XCTFail("nothing was made") }
        XCTAssertEqual(doc.pageCount, 3); XCTAssertTrue(doc.page(at: 2)?.string?.contains("Thursday") == true); XCTAssertTrue(a.agrees)
    }
    func testWordsOutOfAPicture() async throws {
        let page = DocEngine.renderPage(try XCTUnwrap(PDFDocument(data: pdf(["The school trip is on Friday morning.\nBring lunch and a warm coat."]))?.page(at: 0)), maxWidth: 1400)
        let a = try await answer(.image(page), .text("The school trip is on Friday morning. Bring lunch and a warm coat."))
        XCTAssertEqual(a.chain.steps.map(\.block), [.readText])
        guard case .text(let t)? = a.made else { return XCTFail("nothing was made") }
        XCTAssertTrue(t.contains("Friday morning")); XCTAssertTrue(a.agrees)
    }
    func testATidiedLink() async throws {
        let a = try await answer(.text("See https://shop.example.com/lamp?utm_source=mail&fbclid=abc today"), .text("See https://shop.example.com/lamp today"))
        XCTAssertEqual(a.chain.steps.map(\.block), [.cleanLinks])
        guard case .text(let t)? = a.made else { return XCTFail("nothing was made") }
        XCTAssertFalse(t.contains("utm_source")); XCTAssertTrue(t.contains("shop.example.com/lamp"))
    }
    /// A PNG with room for see-through parts and none in it isn't a cut-out.
    func testSeeThroughIsMeasuredNotAssumed() throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = false
        func made(_ r: CGRect) throws -> CGImage { try XCTUnwrap(UIGraphicsImageRenderer(size: CGSize(width: 200, height: 200), format: f).image { c in UIColor.red.setFill(); c.fill(r) }.cgImage) }
        XCTAssertFalse(ShowOnce.clear(try made(CGRect(x: 0, y: 0, width: 200, height: 200))))
        XCTAssertTrue(ShowOnce.clear(try made(CGRect(x: 60, y: 60, width: 80, height: 80))))
    }
    func testNothingInCommonIsSaid() async {
        guard case .none(let why) = await ShowOnce.work(before: .text("hello there friend"), after: .file(Data([1, 2, 3]), ext: "zip")) else { return XCTFail("steps were made up") }
        XCTAssertFalse(why.isEmpty)
    }
}
