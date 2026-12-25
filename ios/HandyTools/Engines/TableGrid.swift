import UIKit
import CoreGraphics

/// A photographed or printed table, put together by where each word stands. 23 Dec, from the Android check: the rows were made by joining
/// whatever was read from left to right, so when the reader missed one cell (a lone "3" is easily missed) everything after it slid one
/// column to the left, and the Excel file was wrong without a sign of it. Here every word goes under its own column, a cell that wasn't
/// read is looked at once more by itself, and if it still can't be read it stays empty in its place, where the page and the file mark it.
enum TableGrid {
    typealias Line = DocEngine.OCRLine

    /// The table's rows with a tab between cells, or nil when it isn't clearly a table of three columns or more. Lines above and below it are kept.
    static func text(_ ocr: [Line], on page: UIImage? = nil) -> String? {
        guard var g = grid(ocr) else { return nil }
        if let page { fill(&g, page) }
        let above = g.above.map { $0.map(\.text).joined(separator: "  ") }, below = g.below.map { $0.map(\.text).joined(separator: "  ") }
        return (above + g.rows.map { $0.cells.map { $0.replacingOccurrences(of: "\t", with: " ") }.joined(separator: "\t") } + below).joined(separator: "\n")
    }

    struct Row { var cells: [String]; var y: CGRect }
    struct Grid { var above: [[Line]] = []; var rows: [Row] = []; var below: [[Line]] = []; var columns: [ClosedRange<CGFloat>] = [] }

    /// Lines on one height, left to right.
    /// On a photo taken at an angle the price stands lower (or higher) than its item: heights are measured along the page's own lean. (23 Dec:
    /// two of 18 receipt photos had every price one row off.)
    static func bands(_ ocr: [Line]) -> [[Line]] {
        let lean = DocEngine.lean(ocr)
        func y(_ l: Line) -> CGFloat { l.box.midY - lean * (l.box.midX - 0.5) }
        func tall(_ l: Line) -> CGFloat { max(l.box.height * 0.4, l.box.height - abs(lean) * l.box.width) }        // a leaning line's box is taller than its print
        var out: [[Line]] = []
        for l in ocr.sorted(by: { y($0) < y($1) }) {
            if let ref = out.last?.first, abs(y(l) - y(ref)) < max(tall(ref), tall(l)) * 0.6 { out[out.count - 1].append(l) } else { out.append([l]) }
        }
        return out.map { $0.sorted { $0.box.minX < $1.box.minX } }
    }

    static func grid(_ ocr: [Line]) -> Grid? {
        let all = bands(ocr), sizes = all.map(\.count)
        guard let width = sizes.max(), width >= 3 else { return nil }
        // The columns come from the rows that were read whole; at least two of them have to agree.
        let whole = all.filter { $0.count == width }
        guard whole.count >= 2 else { return nil }
        var cols: [ClosedRange<CGFloat>] = (0..<width).map { c in whole.map { $0[c].box.minX }.min()!...whole.map { $0[c].box.maxX }.max()! }
        for c in 1..<width where cols[c].lowerBound < cols[c - 1].upperBound {
            // They run into each other a little (a long name): the line between them is halfway. More than a little, and these aren't columns.
            let right = cols[c].upperBound, left = cols[c - 1].lowerBound, mid = (cols[c].lowerBound + cols[c - 1].upperBound) / 2
            guard cols[c - 1].upperBound - cols[c].lowerBound < min(right - cols[c].lowerBound, cols[c - 1].upperBound - left) * 0.5, left < mid, mid < right else { return nil }
            cols[c - 1] = left...mid; cols[c] = mid...right
        }
        // The table runs from the first to the last row with at least two cells that stand under its columns.
        func fits(_ r: [Line]) -> Bool { r.count >= 2 && r.count <= width && r.allSatisfy { l in cols.contains { overlap(l.box, $0) > 0.5 } } }
        guard let first = all.firstIndex(where: fits), let last = all.lastIndex(where: fits), last - first >= 2 else { return nil }
        let inside = all[first...last]
        guard inside.filter(fits).count * 10 >= inside.count * 7 else { return nil }
        var g = Grid(above: Array(all[..<first]), below: Array(all[(last + 1)...]), columns: cols)
        g.rows = inside.map { r in
            var cells = [String](repeating: "", count: width)
            for l in r {
                // Two neighbouring cells read in one piece ("3  $1,204.50") are given back to their columns.
                let over = cols.indices.filter { overlap(l.box, cols[$0], ofColumn: true) > 0.5 }, words = l.text.split(separator: " ").map(String.init)
                if over.count >= 2, words.count == over.count, r.count < width { for (c, w) in zip(over, words) { cells[c] = joined(cells[c], w) }; continue }
                let c = cols.indices.max { a, b in
                    let x = overlap(l.box, cols[a]), y = overlap(l.box, cols[b]); return x != y ? x < y : away(l.box, cols[a]) > away(l.box, cols[b])
                }!
                cells[c] = joined(cells[c], l.text)
            }
            return Row(cells: cells, y: r.dropFirst().reduce(r[0].box) { $0.union($1.box) })
        }
        return g
    }
    private static func joined(_ a: String, _ b: String) -> String { a.isEmpty ? b : a + " " + b }
    /// How much of the word stands within the column (or of the column under the word).
    private static func overlap(_ b: CGRect, _ c: ClosedRange<CGFloat>, ofColumn: Bool = false) -> CGFloat {
        max(0, min(b.maxX, c.upperBound) - max(b.minX, c.lowerBound)) / max(0.0001, ofColumn ? c.upperBound - c.lowerBound : b.width)
    }
    private static func away(_ b: CGRect, _ c: ClosedRange<CGFloat>) -> CGFloat { abs(b.midX - (c.lowerBound + c.upperBound) / 2) }

