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

    /// The same said in the app's other languages isn't counted yet: then no day is taken from it, instead of the one it's counted from.
    private static let elsewhere: [Rx] = {
        let month = #"(?:ene|janv|jan|jän|gen|feb|f[eé]v|mar|mär|abr|avr|apr|may|mai|mag|jun|juin|giu|jul|juil|lug|ago|ao[uû]t|aug|sep|set|oct|okt|out|ott|nov|d[eé]c|dic|dez|जनवरी|फ़रवरी|फरवरी|मार्च|अप्रैल|मई|जून|जुलाई|अगस्त|सितंबर|सितम्बर|अक्टूबर|अक्तूबर|नवंबर|नवम्बर|दिसंबर|दिसम्बर)"#
        let date = #"(?:\d{1,2}(?:\.|º|er)? ?(?:de )?"# + month + #"|"# + month + #"\p{L}* \d{1,2}|\d{1,2}[./]\d{1,2})"#, near = #"[^.,;:!?\n]{0,24}?"#
        func before(_ unit: String, _ rel: String) -> Rx { Rx.of(#"(?i)[\p{L}\p{N}]+ (?:"# + unit + #")(?!\p{L}) "# + near + #"(?<!\p{L})(?:"# + rel + #")"# + near + #"(?<![\p{L}\d])"# + date) }
        return [before("d[ií]as?|semanas?|mes(?:es)?|años?", "antes|despu[eé]s|desde|a partir|tras|siguientes?"), before("jours?|semaines?|mois|ans?|ann[eé]es?", "avant|apr[eè]s|[aà] partir|[aà] compter|depuis|suivant|d[eè]s"),
                before("tage?n?|wochen?|monate?n?|jahre?n?", "vor|nach|ab|seit"), before("giorn[oi]|settiman[ae]|mes[ei]|ann[oi]", "prima|dopo|a partire"), Rx.of(#"(?i)\bentro [\p{L}\p{N}]+ (?:giorn[oi]|settiman[ae]|mes[ei]|ann[oi]) d[ae]l+[’'a]? ?"# + date), before("dias?|semanas?|m[eê]s|meses|anos?", "antes|depois|ap[oó]s|a partir|desde|a contar"),
                Rx.of(#"(?:"# + date + #")\S*(?: से| के| की)? ?(?:ठीक )?[\p{L}\p{N}\p{M}]+ (?:दिन|दिनों|हफ़्ते|हफ्ते|सप्ताह|महीने|साल) (?:के )?(?:पहले|बाद|भीतर|अंदर)"#),
                Rx.of(#"\d{1,2} ?月 ?\d{1,2} ?[日号號]? ?(?:の|から|より)?[^。、\n]{0,4}[\d一二三四五六七八九十]+ ?(?:日|週間|か月|ヶ月|カ月|年)(?:間)?(?:前|後|以内)"#),
                Rx.of(#"\d{1,2} ?月 ?\d{1,2} ?[日号號]? ?(?:[的之以]?[前后後] ?[\d一二两三四五六七八九十]+ ?(?:天|日|周|週|个星期|星期|个月|年)|(?:的|之后|以后|起|算起|之後)*[^。，\n]{0,3}?[\d一二两三四五六七八九十]+ ?(?:天|日|周|週|个星期|星期|个月|年)(?:之?前|之?[后後]|以?[内內]))"#)]
    }()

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
        if !out.counted, elsewhere.contains(where: { $0.hit(out.text) }) { out.unclear = true }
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
