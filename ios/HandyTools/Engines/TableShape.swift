import Foundation
import CoreGraphics

/// Does a picture hold a TABLE? (25 Dec, Manan: "Copy a table" suggested photos with no table in them, because the picker used a
/// word-count "document" score.) A table is rows and columns, so it is looked for two ways, both from what the phone can see without
/// reading a word:
///   1. the layout of the writing: three or more rows whose pieces of writing start (or end) at the same places — the columns;
///   2. the lines of a grid: long straight ruled lines across and down the picture.
/// A letter (one block per line) or a receipt (a name and a price) isn't a table; a ruled spreadsheet, a timetable, a price list in
/// columns or a screenshot of Excel is. Pure, so it's unit-tested; the same rule as Android's TableShape.kt.
enum TableShape {
    /// The page's slope (dy/dx in 0…1 coordinates) in a photo taken at an angle: the commonest slope between two pieces of writing side by
    /// side, since rows are what a table has most of.
    static func lean(_ boxes: [CGRect]) -> Double {
        let c = boxes.map { (Double($0.midX), Double($0.midY)) }
        var bins: [Int: [Double]] = [:]
        for i in c.indices { for j in c.indices {
            let dx = c[j].0 - c[i].0, dy = c[j].1 - c[i].1
            if dx > 0.08 && abs(dy) < 0.13 * dx { let s = dy / dx; bins[Int((s / 0.01).rounded()), default: []].append(s) }
        } }
        guard !bins.isEmpty else { return 0 }
        func near(_ k: Int) -> [Double] { (bins[k - 1] ?? []) + (bins[k] ?? []) + (bins[k + 1] ?? []) }
        // Ties go to the smaller bin number, so Swift and Kotlin agree whatever order the dictionary walks in.
        guard let k = bins.keys.sorted().max(by: { near($0).count < near($1).count }) else { return 0 }
        let v = near(k).sorted(); return v[v.count / 2]
    }

    /// The pieces turned back by `slope` about the middle of the picture; each keeps its size.
    static func level(_ boxes: [CGRect], _ slope: Double) -> [CGRect] {
        guard slope != 0 else { return boxes }
        let a = atan(slope), co = cos(a), si = sin(a)
        return boxes.map { r in
            let cx = Double(r.midX) - 0.5, cy = Double(r.midY) - 0.5
            let nx = cx * co + cy * si, ny = -cx * si + cy * co
            return CGRect(x: nx + 0.5 - Double(r.width) / 2, y: ny + 0.5 - Double(r.height) / 2, width: Double(r.width), height: Double(r.height))
        }
    }

    /// A grey picture turned back by `slope` (in pixels, dy/dx) about its middle, nearest pixel. Small slopes are left alone.
    static func turned(_ px: [UInt8], w: Int, h: Int, slope: Double) -> [UInt8] {
        guard abs(slope) >= 0.012, px.count >= w * h else { return px }
        let a = atan(slope), co = cos(a), si = sin(a)
        var out = px
        for y in 0..<h { for x in 0..<w {
            let cx = Double(x) - Double(w) / 2, cy = Double(y) - Double(h) / 2
            let sx = min(w - 1, max(0, Int((cx * co - cy * si + Double(w) / 2).rounded())))
            let sy = min(h - 1, max(0, Int((cx * si + cy * co + Double(h) / 2).rounded())))
            out[y * w + x] = px[sy * w + sx]
        } }
        return out
    }

    /// 0…1 from where the writing stands. `boxes`: each piece of writing found, in 0…1 picture coordinates (any y direction).
    static func layoutScore(_ boxes: [CGRect]) -> Double {
        var b = boxes.filter { $0.width > 0.003 && $0.height > 0.003 && $0.height < 0.2 }
        guard b.count >= 6 else { return 0 }
        b = level(b, lean(b))
        let hs = b.map(\.height).sorted(), hMed = hs[hs.count / 2]
        // Rows: pieces of writing at one height.
        var rows: [[CGRect]] = []
        for r in b.sorted(by: { $0.midY < $1.midY }) {
            if let last = rows.last?.first, abs(r.midY - last.midY) < max(hMed, min(r.height, last.height)) * 0.6 { rows[rows.count - 1].append(r) } else { rows.append([r]) }
        }
        let multi = rows.filter { $0.count >= 2 }
        guard multi.count >= 3 else { return 0 }
        // Columns: places where pieces of writing start (or end, for numbers set to the right) on three rows or more.
        let tol = 0.025
        func columns(_ edge: (CGRect) -> Double) -> [Double] {
            var found: [(x: Double, rows: Set<Int>)] = []
            for (ri, row) in multi.enumerated() {
                for r in row {
                    let x = edge(r)
                    if let i = found.firstIndex(where: { abs($0.x - x) < tol }) { found[i].rows.insert(ri); found[i].x = (found[i].x * 3 + x) / 4 }
                    else { found.append((x, [ri])) }
                }
            }
            return found.filter { $0.rows.count >= 3 }.map(\.x)
        }
        let lefts = columns { Double($0.minX) }, rights = columns { Double($0.maxX) }
        // A row is a table row when two or more of its pieces stand on a column.
        func onColumn(_ r: CGRect) -> Bool { lefts.contains { abs($0 - Double(r.minX)) < tol } || rights.contains { abs($0 - Double(r.maxX)) < tol } }
        let aligned = multi.map { $0.filter(onColumn).count }
        let tableRows = aligned.filter { $0 >= 2 }.count
        // How many columns the table has: the widest well-aligned row, counted on three rows or more.
        let widths = aligned.filter { $0 >= 2 }.sorted(by: >)
        let cols = widths.count >= 3 ? widths[2] : 0
        guard tableRows >= 3, cols >= 2 else { return 0 }
        let colFactor = cols >= 3 ? 1.0 : 0.4        // two columns is also every receipt (a name and a price)
        let share = Double(tableRows) / Double(max(rows.count, 1))
        return min(1, Double(tableRows - 2) / 4) * colFactor * (share >= 0.35 ? 1 : 0.5)
    }