    /// Empty cells in columns that are otherwise full, looked at once more, each cut out and made large: a lone digit is what the reader misses most.
    private static func fill(_ g: inout Grid, _ page: UIImage) {
        let empty = missed(g.rows.map(\.cells)); guard !empty.isEmpty, empty.count <= 40, let cg = page.normalizedUp().cgImage else { return }
        let W = CGFloat(cg.width), H = CGFloat(cg.height)
        for e in empty where !Task.isCancelled {
            let c = g.columns[e[1]], y = g.rows[e[0]].y, tall = y.height * 0.35
            let left = e[1] > 0 ? (g.columns[e[1] - 1].upperBound + c.lowerBound) / 2 : max(0, c.lowerBound - 0.02), right = e[1] + 1 < g.columns.count ? (c.upperBound + g.columns[e[1] + 1].lowerBound) / 2 : min(1, c.upperBound + 0.02)
            let r = CGRect(x: left * W, y: (y.minY - tall) * H, width: (right - left) * W, height: (y.height + 2 * tall) * H).integral.intersection(CGRect(x: 0, y: 0, width: W, height: H))
            guard r.width > 4, r.height > 4, let cut = cg.cropping(to: r) else { continue }
            let k = max(1, min(6, 120 / r.height)), size = CGSize(width: r.width * k + 160, height: r.height * k + 80), f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
            let big = UIGraphicsImageRenderer(size: size, format: f).image { ctx in
                (UIImage(cgImage: cut).averageEdge ?? .white).setFill(); ctx.fill(CGRect(origin: .zero, size: size))
                UIImage(cgImage: cut).draw(in: CGRect(x: 80, y: 40, width: r.width * k, height: r.height * k))
            }
            let read = DocEngine.recognize(big).map(\.text).joined(separator: " ").trimmingCharacters(in: .whitespaces)
            if !read.isEmpty, read.count <= 24 { g.rows[e[0]].cells[e[1]] = read }
        }
    }

    /// Cells that are empty in a column nearly every other row fills: not read, most likely. A total's row and a column that's often blank aren't.
    static func missed(_ rows: [[String]]) -> [[Int]] {
        guard rows.count >= 3, let width = rows.map(\.count).max(), width >= 2 else { return [] }
        func blank(_ s: String) -> Bool { s.trimmingCharacters(in: .whitespaces).isEmpty }
        func total(_ r: [String]) -> Bool { r.contains { $0.range(of: #"^\s*(grand\s+)?(sub)?total\b"#, options: [.regularExpression, .caseInsensitive]) != nil } }
        let body = rows.indices.filter { !total(rows[$0]) }
        return (0..<width).flatMap { c -> [[Int]] in
            let gone = body.filter { !rows[$0].indices.contains(c) || blank(rows[$0][c]) }
            return !gone.isEmpty && gone.count * 10 <= body.count * 3 ? gone.map { [$0, c] } : []
        }.sorted { $0.lexicographicallyPrecedes($1) }
    }
}

private extension UIImage {
    /// The colour of the picture's corner: what its paper is.
    var averageEdge: UIColor? {
        guard let cg = cgImage else { return nil }
        var px = [UInt8](repeating: 255, count: 4)
        guard let c = CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue), let dot = cg.cropping(to: CGRect(x: 0, y: 0, width: 2, height: 2)) else { return nil }
        c.draw(dot, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return UIColor(red: CGFloat(px[0]) / 255, green: CGFloat(px[1]) / 255, blue: CGFloat(px[2]) / 255, alpha: 1)
    }
}
