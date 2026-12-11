import XCTest
@testable import HandyTools

/// 10 Dec (Manan): the search box must find the tool by meaning, through typos, with no part-word false hits.
final class MeaningSearchTests: XCTestCase {
    private let docs: [MeaningSearch.Doc] = [
        .init(id: "listen", kind: .flow, title: "Read it aloud, listen later", body: "Reads any text aloud and saves it as audio", keywords: []),
        .init(id: "seeread", kind: .tool, title: "See & Read", body: "Magnify and read small print aloud", keywords: ["read aloud", "magnifier"]),
        .init(id: "tuner", kind: .tool, title: "Tune an instrument", body: "Tune an instrument, test speakers", keywords: ["loud", "speaker"]),
        .init(id: "shrink", kind: .tool, title: "Shrink photos", body: "Make photos smaller to send", keywords: ["compress", "smaller"]),
        .init(id: "car", kind: .tool, title: "Find my car", body: "Save where you parked", keywords: ["parking", "parked"]),
    ]
    private func syn(_ w: String) -> Set<String> {
        let groups: [[String]] = [["read", "aloud", "listen", "read out", "out loud"], ["photo", "picture", "image"], ["shrink", "smaller", "compress"]]
        return groups.filter { $0.contains(w) }.reduce(into: Set<String>()) { $0.formUnion($1) }
    }
    private func top(_ q: String) -> [String] { MeaningSearch.rank(q, docs: docs, synonyms: syn).map(\.id) }

    func testReadAloudFindsBothReadAloudTools() {
        XCTAssertEqual(Array(top("Read aloud").prefix(2)).sorted(), ["listen", "seeread"])
    }

    func testPartOfAWordIsNotAMatch() {
        XCTAssertFalse(top("Read aloud").contains("tuner"), "'aloud' must not find 'loud'")
    }

    func testTyposStillFind() {
        XCTAssertEqual(top("raed alowd").first.map { ["listen", "seeread"].contains($0) }, true)
        XCTAssertEqual(top("shrnk my pictres").first, "shrink")
        XCTAssertEqual(top("fnd my car").first, "car")
    }

    func testEverydayWording() {
        XCTAssertEqual(top("make my photo smaller").first, "shrink")
        XCTAssertTrue(top("read this out loud to me").contains("listen"))
        XCTAssertEqual(top("where did I park").first, "car")
    }

    func testMeaningModelBroadens() {
        let r = MeaningSearch.rank("hear it", docs: docs, synonyms: { _ in [] }, related: { $0 == "hear" ? [("listen", 0.8)] : [] })
        XCTAssertEqual(r.first?.id, "listen")
    }

    func testStemming() {
        XCTAssertEqual(MeaningSearch.stem("photos"), "photo")
        XCTAssertEqual(MeaningSearch.stem("reading"), "read")
        XCTAssertEqual(MeaningSearch.stem("cropped"), "crop")
        XCTAssertEqual(MeaningSearch.distance("raed", "read"), 1)
    }

    /// 10 Dec, Manan's iPhone: rare words lead — the receipt flow beats a table tool that only shares "turn" and "photo".
    func testRareWordsLead() {
        let d: [MeaningSearch.Doc] = [
            .init(id: "table", kind: .flow, title: "Turn a photo of a table into a spreadsheet", body: "Reads the printed text, then turns a list into a spreadsheet", keywords: []),
            .init(id: "sig", kind: .flow, title: "Turn an email signature into a contact", body: "Paste someone's email signature and get a contact", keywords: []),
            .init(id: "rec", kind: .flow, title: "Receipt into this month's expense sheet", body: "Reads the printed text, makes one expense row, then adds it to a sheet", keywords: []),
            .init(id: "p1", kind: .tool, title: "Fix a photo", body: "Fix any photo", keywords: []),
        ]
        let groups: [[String]] = [["receipt", "receipts", "expense", "expenses"], ["table", "spreadsheet", "sheet"], ["contact", "contacts"], ["photo", "photos"]]
        let s: (String) -> Set<String> = { w in groups.filter { $0.contains(w) }.reduce(into: Set<String>()) { $0.formUnion($1) } }
        let r = MeaningSearch.rank("turn my receipt photos into an expense spreadsheet", docs: d, synonyms: s).map(\.id)
        XCTAssertEqual(r.first, "rec")
        XCTAssertFalse(r.contains("sig"))
    }

    /// 11 Dec, Manan's iPhone: "reply to a message" also listed flows that answered only "message" (through "post").
    func testShortQueryKeepsFullAnswers() {
        let d: [MeaningSearch.Doc] = [
            .init(id: "text", kind: .tool, title: "Fix or rewrite text", body: "Fix, rewrite or shorten any text", keywords: ["reply", "message", "email"]),
            .init(id: "sketch", kind: .flow, title: "Sketch and post a photo", body: "Applies an art style and posts it", keywords: []),
        ]
        let s: (String) -> Set<String> = { w in w == "message" ? ["message", "post"] : [] }
        XCTAssertEqual(MeaningSearch.rank("reply to a message", docs: d, synonyms: s).map(\.id), ["text"])
    }
}
