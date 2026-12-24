import Foundation

/// What in a message can be acted on straight away: a day to be reminded of, a place to go to, a number to call. Found by the phone's own reader of dates,
/// addresses and numbers, in any language it knows; nothing is sent. Only what is certain: a day that's still to come, a whole address, a whole number.
struct FoundInWords: Equatable, Sendable {
    /// When to remind: the time written there, or nine in the morning of that day when no certain time is.
    var day: Date?
    var hasTime = false
    var address: String?, phone: String?

    static func of(_ text: String, now: Date = Date(), calendar: Calendar = .current) -> FoundInWords {
        var f = FoundInWords(); let t = String(text.prefix(4000)), all = NSRange(t.startIndex..., in: t)
        guard let d = try? NSDataDetector(types: NSTextCheckingResult.CheckingType([.date, .address, .phoneNumber]).rawValue) else { return f }
        for m in d.matches(in: t, range: all) {
            guard let r = Range(m.range, in: t) else { continue }
            let said = String(t[r])
            switch m.resultType {
            case .address where f.address == nil && said.contains(where: \.isNumber) && said.contains(where: \.isLetter): f.address = said.replacingOccurrences(of: "\n", with: ", ")
            case .phoneNumber where f.phone == nil: if let p = m.phoneNumber, p.filter(\.isNumber).count >= 7 { f.phone = p }
            case .date where f.day == nil:
                // A time alone ("at 7:30") names no day; a day alone gets the morning.
                guard let when = m.date, namesDay(said) else { continue }
                if surelyTimed(said) { f.day = when; f.hasTime = true } else { f.day = calendar.date(bySettingHour: 9, minute: 0, second: 0, of: when) }
                if let x = f.day, x <= now { f.day = nil; f.hasTime = false }
            default: break
            }
        }
        return f
    }
    /// More than an hour and minutes: letters that aren't am or pm, or a day and a month in figures.
    private static func namesDay(_ s: String) -> Bool {
        let letters = Rx.of(#"(?i)\b(?:at|um|à|a las|alle|às|[ap]\.?m\.?|uhr|h)\b|[^\p{L}]"#).replace(s, "")
        return letters.count >= 2 || Rx.of(#"\d{1,4}[/.\-]\d{1,2}(?:[/.\-]\d{1,4})?"#).hit(s) && !Rx.of(#"^\s*\d{1,2}[:.]\d\d\s*$"#).hit(s)
    }
    /// Only a time that can't be the other half of the day: with am or pm, or from 13 on. "7:30" for a dinner could be read as the morning.
    private static func surelyTimed(_ s: String) -> Bool { Rx.of(#"(?i)\d ?[ap]\.?m\b|\b(?:1[3-9]|2[0-3])(?:[:.h]\d\d| ?uhr\b)"#).hit(s) }
}
