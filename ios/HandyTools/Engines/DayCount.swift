import Foundation

/// "14 days from Nov 28", "3 days before December 5", "a week from tomorrow": the day that is meant, not the one it's counted from. (24 Dec: a to-do line
/// "return the drill, 14 days from Nov 28" became an event on 28 November.) What can't be counted for certain ("2 days before my flight", "a few days
/// after Dec 26", "Borrowed Nov 28, return within 14 days") is called unclear, and no day is set from it. English only; pure.
enum DayCount {
    struct Read { var text: String; var unclear = false; var counted = false }
    private static let NUM = #"(\d{1,3}|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fourteen|fifteen|twenty|thirty|sixty|ninety|the)"#
    private static let words = ["a": 1, "an": 1, "one": 1, "the": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10, "eleven": 11, "twelve": 12, "fourteen": 14, "fifteen": 15, "twenty": 20, "thirty": 30, "sixty": 60, "ninety": 90]
    private static let UNIT = #"(day|week|fortnight|month|year)s?"#
    private static let sure = Rx.of(#"(?i)(?<![\p{L}\d])(?:(?:within|no later than|exactly|up to|on|by) )?\#(NUM)[ -]\#(UNIT) (from|after|before|following|of) (?=\S)"#)
    private static let vague = Rx.of(#"(?i)(?<!\p{L})(?:(?:a )?(?:few|couple(?: of)?)|several|some|\d+ (?:working|business)|(?:two|three|five|ten) (?:working|business)) (?:day|week|month)s? (?:from|after|before) "#)
    private static let later = Rx.of(#"(?i)(?<!\p{L})(?:within \#(NUM) \#(UNIT)(?! of)|\#(NUM) \#(UNIT) later)\b"#)

    /// `text` (one line) with every counted day put as a date. `year`: written with its year, for an event; a reminder reads "January 2".
    static func read(_ text: String, now: Date = Date(), year: Bool = true, calendar: Calendar = .current) -> Read {
        var out = Read(text: text)
        for _ in 0..<4 {
            guard let m = sure.all(out.text).first(where: { !skip($0, out.text) }) else { break }
            let tail = String(out.text[m.range.upperBound...])
            guard let a = anchor(tail, now, calendar), let n = Int(m[1]) ?? words[m[1].lowercased()] else { out.unclear = out.unclear || Rx.of("(?i)before|after|from").hit(m[3]) && !["a", "an", "one"].contains(m[1].lowercased()); break }
            let back = m[3].lowercased() == "before", unit = m[2].lowercased(), k = back ? -n : n
            guard let d = calendar.date(byAdding: unit == "month" ? .month : unit == "year" ? .year : .day, value: unit == "week" ? 7 * k : unit == "fortnight" ? 14 * k : k, to: a.day) else { break }
            let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.calendar = calendar; f.timeZone = calendar.timeZone; f.dateFormat = year ? "MMMM d, yyyy" : "MMMM d"
            let end = out.text.index(m.range.upperBound, offsetBy: a.length)
            out.text = String(out.text[..<m.range.lowerBound]) + "on " + f.string(from: d) + String(out.text[end...]); out.counted = true
        }
        if vague.hit(out.text) || later.hit(out.text) && !dates(out.text).isEmpty { out.unclear = true }
        return out
    }
    /// "One pill a day before breakfast", "the day after tomorrow" and "two weeks of holiday" don't count from a day.
    private static func skip(_ m: Rx.Hit, _ s: String) -> Bool {
        let rel = m[3].lowercased(), tail = s[m.range.upperBound...].lowercased(), n = m[1].lowercased()
        if rel == "of" { return !m.value.lowercased().hasPrefix("within") }
        if n == "the", rel == "after", tail.hasPrefix("tomorrow") { return true }
        if ["a", "an", "the"].contains(n), rel == "before" || rel == "after", dates(String(tail.prefix(40))).isEmpty, !Rx.of(#"^(?:today|tomorrow)\b"#).hit(tail) { return true }
        return false
    }
    private static func dates(_ s: String) -> [NSTextCheckingResult] {
        guard let d = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return [] }
        return d.matches(in: s, range: NSRange(s.startIndex..., in: s)).filter { m in Range(m.range, in: s).map { Rx.of(#"(?i)\d|mon|tue|wed|thu|fri|sat|sun|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|today|tomorrow"#).hit(String(s[$0])) } ?? false }
    }
    /// The day it's counted from, and how much of `tail` says it ("the party on December 30").
    private static func anchor(_ tail: String, _ now: Date, _ cal: Calendar) -> (day: Date, length: Int)? {
        let today = cal.startOfDay(for: now)
        if let m = Rx.of(#"(?i)^(today|now|tomorrow)\b"#).find(tail) { return (cal.date(byAdding: .day, value: m[1].lowercased() == "tomorrow" ? 1 : 0, to: today)!, m.value.count) }
        if let m = Rx.of(#"(?i)^the (\d{1,2})(?:st|nd|rd|th)\b(?! of)"#).find(tail), let d = Int(m[1]), let next = cal.nextDate(after: today.addingTimeInterval(-1), matching: DateComponents(day: d), matchingPolicy: .strict) { return (next, m.value.count) }
        guard let f = dates(tail).first, let r = Range(f.range, in: tail), let found = f.date else { return nil }
        let lead = tail[..<r.lowerBound], said = String(tail[r])
        guard lead.count <= 32, !lead.contains(where: { ",.;:!?\n".contains($0) }), !Rx.of(#"(?i)\bto \p{L}+ .*\b(?:on|by) $"#).hit(String(lead)) else { return nil }
        // The clock stays in the sentence: only the day is replaced.
        var text = said; if let c = Rx.of(#"(?i),? ?(?:at |@ ?)?\d{1,2}(?::\d{2}) ?(?:[ap]m)?$|,? ?(?:at |@ ?)\d{1,2} ?(?:[ap]m)?$|,? ?\d{1,2} ?[ap]m$|,? at$"#).find(said) { text = String(said[..<c.range.lowerBound]) }
        guard !text.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        var day = cal.startOfDay(for: found)
        // Without a year it's the nearest one: "from Nov 28", said in December, was last month.
        if !Rx.of(#"\b(?:19|20)\d{2}\b"#).hit(text), !Rx.of(#"(?i)^(?:next |this |on )*(?:mon|tues?|wed(?:nes)?|thu(?:rs)?|fri|sat(?:ur)?|sun)(?:day)?$"#).hit(text.trimmingCharacters(in: .whitespaces)) {
            let c = cal.dateComponents([.month, .day], from: day), y = cal.component(.year, from: now)
            day = (y - 1...y + 1).compactMap { cal.date(from: DateComponents(year: $0, month: c.month, day: c.day)) }.min { abs($0.timeIntervalSince(today)) < abs($1.timeIntervalSince(today)) } ?? day
        }
        return (day, lead.count + text.count)
    }
}
