import XCTest
import PDFKit
@testable import HandyTools

/// Before a run: what stops it, what is only said, and that nothing is promised that wasn't measured. After: "This isn't right".
final class RunCheckTests: XCTestCase {
    private let shrink = Chain(id: "v", name: "V", steps: [ChainStep(block: .videoTrim), ChainStep(block: .videoShrink, settings: ["mb": "25"])])
    private func video(_ mb: Int, _ s: Double) -> RunCheck.Thing { .init(kind: .video, bytes: mb * 1_000_000, seconds: s) }

    func testNoRoomStopsItAndSaysHowMuch() {
        let a = RunCheck.check(shrink, video(900, 300), phone: .init(free: 1_000_000_000), rate: nil)
        XCTAssertNotNil(a.stop); XCTAssertTrue(a.stop?.contains(RunCheck.size(1_900_000_000)) == true, a.stop ?? "")
        XCTAssertNil(RunCheck.check(shrink, video(900, 300), phone: .init(free: 3_000_000_000), rate: nil).stop)
        XCTAssertNil(RunCheck.check(shrink, video(900, 300), phone: .init(free: nil), rate: nil).stop, "not known is not a reason to refuse")
    }
    func testTimeIsOnlySaidOnceItHasBeenMeasured() {
        XCTAssertEqual(RunCheck.check(shrink, video(100, 60), phone: .init(), rate: nil), .init())
        let a = RunCheck.check(shrink, video(100, 120), phone: .init(), rate: 20)       // 20 s a minute of video, learned here
        XCTAssertEqual(a.expected, 40); XCTAssertEqual(a.notes.count, 1); XCTAssertTrue(a.notes[0].contains("40"), a.notes[0])
        XCTAssertTrue(RunCheck.check(shrink, video(5, 6), phone: .init(), rate: 20).notes.isEmpty, "a quick job says nothing")
    }
    func testALowBatteryIsSaidOnlyForALongJobNotCharging() {
        func notes(_ b: Double, _ charging: Bool, _ s: Double) -> Int { RunCheck.check(shrink, video(100, s), phone: .init(battery: b, charging: charging), rate: nil).notes.count }
        XCTAssertEqual(notes(0.08, false, 600), 1); XCTAssertEqual(notes(0.08, true, 600), 0); XCTAssertEqual(notes(0.6, false, 600), 0); XCTAssertEqual(notes(0.08, false, 20), 0)
    }
    func testAnUnusableFileIsCaughtBeforeTheWork() async throws {
        let plain = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 300, height: 300)).pdfData { $0.beginPage() }
        let locked = try XCTUnwrap(PDFDocument(data: plain)?.dataRepresentation(options: [PDFDocumentWriteOption.userPasswordOption: "x", PDFDocumentWriteOption.ownerPasswordOption: "y"]))
        var no = await RunCheck.measure(.file(plain, ext: "pdf")).1; XCTAssertNil(no)
        no = await RunCheck.measure(.file(locked, ext: "pdf")).1; XCTAssertTrue(no?.contains("password") == true, no ?? "nil")
        no = await RunCheck.measure(.file(Data(), ext: "m4a")).1; XCTAssertNotNil(no)
        no = await RunCheck.measure(.text("  \n")).1; XCTAssertNotNil(no)
        let junk = Data((0..<4000).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        no = await RunCheck.measure(.file(junk, ext: "jpg")).1; XCTAssertNotNil(no)
        let film = FileManager.default.temporaryDirectory.appendingPathComponent("junk-\(UUID().uuidString).mov"); try junk.write(to: film)
        no = await RunCheck.measure(.video(film)).1; XCTAssertNotNil(no)
        no = await RunCheck.measure(.file(try XCTUnwrap(SampleAssets.photo().jpegData(compressionQuality: 0.8)), ext: "jpg")).1; XCTAssertNil(no)
        let real = await SampleAssets.movie(seconds: 2, withSound: true)
        no = await RunCheck.measure(.video(try XCTUnwrap(real))).1; XCTAssertNil(no)
    }
    /// The second try really is a different way in: a dim photo of words is brightened, and the words come out.
    func testAnotherWayReadsADimPhoto() async throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let dim = UIGraphicsImageRenderer(size: CGSize(width: 900, height: 400), format: f).image { c in
            UIColor(white: 0.16, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 900, height: 400))
            ("Platform seven" as NSString).draw(at: CGPoint(x: 60, y: 140), withAttributes: [.font: UIFont.systemFont(ofSize: 90), .foregroundColor: UIColor(white: 0.3, alpha: 1)])
        }
        let read = Chain(id: "r", name: "R", steps: [ChainStep(block: .readText)])
        guard case .image(let other)? = await ChainRunner.anotherWay(.image(dim), for: read) else { return XCTFail("no other way") }
        func spread(_ i: UIImage) -> Int {      // how far apart the lightest and darkest are
            guard let cg = i.cgImage, let g = GrayPixels.read(cg, w: 90, h: 40) else { return 0 }
            return Int(g.max() ?? 0) - Int(g.min() ?? 0)
        }
        XCTAssertGreaterThan(spread(other), spread(dim))
        guard case .success(.text(let t)) = await ChainRunner.run(read, input: .image(other)) else { return XCTFail("not read") }
        XCTAssertTrue(t.lowercased().contains("platform"), t)
        let words = await ChainRunner.anotherWay(.text("hello"), for: read); XCTAssertNil(words)
    }
    /// The careful reader gives nothing back, as it does after hundreds of pages: a dim photo and a receipt are read another way.
    func testAWornReaderIsReplacedByAnotherWay() async {
        defer { DocEngine.worn = [] }
        for (worn, name) in [([DocEngine.Way.careful], "older model"), ([.careful, .plain], "quick reader")] as [([DocEngine.Way], String)] {
            DocEngine.worn = Set(worn)
            let t = DocEngine.recognize(SampleAssets.receipt()).map(\.text).joined(separator: "\n").uppercased()
            XCTAssertTrue(t.contains("BLUE BOTTLE") && t.contains("13.72") && t.contains("TOTAL"), "\(name): \(t)")
        }
    }
    /// 23 Dec, full check: the careful reader gave nothing for the dim photo and the finder saw no writing in it, so no other way was tried.
    func testADimPhotoIsReadWhenTheReaderAndTheFinderBothMissIt() async throws {
        defer { DocEngine.worn = []; DocEngine.blind = false }
        DocEngine.worn = [.careful]; DocEngine.blind = true
        try await testAnotherWayReadsADimPhoto()
        DocEngine.worn = [.careful, .plain]
        let t = DocEngine.recognize(SampleAssets.receipt()).map(\.text).joined(separator: "\n").uppercased()
        XCTAssertTrue(t.contains("BLUE BOTTLE") && t.contains("13.72"), t)
    }
    /// 23 Dec, the real cause of the missing words: the page finder outlined only the bottom quarter of a plain receipt, and the rest was cut
    /// off before reading. An outline that leaves most of the writing outside on the same paper is refused; a real page on a desk isn't.
    func testAStripOfAPageIsNeverTakenForThePage() throws {
        func quad(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> PageFlatten.Quad {     // from the top left, 0 to 1
            .init(topLeft: CGPoint(x: x0, y: 1 - y0), topRight: CGPoint(x: x1, y: 1 - y0), bottomLeft: CGPoint(x: x0, y: 1 - y1), bottomRight: CGPoint(x: x1, y: 1 - y1))
        }
        for img in [SampleAssets.paper(for: .returnBy), SampleAssets.receipt()] {
            let jpg = try XCTUnwrap(UIImage(data: XCTUnwrap(img.jpegData(compressionQuality: 0.9)))?.cgImage)
            XCTAssertFalse(PageFlatten.keepsTheWriting(quad(0, 0.72, 1, 1), jpg), "the last strip"); XCTAssertFalse(PageFlatten.keepsTheWriting(quad(0, 0, 1, 0.27), jpg), "the first strip")
            XCTAssertTrue(PageFlatten.keepsTheWriting(quad(0.01, 0.01, 0.99, 0.97), jpg), "all of it")
        }
        // Light words on a dark wall, the outline round an empty part of it.
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let wall = UIGraphicsImageRenderer(size: CGSize(width: 900, height: 400), format: f).image { c in
            UIColor(white: 0.02, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 900, height: 400))
            ("Platform seven" as NSString).draw(at: CGPoint(x: 60, y: 40), withAttributes: [.font: UIFont.systemFont(ofSize: 90), .foregroundColor: UIColor(white: 0.4, alpha: 1)])
        }
        XCTAssertFalse(PageFlatten.keepsTheWriting(quad(0, 0.5, 1, 1), try XCTUnwrap(wall.cgImage)))
        // A receipt lying on a dark desk, and one on a desk with things on it: the desk is not the paper, so the page is still cut out.
        for desk in [UIColor(white: 0.25, alpha: 1), UIColor(red: 0.6, green: 0.45, blue: 0.3, alpha: 1)] {
            let photo = UIGraphicsImageRenderer(size: CGSize(width: 1400, height: 1800), format: f).image { c in
                desk.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1400, height: 1800))
                UIColor.black.setFill(); for i in 0..<12 { c.fill(CGRect(x: 20 + i * 14, y: 200, width: 8, height: 900)) }
                SampleAssets.receipt().draw(in: CGRect(x: 300, y: 200, width: 900, height: 1400))
            }
            XCTAssertTrue(PageFlatten.keepsTheWriting(quad(300 / 1400, 200 / 1800, 1200 / 1400, 1600 / 1800), try XCTUnwrap(photo.cgImage)))
        }
    }
    /// Trying harder never makes up words: a picture with no writing stays without, and doesn't take long.
    func testAPictureWithoutWritingGetsNoMadeUpWords() {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let hills = UIGraphicsImageRenderer(size: CGSize(width: 1600, height: 1200), format: f).image { c in
            UIColor(red: 0.5, green: 0.7, blue: 0.95, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1600, height: 1200))
            UIColor(red: 1, green: 0.9, blue: 0.5, alpha: 1).setFill(); c.cgContext.fillEllipse(in: CGRect(x: 1100, y: 120, width: 220, height: 220))
            for i in 0..<5 {
                UIColor(red: 0.1, green: 0.3 + 0.1 * CGFloat(i), blue: 0.2, alpha: 1).setFill()
                c.cgContext.fillEllipse(in: CGRect(x: -300 + i * 380, y: 620 + i * 60, width: 900, height: 900))
            }
        }
        let t0 = Date()
        XCTAssertEqual(DocEngine.recognize(hills).map(\.text), [])
        let took = Date().timeIntervalSince(t0)
        print("UPG| a picture without writing: \(took) s"); XCTAssertLessThan(took, 10)
    }
    func testAReportHoldsTheToolAndStepsAndNothingElse() throws {
        let u = try XCTUnwrap(NotRight.mail(tool: "Tidy receipts", steps: "Read text, Pull receipt fields", version: "1.3"))
        XCTAssertEqual(u.scheme, "mailto")
        let body = try XCTUnwrap(URLComponents(url: u, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "body" }?.value)
        XCTAssertTrue(body.contains("Tidy receipts") && body.contains("Pull receipt fields") && body.contains("Tenzy 1.3"))
        XCTAssertEqual(body.components(separatedBy: "\n").count, 6)
    }
}
