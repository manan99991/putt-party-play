import XCTest
import PDFKit
import UIKit
import PhotosUI
import SwiftUI
@testable import HandyTools

/// PDFs as they really arrive: scanned pages stored sideways with a "rotate" flag, long documents, locked and damaged
/// ones. What a tool shows and what it saves must both match what every PDF reader shows.
final class PDFPageTruthTests: XCTestCase {

    /// A page whose four corners are red, green, blue and yellow (from the top left, clockwise) as a reader shows it.
    private func pdf(turned: Int, pages: Int = 1) throws -> Data {
        let r = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 600, height: 800))
        let flat = r.pdfData { c in
            for n in 0..<pages {
                c.beginPage()
                for (col, x, y) in [(UIColor.red, 0, 0), (.green, 400, 0), (.blue, 400, 600), (.yellow, 0, 600)] as [(UIColor, CGFloat, CGFloat)] {
                    col.setFill(); c.fill(CGRect(x: x, y: y, width: 200, height: 200))
                }
                ("Page \(n + 1) ACCOUNT 4421 9987" as NSString).draw(at: CGPoint(x: 210, y: 380), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 15)])
            }
        }
        let doc = try XCTUnwrap(PDFDocument(data: flat))
        for i in 0..<doc.pageCount { doc.page(at: i)?.rotation = turned }
        return try XCTUnwrap(doc.dataRepresentation())
    }

    private func corners(_ img: UIImage) throws -> [String] {
        let up = img.normalizedUp(), cg = try XCTUnwrap(up.cgImage), w = CGFloat(cg.width), h = CGFloat(cg.height)
        return try [(0.12, 0.1), (0.88, 0.1), (0.88, 0.9), (0.12, 0.9)].map { x, y in
            let one = try XCTUnwrap(cg.cropping(to: CGRect(x: w * x, y: h * y, width: 2, height: 2)))
            var p = [UInt8](repeating: 0, count: 4)
            let c = try XCTUnwrap(CGContext(data: &p, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            c.draw(one, in: CGRect(x: 0, y: 0, width: 1, height: 1))
            let (r, g, b) = (p[0] > 140, p[1] > 140, p[2] > 140)
            return r && g && b ? "white" : r && g ? "yellow" : r ? "red" : g ? "green" : b ? "blue" : "black"
        }
    }
    private func reader(_ data: Data, page: Int = 0) throws -> UIImage {
        let p = try XCTUnwrap(PDFDocument(data: data)?.page(at: page)), s = PDFOverlay.displaySize(p)
        return p.thumbnail(of: s, for: .mediaBox)
    }

    func testATurnedPageIsShownAndSavedTheWayReadersShowIt() throws {
        for turned in [0, 90, 180, 270] {
            let d = try pdf(turned: turned), truth = try corners(reader(d))
            XCTAssertEqual(Set(truth), ["red", "green", "blue", "yellow"], "the test page itself, turned \(turned): \(truth)")
            let shown = try XCTUnwrap(PageImages(d))[0]
            XCTAssertEqual(try corners(shown), truth, "on screen, turned \(turned)")
            XCTAssertEqual(shown.size.width > shown.size.height, turned % 180 != 0, "shape, turned \(turned)")
            let pics = DocEngine.pdfToImages(d)
            XCTAssertEqual(try corners(XCTUnwrap(UIImage(data: try XCTUnwrap(pics.first)))), truth, "converted to a picture, turned \(turned)")
        }
    }

    /// The box is put over the top-left corner as seen on screen; that corner, and only that one, must be black in the file.
    func testRedactingATurnedPageHidesWhatWasUnderTheBox() throws {
        for turned in [0, 90, 180, 270] {
            let d = try pdf(turned: turned), truth = try corners(reader(d))
            let out = try XCTUnwrap(DocEngine.redact(d, boxes: [[CGRect(x: 0, y: 0, width: 0.3, height: 0.22)]]))
            var want = truth; want[0] = "black"
            XCTAssertEqual(try corners(reader(out)), want, "turned \(turned)")
            // The account number stands in the middle, outside that box: it can still be seen, so it is still found. That shows this test would notice it.
            func found(_ d: Data) throws -> Bool {
                let i = try XCTUnwrap(PDFInside.read(d)), all = i.strings + i.notes + i.streams.map { String(decoding: $0, as: UTF8.self) } + [PDFDocument(data: d)?.string ?? ""]
                return all.contains { $0.contains("4421") }
            }
            XCTAssertTrue(try found(out), "turned \(turned): the number can be seen and should be found, or this test proves nothing")
            // Under a box of its own it's gone, from the words and from everything in the file, opened up.
            let both = try XCTUnwrap(DocEngine.redact(d, boxes: [[CGRect(x: 0, y: 0, width: 0.3, height: 0.22), CGRect(x: 0.25, y: 0.25, width: 0.55, height: 0.5)]]))
            XCTAssertFalse(try found(both), "turned \(turned): the words are still in the file")
        }
    }

    func testAStampLandsWhereItWasPutOnATurnedPage() throws {
        let black = UIGraphicsImageRenderer(size: CGSize(width: 200, height: 200)).image { c in UIColor.black.setFill(); c.fill(CGRect(x: 0, y: 0, width: 200, height: 200)) }
        for turned in [0, 90, 180, 270] {
            let d = try pdf(turned: turned), truth = try corners(reader(d))
            var st = DocEngine.Stamp(kind: .signature(black)); st.center = CGPoint(x: 0.12, y: 0.1); st.width = 0.2
            let out = try XCTUnwrap(PDFOverlay.stamp(d, stamps: [0: [st]]))
            var want = truth; want[0] = "black"
            XCTAssertEqual(try corners(reader(out)), want, "turned \(turned)")
        }
    }

    func testALongPDFOpensAtOnceAndDoesNotFillTheMemory() throws {
        let d = try pdf(turned: 0, pages: 120), before = FlowMatrixTests.memoryMB(), began = Date()
        let pages = try XCTUnwrap(PageImages(d))
        XCTAssertEqual(pages.count, 120)
        XCTAssertLessThan(Date().timeIntervalSince(began), 1, "opening waits for every page")
        var top = 0.0
        for (i, img) in pages.enumerated() { XCTAssertGreaterThan(img.size.width, 1000); if i % 20 == 0 { top = max(top, FlowMatrixTests.memoryMB() - before) } }
        print("UPG| 120 pages read: +\(Int(top)) MB at most (all at once would be about 1500)")
        XCTAssertLessThan(top, 300)
        let out = try XCTUnwrap(DocEngine.redact(d, boxes: [])), after = FlowMatrixTests.memoryMB() - before
        XCTAssertEqual(PDFDocument(data: out)?.pageCount, 120, "a page went missing")
        XCTAssertLessThan(after, 400)
    }

    func testABadPDFIsExplained() throws {
        XCTAssertNil(PageImages(Data("not a pdf".utf8)))
        XCTAssertEqual(PDFOpen.problem(Data("not a pdf".utf8)), "Couldn't open that PDF.")
        var lock = PDFSecure.Protection(); lock.openPassword = "secret"
        let locked = try XCTUnwrap(PDFSecure.apply(pdf(turned: 0), lock))
        XCTAssertNil(PageImages(locked))
        XCTAssertTrue(PDFOpen.problem(locked).contains("password-locked"))
        XCTAssertNil(DocEngine.redact(locked, boxes: []), "a locked file must not come out as blank pages")
    }

    // MARK: Files that used to overwrite each other, and the zip

    func testTwoResultsWithOneNameAreBothKept() throws {
        let t = FileManager.default.temporaryDirectory
        let a = t.appendingPathComponent("a-\(UUID().uuidString)"), b = t.appendingPathComponent("b-\(UUID().uuidString)")
        try Data("first".utf8).write(to: a); try Data("second".utf8).write(to: b)
        let x = ResultFile.place(a, as: "Recording.m4a"), y = ResultFile.place(b, as: "Recording.m4a")
        XCTAssertEqual(x.lastPathComponent, "Recording.m4a"); XCTAssertEqual(y.lastPathComponent, "Recording.m4a")
        XCTAssertEqual(try String(contentsOf: x, encoding: .utf8), "first"); XCTAssertEqual(try String(contentsOf: y, encoding: .utf8), "second")
        XCTAssertEqual(ResultFile.spot("a/b:c.txt").lastPathComponent, "a-b-c.txt")
    }

    func testABigZipIsWrittenPieceByPieceAndReadsBack() throws {
        let t = FileManager.default.temporaryDirectory.appendingPathComponent("zip-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: t, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: t) }
        let words = Data(String(repeating: "The same line again and again.\n", count: 40_000).utf8)
        var noise = Data(count: 40_000_000); noise.withUnsafeMutableBytes { arc4random_buf($0.baseAddress!, $0.count) }
        let text = t.appendingPathComponent("1"), film = t.appendingPathComponent("2"), odd = t.appendingPathComponent("3"), none = t.appendingPathComponent("4")
        try words.write(to: text); try noise.write(to: film); try noise.prefix(300_000).write(to: odd); try Data().write(to: none)
        let out = t.appendingPathComponent("out.zip"), before = FlowMatrixTests.memoryMB()
        XCTAssertNil(ZipWriter.write([("notes.txt", text), ("film.mp4", film), ("notes.txt", odd), ("empty.txt", none)], to: out))
        XCTAssertLessThan(FlowMatrixTests.memoryMB() - before, 30, "the files were held in memory")
        XCTAssertEqual(Given.Zip.names(in: out), ["notes.txt", "film.mp4", "notes (2).txt", "empty.txt"])
        XCTAssertEqual(Given.Zip.entryData(in: out, named: "notes.txt"), words, "squeezed and back")
        XCTAssertEqual(Given.Zip.entryData(in: out, named: "film.mp4"), noise)
        XCTAssertEqual(Given.Zip.entryData(in: out, named: "notes (2).txt"), noise.prefix(300_000), "couldn't be squeezed: kept as it was")
        let size = (try FileManager.default.attributesOfItem(atPath: out.path)[.size] as? NSNumber)?.intValue ?? 0
        XCTAssertLessThan(size, noise.count + 300_000 + words.count / 10 + 1000)
    }

    /// A photo that can't be loaded (gone, or in iCloud with no connection): every picker in the app says so.
    @MainActor func testAPhotoThatWontLoadIsExplained() async {
        CopyToast.shared.text = nil
        let got = await PhotosPickerItem(itemIdentifier: "not-a-photo").loadData(seconds: 20)
        XCTAssertNil(got)
        XCTAssertNotNil(CopyToast.shared.text, "nothing was said")
    }
}
