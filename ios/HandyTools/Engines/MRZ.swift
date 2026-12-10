import Foundation

/// The machine-readable lines at the bottom of a passport or ID card ("P<GBRSMITH<<JOHN…"), read exactly. Every
/// passport and most ID cards and visas carry them in the same places worldwide (ICAO 9303), each date with its own
/// check digit — so an expiry read here is either certain or not used. Pure, so it's unit-tested.
///
/// Camera text often reads "<" as "K", "«" or a space, and mixes O with 0: the lines are cleaned before reading, and a
/// date only counts when its check digit agrees.
enum MRZ {
    struct Reading: Equatable {
        enum Kind: String { case passport, idCard, visa, other }
        var kind: Kind
        var country: String
        var surname: String
        var givenNames: String
        var documentNumber: String
        var birth: DateComponents?
        var expiry: DateComponents
        /// The expiry as a date (the last moment of that day doesn't matter for reminders: noon, Gregorian, UTC).
        var expiryDate: Date? {
            var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!
            var e = expiry; e.hour = 12
            return c.date(from: e)
        }
    }

    /// nil unless the text holds machine-readable lines whose expiry date passes its check digit.
    static func read(_ text: String, now: Date = Date()) -> Reading? {
        let lines = candidates(text)
        // Passport / TD2: two lines of 44 or 36; ID card (TD1): three lines of 30.
        for (i, l) in lines.enumerated() {
            if l.count == 44 || l.count == 36, i + 1 < lines.count, lines[i + 1].count == l.count, let r = twoLine(l, lines[i + 1], now: now) { return r }
            if l.count == 30, i + 2 < lines.count, lines[i + 1].count == 30, lines[i + 2].count == 30, let r = threeLine(l, lines[i + 1], lines[i + 2], now: now) { return r }
        }
        // A second line alone (the first was cut off): still the expiry, if it checks out.
        for l in lines where l.count == 44 || l.count == 36 {
            if let e = date(l, at: 21, check: 27, future: true, now: now) {
                return Reading(kind: .other, country: field(l, 10, 3), surname: "", givenNames: "", documentNumber: field(l, 0, 9).replacingOccurrences(of: "<", with: ""),
                               birth: date(l, at: 13, check: 19, future: false, now: now), expiry: e)
            }
        }
        return nil
    }

    /// The check digit ICAO uses: weights 7, 3, 1; digits as themselves, A–Z as 10–35, "<" as 0.
    static func checkDigit(_ s: Substring) -> Int {
        let weights = [7, 3, 1]
        var sum = 0
        for (i, ch) in s.enumerated() {
            let v: Int
            if let d = ch.wholeNumberValue { v = d }
            else if let a = ch.asciiValue, a >= 65, a <= 90 { v = Int(a) - 55 }
            else { v = 0 }
            sum += v * weights[i % 3]
        }
        return sum % 10
    }

    // MARK: - private

    /// Lines that look machine-readable, cleaned of camera mistakes and padded/trimmed to their true length.
    private static func candidates(_ text: String) -> [String] {
        text.components(separatedBy: .newlines).compactMap { raw -> String? in
            var l = raw.uppercased().replacingOccurrences(of: "«", with: "<").replacingOccurrences(of: "‹", with: "<")
            l = l.replacingOccurrences(of: " ", with: "")
            // A run of "K"s is filler read wrongly ("<<<<" → "KKKK"); no name or number has three K's in a row.
            while let r = l.range(of: #"K{3,}"#, options: .regularExpression) {
                l.replaceSubrange(r, with: String(repeating: "<", count: l.distance(from: r.lowerBound, to: r.upperBound)))
            }
            guard l.count >= 28, l.filter({ $0 == "<" }).count >= 2 || l.hasPrefix("P") || l.hasPrefix("I") else { return nil }
            guard l.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "<") }) else { return nil }
            // Pad or trim to the nearest standard length when off by one or two.
            for n in [44, 36, 30] where abs(l.count - n) <= 2 {
                if l.count < n { l += String(repeating: "<", count: n - l.count) } else { l = String(l.prefix(n)) }
                break
            }
            return l
        }
    }

    private static func twoLine(_ a: String, _ b: String, now: Date) -> Reading? {
        guard let e = date(b, at: 21, check: 27, future: true, now: now) else { return nil }
        let kind: Reading.Kind = a.hasPrefix("P") ? .passport : a.hasPrefix("V") ? .visa : a.hasPrefix("I") || a.hasPrefix("A") || a.hasPrefix("C") ? .idCard : .other
        let (sur, given) = names(String(a.dropFirst(5)))
        return Reading(kind: kind, country: field(a, 2, 3), surname: sur, givenNames: given,
                       documentNumber: field(b, 0, 9).replacingOccurrences(of: "<", with: ""), birth: date(b, at: 13, check: 19, future: false, now: now), expiry: e)
    }

    private static func threeLine(_ a: String, _ b: String, _ c: String, now: Date) -> Reading? {
        guard let e = date(b, at: 8, check: 14, future: true, now: now) else { return nil }
        let (sur, given) = names(c)
        return Reading(kind: a.hasPrefix("P") ? .passport : .idCard, country: field(a, 2, 3), surname: sur, givenNames: given,
                       documentNumber: field(a, 5, 9).replacingOccurrences(of: "<", with: ""), birth: date(b, at: 0, check: 6, future: false, now: now), expiry: e)
    }

    /// "SMITH<<JOHN<PAUL<<<" → ("Smith", "John Paul").
    private static func names(_ s: String) -> (String, String) {
        let parts = s.components(separatedBy: "<<")
        func tidy(_ t: String) -> String {
            t.split(separator: "<").map { $0.prefix(1) + $0.dropFirst().lowercased() }.joined(separator: " ")
        }
        let sur = tidy(parts.first ?? "")
        let given = tidy(parts.dropFirst().first { !$0.replacingOccurrences(of: "<", with: "").isEmpty } ?? "")
        return (sur, given)
    }

    private static func field(_ s: String, _ at: Int, _ len: Int) -> String {
        guard s.count >= at + len else { return "" }
        let a = s.index(s.startIndex, offsetBy: at)
        return String(s[a..<s.index(a, offsetBy: len)])
    }

    /// A YYMMDD date with its check digit. O read for 0 is put right in number fields. Expiry years are this century;
    /// a birth year in the future is last century.
    private static func date(_ s: String, at: Int, check: Int, future: Bool, now: Date) -> DateComponents? {
        guard s.count > check else { return nil }
        let raw = field(s, at, 6).replacingOccurrences(of: "O", with: "0").replacingOccurrences(of: "I", with: "1")
            .replacingOccurrences(of: "S", with: "5").replacingOccurrences(of: "B", with: "8")
        let digitChar = field(s, check, 1).replacingOccurrences(of: "O", with: "0")
        guard raw.allSatisfy(\.isNumber), let cd = Int(digitChar), checkDigit(Substring(raw)) == cd,
              let yy = Int(raw.prefix(2)), let mm = Int(raw.dropFirst(2).prefix(2)), let dd = Int(raw.suffix(2)),
              (1...12).contains(mm), (1...31).contains(dd) else { return nil }
        var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!
        let thisYear = c.component(.year, from: now) % 100
        let year = future ? 2000 + yy : (yy > thisYear ? 1900 + yy : 2000 + yy)
        return DateComponents(year: year, month: mm, day: dd)
    }
}
