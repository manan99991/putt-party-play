import Foundation

/// A number a person types: a price, a quantity, miles. One reader for the whole app. 22 Dec: Invoices, Price List and
/// Business Miles each had their own, which read "1,200" as 1.20 and "1.234,56" as 1.23, and a price was put back in its box
/// with six digits only (12,345.67 came back as 12,345.7).
enum Amount {
    /// nil when there's no number in it. With both marks, the last one is the decimal mark. One mark followed by exactly three
    /// digits is read the way this phone's region writes numbers ("1,200" is twelve hundred in the US, 1.2 in Germany).
    static func parse(_ text: String, locale: Locale = .current) -> Double? {
        // Digits of any script ("१२०"), then only digits and the two marks.
        let plain = String(text.compactMap { c -> Character? in
            if let n = c.wholeNumberValue, c.isNumber, n < 10 { return Character(String(n)) }
            return ".,".contains(c) ? c : nil
        })
        let s = plain.trimmingCharacters(in: CharacterSet(charactersIn: ".,"))
        // ".5" is a half.
        guard s.contains(where: \.isNumber) else { return nil }
        let lead = plain.first.map { ".,".contains($0) } == true && !s.contains(where: { ".,".contains($0) })
        if lead { return Double("0." + s) }
        guard let last = s.lastIndex(where: { ".,".contains($0) }) else { return Double(s) }
        let mark = s[last], marks = s.filter { ".,".contains($0) }
        let head = String(s[..<last].filter(\.isNumber)), tail = String(s[s.index(after: last)...])
        let decimal: Bool
        if Set(marks).count == 2 { decimal = true }
        else if marks.count > 1 { decimal = false }                    // 1,234,567
        else if tail.count != 3 || head == "0" { decimal = true }      // 4,50   0,125
        else { decimal = String(mark) == (locale.decimalSeparator ?? ".") }
        return Double(decimal ? head + "." + tail : head + tail)
    }

    /// The number as a person would type it here, every digit kept: 12345.67 → "12345.67" (or "12345,67").
    static func typed(_ v: Double, locale: Locale = .current) -> String {
        let f = NumberFormatter(); f.locale = locale; f.numberStyle = .decimal; f.usesGroupingSeparator = false
        f.minimumFractionDigits = 0; f.maximumFractionDigits = 4
        return f.string(from: NSNumber(value: v)) ?? String(v)
    }
}
