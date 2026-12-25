import XCTest
@testable import HandyTools

/// Where a photo is cut to the page in it. The words that were on the paper must still be there after the cut, however hard the photo is and
/// whatever the page finder says.
final class PageCutTests: XCTestCase {
    private func quad(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> PageFlatten.Quad {     // from the top left, 0 to 1
        .init(topLeft: CGPoint(x: x0, y: 1 - y0), topRight: CGPoint(x: x1, y: 1 - y0), bottomLeft: CGPoint(x: x0, y: 1 - y1), bottomRight: CGPoint(x: x1, y: 1 - y1))
    }
    override func tearDown() { PageFlatten.wrongOutline = nil }

    /// 23 Dec, the real cause of the missing words: the page finder outlined only the bottom quarter of a plain receipt, and the rest was cut
    /// off before reading. An outline that leaves most of the writing outside on the same paper is refused; a real page on a desk isn't.
    func testAStripOfAPageIsNeverTakenForThePage() throws {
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

    // MARK: photos the page finder is likely to get wrong

    private let lines = ["MAPLE GARDEN STORE", "12/18/2026  14:20", "Clay pot        14.00", "Potting soil     8.50", "Tulip bulbs      6.25", "Subtotal        28.75", "Tax              2.37", "TOTAL           31.12", "Thank you"]
    private func f() -> UIGraphicsImageRendererFormat { let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true; return f }
    private func write(_ l: [String], x: CGFloat, y: CGFloat, gap: CGFloat, size: CGFloat = 36) {
        for (i, s) in l.enumerated() { (s as NSString).draw(at: CGPoint(x: x, y: y + CGFloat(i) * gap), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: size, weight: .semibold), .foregroundColor: UIColor(white: 0.12, alpha: 1)]) }
    }
    /// A photo by name, as a camera would save it.
    private func hard() throws -> [(name: String, photo: UIImage, words: [String])] {
        let two = ["PINE TOOLS LTD", "12/11/2026  10:05", "Hammer   21.00", "Nails     4.50", "TOTAL    25.50"], one = ["OAK BAKERY", "12/12/2026  08:15", "Rye loaf  5.20", "Scone     3.10", "TOTAL     8.30"]
        var out: [(String, UIImage, [String])] = []
        out.append(("long with a dark fold", UIGraphicsImageRenderer(size: CGSize(width: 800, height: 2400), format: f()).image { c in
            UIColor(white: 0.97, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 800, height: 2400))
            write(lines, x: 60, y: 120, gap: 240)
            UIColor(white: 0.35, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 1440, width: 800, height: 60))
        }, ["MAPLE GARDEN", "31.12", "14.00"]))
        out.append(("on a white table", UIGraphicsImageRenderer(size: CGSize(width: 1500, height: 2000), format: f()).image { c in
            UIColor(white: 0.94, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1500, height: 2000))
            c.cgContext.setShadow(offset: CGSize(width: 0, height: 6), blur: 14, color: UIColor(white: 0, alpha: 0.18).cgColor)
            UIColor(white: 0.99, alpha: 1).setFill(); c.fill(CGRect(x: 330, y: 260, width: 840, height: 1450)); c.cgContext.setShadow(offset: .zero, blur: 0, color: nil)
            write(lines, x: 390, y: 350, gap: 145)
        }, ["MAPLE GARDEN", "31.12", "14.00"]))
        out.append(("two receipts in one photo", UIGraphicsImageRenderer(size: CGSize(width: 2000, height: 1500), format: f()).image { c in
            UIColor(red: 0.42, green: 0.3, blue: 0.2, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 2000, height: 1500))
            UIColor(white: 0.97, alpha: 1).setFill(); c.fill(CGRect(x: 90, y: 160, width: 820, height: 1150)); c.fill(CGRect(x: 1080, y: 200, width: 820, height: 1100))
            write(two, x: 150, y: 260, gap: 190, size: 40); write(one, x: 1140, y: 300, gap: 180, size: 40)
        }, ["PINE TOOLS", "25.50", "OAK BAKERY", "8.30"]))
        out.append(("crumpled", UIGraphicsImageRenderer(size: CGSize(width: 1500, height: 2000), format: f()).image { c in
            UIColor(white: 0.28, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1500, height: 2000))
            let edge = [CGPoint(x: 290, y: 240), CGPoint(x: 720, y: 215), CGPoint(x: 1190, y: 262), CGPoint(x: 1165, y: 900), CGPoint(x: 1205, y: 1720), CGPoint(x: 700, y: 1755), CGPoint(x: 310, y: 1705), CGPoint(x: 335, y: 1000)]
            let page = UIBezierPath(); page.move(to: edge[0]); edge.dropFirst().forEach(page.addLine); page.close()
            UIColor(white: 0.93, alpha: 1).setFill(); page.fill(); c.cgContext.saveGState(); page.addClip()
            for i in 0..<14 {      // folds: soft slanted patches, some lighter, some darker
                let y = CGFloat(220 + i * 110), t = UIBezierPath(); t.move(to: CGPoint(x: 280, y: y)); t.addLine(to: CGPoint(x: 1220, y: y + CGFloat(i % 3) * 70 - 60)); t.addLine(to: CGPoint(x: 1220, y: y + 90)); t.close()
                UIColor(white: i % 2 == 0 ? 0.99 : 0.82, alpha: 0.7).setFill(); t.fill()
            }
            write(lines, x: 375, y: 330, gap: 145); c.cgContext.restoreGState()
        }, ["MAPLE GARDEN", "31.12", "14.00"]))
        return try out.map { n, i, w in (n, try XCTUnwrap(UIImage(data: XCTUnwrap(i.jpegData(compressionQuality: 0.85)))), w) }
    }
    private func missing(_ words: [String], in img: UIImage) -> [String] { let t = ChainText.documentText(img).uppercased(); return words.filter { !t.contains($0) } }

    func testHardPhotosKeepTheirWordsWithTheRealPageFinder() throws {
        for h in try hard() {
            let q = PageFlatten.corners(try XCTUnwrap(h.photo.normalizedUp().cgImage))
            print("DIAG| page cut, \(h.name): \(q.map { "\($0)" } ?? "kept whole")")
            XCTAssertEqual(missing(h.words, in: h.photo), [], "\(h.name): words lost")
        }
    }
    /// The finder made to outline each strip in turn.
    func testHardPhotosKeepTheirWordsWhenTheFinderIsWrong() throws {
        for h in try hard() { for strip in [(0.0, 0.0, 1.0, 0.3), (0.0, 0.7, 1.0, 1.0), (0.0, 0.0, 0.5, 1.0)] {
            if h.name != "two receipts in one photo", strip.2 == 0.5 { continue }
            PageFlatten.wrongOutline = quad(strip.0, strip.1, strip.2, strip.3)
            XCTAssertEqual(missing(h.words, in: h.photo), [], "\(h.name), outline \(strip)")
        } }
    }
    /// Scan: a refused outline keeps the whole photo, and the corners can still be moved from there.
    func testScanKeepsTheWholePhotoWhenTheOutlineIsWrong() throws {
        for h in try hard() {
            PageFlatten.wrongOutline = quad(0, 0.7, 1, 1)
            let p = PageFlatten.page(h.photo)
            XCTAssertEqual(p.source.size, h.photo.size, h.name); XCTAssertNil(p.edges, "\(h.name): Edges opens on the whole photo")
            let cg = try XCTUnwrap(p.source.cgImage), mine = try XCTUnwrap(PageFlatten.cut(cg, to: quad(0.1, 0.1, 0.9, 0.9)), "\(h.name): moving the corners by hand")
            XCTAssertEqual(mine.size.width, h.photo.size.width * 0.8, accuracy: 4)
        }
    }
    /// A marked copy is for a bank or a landlord: every line of it can still be read, in small print and on dark paper too, and the mark is
    /// plainly there.
    func testEveryLineOfAMarkedCopyCanStillBeRead() throws {
        for (name, paper, ink) in [("light", UIColor(white: 0.96, alpha: 1), UIColor(white: 0.1, alpha: 1)), ("blue card", UIColor(red: 0.75, green: 0.85, blue: 0.95, alpha: 1), UIColor(red: 0.1, green: 0.12, blue: 0.3, alpha: 1)), ("dark", UIColor(red: 0.08, green: 0.12, blue: 0.25, alpha: 1), .white)] {
            let words = ["NAME SAMPLE PERSON", "NUMBER D123 4567 8901", "BORN 04 MAR 1990", "EXPIRES 11 JUN 2031", "ADDRESS 41 PIER ROAD", "CLASS D"]
            let card = UIGraphicsImageRenderer(size: CGSize(width: 1400, height: 880), format: f()).image { c in
                paper.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1400, height: 880))
                for (i, w) in words.enumerated() { (w as NSString).draw(at: CGPoint(x: 90, y: 90 + i * 125), withAttributes: [.font: UIFont.systemFont(ofSize: i % 2 == 0 ? 46 : 30, weight: .medium), .foregroundColor: ink]) }
            }
            let made = ChainImage.watermark(card, text: "For verification only 23 Dec 2026")
            if let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] { try? made.jpegData(compressionQuality: 0.85)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent("marked-\(name.replacingOccurrences(of: " ", with: "-")).jpg")) }
            let t = DocEngine.recognize(made).map(\.text).joined(separator: " ").uppercased().filter { $0 != " " }      // the reader drops a space now and then, marked or not
            for w in ["SAMPLE PERSON", "D123 4567 8901", "04 MAR 1990", "11 JUN 2031", "41 PIER ROAD"] { XCTAssertTrue(t.contains(w.filter { $0 != " " }), "\(name): \(w) can't be read: \(t)") }
            let a = try XCTUnwrap(GrayPixels.read(XCTUnwrap(card.cgImage), w: 200, h: 126)), b = try XCTUnwrap(GrayPixels.read(XCTUnwrap(made.cgImage), w: 200, h: 126))
            let changed = Double(zip(a, b).filter { abs(Int($0) - Int($1)) > 18 }.count) / Double(a.count); print("DIAG| mark on \(name): \(changed)")
            XCTAssertGreaterThan(changed, 0.04, "\(name): the mark can hardly be seen")
        }
    }
    /// The ID copy: the whole card is on it, with its mark, never a strip of it.
    func testTheIDCopyKeepsTheWholeCardWhenTheOutlineIsWrong() async throws {
        // A page on a dark desk, so the cut is really looked for; the wrong outline is well inside the paper and leaves three lines out.
        let photo = try XCTUnwrap(try hard().first { $0.name == "crumpled" })
        PageFlatten.wrongOutline = quad(0.2, 0.125, 0.79, 0.55)
        let step = ChainStep(block: .watermark, settings: ["text": "For verification only", "flatten": "yes"])
        guard case .success(.image(let made)) = await ChainRunner.apply(step, to: .image(photo.photo)) else { return XCTFail("no copy") }
        if let dir = ProcessInfo.processInfo.environment["LOOKS_DIR"] { try? made.jpegData(compressionQuality: 0.85)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent("marked-receipt.jpg")) }
        // Whether it's then kept whole or cut out by its light sheet on the dark desk, every line of the page is in what gets marked, and
        // can still be read on the finished copy.
        let base = PageFlatten.cropToPage(photo.photo) ?? photo.photo
        XCTAssertEqual(missing(["MAPLE GARDEN", "14.00", "31.12", "THANK YOU"], in: base), [], "a part of the page was taken for all of it")
        XCTAssertEqual(missing(["MAPLE GARDEN", "14.00", "8.50", "6.25", "28.75", "2.37", "31.12", "THANK YOU"], in: made), [], "the mark hides something on the finished copy")
        XCTAssertEqual(made.size.height / made.size.width, base.size.height / base.size.width, accuracy: 0.01, "the copy isn't of the same picture")
        // A right outline is still used: the page is cut out of the desk.
        PageFlatten.wrongOutline = quad(300 / 1500, 245 / 2000, 1190 / 1500, 1720 / 2000)
        guard case .success(.image(let cut)) = await ChainRunner.apply(step, to: .image(photo.photo)) else { return XCTFail("no copy") }
        XCTAssertEqual(cut.size.height / cut.size.width, 1475 / 890, accuracy: 0.03)
    }
}
