import Foundation
import CoreGraphics
import UIKit

/// Reads a photo of a price list, menu or price board into items with prices, so the list isn't typed in by hand.
/// On the phone only (Apple's text reader). Nothing is added until the person has looked at it.
enum PriceRead {
    struct Found: Identifiable, Equatable {
        var id = UUID()
        var name: String
        var price: Double
        var unit = ""
    }
    struct Page {
        var items: [Found]
        /// "$", "€"… as printed, when the page shows one.
        var symbol: String?
    }

    static func read(_ image: UIImage) -> Page { read(DocEngine.recognize(image)) }

    static func read(_ lines: [DocEngine.OCRLine]) -> Page {
        let rows = inRows(lines)
        // A bare "12" is only a price when it stands in its own column, or when the whole page prints prices that way.
        let strict = items(rows, bare: false)
        let out = strict.isEmpty ? items(rows, bare: true) : strict
        let all = lines.map(\.text).joined(separator: " ")
        return Page(items: out, symbol: symbols.first { all.contains($0) })
    }

    // MARK: Rows

    /// Pieces of text on the same printed line, left to right.
    static func inRows(_ lines: [DocEngine.OCRLine]) -> [[DocEngine.OCRLine]] {
        var rows: [[DocEngine.OCRLine]] = []
        for l in lines.sorted(by: { $0.box.midY < $1.box.midY }) {
            // Against the piece nearest to it sideways: a photo held slightly crooked climbs along the line.
            if let r = rows.indices.last(where: { i in
                guard let near = rows[i].min(by: { abs($0.box.midX - l.box.midX) < abs($1.box.midX - l.box.midX) }) else { return false }
                return abs(near.box.midY - l.box.midY) < 0.55 * min(near.box.height, l.box.height)
            }) { rows[r].append(l) } else { rows.append([l]) }
        }
        return rows.map { $0.sorted { $0.box.minX < $1.box.minX } }
    }

    private static func items(_ rows: [[DocEngine.OCRLine]], bare: Bool) -> [Found] {
        var out: [Found] = []
        var above: DocEngine.OCRLine?      // a line with a name and no price yet
        for row in rows {
            var name = "", last: Found?, tookOne = false, sizes = 1
            for piece in row {
                let alone = row.count > 1 && !name.isEmpty
                guard let hit = price(in: piece.text, bareAllowed: bare || alone) else {
                    name = (name + " " + piece.text).trimmingCharacters(in: .whitespaces); last = nil; sizes = 1; continue
                }
                var label = clean(name + " " + hit.before)
                if !isName(label), let l = last {           // "Latte 3.50 4.50": two sizes on one line
                    sizes += 1; label = "\(l.name) (\(sizes))"
                } else if !isName(label), !tookOne, let a = above, let first = row.first,
                          first.box.minY - a.box.maxY < 1.2 * a.box.height {   // the price printed under its name
                    label = clean(a.text)
                }
                if isName(label), hit.value > 0, !isTotal(label) {
                    let u = unit(in: label)
                    let f = Found(name: u.name, price: hit.value, unit: hit.unit.isEmpty ? u.unit : hit.unit)
                    out.append(f); tookOne = true
                    if last == nil { last = f }
                }
                name = ""
            }
            above = !tookOne && row.count == 1 ? row[0] : nil
        }
        return out
    }

    // MARK: One price

    static let symbols = ["$", "€", "£", "¥", "₹"]
    private static let unitWords: [(String, String)] = [
        ("sq\\.? ?ft|square foot|ft²|ft2", "per sq ft"), ("m²|m2|sqm", "per m²"), ("hours?|hrs?|h", "per hour"), ("days?", "per day"),
        ("visits?", "per visit"), ("items?", "per item"), ("miles?|mi", "per mile"), ("each|ea\\.?", "each"),
    ]

