import PDFKit
import XCTest
@testable import HandyTools

/// Strength pass, batch 6: Subscriptions, Make a Zip, Organize Pages. What comes out, read back.
final class StrengthPagesTests: XCTestCase {
    private let now = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 20))!

    // MARK: Subscriptions
    func testWeeklyYearlyAndANewPrice() throws {
        let s = SubFinder.find(in: """
        12/15 NYTIMES DIGITAL 4.25
        12/08 NYTIMES DIGITAL 4.25
        12/01 NYTIMES DIGITAL 4.25
        12/03 NETFLIX.COM 17.99
        11/03 NETFLIX.COM 15.49
        12/05 AMAZON PRIME ANNUAL MEMBERSHIP 139.00
        12/14 CORNER CAFE 4.50
        12/16 CORNER CAFE 4.50
        """, now: now)
        let times = try XCTUnwrap(s.first { $0.name.contains("New York") }); XCTAssertEqual(times.weekly, true); XCTAssertEqual(times.perYear, 221, accuracy: 0.01)
        XCTAssertEqual(times.next().map { Calendar.current.component(.day, from: $0) }, 22)
        let net = try XCTUnwrap(s.first { $0.name == "Netflix" }); XCTAssertEqual(net.amount, 17.99); XCTAssertEqual(net.was, 15.49, "the new price is the one that counts")
        let prime = try XCTUnwrap(s.first { $0.name == "Amazon Prime" }); XCTAssertTrue(prime.yearly); XCTAssertEqual(prime.perYear, 139)
        XCTAssertFalse(s.contains { $0.name.contains("Cafe") }, "two coffees in one week")
    }
    func testAppleBillingTwiceInAMonthIsTwo() {
        let s = SubFinder.find(in: "12/02 APPLE.COM/BILL 2.99\n12/09 APPLE.COM/BILL 10.99\n11/02 APPLE.COM/BILL 2.99\n11/09 APPLE.COM/BILL 10.99", now: now)
        XCTAssertEqual(s.map(\.amount).sorted(), [2.99, 10.99]); XCTAssertEqual(Set(s.map(\.id)).count, 2); XCTAssertTrue(s.allSatisfy { $0.cancelURL?.host == "apps.apple.com" })
    }
    func testASecondCardAddsAndARemovedOneStaysAway() {
        let a = SubFinder.find(in: "11/03 NETFLIX.COM 15.49\n11/08 HULU 7.99", now: now), b = SubFinder.find(in: "12/03 NETFLIX.COM 17.99\n12/04 SPOTIFY USA 11.99", now: now)
        let all = SubFinder.merged(a, b, hidden: ["Hulu"]); XCTAssertEqual(Set(all.map(\.name)), ["Netflix", "Hulu", "Spotify"], "what's already shown isn't taken away by a new page")
        XCTAssertEqual(all.first { $0.name == "Netflix" }?.amount, 17.99); XCTAssertEqual(all.first { $0.name == "Netflix" }?.was, 15.49)
        XCTAssertFalse(SubFinder.merged([], a, hidden: ["Hulu"]).contains { $0.name == "Hulu" }); XCTAssertTrue(SubFinder.words(all).contains("Netflix"))
        // A list kept by an older version still opens.
        let old = try? JSONDecoder().decode(SubFinder.Sub.self, from: Data(#"{"name":"Hulu","amount":7.99,"yearly":false,"times":1,"known":true}"#.utf8)); XCTAssertEqual(old?.perYear ?? 0, 95.88, accuracy: 0.01)
    }
    /// A statement as a picture, the amounts at the far side of the page: read in rows, each amount with its own shop.
    func testAStatementPictureIsReadInRows() {
        let rows = [("12/03  NETFLIX.COM", "17.99"), ("12/04  SPOTIFY USA", "11.99"), ("12/05  SHELL OIL 5744", "48.20"), ("12/06  HULU", "7.99")]
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let img = UIGraphicsImageRenderer(size: CGSize(width: 1200, height: 900), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1200, height: 900)); let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black]
            for (i, r) in rows.enumerated() { let y = 120 + CGFloat(i) * 110; (r.0 as NSString).draw(at: CGPoint(x: 60, y: y), withAttributes: a); (r.1 as NSString).draw(at: CGPoint(x: 1000, y: y), withAttributes: a) }
        }
        let s = SubFinder.find(in: ChainText.documentText(img), now: now), got = Dictionary(uniqueKeysWithValues: s.map { ($0.name, $0.amount) })
        XCTAssertEqual(got["Netflix"], 17.99, "\(got)"); XCTAssertEqual(got["Spotify"], 11.99, "\(got)"); XCTAssertEqual(got["Hulu"], 7.99, "\(got)"); XCTAssertNil(got["Shell Oil"])
    }

    // MARK: Make a Zip
    func testAFolderGoesInWithItsFolders() throws {
        let fm = FileManager.default, root = fm.temporaryDirectory.appendingPathComponent("Trip \(UUID().uuidString.prefix(4))"), day = root.appendingPathComponent("Day 1")
        try fm.createDirectory(at: day, withIntermediateDirectories: true); defer { try? fm.removeItem(at: root) }
        try Data("plan".utf8).write(to: root.appendingPathComponent("plan.txt")); try Data("one".utf8).write(to: day.appendingPathComponent("note.txt")); try Data("x".utf8).write(to: root.appendingPathComponent(".hidden"))
        let (got, failed) = ZipMakerView.gather([root]); XCTAssertEqual(failed, 0); XCTAssertEqual(got.count, 2, "\(got.map(\.name))")
        let zip = fm.temporaryDirectory.appendingPathComponent("t-\(UUID().uuidString).zip"); defer { try? fm.removeItem(at: zip) }
        XCTAssertNil(ZipWriter.write(got.map { ($0.folder + "/" + $0.name, $0.url) }, to: zip, folders: true))
        let n = root.lastPathComponent; XCTAssertEqual(Set(Given.Zip.names(in: zip)), ["\(n)/plan.txt", "\(n)/Day 1/note.txt"])
        XCTAssertEqual(Given.Zip.entryText(in: zip, named: "\(n)/Day 1/note.txt"), "one", "the file inside the folder comes out whole")
    }
    func testNamesInAZipNeverClashOrClimbOut() {
        XCTAssertEqual(ZipWriter.uniquePaths(["a/x.txt", "a/x.txt", "b/x.txt", "../../etc/x", "x.txt"]), ["a/x.txt", "a/x (2).txt", "b/x.txt", "etc/x", "x.txt"])
    }

    // MARK: Organize Pages
    func testPageNumbersAsPeopleWriteThem() {
        XCTAssertEqual(PDFPages.numbers("1-3, 8", count: 10), [1, 2, 3, 8]); XCTAssertEqual(PDFPages.numbers("9–", count: 10), [9, 10]); XCTAssertEqual(PDFPages.numbers("3-1", count: 10), [3, 2, 1]); XCTAssertEqual(PDFPages.numbers("5、2", count: 5), [5, 2])
        for bad in ["", "11", "0", "a", "1-2-3", "2-99"] { XCTAssertNil(PDFPages.numbers(bad, count: 10), bad) }
    }
    func testKeptAndMovedPagesComeOutInThatOrder() throws {
        let pdf = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 300, height: 400)).pdfData { c in for i in 1...6 { c.beginPage(); ("Sheet number \(i)" as NSString).draw(at: CGPoint(x: 30, y: 60), withAttributes: [.font: UIFont.systemFont(ofSize: 20)]) } }
        func read(_ items: [PDFPages.Item]) throws -> [Int] { let d = try XCTUnwrap(PDFPages.build(pdf, items: items).flatMap { PDFDocument(data: $0) }); return (0..<d.pageCount).compactMap { d.page(at: $0)?.string?.filter(\.isNumber) }.compactMap { Int($0) } }
        let all = PDFPages.items(pageCount: 6); XCTAssertEqual(try read(PDFPages.moved(all, from: 5, to: 0)), [6, 1, 2, 3, 4, 5]); XCTAssertEqual(try read(PDFPages.moved(all, from: 0, to: 3)), [2, 3, 4, 1, 5, 6])
        let keep = try XCTUnwrap(PDFPages.numbers("4-5, 1", count: 6)).map { all[$0 - 1] }; XCTAssertEqual(try read(keep), [4, 5, 1])
    }
}
