import Foundation

/// What the camera gets wrong on a receipt, put right before the receipt is read (26 Dec, owner: "$12.0šł", item codes
/// read as part of the name, a quantity column taken for the price), and the two numbers to choose between when the
/// lines and the printed total still disagree. Pure, so every rule is unit-tested; Android's ReceiptFix.kt is the same.
enum ReceiptFix {

    // MARK: OCR junk

    /// Letters a camera puts in place of a digit inside a price.
    private static let lookAlike: [Character: Character] = ["O": "0", "o": "0", "l": "1", "I": "1", "|": "1", "S": "5", "B": "8", "Z": "2"]

    /// A line as the receipt printed it: stray symbols after a price taken off, look-alike letters inside a price read as
    /// digits, a price cut short by junk given its missing cent, leading item codes and trailing tax flags dropped.
    /// Lines without a price are left exactly as they are (addresses and phone numbers keep every digit).
    static func clean(_ text: String) -> String {
        text.components(separatedBy: "\n").map(cleanLine).joined(separator: "\n")
    }

    static func cleanLine(_ raw: String) -> String {
        var s = raw
        // "$12.0šł", "12.5O", "3,4l": a price whose cents are letters or junk. Look-alikes become digits; anything else
        // after the first cent digit is dropped and the cent is completed with a 0, so the price is still read.
        s = replace(#"(?<![\w.,])([$€£₹¥]?\s?\d{1,6}[.,])([0-9OolI|SBZ]{1,2})([^\s\d.,$€£₹¥]*)"#, in: s) { g in
            let digits = String(g[2].map { lookAlike[$0] ?? $0 })
            // At least one real digit after the point: "1.Soup" is a numbered line, not a price.
            guard digits.allSatisfy(\.isNumber), g[2].contains(where: \.isNumber) else { return g[0] }
            let tail = g[3]
            // A real word after the number (a unit like "kg", "ea", "lb") is kept; junk (non-ASCII, symbols) goes.
            let junk = !tail.isEmpty && tail.unicodeScalars.contains { !$0.isASCII || !CharacterSet.alphanumerics.contains($0) }
            let cents = digits.count == 1 && (junk || g[2] != digits) ? digits + "0" : digits
            if digits == g[2] && !junk { return g[0] }
            return g[1] + cents + (junk ? "" : tail)
        }
        guard s.range(of: #"\d[.,]\d{2}\b"#, options: .regularExpression) != nil else { return raw }
        // A leading item code or barcode ("1234  1  Lorem ipsum  $12.00", "012345678905 MILK 2.99"): four digits or more,
        // or letters and digits like "SKU-48213", in front of the words. A quantity (1-3 digits) is never taken.
        s = s.replacingOccurrences(of: #"^\s*(?:#|sku\s*:?\s*|item\s*:?\s*)?(?:\d{4,14}|[A-Z]{1,4}-?\d{4,}[A-Z0-9-]*)\s+(?=(?:\d{1,3}\s+)?\S*[A-Za-zÀ-ÿ])"#,
                                   with: "", options: [.regularExpression, .caseInsensitive])
        // A barcode in the middle of a line ("MILK 2%  071234567890  3.49").
        s = s.replacingOccurrences(of: #"(?<=[A-Za-zÀ-ÿ%)])\s+\d{6,14}(?=\s)"#, with: "", options: .regularExpression)
        // A tax or food flag after the price ("2.99 F", "4.50 TX", "1.00 N*") isn't part of anything.
        s = s.replacingOccurrences(of: #"(\d[.,]\d{2})\s+(?:[A-Z]{1,2}\*?|\*)\s*$"#, with: "$1", options: .regularExpression)
        return s
    }

    private static func replace(_ pattern: String, in s: String, with f: ([String]) -> String) -> String {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return s }
        let ns = s as NSString
        var out = s
        for m in re.matches(in: s, range: NSRange(location: 0, length: ns.length)).reversed() {
            let groups = (0..<m.numberOfRanges).map { m.range(at: $0).location == NSNotFound ? "" : ns.substring(with: m.range(at: $0)) }
            out = (out as NSString).replacingCharacters(in: m.range, with: f(groups))
        }
        return out
    }

    // MARK: quantity × price

    /// "2 @ 3.49", "3 x $1.99", "2.31 lb @ 0.59/lb", "4 × 2,50": how many and the price of one.
    static func atPrice(_ line: String) -> (qty: Double, unit: Double)? {
        let p = #"(?<![\d.,])(\d{1,3}(?:[.,]\d{1,3})?)\s*(?:lb|lbs|kg|g|oz|ea|pcs?|st|stk)?\s*(?:@|x|X|×|\*)\s*[$€£₹¥]?\s?(\d{1,5}[.,]\d{2})\b"#
        guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)),
              let qr = Range(m.range(at: 1), in: line), let ur = Range(m.range(at: 2), in: line),
              let q = Double(line[qr].replacingOccurrences(of: ",", with: ".")), let u = Double(line[ur].replacingOccurrences(of: ",", with: ".")),
              q > 0, q < 1000, u > 0 else { return nil }
        return (q, u)
    }

