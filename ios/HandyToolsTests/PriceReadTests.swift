import XCTest
import UIKit
@testable import HandyTools

/// Price List's photo reader and Business Miles' distances, checked on what they produce.
@MainActor final class PriceReadTests: XCTestCase {

    // MARK: The words of one line

    func testPricesAreReadTheWayTheyArePrinted() {
        func p(_ s: String, bare: Bool = false) -> Double? { PriceRead.price(in: s, bareAllowed: bare)?.value }
        XCTAssertEqual(p("Faucet repair $120"), 120)
        XCTAssertEqual(p("Boiler $1,250.00"), 1250)
        XCTAssertEqual(p("Kessel 1.250,00 €"), 1250)
        XCTAssertEqual(p("Chaudière 1 250,00 €"), 1250)
        XCTAssertEqual(p("Café 2,50"), 2.5)
        XCTAssertEqual(p("Coffee ........ 4"), 4)
        XCTAssertEqual(p("$85/hr"), 85)
        XCTAssertEqual(PriceRead.price(in: "$85/hr", bareAllowed: false)?.unit, "per hour")
        XCTAssertEqual(PriceRead.price(in: "4.00 each", bareAllowed: false)?.unit, "each")
        XCTAssertEqual(p("12", bare: true), 12)
        XCTAssertNil(p("Room 12"), "a bare number isn't a price on a page that prints prices with cents")
        for no in ["(630) 555-0100", "555 0100", "Open 9:30", "Since 1998", "Paper A4", "2025-12"] {
            XCTAssertNil(p(no, bare: true), "\(no) was taken for a price")
        }
    }

    // MARK: A whole photo

    private let want: [(String, Double, String)] = [
        ("Faucet repair", 120, ""), ("Water heater install", 1250, ""), ("Labour", 85, "per hour"), ("Drain cleaning", 149.5, ""), ("Call-out", 65, ""),
    ]

    /// A printed list: a heading, a phone number, names on the left and prices in a column on the right.
    private func list(tilt: CGFloat = 0) -> UIImage {
        let size = CGSize(width: 1500, height: 1500)
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        return UIGraphicsImageRenderer(size: size, format: f).image { c in
            UIColor(white: 0.97, alpha: 1).setFill(); c.fill(CGRect(origin: .zero, size: size))
            c.cgContext.translateBy(x: 750, y: 750); c.cgContext.rotate(by: tilt * .pi / 180); c.cgContext.translateBy(x: -750, y: -750)
            func t(_ s: String, _ x: CGFloat, _ y: CGFloat, _ pt: CGFloat) {
                (s as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: [.font: UIFont.systemFont(ofSize: pt), .foregroundColor: UIColor.black])
            }
            t("Rivera Home Repair", 140, 120, 72); t("Call (630) 555-0100", 140, 230, 44)
            for (i, r) in [("Faucet repair", "$120.00"), ("Water heater install", "$1,250.00"), ("Labour", "$85.00/hr"), ("Drain cleaning", "$149.50"), ("Call-out", "$65.00")].enumerated() {
                t(r.0, 140, 420 + CGFloat(i) * 170, 58); t(r.1, 1040, 420 + CGFloat(i) * 170, 58)
            }
        }
    }

    private func check(_ page: PriceRead.Page, _ what: String) {
        XCTAssertEqual(page.items.count, want.count, "\(what): \(page.items.map { "\($0.name) \($0.price)" })")
        for (got, w) in zip(page.items, want) {
            XCTAssertEqual(got.name.lowercased(), w.0.lowercased(), what)
            XCTAssertEqual(got.price, w.1, accuracy: 0.001, "\(what): \(got.name)")
            XCTAssertEqual(got.unit, w.2, "\(what): \(got.name)")
        }
        XCTAssertEqual(page.symbol, "$")
    }

    func testAPhotoBecomesTheList() { check(PriceRead.read(list()), "straight") }

    func testASidewaysCrookedPhotoStillReads() throws {
        check(PriceRead.read(list(tilt: 1.5)), "held a little crooked")
        // As an iPhone stores it: turned on its side, with a flag saying so.
        let cg = try XCTUnwrap(list().cgImage), w = cg.width, h = cg.height
        let ctx = try XCTUnwrap(CGContext(data: nil, width: h, height: w, bitsPerComponent: 8, bytesPerRow: 0,
                                          space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        ctx.translateBy(x: CGFloat(h), y: 0); ctx.rotate(by: .pi / 2)          // the picture turned 90° left
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        let turned = UIImage(cgImage: try XCTUnwrap(ctx.makeImage()), scale: 1, orientation: .right)
        check(PriceRead.read(turned), "stored sideways")
    }

    func testAMenuWithoutCurrencySignsAndTwoSizes() {
        func line(_ s: String, _ x: CGFloat, _ y: CGFloat) -> DocEngine.OCRLine { .init(text: s, box: CGRect(x: x, y: y, width: 0.1, height: 0.03)) }
        let whole = PriceRead.read([line("Soup", 0.1, 0.1), line("6", 0.8, 0.101), line("Pasta", 0.1, 0.2), line("14", 0.8, 0.198)])
        XCTAssertEqual(whole.items.map(\.name), ["Soup", "Pasta"]); XCTAssertEqual(whole.items.map(\.price), [6, 14])
        let sizes = PriceRead.read([line("Latte", 0.1, 0.1), line("3.50", 0.6, 0.1), line("4.50", 0.8, 0.1), line("Total", 0.1, 0.3), line("8.00", 0.8, 0.3)])
        XCTAssertEqual(sizes.items.map(\.name), ["Latte", "Latte (2)"], "both sizes kept, the total left out")
        XCTAssertEqual(sizes.items.map(\.price), [3.5, 4.5])
    }

    // MARK: Into the list

    func testReadingTheSamePhotoTwiceMakesNoCopies() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("price-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = PriceListStore(folder: dir)
        store.take(.init(name: "Faucet repair", price: 120)); store.take(.init(name: "Labour", price: 85, unit: "per hour"))
        store.take(.init(name: "faucet  repair", price: 135))
        XCTAssertEqual(store.items.count, 2); XCTAssertEqual(store.items[0].price, 135, "the new price takes over")
        XCTAssertEqual(PriceRead.match(.init(name: "Labour", price: 85, unit: "per hour"), in: store.items).0, .same)
        XCTAssertEqual(PriceRead.match(.init(name: "Labour", price: 90, unit: "per hour"), in: store.items).0, .changed(from: 85))
        XCTAssertEqual(PriceListStore(folder: dir).items.count, 2, "kept after closing")
    }

    // MARK: Business Miles

    func testRoadMilesBetweenTwoRealPlaces() async throws {
        XCTAssertEqual(MileageRoute.miles(metres: 16093.44), 10)
        let r = await MileageRoute.find(from: "O'Hare International Airport, Chicago", to: "Naperville Metra Station, Naperville, IL")
        try XCTSkipIf(r == nil, "Apple Maps didn't answer on this machine")
        // About 26 miles in a straight line; the road can't be shorter, nor twice as long.
        XCTAssertGreaterThan(r!.miles, 20); XCTAssertLessThan(r!.miles, 52)
        XCTAssertTrue(r!.to.contains("Naperville"), r!.to)
    }
}
