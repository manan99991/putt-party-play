import XCTest
import PDFKit
import ImageIO
import UniformTypeIdentifiers
@testable import HandyTools

/// 22 Dec: what a huge file does. A photo bigger than any iPhone takes, a 300-page PDF and a book's worth of text go through
/// the ready-made tools: each has to finish, in reasonable time, with a right result or a plain reason, and without the
/// memory peak that makes an iPhone close an app.
@MainActor
final class BigFileTests: XCTestCase {
    /// 14,000 by 12,000 (168 megapixels), stored turned like a phone photo: red at the stored top left, blue elsewhere.
    private static let photo: Data? = {
        let w = 14_000, h = 12_000
        guard let c = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
        c.setFillColor(UIColor.systemBlue.cgColor); c.fill(CGRect(x: 0, y: 0, width: w, height: h))
        c.setFillColor(UIColor.red.cgColor); c.fill(CGRect(x: 0, y: h * 3 / 4, width: w / 4, height: h / 4))
        guard let cg = c.makeImage() else { return nil }
        let out = NSMutableData()
        guard let d = CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(d, cg, [kCGImageDestinationLossyCompressionQuality: 0.8, kCGImagePropertyOrientation: 6] as [CFString: Any] as CFDictionary)
        return CGImageDestinationFinalize(d) ? out as Data : nil
    }()

    private final class Peak: @unchecked Sendable {
        private let lock = NSLock(); private var top = 0.0, on = true
        init() { Thread.detachNewThread { [self] in while running { let m = FlowMatrixTests.memoryMB(); lock.lock(); top = max(top, m); lock.unlock(); usleep(5_000) } } }
        private var running: Bool { lock.lock(); defer { lock.unlock() }; return on }
        func stop() -> Double { lock.lock(); defer { lock.unlock() }; on = false; return top }
    }

    private func colour(_ i: UIImage, _ x: CGFloat, _ y: CGFloat) -> (r: Int, b: Int) {
        let small = i.resized(maxDimension: 200).normalizedUp()
        guard let cg = small.cgImage else { return (0, 0) }
        var px = [UInt8](repeating: 0, count: 4)
        let c = CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        let w = CGFloat(cg.width), h = CGFloat(cg.height)
        c.draw(cg, in: CGRect(x: -x * w, y: -(1 - y) * h, width: w, height: h))
        return (Int(px[0]), Int(px[2]))
    }

    func testAGiantPhotoOpensUprightAndSmall() throws {
        let d = try XCTUnwrap(Self.photo)
        let stored = CGImageSourceCreateWithData(d as CFData, nil).flatMap { CGImageSourceCopyPropertiesAtIndex($0, 0, nil) as? [CFString: Any] }
        XCTAssertEqual((stored?[kCGImagePropertyOrientation] as? NSNumber)?.intValue, 6, "The test's own photo has to be stored turned")
        let before = FlowMatrixTests.memoryMB(), peak = Peak()
        let img = try XCTUnwrap(BigPhoto.open(d))
        let used = peak.stop() - before
        let w = img.size.width * img.scale, h = img.size.height * img.scale
        print("UPG|giant photo|\(d.count / 1024) KB file|opened at \(Int(w))x\(Int(h))|peak +\(Int(used)) MB")
        XCTAssertLessThanOrEqual(w * h, CGFloat(BigPhoto.one)); XCTAssertGreaterThan(w * h, 20_000_000, "Still sharp enough to work on")
        XCTAssertEqual(w / h, 12.0 / 14.0, accuracy: 0.01, "It has to stand up the way the photo was taken")
        let corner = colour(img, 0.9, 0.1), other = colour(img, 0.1, 0.9)   // orientation 6: the stored top left is the top right
        XCTAssertGreaterThan(corner.r, 180); XCTAssertLessThan(corner.b, 90); XCTAssertGreaterThan(other.b, 180)
        XCTAssertLessThan(used, 450, "Opened in full on the way: 168 megapixels are 672 MB")
    }

