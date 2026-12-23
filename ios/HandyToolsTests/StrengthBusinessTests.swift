import XCTest
import PDFKit
@testable import HandyTools

/// Batch 5: invoices with a discount and a logo that can be found again, miles in kilometres and earlier years, and the ruler's card.
final class StrengthBusinessTests: XCTestCase {
    private func day(_ s: String) -> Date { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f.date(from: s)! }
    private var quote: Invoice.Doc {
        Invoice.Doc(kind: .quote, number: "Q-0004", date: day("2026-12-01"), due: day("2026-12-31"), from: "Rivera Home Repair", to: "Jordan Lee\n14 Maple Ave", lines: [.init(what: "Fix faucet", qty: 1, price: 120), .init(what: "Cartridge", qty: 2, price: 18.5)], taxPercent: 8, notes: "Thank you", currency: "USD", discount: 10)
    }

    func testADiscountComesOffBeforeTaxAndIsOnThePage() throws {
        let q = quote; XCTAssertEqual(q.subtotal, 157); XCTAssertEqual(q.off, 15.7); XCTAssertEqual(q.tax, 11.3, accuracy: 0.001); XCTAssertEqual(q.total, 152.6, accuracy: 0.001)
        let text = try XCTUnwrap(PDFDocument(data: Invoice.pdf(q, locale: Locale(identifier: "en_US")))?.string); XCTAssertTrue(text.contains("$15.70") && text.contains("$152.60"), text)
        var old = q; old.discount = nil; XCTAssertFalse(try XCTUnwrap(PDFDocument(data: Invoice.pdf(old))?.string).contains(L("Discount")))
        // One saved before discounts existed still opens.
        var json = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(old)) as? [String: Any]); json["discount"] = nil
        XCTAssertEqual(try JSONDecoder().decode(Invoice.Doc.self, from: JSONSerialization.data(withJSONObject: json)).total, old.total)
    }
    func testTheLogoIsDrawnAtTheTopAndMovesNothing() throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        let logo = UIGraphicsImageRenderer(size: CGSize(width: 300, height: 100), format: f).image { c in UIColor.red.setFill(); c.fill(CGRect(x: 0, y: 0, width: 300, height: 100)) }
        let page = CGSize(width: 612, height: 792), doc = try XCTUnwrap(PDFDocument(data: Invoice.pdf(quote, page: page, logo: logo))), pic = DocEngine.renderPage(try XCTUnwrap(doc.page(at: 0)), maxWidth: 612)
        let cut = try XCTUnwrap(pic.cgImage?.cropping(to: CGRect(x: 612 - 48 - 140, y: 58, width: 130, height: 30))), g = Stitcher.grayscale(UIImage(cgImage: cut), width: 20); XCTAssertTrue(g.px.allSatisfy { $0 > 30 && $0 < 140 }, "no logo where it should be: \(g.px.prefix(6))")
        XCTAssertEqual(doc.string, PDFDocument(data: Invoice.pdf(quote, page: page))?.string)
    }
    @MainActor func testAQuoteIsFoundAgainAndBecomesAnInvoice() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("inv-\(UUID().uuidString)"); defer { try? FileManager.default.removeItem(at: dir) }
        let book = InvoiceStore(folder: dir); book.add(quote); XCTAssertEqual(book.earlier.map(\.number), ["Q-0004"]); XCTAssertTrue(book.unpaid.isEmpty)
        let made = Invoice.accepted(quote, after: book.docs, now: day("2026-12-10")); XCTAssertEqual(made.number, "INV-0001"); XCTAssertEqual(made.kind, .invoice); XCTAssertEqual(made.total, quote.total); XCTAssertEqual(made.due, Calendar.current.date(byAdding: .day, value: 14, to: day("2026-12-10"))); XCTAssertNotEqual(made.id, quote.id)
        book.add(made); XCTAssertEqual(book.unpaid.count, 1); book.setPaid(made.id, true); XCTAssertEqual(book.earlier.count, 2)
        XCTAssertEqual(InvoiceStore(folder: dir).earlier.count, 2); XCTAssertEqual(Invoice.customers(book.docs), ["Jordan Lee\n14 Maple Ave"])
    }

    func testKilometresStayAsTypedWithARateOfYourOwn() throws {
        let a = Mileage.Trip(date: day("2026-05-04"), from: "Lyon", to: "Vienne", why: "Client", miles: 32 / Mileage.perMile, roundTrip: true, km: 32), b = Mileage.Trip(date: day("2025-11-04"), from: "", to: "Paris", why: "", miles: 10)
        XCTAssertEqual(a.distance(km: true), 64); XCTAssertEqual(b.distance(km: true), 16.1); XCTAssertEqual(b.distance(km: false), 10)
        let rule = Mileage.Rule(km: true, own: 0.529, currency: "EUR"), t = Mileage.totals([a, b], in: .year, of: day("2026-12-31"), rule: rule); XCTAssertEqual(t.total, 64); XCTAssertEqual(t.estimate, 33.86, accuracy: 0.001)
        XCTAssertEqual(Mileage.totals([a], in: .year, of: day("2026-12-31"), rule: .init(km: true)).estimate, 0, "kilometres at the US rate")
        let csv = Mileage.csv([a], rule: rule); XCTAssertTrue(csv.contains("Kilometres,Rate (EUR/km),Estimate (EUR)") && csv.contains("64.0,0.529,33.86"), csv)
        XCTAssertEqual(Mileage.years([a, b], now: day("2027-01-05")), [2027, 2026, 2025], "last year can't be sent in January"); XCTAssertTrue(Mileage.Rule.usual("FR")); XCTAssertFalse(Mileage.Rule.usual("US"))
    }
    @MainActor func testADriveCanBePutRight() {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("mi-\(UUID().uuidString)"); defer { try? FileManager.default.removeItem(at: dir) }
        let log = MileageStore(folder: dir); var t = Mileage.Trip(date: day("2026-05-04"), from: "Shop", to: "Lee", why: "", miles: 124); log.add(t); t.miles = 12.4; log.update(t)
        XCTAssertEqual(MileageStore(folder: dir).trips.map(\.miles), [12.4])
    }
    func testTheRulersCardFitsOnEveryPhone() {
        // 375 pt is the narrowest screen Tenzy runs on; the page and card margins take 64.
        XCTAssertLessThan(SensorMath.cardShortSide * SensorMath.pointsPerMM(nativeScale: 3) * 1.0, 375 - 48); XCTAssertGreaterThan(85.6 * SensorMath.pointsPerMM(nativeScale: 3), 430)
    }
}
