import XCTest
import UIKit
@testable import HandyTools

/// "Copy a table" suggested photos with no table in them (25 Dec, Manan): the picker used a word-count "document" score. Now a table is
/// found by its rows and columns (TableShape), and every picker kind is checked against pictures it should and shouldn't offer.
final class TableFinderTests: XCTestCase {
    struct Truth: Decodable { let table: Bool; let cells: [[String]]? }

    private func picture(_ name: String) throws -> UIImage {
        let b = Bundle(for: Self.self), n = (name as NSString).deletingPathExtension, e = (name as NSString).pathExtension
        return try XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(b.url(forResource: n, withExtension: e), name).path), name)
    }
    private func seen(_ img: UIImage, screenshot: Bool = false) async throws -> PhotoFinder.Seen {
        let small = img.resized(maxDimension: 720)
        nonisolated(unsafe) let whole = img
        let s = await PhotoFinder.look(at: small, modified: 0, screenshot: screenshot) { side in whole.resized(maxDimension: side) }
        return try XCTUnwrap(s)
    }

    /// What the picker offers for each kind, on real pictures read by the phone: tables for "Copy a table" (and nothing else), receipts
    /// for receipts, faces for faces… Every kind is checked against pictures it must offer and pictures it must not.
    func testEveryPickerKindOffersOnlyWhatSuitsItsTool() async throws {
        let b = Bundle(for: Self.self)
        let truth = try JSONDecoder().decode([String: Truth].self, from: Data(contentsOf: XCTUnwrap(b.url(forResource: "tables-truth", withExtension: "json"))))
        var all: [(String, PhotoFinder.Seen)] = []
        for name in truth.keys.sorted() { all.append((name, try await seen(try picture(name)))) }
        // Pictures already in the tests: the original orders table, receipts, faces, a poster, a menu, a to-do list, a staff schedule.
        let more = ["orders-table.png", "us_thermal.jpg", "it_scontrino.jpg", "gb_grocer.jpg", "smp-face-1.jpg", "smp-face-3.jpg", "smp-poster-jazz.jpg",
                    "smp-menu-harbour.jpg", "smp-todo-saturday.jpg", "smp-schedule-staff.jpg", "smp-calendar-january.jpg", "smp-poster-birthday.jpg"]
        for name in more { all.append((name, try await seen(try picture(name)))) }
        let tables: Set<String> = Set(truth.filter { $0.value.table }.keys).union(["orders-table.png", "smp-schedule-staff.jpg"])
        let either: Set<String> = ["smp-calendar-january.jpg"]          // a month grid: rows and columns of days, fine either way
        let must: [PhotoFinder.Kind: Set<String>] = [
            .table: tables,
            .receipt: ["us_thermal.jpg", "it_scontrino.jpg", "gb_grocer.jpg"],
            .face: ["smp-face-1.jpg", "smp-face-3.jpg"],
            .people: ["smp-face-1.jpg", "smp-face-3.jpg"],
            .document: ["not-letter.png", "not-essay.png"],
            .event: ["smp-poster-jazz.jpg", "smp-poster-birthday.jpg"],
            .menu: ["smp-menu-harbour.jpg"],
        ]
        let mustNot: [PhotoFinder.Kind: Set<String>] = [
            .table: Set(all.map(\.0)).subtracting(tables).subtracting(either),
            .receipt: ["not-letter.png", "not-essay.png", "smp-face-1.jpg", "tbl-train-grid.png"],
            .face: ["not-letter.png", "tbl-orders-grid.png", "us_thermal.jpg"],
            .event: ["not-essay.png", "tbl-grades-zebra.png", "us_thermal.jpg", "smp-face-1.jpg"],
            .menu: ["tbl-stock-zebra.png", "not-letter.png", "smp-face-3.jpg"],
            .card: ["not-letter.png", "tbl-orders-grid.png", "smp-face-1.jpg"],
        ]
        var bad: [String] = []
        for (name, s) in all {
            let line = PhotoFinder.Kind.allCases.map { "\($0.rawValue) \(String(format: "%.1f", PhotoFinder.score(s, for: $0)))" }.joined(separator: " ")
            print("PROOF| picker \(name): table \(String(format: "%.2f", s.table ?? -1)) · \(line)")
        }
        for (kind, names) in must { for n in names { if let s = all.first(where: { $0.0 == n })?.1, PhotoFinder.score(s, for: kind) < PhotoFinder.threshold { bad.append("\(kind.rawValue) misses \(n)") } } }
        for (kind, names) in mustNot { for n in names { if let s = all.first(where: { $0.0 == n })?.1, PhotoFinder.score(s, for: kind) >= PhotoFinder.threshold { bad.append("\(kind.rawValue) offers \(n)") } } }
        XCTAssertEqual(bad, [], bad.joined(separator: "\n"))
        // The bug itself: the old word-count score called a letter a document strongly — and the table finder never offers it.
        let letter = try XCTUnwrap(all.first { $0.0 == "not-letter.png" }?.1)
        XCTAssertGreaterThanOrEqual(PhotoFinder.score(letter, for: .document), PhotoFinder.threshold)
        XCTAssertLessThan(PhotoFinder.score(letter, for: .table), PhotoFinder.threshold)
    }

    /// The table that comes out: every cell of every table picture, under its own column, compared with what's printed.
    func testCopyATableGetsTheCellsRight() async throws {
        let b = Bundle(for: Self.self)
        let truth = try JSONDecoder().decode([String: Truth].self, from: Data(contentsOf: XCTUnwrap(b.url(forResource: "tables-truth", withExtension: "json"))))
        func norm(_ s: String) -> String { s.lowercased().filter { !$0.isWhitespace && $0 != "$" && $0 != "," } }
        var totalCells = 0, rightCells = 0, report: [String] = []
        for (name, t) in truth.sorted(by: { $0.key < $1.key }) {
            guard let cells = t.cells else { continue }
            let img = try picture(name)
            guard case .success(.file(let d, _)) = await ChainRunner.run(Chain(id: "x", name: "x", steps: [ChainStep(block: .readText), ChainStep(block: .makeTable)]), input: .image(img)) else {
                report.append("\(name): no table made"); totalCells += cells.joined().count; continue }
            let got = CSVTable.rows(String(decoding: d, as: UTF8.self))
            // Line the printed rows up with the made rows by their first cell (a title line above the table may come first).
            var right = 0
            for row in cells {
                let match = got.first { !$0.isEmpty && norm($0[0]) == norm(row[0]) } ?? []
                for (c, want) in row.enumerated() where c < match.count && norm(match[c]) == norm(want) { right += 1 }
            }
            let n = cells.joined().count
            totalCells += n; rightCells += right
            report.append("\(name): \(right)/\(n) cells right")
            print("PROOF| table \(name): \(right)/\(n) cells · \(got.prefix(3).map { $0.joined(separator: "|") })")
            XCTAssertGreaterThanOrEqual(Double(right) / Double(n), name.contains("photo") ? 0.8 : 0.95, "\(name): \(right)/\(n)\n\(got)")
        }
        print("PROOF| table cells right overall: \(rightCells)/\(totalCells)")
    }
}

/// CSV text → rows of cells (quotes understood).
enum CSVTable {
    static func rows(_ csv: String) -> [[String]] {
        var rows: [[String]] = [], row: [String] = [], cell = "", quoted = false
        var it = Array(csv).makeIterator(); var pending: Character? = nil
        while let ch = pending ?? it.next() {
            pending = nil
            if quoted {
                if ch == "\"" { if let n = it.next() { if n == "\"" { cell.append("\"") } else { quoted = false; pending = n } } else { quoted = false } }
                else { cell.append(ch) }
            } else if ch == "\"" { quoted = true }
            else if ch == "," { row.append(cell); cell = "" }
            else if ch == "\n" || ch == "\r\n" || ch == "\r" { row.append(cell); cell = ""; if !(row.count == 1 && row[0].isEmpty) { rows.append(row) }; row = [] }
            else { cell.append(ch) }
        }
        if !cell.isEmpty || !row.isEmpty { row.append(cell); rows.append(row) }
        return rows
    }
}
