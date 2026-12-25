import XCTest
import PDFKit
import PencilKit
@testable import HandyTools

/// Batch 4: a scan that survives being left, photos cut to their page, and mornings written ahead.
final class StrengthPaperTests: XCTestCase {
    /// A white page with print, lying turned on a dark desk.
    private func desk(_ turn: CGFloat = 0.06) -> UIImage {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: 1500, height: 2000), format: f).image { c in
            UIColor(red: 0.22, green: 0.15, blue: 0.1, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 1500, height: 2000))
            let g = c.cgContext; g.translateBy(x: 750, y: 1000); g.rotate(by: turn); g.translateBy(x: -750, y: -1000)
            let sheet = CGRect(x: 230, y: 280, width: 1040, height: 1440); UIColor.white.setFill(); c.fill(sheet)
            for i in 0..<16 { ("Line \(i + 1) of the agreement for the flat" as NSString).draw(at: CGPoint(x: 300, y: 350 + CGFloat(i) * 82), withAttributes: [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black]) }
        }
    }
    private func dark(_ img: UIImage) -> Double {
        let g = Stitcher.grayscale(img, width: 100); return Double(g.px.filter { $0 < 90 }.count) / Double(max(1, g.px.count))
    }

    func testAPhotoOfAPageIsCutToThePageAndKeepsTheWholePhoto() throws {
        let photo = desk(), p = PageFlatten.page(photo); XCTAssertNotNil(p.edges, "the page on the desk wasn't found"); XCTAssertEqual(p.photo?.size, photo.size)
        XCTAssertGreaterThan(dark(photo), 0.4); XCTAssertLessThan(dark(p.source), 0.12, "the desk is still in the scan")
        XCTAssertEqual(p.source.size.height / p.source.size.width, 1440 / 1040, accuracy: 0.12)
        let words = DocEngine.recognize(p.source).map(\.text).joined(separator: " "); XCTAssertTrue(words.contains("Line 1 ") && words.contains("Line 16"), words)
        XCTAssertNil(PageFlatten.page(SampleAssets.document()).edges, "a clean page was cut")
    }
    func testCornersSetByHandAreTheOnesUsed() throws {
        let cg = try XCTUnwrap(desk(0).cgImage), q = PageFlatten.Quad(topLeft: CGPoint(x: 230 / 1500.0, y: 1 - 280 / 2000.0), topRight: CGPoint(x: 1270 / 1500.0, y: 1 - 280 / 2000.0), bottomLeft: CGPoint(x: 230 / 1500.0, y: 1 - 1000 / 2000.0), bottomRight: CGPoint(x: 1270 / 1500.0, y: 0.5))
        XCTAssertTrue(q.fits); let cut = try XCTUnwrap(PageFlatten.cut(cg, to: q)); XCTAssertEqual(cut.size.width, 1040, accuracy: 4); XCTAssertEqual(cut.size.height, 720, accuracy: 4); XCTAssertLessThan(dark(cut), 0.12)
        var crossed = q; crossed.topLeft = q.topRight; crossed.topRight = q.topLeft; XCTAssertFalse(crossed.fits); XCTAssertTrue(PageFlatten.Quad.whole.fits)
    }

    func testAScanLeftHalfwayComesBackAsItWas() throws {
        let was = ScanDraft.folder; ScanDraft.folder = FileManager.default.temporaryDirectory.appendingPathComponent("draft-\(UUID().uuidString)"); defer { ScanDraft.clear(); ScanDraft.folder = was }
        XCTAssertNil(ScanDraft.waiting()); var a = PageFlatten.page(desk()), b = DocEngine.Page(source: SampleAssets.receipt()); a.rotation = 1; a.filter = .bw; b.filter = .gray
        var name = DocEngine.Stamp(kind: .text("Ana López")); name.center = CGPoint(x: 0.3, y: 0.8); name.width = 0.25; b.stamps = [name, DocEngine.Stamp(kind: .signature(SampleAssets.photo(CGSize(width: 200, height: 80))))]
        b.ink = PKDrawing(strokes: [PKStroke(ink: PKInk(.pen, color: .black), path: PKStrokePath(controlPoints: (0..<5).map { PKStrokePoint(location: CGPoint(x: CGFloat($0) * 10, y: 20), timeOffset: 0, size: CGSize(width: 3, height: 3), opacity: 1, force: 1, azimuth: 0, altitude: 0) }, creationDate: Date()))]); b.inkCanvas = CGSize(width: 300, height: 400)
        ScanDraft.save([a, b]); XCTAssertEqual(ScanDraft.waiting()?.pages, 2)
        let back = ScanDraft.load(); XCTAssertEqual(back.count, 2); XCTAssertEqual(back[0].rotation, 1); XCTAssertEqual(back[0].filter, .bw); XCTAssertEqual(back[0].edges, a.edges); XCTAssertEqual(back[0].photo?.size, a.photo?.size)
        XCTAssertEqual(back[1].stamps.count, 2); XCTAssertEqual(back[1].stamps.first?.kind, .text("Ana López")); XCTAssertEqual(back[1].stamps.first?.center, name.center); XCTAssertEqual(back[1].ink.strokes.count, 1); XCTAssertEqual(back[1].inkCanvas, b.inkCanvas)
        XCTAssertEqual(PDFDocument(data: try XCTUnwrap(DocEngine.pdf(back, options: .init())))?.pageCount, 2, "a scan brought back can't be exported")
        ScanDraft.save([b]); XCTAssertEqual(ScanDraft.waiting()?.pages, 1); XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: ScanDraft.folder.path).filter { $0.contains(a.id.uuidString) }, [], "pages taken out stay on the phone")
        ScanDraft.save([b], now: Date().addingTimeInterval(-31 * 86_400)); XCTAssertNil(ScanDraft.waiting())
    }

    func testFiveMorningsAreWrittenAheadAndTheLastAsksForAVisit() {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "America/Chicago")!
        let now = cal.date(from: DateComponents(year: 2026, month: 3, day: 6, hour: 9))!, days = DailyBrief.mornings(after: now, hour: 7, minute: 30, cal: cal)
        // The clocks change on 8 March 2026: still 7:30 on every one.
        XCTAssertEqual(days.map { cal.component(.day, from: $0) }, [7, 8, 9, 10, 11]); XCTAssertEqual(Set(days.map { cal.component(.hour, from: $0) * 60 + cal.component(.minute, from: $0) }), [450])
        XCTAssertEqual(DailyBrief.ids.count, 5); XCTAssertEqual(Set(DailyBrief.ids).count, 5); XCTAssertTrue(DailyBrief.ids.allSatisfy { AutomationGroups.group(id: $0).key == "brief" })
        var f = DailyBrief.Facts(); f.due = [("Electricity", days[2], "$84.20")]; f.screenshots = 400; f.screenshotLimit = 100
        let first = DailyBrief.morning(0, facts: f, for: days[0], cal: cal), third = DailyBrief.morning(2, facts: f, for: days[2], cal: cal), last = DailyBrief.morning(4, facts: DailyBrief.Facts(), for: days[4], cal: cal)
        XCTAssertTrue(first.body.contains("400")); XCTAssertFalse(third.body.contains("400"), "today's screenshot count said days later"); XCTAssertTrue(third.body.contains(L("due today")), third.body)
        XCTAssertTrue(last.body.hasSuffix(L("Open Tenzy to keep these coming."))); XCTAssertFalse(third.body.contains(L("Open Tenzy to keep these coming.")))
    }

    // MARK: Fit Under a Limit

    /// Three pages of print with a big photo on each; the second is stored turned, as most scanners do.
    private func heavy(photo: Bool = true, turned: Bool = true) throws -> Data {
        let noisy = SampleAssets.photo(CGSize(width: 1400, height: 1000)).pngData().flatMap(UIImage.init(data:))
        let d = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)).pdfData { c in
            for p in 1...3 {
                c.beginPage(); ("Lease page \(p) signed in Leeds" as NSString).draw(at: CGPoint(x: 60, y: 60), withAttributes: [.font: UIFont.systemFont(ofSize: 24)])
                if photo { noisy?.draw(in: CGRect(x: 60, y: 200, width: 490, height: 350)) }
                ("Last words \(p)" as NSString).draw(at: CGPoint(x: 60, y: 730), withAttributes: [.font: UIFont.systemFont(ofSize: 18)])
            }
        }
        let doc = try XCTUnwrap(PDFDocument(data: d)); if turned { doc.page(at: 1)?.rotation = 90 }
        return try XCTUnwrap(doc.dataRepresentation())
    }
    func testAPDFMadeSmallerKeepsItsWordsAndItsTurnedPages() throws {
        let data = try heavy(), target = min(400_000, data.count * 2 / 3), out = try XCTUnwrap(SizeTarget.pdfSync(data, targetBytes: target)); XCTAssertLessThanOrEqual(out.count, target)
        let doc = try XCTUnwrap(PDFDocument(data: out)); XCTAssertEqual(doc.pageCount, 3)
        for i in 0..<3 {
            let page = try XCTUnwrap(doc.page(at: i)); XCTAssertTrue(page.string?.contains("Lease page \(i + 1)") == true, "page \(i + 1)'s words are gone: \(page.string ?? "nil")")
            let shown = PDFOverlay.displaySize(page); XCTAssertEqual(shown.width > shown.height, i == 1, "page \(i + 1) changed shape")
            // Turned upright again, every word printed on the page can still be read: nothing was cut off.
            let pic = DocEngine.renderPage(page, maxWidth: 1400), upright = i == 1 ? pic.rotated(quarterTurns: 3) : pic
            let seen = DocEngine.recognize(upright).map(\.text).joined(separator: " "); XCTAssertTrue(seen.contains("Last words \(i + 1)") && seen.contains("Lease page"), "page \(i + 1): \(seen)")
        }
    }
    func testADrawnPageKeepsItsWordsWhereTheyAre() throws {
        // So tight that the pages must be drawn.
        let data = try heavy(), out = try XCTUnwrap(SizeTarget.pdfSync(data, targetBytes: 150_000)); XCTAssertLessThanOrEqual(out.count, 150_000)
        let page = try XCTUnwrap(PDFDocument(data: out)?.page(at: 0)); print("FIT| \(data.count) → \(out.count), words: \(page.string ?? "none")")
        if let hit = page.document?.findString("Last words 1", withOptions: []).first { let b = hit.bounds(for: page), h = page.bounds(for: .mediaBox).height; XCTAssertLessThan(b.midY / h, 0.15, "the words aren't where they're printed") }
        XCTAssertNil(SizeTarget.pdfSync(Data("no".utf8), targetBytes: 1))
    }

    // MARK: Split the Bill, Audio Lab

    func testTheWholeSplitGoesInOneMessageAndAddsUp() {
        let items = [12.0, 8.5, 20.0], who: [Set<Int>] = [[0], [1, 2], [2]], shares = BillSplit.shares(items: items, who: who, people: 3, tax: 3.24, tip: 7)
        let text = BillSplit.group(people: ["Ana", "Ben", "Cleo"], shares: shares, place: "Lou's"); XCTAssertEqual(text.components(separatedBy: "\n").count, 5); XCTAssertTrue(text.contains("Lou's")); XCTAssertTrue(text.hasSuffix(SubFinder.money(50.74)), text)
        let left = BillSplit.without(1, who); XCTAssertEqual(left, [[0], [1], [1]], "Cleo's things moved to someone else")
        XCTAssertEqual(BillSplit.shares(items: items, who: left, people: 2, tax: 3.24, tip: 7).reduce(0, +), 50.74, accuracy: 0.001)
    }
    func testEveryTuningIsTheRealOne() {
        func names(_ t: String) -> [String] { TuneGuide.tunings.first { $0.0 == t }!.1.map { let n = Pitch.note(for: Pitch.frequency(midi: $0, a4: 440), a4: 440); return "\(n.name)\(n.octave)" } }
        XCTAssertEqual(names("Guitar"), ["E2", "A2", "D3", "G3", "B3", "E4"]); XCTAssertEqual(names("Drop D").first, "D2"); XCTAssertEqual(names("Open G"), ["D2", "G2", "D3", "G3", "B3", "D4"]); XCTAssertEqual(names("DADGAD"), ["D2", "A2", "D3", "G3", "A3", "D4"])
        XCTAssertEqual(names("Cello"), ["C2", "G2", "D3", "A3"]); XCTAssertEqual(names("Banjo"), ["G4", "D3", "G3", "B3", "D4"]); XCTAssertEqual(names("Mandolin"), ["G3", "D4", "A4", "E5"]); XCTAssertEqual(names("Half step down").count, 6)
    }
}
