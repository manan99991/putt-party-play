import CoreGraphics
import Foundation

/// A card, phone or bank number the reader brought back in pieces: "4111" "1111" "1111" "1111", "(312)" "555 0199", or the end of an IBAN on
/// the next line. Alone each piece looks harmless and stayed readable; together they are one number, and all of it is hidden.
enum SplitNumbers {
    /// Which of these lines belong to such a number. Boxes are 0 to 1, from the top left.
    static func parts(_ lines: [(text: String, box: CGRect)]) -> Set<Int> {
        guard lines.count > 1 else { return [] }
        // Rows, each from left to right.
        var rows: [[Int]] = []
        for i in lines.indices.sorted(by: { lines[$0].box.midY < lines[$1].box.midY }) {
            if let r = rows.last?.first, abs(lines[r].box.midY - lines[i].box.midY) < 0.5 * min(lines[r].box.height, lines[i].box.height) { rows[rows.count - 1].append(i) } else { rows.append([i]) }
        }
        rows = rows.map { $0.sorted { lines[$0].box.minX < lines[$1].box.minX } }
        // Runs of pieces that stand close together: a price far to the right isn't part of the number.
        var runs: [[Int]] = []
        for row in rows {
            var run: [Int] = []
            for i in row {
                if let l = run.last, lines[i].box.minX - lines[l].box.maxX > 3.5 * max(lines[l].box.height, lines[i].box.height) { runs.append(run); run = [] }
                run.append(i)
            }
            runs.append(run)
        }
        var out = Set<Int>()
        for (k, run) in runs.enumerated() {
            if run.count > 1 { out.formUnion(hits(run, lines)) }
            // The number goes on under it: the next run starts near the same place, one line down.
            for next in runs[(k + 1)...].prefix(4) {
                let a = lines[run[0]].box, b = lines[next[0]].box, h = max(a.height, b.height)
                guard b.minY > a.midY, b.minY - a.maxY < 1.2 * h, b.minX < lines[run[run.count - 1]].box.maxX, lines[next[next.count - 1]].box.maxX > a.minX else { continue }
                let two = hits(run + next, lines)
                if !two.isDisjoint(with: run), !two.isDisjoint(with: next) { out.formUnion(two) }
            }
        }
        return out
    }

    private static let forms = [
        #"(?<![\d.,])(?:\d{4}[ -]*){3}\d{1,7}(?![\d]|[.,]\d)"#,                                             // a card in fours
        #"(?<![\d.,])3[47]\d{2}[ -]*\d{6}[ -]*\d{5}(?![\d]|[.,]\d)"#,                                       // American Express
        #"(?<![\d.,])(?:\+?\d{1,3}[ .-]*)?\(?\d{3}\)?[ .-]*\d{3}[ .-]*\d{4}(?![\d]|[.,]\d)"#,               // a North American phone
        #"\+\d{1,3}[ .-]*(?:\(?\d{1,4}\)?[ .-]*){2,5}\d{2,4}(?![\d]|[.,]\d)"#,                             // any phone with its country
        #"(?<![\d.,])\(?0\d{2,4}\)?[ .-]*\d{3,4}[ .-]*\d{3,4}(?![\d]|[.,]\d)"#,                             // a phone with its 0
        #"\b[A-Z]{2}\d{2}(?: *[A-Z0-9]{4}){2,7}(?: *[A-Z0-9]{1,3})?(?![A-Z0-9])"#,                          // an IBAN
        #"(?<!\d)\d{3}[ -]*\d{2}[ -]*\d{4}(?!\d)"#,                                                       // a social security number
    ].compactMap { try? NSRegularExpression(pattern: $0) }

    /// The pieces a number found in the joined words runs over, when it runs over more than one.
    private static func hits(_ run: [Int], _ lines: [(text: String, box: CGRect)]) -> Set<Int> {
        var all = "", spans: [(Int, NSRange)] = []
        for i in run {
            if !all.isEmpty { all += " " }
            let from = (all as NSString).length; all += lines[i].text
            spans.append((i, NSRange(location: from, length: (lines[i].text as NSString).length)))
        }
        var out = Set<Int>()
        for f in forms { for m in f.matches(in: all, range: NSRange(location: 0, length: (all as NSString).length)) {
            let on = spans.filter { NSIntersectionRange($0.1, m.range).length > 0 }.map(\.0)
            if on.count > 1 { out.formUnion(on) }
        } }
        return out
    }
}
