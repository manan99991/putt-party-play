import XCTest
import PDFKit
@testable import HandyTools

/// Several things picked at once are never dropped: together where the tool joins things, otherwise in line.
@MainActor final class PickSeveralTests: XCTestCase {
    private func pdf(_ words: String) throws -> URL {
        let d = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 300, height: 400)).pdfData { c in
            c.beginPage(); (words as NSString).draw(at: CGPoint(x: 20, y: 20), withAttributes: [.font: UIFont.systemFont(ofSize: 20)])
        }
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("\(words)-\(UUID().uuidString.prefix(4)).pdf"); try d.write(to: u); return u
    }

    func testTheRestWaitInLineInOrder() {
        PickLine.shared.clear()
        var opened: [Int] = []; let page = UUID(), other = UUID()
        PickLine.open([1, 2, 3], arriving: true) { opened.append($0) }
        XCTAssertEqual(opened, [1]); PickLine.shared.appeared(page)
        XCTAssertTrue(PickLine.shared.shows(on: page)); XCTAssertEqual(PickLine.shared.at, 1); XCTAssertEqual(PickLine.shared.total, 3)
        PickLine.shared.appeared(other); XCTAssertFalse(PickLine.shared.shows(on: other), "another tool shows a line that isn't its own")
        PickLine.shared.next(); PickLine.shared.next(); PickLine.shared.next()
        XCTAssertEqual(opened, [1, 2, 3]); XCTAssertFalse(PickLine.shared.shows(on: page))
        PickLine.open([9]) { opened.append($0) }; XCTAssertFalse(PickLine.shared.shows(on: other), "one thing needs no line")
    }

    func testSeveralPDFsReachTheToolThatIsOpened() throws {
        let urls = try ["one", "two", "three"].map(pdf)
        let g = FileLanding.given(for: urls)
        XCTAssertEqual(g.payload.kind, .pdf, "three PDFs should get the PDF page"); XCTAssertTrue(g.alike); XCTAssertEqual(g.rest.count, 2)
        ToolHandoff.shared.put(g.payload, for: "pdfprotect"); ToolHandoff.shared.putRest(g.rest, for: "pdfprotect")
        let words = ToolHandoff.shared.takeAll("pdfprotect").compactMap { p -> String? in
            guard case .file(let d, _) = p else { return nil }
            return PDFDocument(data: d)?.string?.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        XCTAssertEqual(words, ["one", "two", "three"]); XCTAssertTrue(ToolHandoff.shared.takeAll("pdfprotect").isEmpty, "used twice")
    }

    func testMixedKindsStillGetTheOnePageForAll() throws {
        let t = FileManager.default.temporaryDirectory.appendingPathComponent("note-\(UUID().uuidString.prefix(4)).txt"); try "hello there".write(to: t, atomically: true, encoding: .utf8)
        let g = FileLanding.given(for: [try pdf("a"), t]); XCTAssertFalse(g.alike); XCTAssertEqual(g.files.count, 2); XCTAssertTrue(g.rest.isEmpty)
    }

    func testPhotosForAOnePhotoToolAreAllKept() {
        let im = { (s: CGFloat) in UIGraphicsImageRenderer(size: CGSize(width: s, height: 10)).image { _ in } }
        ToolHandoff.shared.put(.image(im(10)), for: "studio", others: [im(20), im(30)])
        XCTAssertEqual(ToolHandoff.shared.takeAll("studio").compactMap { ToolHandoff.image($0)?.size.width }, [10, 20, 30])
    }
}
