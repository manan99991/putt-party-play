import XCTest
@testable import HandyTools

/// Two receipts in one photo are two receipts, three business cards are three people, and one paper is never cut in two.
@MainActor final class PaperSplitTests: XCTestCase {
    private func f() -> UIGraphicsImageRendererFormat { let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true; return f }
    private func paper(_ c: UIGraphicsImageRendererContext, _ r: CGRect, _ lines: [(String, CGFloat, CGFloat, CGFloat)]) {     // words, x, y, size
        UIColor(white: 0.98, alpha: 1).setFill(); c.fill(r)
        for (s, x, y, z) in lines { (s as NSString).draw(at: CGPoint(x: r.minX + x, y: r.minY + y), withAttributes: [.font: UIFont.systemFont(ofSize: z, weight: .medium), .foregroundColor: UIColor(white: 0.1, alpha: 1)]) }
    }
    private func photo(_ w: CGFloat, _ h: CGFloat, _ draw: (UIGraphicsImageRendererContext) -> Void) throws -> UIImage {
        let i = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f()).image { c in UIColor(red: 0.42, green: 0.3, blue: 0.2, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: w, height: h)); draw(c) }
        return try XCTUnwrap(UIImage(data: XCTUnwrap(i.jpegData(compressionQuality: 0.85))))
    }
    private func receipt(_ shop: String, _ day: String, _ a: (String, String), _ b: (String, String), _ total: String) -> [(String, CGFloat, CGFloat, CGFloat)] {
        [(shop, 60, 60, 46), (day, 60, 170, 34), (a.0, 60, 330, 36), (a.1, 620, 330, 36), (b.0, 60, 450, 36), (b.1, 620, 450, 36), ("TOTAL", 60, 640, 42), (total, 600, 640, 42), ("Thank you", 60, 820, 34)]
    }
    private func twoReceipts(stacked: Bool = false) throws -> UIImage {
        let a = receipt("PINE TOOLS LTD", "12/11/2026  10:05", ("Hammer", "21.00"), ("Nails", "4.50"), "25.50"), b = receipt("OAK BAKERY", "12/12/2026  08:15", ("Rye loaf", "5.20"), ("Scone", "3.10"), "8.30")
        return try photo(stacked ? 1000 : 1980, stacked ? 2100 : 1160) { c in
            self.paper(c, CGRect(x: 80, y: 80, width: 820, height: 940), a)
            self.paper(c, stacked ? CGRect(x: 80, y: 1100, width: 820, height: 940) : CGRect(x: 1060, y: 110, width: 820, height: 940), b)
        }
    }
    private let people = [("Maya Ortiz", "Sales Manager", "Birch Lighting", "maya@birchlighting.com", "+1 312 555 0142"), ("Tom Becker", "Architect", "Becker Studio", "tom@beckerstudio.com", "+1 415 555 0177"), ("Priya Nair", "Head of Design", "Lumen Works", "priya@lumenworks.com", "+1 206 555 0119")]
    private func card(_ p: (String, String, String, String, String)) -> [(String, CGFloat, CGFloat, CGFloat)] { [(p.0, 50, 50, 50), (p.1, 50, 125, 32), (p.2, 50, 210, 36), (p.3, 50, 300, 32), (p.4, 50, 360, 32)] }
    private func cards(_ n: Int) throws -> UIImage {
        try photo(1900, 1100) { c in for i in 0..<n { self.paper(c, CGRect(x: 80 + CGFloat(i % 2) * 900, y: 70 + CGFloat(i / 2) * 510, width: 800, height: 440), self.card(self.people[i])) } }
    }

    func testTwoReceiptsInOnePhotoAreTwo() async throws {
        for stacked in [false, true] {
            let d = try XCTUnwrap(twoReceipts(stacked: stacked).jpegData(compressionQuality: 0.9)), got = await ManyReceipts.photo(.file(d, ext: "jpg"), 0)
            let e = got.compactMap { r -> SmartReceipts.Entry? in if case .receipt(let e, let pic) = r { XCTAssertNotNil(pic); return e }; return nil }
            print("AUDIT| two receipts, stacked \(stacked): \(e.map { "\($0.merchant) \($0.total ?? 0)" })")
            XCTAssertEqual(e.compactMap(\.total).sorted(), [8.3, 25.5], "stacked \(stacked)"); XCTAssertEqual(Set(e.map(\.id)).count, 2)
            XCTAssertTrue(e.contains { $0.merchant.uppercased().contains("PINE TOOLS") && $0.total == 25.5 }); XCTAssertTrue(e.contains { $0.merchant.uppercased().contains("OAK BAKERY") && $0.total == 8.3 })
        }
    }
    func testAToolPutsBothReceiptsInTheSheet() async throws {
        var p = ChainPayload.image(try twoReceipts())
        for b in [Block.readText, .expenseRow] { guard case .success(let n) = await ChainRunner.apply(ChainStep(block: b, settings: [:]), to: p) else { return XCTFail("\(b)") }; p = n }
        guard case .text(let t) = p else { return XCTFail("no rows") }
        let rows = t.components(separatedBy: "\n"); XCTAssertEqual(rows.count, 3, t); XCTAssertTrue(t.contains("25.50") && t.contains("8.30"), t)
    }
    func testThreeBusinessCardsAreThreePeople() async throws {
        let img = try cards(3), each = PaperSplit.read(img, of: .card).map { DataGrab.card($0.text) }
        print("AUDIT| three cards: \(each.map { "\($0.name) | \($0.phones) | \($0.emails)" })")
        XCTAssertEqual(Set(each.map(\.name)), ["Maya Ortiz", "Tom Becker", "Priya Nair"])
        for p in people { let c = try XCTUnwrap(each.first { $0.name == p.0 }); XCTAssertEqual(c.emails, [p.3]); XCTAssertEqual(c.phones.map(CardKit.digits), [CardKit.digits(p.4)]) }
        var p = ChainPayload.image(img)
        for b in [Block.readText, .businessCard] { guard case .success(let n) = await ChainRunner.apply(ChainStep(block: b, settings: [:]), to: p) else { return XCTFail("\(b)") }; p = n }
        guard case .file(let d, "vcf") = p else { return XCTFail("no contact file") }
        XCTAssertEqual(try CNPeople.read(d).count, 3)
    }
    func testOnePaperIsNeverCutInTwo() throws {
        let one = try photo(1000, 1100) { c in self.paper(c, CGRect(x: 80, y: 80, width: 820, height: 940), self.receipt("PINE TOOLS LTD", "12/11/2026  10:05", ("Hammer", "21.00"), ("Nails", "4.50"), "25.50")) }
        // Name on the left, how to reach them on the right; and a receipt with its card slip under it.
        let wide = try photo(1300, 640) { c in self.paper(c, CGRect(x: 60, y: 60, width: 1160, height: 500), [("Maya Ortiz", 50, 60, 52), ("Sales Manager", 50, 140, 32), ("Birch Lighting", 50, 320, 36), ("+1 312 555 0142", 700, 60, 32), ("maya@birchlighting.com", 700, 130, 32), ("120 Lake Street", 700, 320, 32), ("Chicago, IL 60601", 700, 380, 32)]) }
        let slip = try photo(1000, 1700) { c in self.paper(c, CGRect(x: 80, y: 80, width: 820, height: 1540), self.receipt("PINE TOOLS LTD", "12/11/2026  10:05", ("Hammer", "21.00"), ("Nails", "4.50"), "25.50") + [("CARD SALE", 60, 1040, 36), ("VISA **** 4821", 60, 1110, 34), ("12/11/2026", 60, 1180, 34), ("TOTAL", 60, 1260, 36), ("25.50", 620, 1260, 36)]) }
        for (n, i) in [("receipt", one), ("slip", slip), ("sample", SampleAssets.receipt())] { XCTAssertEqual(PaperSplit.read(i, of: .receipt).count, 1, n) }
        for (n, i) in [("two columns", wide), ("one card", try cards(1)), ("receipt", one)] { XCTAssertEqual(PaperSplit.read(i, of: .card).count, 1, n) }
    }

    // MARK: work kept when a page closes

    func testAPagesWorkOutlivesIt() {
        let k = KeptWork.shared, name = "TestPage\(UUID().uuidString.prefix(4))"
        k.opened(name, page: "none", title: "Test")
        let boxes: KeptBox<Int> = k.box("\(name).count", first: 0), busy: KeptBox<Bool> = k.box("\(name).working", first: false)
        boxes.set(3); busy.set(true); k.left(name, has: false)
        XCTAssertTrue(k.isKept(name), "a job was going"); boxes.set(4); busy.set(false)
        let again: KeptBox<Int> = k.box("\(name).count", first: 0); XCTAssertEqual(again.value, 4, "what the job wrote after the page closed")
        k.opened(name, page: "none", title: "Test"); k.back(name); k.startOver(name); XCTAssertEqual(again.value, 0)
        boxes.set(7); k.left(name, has: true); k.fresh(page: "none")
        let new: KeptBox<Int> = k.box("\(name).count", first: 0); XCTAssertEqual(new.value, 0, "a new file starts clean")
        k.opened(name, page: "none", title: "Test"); k.left(name, has: false); XCTAssertFalse(k.isKept(name), "nothing in it, nothing kept")
    }
}
import Contacts
private enum CNPeople { static func read(_ d: Data) throws -> [CNContact] { try CNContactVCardSerialization.contacts(with: d) } }
