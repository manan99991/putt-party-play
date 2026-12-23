import XCTest
import PDFKit
import Contacts
@testable import HandyTools

/// Tables that paste right, contact codes Contacts reads right, a page of codes to print, the insurance list, and nothing deleted for good.
final class StrengthListsTests: XCTestCase {
    // MARK: Data Grabber

    func testACopiedTableKeepsItsCells() {
        let text = "Item\tPrice\tWho\nSofa\t1,200\tSmith, John\nLamp\t45\tLee"
        let rows = DataGrab.tableTSV(text).components(separatedBy: "\n").map { $0.components(separatedBy: "\t") }
        XCTAssertEqual(rows, DataGrab.tableRows(text).rows); XCTAssertEqual(Set(rows.map(\.count)), [3], "\(rows)")
        XCTAssertTrue(rows.contains { $0.contains("1,200") && $0.contains("Smith, John") }, "\(rows)")
    }
    func testAContactWithCommasIsOneContact() throws {
        var c = DataGrab.Card(); c.name = "Ana María López"; c.company = "Smith, Jones; Partners"; c.title = "Buyer, EU"; c.phones = ["312 555 0142"]; c.emails = ["ana@example.com"]; c.address = "48 Harbour St, Leeds"
        let made = try XCTUnwrap(CNContactVCardSerialization.contacts(with: Data(DataGrab.vcard(c).utf8)).first)
        XCTAssertEqual(made.familyName, "López"); XCTAssertEqual(made.givenName, "Ana María"); XCTAssertEqual(made.organizationName, "Smith, Jones; Partners"); XCTAssertEqual(made.jobTitle, "Buyer, EU")
        XCTAssertEqual(made.postalAddresses.first?.value.street, "48 Harbour St, Leeds")
    }

    // MARK: QR & Wi-Fi

    func testAContactCodeIsFiledUnderTheRightName() throws {
        let made = try XCTUnwrap(CNContactVCardSerialization.contacts(with: Data(QRPayload.vcard(name: "John Paul Reed", phone: "312 555 0142", email: "jp@example.com", org: "Reed, Sons & Co").utf8)).first)
        XCTAssertEqual(made.familyName, "Reed"); XCTAssertEqual(made.givenName, "John Paul"); XCTAssertEqual(made.organizationName, "Reed, Sons & Co")
        let one = try XCTUnwrap(CNContactVCardSerialization.contacts(with: Data(QRPayload.vcard(name: "Cher", phone: "1", email: "", org: "").utf8)).first); XCTAssertEqual(one.givenName, "Cher"); XCTAssertEqual(one.familyName, "")
        guard case .contact(_, let said) = QRPayload.parse(QRPayload.vcard(name: "Reed, John", phone: "1", email: "", org: "")) else { return XCTFail() }; XCTAssertTrue(said.contains("Reed, John"), said)
    }
    func testEveryCodeOnThePrintedPagesScans() throws {
        let lines = (1...14).map { "https://example.com/table/\($0)" }, doc = try XCTUnwrap(PDFDocument(data: XCTUnwrap(QRGen.sheet(lines)))); XCTAssertEqual(doc.pageCount, 2)
        let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]); var read: Set<String> = []
        for p in 0..<2 {
            let page = DocEngine.renderPage(try XCTUnwrap(doc.page(at: p)), maxWidth: 1836), cg = try XCTUnwrap(page.cgImage), w = cg.width / 3, h = cg.height * 180 / 792
            for r in 0..<4 { for c in 0..<3 {
                guard let one = cg.cropping(to: CGRect(x: 36 * 3 + c * 540, y: 36 * 3 + r * 540 - 60, width: min(w, 540), height: h)) else { continue }
                for f in detector?.features(in: CIImage(cgImage: one)) ?? [] { if let s = (f as? CIQRCodeFeature)?.messageString { read.insert(s) } }
            } }
            XCTAssertTrue(doc.page(at: p)?.string?.contains("example.com/table/") == true, "nobody knows which code is which")
        }
        XCTAssertEqual(read, Set(lines))
    }

    // MARK: Home Inventory

    func testTheInsuranceListIsWholeAsAPDFAndAsASpreadsheet() throws {
        let long = "Antique walnut writing desk with brass handles and a green leather top, bought at the Harbour auction"
        let items = [HomeInventory.Item(room: "Office", name: long, value: 1250, photo: "none.jpg", serial: "SN-4471"), HomeInventory.Item(room: "Kitchen", name: "Kettle", value: 39.5, photo: "none.jpg"), HomeInventory.Item(room: "Office", name: "Lamp, \"blue\"", value: nil, photo: "none.jpg")]
        let text = try XCTUnwrap(PDFDocument(data: HomeInventory.pdf(items))?.string).split(whereSeparator: \.isWhitespace).joined(separator: " ")
        XCTAssertTrue(text.contains(long), "the long name was cut: \(text)"); XCTAssertTrue(text.contains("SN-4471") && text.contains("Kettle"))
        let rows = HomeInventory.rows(items); XCTAssertEqual(rows.count, 4); XCTAssertEqual(Set(rows.map(\.count)), [5]); XCTAssertEqual(rows[1][1], "Kettle"); XCTAssertEqual(rows[1][2], "39.50")
        XCTAssertGreaterThan(XLSXFile(rows: rows, sheetName: "Inventory").data.count, 500)
    }

    // MARK: nothing is deleted for good

    @MainActor func testDeletedThingsComeBackWithTheirPicture() throws {
        let root = AppBin.root; AppBin.root = FileManager.default.temporaryDirectory.appendingPathComponent("bin-\(UUID().uuidString)", isDirectory: true)
        let had = HomeInventory.load(), watched = PageWatcher.load(), own = OwnReminders.load()
        defer { try? FileManager.default.removeItem(at: AppBin.root); AppBin.root = root; HomeInventory.save(had); PageWatcher.save(watched); OwnReminders.save(own) }
        let name = try XCTUnwrap(HomeInventory.store(SampleAssets.photo())), file = HomeInventory.folder.appendingPathComponent(name)
        let item = HomeInventory.Item(room: "Office", name: "Desk", value: 1250, photo: name); HomeInventory.save(had)
        let kept = try XCTUnwrap(AppBin.keep(.belonging, title: item.name, item: item, files: [file])); XCTAssertFalse(FileManager.default.fileExists(atPath: file.path))
        XCTAssertTrue(AppBin.restore(kept)); XCTAssertEqual(HomeInventory.load().last, item); XCTAssertNotNil(HomeInventory.image(name)); try? FileManager.default.removeItem(at: file)
        PageWatcher.save([]); OwnReminders.save([])
        let page = PageWatch(name: "Lamp", url: URL(string: "https://example.com/lamp")!), bell = OwnReminder(text: "Water the plants")
        XCTAssertTrue(AppBin.restore(try XCTUnwrap(AppBin.keep(.watch, title: "Lamp", item: page)))); XCTAssertEqual(PageWatcher.load(), [page])
        XCTAssertTrue(AppBin.restore(try XCTUnwrap(AppBin.keep(.reminder, title: "Water", item: bell)))); XCTAssertEqual(OwnReminders.load().map(\.text), ["Water the plants"])
    }
}