    /// The ruled lines found in a grey picture (row-major, w×h).
    struct Lines: Equatable { var across: Int; var down: Int }

    /// Long thin lines: a pixel that differs, the same way, from the pixels 2 above and 2 below (or 2 left and right) is on a thin line —
    /// an edge between two areas (a horizon, a table top) is not. A row is a line when such pixels run along most of it.
    static func ruledLines(_ px: [UInt8], w: Int, h: Int, contrast: Int = 22) -> Lines {
        guard w > 8, h > 8, px.count >= w * h else { return Lines(across: 0, down: 0) }
        func thin(_ c: Int, _ a: Int, _ b: Int) -> Bool { (c - a > contrast && c - b > contrast) || (a - c > contrast && b - c > contrast) }
        // Across: the longest run of line pixels in each row (gaps of 2 allowed).
        // A line that leans by a pixel is still a line: a pixel counts when it, or the one just below (right), is on a thin line.
        func across(_ y: Int, _ x: Int) -> Bool { thin(Int(px[y * w + x]), Int(px[(y - 2) * w + x]), Int(px[(y + 2) * w + x])) }
        func down(_ y: Int, _ x: Int) -> Bool { thin(Int(px[y * w + x]), Int(px[y * w + x - 2]), Int(px[y * w + x + 2])) }
        func longest(_ n: Int, _ on: (Int) -> Bool) -> Int {
            var run = 0, best = 0, gap = 0
            for i in 0..<n { if on(i) { run += 1; gap = 0; best = max(best, run) } else { gap += 1; if gap > 2 { run = 0 } } }
            return best
        }
        var rowLine = [Bool](repeating: false, count: h)
        for y in 2..<(h - 2) {
            let next = y + 1 < h - 2 ? y + 1 : y
            rowLine[y] = Double(longest(w) { across(y, $0) || across(next, $0) }) >= Double(w) * 0.45
        }
        var colLine = [Bool](repeating: false, count: w)
        for x in 2..<(w - 2) {
            let next = x + 1 < w - 2 ? x + 1 : x
            colLine[x] = Double(longest(h) { down($0, x) || down($0, next) }) >= Double(h) * 0.25
        }
        // Neighbouring rows of one thick line count once.
        func count(_ v: [Bool]) -> Int { var n = 0; for i in v.indices where v[i] && (i == 0 || !v[i - 1]) { n += 1 }; return n }
        return Lines(across: count(rowLine), down: count(colLine))
    }

    /// 0…1 from ruled lines: a grid (3+ across and 2+ down) is a table; many lines across alone (a ruled list) half one.
    static func gridScore(_ l: Lines) -> Double {
        if l.across >= 3 && l.down >= 2 { return 1 }
        if l.across >= 5 && l.down >= 1 { return 0.7 }
        if l.across >= 5 { return 0.4 }
        return 0
    }

    /// The width the grey copy for `ruledLines` is made at.
    static let lineWidth = 360

    /// The table score kept for a photo: the writing's layout, helped by ruled lines — but ruled lines with no writing (tiles, a fence)
    /// are not a table. `grey`: the picture `lineWidth` wide; it is turned back by the writing's lean before its lines are looked for.
    static func score(boxes: [CGRect], grey: [UInt8], w: Int, h: Int) -> Double {
        let slope = boxes.isEmpty ? 0 : lean(boxes) * Double(h) / Double(max(w, 1))
        return score(boxes: boxes, lines: ruledLines(turned(grey, w: w, h: h, slope: slope), w: w, h: h))
    }

    /// The same, from lines already found.
    static func score(boxes: [CGRect], lines: Lines) -> Double {
        let lay = layoutScore(boxes), grid = gridScore(lines)
        guard boxes.count >= 6 else { return 0 }
        return min(1, max(lay, grid * 0.75) + (lay > 0 && grid > 0 ? 0.25 : 0))
    }
}