    /// The price a piece of text ends with, what stands before it, and its unit ("$85/hr").
    static func price(in text: String, bareAllowed: Bool) -> (before: String, value: Double, unit: String)? {
        var t = text.trimmingCharacters(in: .whitespaces)
        var unit = ""
        for (w, u) in unitWords {
            let lead = u == "each" ? "(?:/|per |a )?\\s*" : "(?:/|per |an? )\\s*"
            if let r = t.range(of: "(?<=\\d)[\\s€£]*" + lead + "(?:" + w + ")$", options: [.regularExpression, .caseInsensitive]) {
                let cut = String(t[r])
                unit = u; t = String(t[..<r.lowerBound]) + cut.filter { "€£".contains($0) }
                break
            }
        }
        let number = "\\d{1,3}(?: \\d{3})+,\\d{2}|\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?"
        guard let r = t.range(of: "(?:[$€£¥₹]\\s*)?(?:" + number + ")(?:\\s*[$€£¥₹]|[.,]-)?$", options: .regularExpression) else { return nil }
        let raw = String(t[r]), before = String(t[..<r.lowerBound])
        // "A4", "2025-12", "Mo-Fr 9:30", "-5.00", "(630) 555-0100" are not prices.
        if let c = before.last, c.isLetter || c.isNumber || "-–:/+#(".contains(c) && !before.hasSuffix(" -") && !before.hasSuffix(" –") { return nil }
        let marked = raw.contains { "$€£¥₹".contains($0) } || raw.hasSuffix(",-") || raw.hasSuffix(".-")
        let digits = raw.filter { "0123456789.,".contains($0) }.trimmingCharacters(in: CharacterSet(charactersIn: ".,"))
        let cents = digits.range(of: "[.,]\\d{2}$", options: .regularExpression) != nil
        let lead = before.trimmingCharacters(in: .whitespaces)
        let dotted = lead.hasSuffix("..") || lead.hasSuffix("…")
        // A bare number that is a year, starts with 0 or follows another number (a phone number) is not a price.
        let plausible = digits.count <= 5 && !digits.hasPrefix("0") && lead.last?.isNumber != true
            && digits.range(of: "^(19|20)\\d{2}$", options: .regularExpression) == nil
        guard marked || cents || dotted || (bareAllowed && plausible) else { return nil }
        guard let v = value(digits) else { return nil }
        return (before, v, unit)
    }

    /// "1,200" and "1.200" are twelve hundred; "4,50" and "4.50" are four and a half.
    static func value(_ s: String) -> Double? {
        guard let i = s.lastIndex(where: { ".,".contains($0) }) else { return Double(s) }
        let tail = String(s[s.index(after: i)...])
        let whole = String(s[..<i].filter(\.isNumber))
        return tail.count == 3 ? Double(whole + tail) : Double(whole + "." + tail)
    }

    // MARK: Names

    static func clean(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "[.…·_]{2,}|…", with: " ", options: .regularExpression)
        t = t.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        return t.trimmingCharacters(in: CharacterSet(charactersIn: " -–—:•*·|=>~,.@"))
    }
    private static func isName(_ s: String) -> Bool { s.filter(\.isLetter).count >= 2 }
    private static func isTotal(_ s: String) -> Bool {
        s.range(of: "^(sub ?-?total|grand total|total|tax|vat|tip|change|balance|amount due)\\b", options: [.regularExpression, .caseInsensitive]) != nil
    }
    /// "Labour (per hour)" keeps its unit in the unit, not in the name.
    private static func unit(in s: String) -> (name: String, unit: String) {
        for (w, u) in unitWords {
            let lead = u == "each" ? "(?:per )?" : "per "
            if let r = s.range(of: "[\\s,(-]+" + lead + "(?:" + w + ")\\)?$", options: [.regularExpression, .caseInsensitive]) {
                let n = clean(String(s[..<r.lowerBound]))
                if isName(n) { return (n, u) }
            }
        }
        return (s, "")
    }

    // MARK: Against the list there already is

    enum Match: Equatable { case new, same, changed(from: Double) }
    static func match(_ f: Found, in items: [PriceList.Item]) -> (Match, UUID?) {
        func key(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
        guard let i = items.first(where: { key($0.name) == key(f.name) && (f.unit.isEmpty || $0.unit.isEmpty || $0.unit == f.unit) }) else { return (.new, nil) }
        return (abs(i.price - f.price) < 0.005 ? .same : .changed(from: i.price), i.id)
    }
}
