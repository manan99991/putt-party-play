import Foundation

/// What in a message can be acted on straight away: a day to be reminded of, a place to go to, a number to call. Found by the phone's own reader of dates,
/// addresses and numbers, in any language it knows; nothing is sent. Only what is certain: a day that's still to come, a whole address, a whole number.
/// A time that isn't in the text is never put there, and one that could be morning or evening is asked about.
struct FoundInWords: Equatable, Sendable {
    enum Clock: Equatable, Sendable {
        /// The words give no time.
        case none
        /// "7:30", and nothing says which half of the day.
        case either(hour: Int, minute: Int)
        case sure(hour: Int, minute: Int)
    }
    /// The day itself, at midnight.
    var day: Date?
    var clock = Clock.none
    var address: String?, phone: String?

    /// The day at that time.
    func at(_ hour: Int, _ minute: Int, _ calendar: Calendar = .current) -> Date? { day.flatMap { calendar.date(bySettingHour: hour, minute: minute, second: 0, of: $0) } }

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
                if let when = m.date, namesDay(said), calendar.startOfDay(for: when) >= calendar.startOfDay(for: now) { f.day = calendar.startOfDay(for: when) }
            default: break
            }
        }
        guard f.day != nil else { return f }
        f.clock = clock(t)
        // Today, and the hour has gone: nothing to remind of.
        if case .sure(let h, let m) = f.clock, let x = f.at(h, m, calendar), x <= now { f.day = nil; f.clock = .none }
        return f
    }
    /// More than an hour and minutes: letters that aren't am or pm, or a day and a month in figures.
    private static func namesDay(_ s: String) -> Bool {
        let letters = Rx.of(#"(?i)\b(?:at|um|à|a las|alle|às|[ap]\.?m\.?|uhr|h)\b|[^\p{L}]"#).replace(s, "")
        return letters.count >= 2 || Rx.of(#"\d{1,4}[/.\-]\d{1,2}(?:[/.\-]\d{1,4})?"#).hit(s) && !Rx.of(#"^\s*\d{1,2}[:.]\d\d\s*$"#).hit(s)
    }

    /// The first time in the words, and whether its half of the day is certain: am or pm beside it, an hour from 13 on, or a word that says it (dinner, tonight, breakfast).
    static func clock(_ text: String) -> Clock {
        let low = text.lowercased()
        guard let hit = Rx.of(#"(?<![\d:.,/\-$€£¥₹])(\d{1,2})(?:[:.h](\d\d))? ?(a\.?m\b\.?|p\.?m\b\.?|uhr|o'clock|h\b|時|点|點|बजे)?(?![\d/,%\-])"#).all(low).first(where: { h in
            // "3.10" may be a day and a month, "10.50 €" a price: with a dot it's a time only when am, pm or Uhr stands beside it.
            (!h[3].isEmpty || !h[2].isEmpty && !h.value.contains(".")) && (Int(h[1]) ?? 99) <= 24 && (Int(h[2]) ?? 0) < 60
        }), var hour = Int(hit[1]) else { return .none }
        let minute = Int(hit[2]) ?? 0, half = hit[3].prefix(1)
        if half == "p" { return hour > 12 ? .sure(hour: hour, minute: minute) : .sure(hour: hour % 12 + 12, minute: minute) }
        if half == "a" { return .sure(hour: hour % 12, minute: minute) }
        if hour == 24 { hour = 0 }
        if hour >= 13 || hour == 0 { return .sure(hour: hour, minute: minute) }
        let evening = Rx.of(evenings).hit(low), morning = Rx.of(mornings).hit(low)
        if evening != morning { return .sure(hour: evening ? hour % 12 + 12 : hour, minute: minute) }
        return .either(hour: hour, minute: minute)
    }
    // Parts of the day, in the app's nine languages. A closed set, so a list is right here.
    private static let evenings = #"\b(?:dinner|tonight|evening|this afternoon|afternoon|supper|cena|esta noche|esta tarde|noche|tarde|d[iî]ner|ce soir|soir|apr[eè]s-midi|abendessen|heute abend|abend|abends|nachmittag|stasera|sera|pomeriggio|jantar|esta noite|noite)\b|晩|夜|夕方|午後|ディナー|晚|今晚|下午|रात|शाम|डिनर"#
    private static let mornings = #"\b(?:breakfast|morning|brunch|desayuno|por la mañana|de la mañana|petit[- ]d[eé]jeuner|matin|fr[uü]hst[uü]ck|morgens|vormittag|colazione|mattina|mattino|caf[eé] da manh[aã]|da manh[aã])\b|朝|午前|早餐|早上|上午|सुबह|नाश्ता"#
}