    func testAnOrdinaryPhotoIsOpenedAsItIs() throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let d = try XCTUnwrap(UIGraphicsImageRenderer(size: CGSize(width: 4032, height: 3024), format: f).image { c in UIColor.green.setFill(); c.fill(CGRect(x: 0, y: 0, width: 4032, height: 3024)) }.jpegData(compressionQuality: 0.8))
        for limit in [BigPhoto.one, BigPhoto.many] { XCTAssertEqual(BigPhoto.open(d, limit: limit)?.size, CGSize(width: 4032, height: 3024)) }
        XCTAssertNil(BigPhoto.open(Data("not a photo".utf8)))
    }

    /// Every way a phone can be held, for a photo that has to be made smaller: the same way up as iPhone itself shows it.
    func testATurnedPhotoStaysTheRightWayUp() throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let cg = try XCTUnwrap(UIGraphicsImageRenderer(size: CGSize(width: 1200, height: 900), format: f).image { c in
            UIColor.systemBlue.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1200, height: 900)); UIColor.red.setFill(); c.fill(CGRect(x: 0, y: 0, width: 300, height: 225))
        }.cgImage)
        for turn in 1...8 {
            let out = NSMutableData(), dest = try XCTUnwrap(CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil))
            CGImageDestinationAddImage(dest, cg, [kCGImagePropertyOrientation: turn] as CFDictionary); XCTAssertTrue(CGImageDestinationFinalize(dest))
            let small = try XCTUnwrap(BigPhoto.open(out as Data, limit: 200_000)), full = try XCTUnwrap(UIImage(data: out as Data))
            XCTAssertLessThanOrEqual(small.size.width * small.size.height, 200_000)
            XCTAssertEqual(small.size.width / small.size.height, full.size.width / full.size.height, accuracy: 0.01, "turn \(turn)")
            for (x, y) in [(0.1, 0.1), (0.9, 0.1), (0.1, 0.9), (0.9, 0.9)] as [(CGFloat, CGFloat)] {
                XCTAssertEqual(colour(small, x, y).r > 128, colour(full, x, y).r > 128, "turn \(turn) at \(x), \(y)")
            }
        }
    }

    private final class Box: @unchecked Sendable { var value: Result<ChainPayload, ChainRunner.Failure>? }
    private func run(_ id: String, _ given: ChainPayload, limit: TimeInterval) async throws -> Result<ChainPayload, ChainRunner.Failure>? {
        let chain = try XCTUnwrap(ChainTemplates.all.first { $0.id == id }), done = expectation(description: id), box = Box(), at = Date(), peak = Peak()
        let t = Task.detached { box.value = await ChainRunner.run(chain, input: given, dryRun: true); done.fulfill() }
        await fulfillment(of: [done], timeout: limit)
        if box.value == nil { t.cancel(); XCTFail("\(id) was still going after \(Int(limit)) s") }
        print("UPG|big file|\(id)|\(String(format: "%.1f", Date().timeIntervalSince(at))) s|peak \(Int(peak.stop())) MB")
        return box.value
    }

    func testReadyMadeToolsTakeAGiantPhoto() async throws {
        let d = try XCTUnwrap(Self.photo)
        for id in ["photo-under-2mb", "safe-to-share", "photo-to-pdf", "photo-sketch"] {
            guard case .success(let made)? = try await run(id, .file(d, ext: "jpg"), limit: 90) else { XCTFail("\(id) didn't finish"); continue }
            switch made {
            case .file(let out, let ext) where ext == "pdf":
                let page = try XCTUnwrap(PDFDocument(data: out)?.page(at: 0)).bounds(for: .mediaBox)
                XCTAssertLessThan(page.width, page.height, "\(id): a tall photo makes a tall page")
            case .file(let out, _):
                let img = try XCTUnwrap(BigPhoto.open(out), "\(id): it has to open")
                XCTAssertLessThan(img.size.width, img.size.height, "\(id): turned on its side")
                if id == "photo-under-2mb" { XCTAssertLessThanOrEqual(out.count, 2_097_152) }
            case .image(let img): XCTAssertLessThan(img.size.width, img.size.height, "\(id): turned on its side")
            default: XCTFail("\(id) gave something else")
            }
        }
    }

    func testReadyMadeToolsTakeALongPDF() async throws {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let d = UIGraphicsPDFRenderer(bounds: page).pdfData { c in
            for n in 1...300 {
                c.beginPage()
                (("Page \(n) of the report. " + String(repeating: "The council agreed the budget for the new library and asked for a plan by March. ", count: 12)) as NSString)
                    .draw(in: page.insetBy(dx: 50, dy: 60), withAttributes: [.font: UIFont.systemFont(ofSize: 13)])
            }
        }
        for id in ["pdf-email", "pdf-first-page", "pdf-summary"] {
            guard case .success(let made)? = try await run(id, .file(d, ext: "pdf"), limit: 120) else { XCTFail("\(id) didn't finish"); continue }
            switch made {
            case .file(let out, "pdf"): XCTAssertEqual(PDFDocument(data: out)?.pageCount, id == "pdf-first-page" ? 1 : 300, id)
            case .text(let t): XCTAssertTrue(t.lowercased().contains("library") || t.lowercased().contains("budget"), "\(id): \(t.prefix(200))")
            default: break
            }
        }
    }

    func testReadyMadeToolsTakeABooksWorthOfText() async throws {
        let line = "We met on 14 March 2027 and agreed to pay $1,250.00 to the printer; write to office@example.com   by Friday.\n"
        let book = String(repeating: line, count: 10_000)   // over a million characters
        for id in ["tidy-text", "short-summary", "links-and-numbers", "scam-check", "text-to-qr"] {
            switch try await run(id, .text(book), limit: 60) {
            case .success(let made)?: if case .text(let t) = made { XCTAssertFalse(t.isEmpty, id) }
            case .failure(let why)?:
                let said = "\(why)"
                print("UPG|big file|\(id)|said: \(said.prefix(200))")
                XCTAssertTrue(id == "text-to-qr" && said.contains("too long for one QR code"), "\(id): \(said.prefix(200))")   // a code can't hold a book; the others can work with one
            case nil: break
            }
        }
    }
}