    /// The words of a line with its "2 @ 3.49" part taken out.
    static func withoutAt(_ label: String) -> String {
        label.replacingOccurrences(of: #"(?<![\d.,])\d{1,3}(?:[.,]\d{1,3})?\s*(?:lb|lbs|kg|g|oz|ea|pcs?|st|stk)?\s*(?:@|x|X|×|\*)\s*(?:/\s*\w+)?"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"/\s*(lb|lbs|kg|oz|ea)\b"#, with: " ", options: [.regularExpression, .caseInsensitive])
            .replacingOccurrences(of: #"\s{2,}"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
    }

    /// A receipt whose one price per line was the price of ONE ("QTY 5  Duis aute  $5.60" means five at 5.60): when the lines
    /// only add up to the total that way, that is how they're read. Nothing changes when the lines already agree.
    static func unitPricesSettled(_ r: DataGrab.Receipt) -> DataGrab.Receipt {
        guard !DataGrab.agrees(r), r.lines.contains(where: { ($0.qty ?? 1) > 1 && $0.single }) else { return r }
        var t = r
        t.lines = r.lines.map { l in
            guard let q = l.qty, q > 1, l.single else { return l }
            return .init(name: l.name, qty: q, unit: l.amount, amount: ((l.amount * q) * 100).rounded() / 100)
        }
        t.items = t.lines.map { ($0.name, $0.amount) }
        if r.added { t.total = t.lines.map(\.amount).reduce(0, +) + (t.tax ?? 0) + (t.tip ?? 0) - t.off; return t }
        return DataGrab.agrees(t) ? t : r
    }

    // MARK: the two numbers

    /// When the lines and the printed total disagree: both numbers, so the person picks one with a tap.
    struct Mismatch: Equatable {
        var printed: Double        // what the receipt says the total is
        var fromLines: Double      // what the lines (plus tax and tip, minus discounts) come to
        var subtotalBacksPrinted: Bool   // the subtotal and tax add up to the printed total: a line was misread, not the total
    }

    static func mismatch(_ r: DataGrab.Receipt) -> Mismatch? {
        guard let t = r.total, t > 0, !r.lines.isEmpty, !DataGrab.agrees(r) else { return nil }
        let items = r.lines.map(\.amount).reduce(0, +)
        let lines = ((items - r.off + (r.tax ?? 0) + (r.tip ?? 0)) * 100).rounded() / 100
        guard abs(lines - t) > 0.02 else { return nil }
        let backed = r.subtotal.map { abs($0 + (r.tax ?? 0) + (r.tip ?? 0) - r.off - t) <= 0.02 || abs($0 + (r.tax ?? 0) + (r.tip ?? 0) - t) <= 0.02 } ?? false
        return Mismatch(printed: t, fromLines: lines, subtotalBacksPrinted: backed)
    }

    /// The total the card starts on: the printed one, unless nothing on the receipt says which is the total.
    static func suggested(_ m: Mismatch, added: Bool) -> Double { added ? m.fromLines : m.printed }
}
