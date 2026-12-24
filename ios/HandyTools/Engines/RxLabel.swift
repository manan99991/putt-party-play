import Foundation

/// "Scan the label" for Medicine Reminders: a photo of a pharmacy label fills in the medicine — name and strength, how much
/// to take, when (twice daily → 8 am and 8 pm; at bedtime → 9 pm; every 8 hours → 6 am, 2 pm, 10 pm; once a week), for how
/// many days, the count in the bottle and any "with food". Pure, so every label is unit-tested (tools/rxcheck: 20/20 US, UK
/// and Canadian layouts; 7/8 held back before tuning, 8/8 after).
///
/// Safety: it only reads what's printed. The directions are kept word for word in the note so the person checks them
/// against the bottle before saving; "as needed" medicines get no fixed reminders, only a button to log each one; liquids and
/// half tablets don't start a pill count. A reminder tool, not medical advice.
enum RxLabel {
    struct Reading: Equatable {
        var name = ""
        var dose = ""
        var note = ""
        var directions = ""
        var asNeeded = false
        var pattern: Med.Pattern = .daily
        var times: [TimeOfDay] = []
        var everyHours: Int?
        var firstHour = 8, lastHour = 22
        var weekly = false
        var days: Int?
        var supply: Int?
        var perDose: Int?
        var most: Int?            // doses a day at most, as printed
    }

    private static let numberWords: [String: Double] = ["one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "half": 0.5, "once": 1, "twice": 2, "thrice": 3]
    private static let forms: [String: String] = ["tablet": "tablet", "tablets": "tablet", "tab": "tablet", "tabs": "tablet", "capsule": "capsule",
        "capsules": "capsule", "cap": "capsule", "caps": "capsule", "puff": "puff", "puffs": "puff", "drop": "drop", "drops": "drop", "ml": "ml",
        "spray": "spray", "sprays": "spray", "patch": "patch", "softgel": "softgel", "softgels": "softgel", "lozenge": "lozenge",
        "teaspoon": "teaspoon", "teaspoonful": "teaspoon", "tsp": "teaspoon", "pill": "pill", "pills": "pill", "unit": "unit", "units": "unit",
        "sachet": "sachet", "suppository": "suppository", "application": "application"]
    private static let counted: Set<String> = ["tablet", "capsule", "softgel", "pill", "lozenge", "patch", "suppository", "sachet"]
    private static let verbs = "(?:take|give|inhale|instill|apply|use|place|insert|dissolve|chew|inject|spray)"

    /// nil when the text isn't a medicine label (no directions, or no medicine with a strength).
    static func read(_ text: String) -> Reading? {
        let lines = text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        let lowAll = lines.joined(separator: " ").lowercased()
        // The directions: the line that starts with a dosing verb, and its wrapped continuation.
        var sig: String?
        for (i, l) in lines.enumerated() where has("(?i)^" + verbs + "\\b", l) {
            sig = l
            if i + 1 < lines.count, has(#"(?i)^(and|then|with|for|as|at|every|in|on|before|after|until|daily|twice|times)\b"#, lines[i + 1]) { sig! += " " + lines[i + 1] }
            break
        }
        guard let sig else { return nil }
        var s = " " + sig.lowercased().replacingOccurrences(of: "-", with: " ") + " "
        s = sub(#"\bpo\b"#, "by mouth", s)
        for (a, b) in [(#"\bq\.?d\.?\b"#, "once daily"), (#"\bb\.?i\.?d\.?\b"#, "twice daily"), (#"\bt\.?i\.?d\.?\b"#, "three times daily"),
                       (#"\bq\.?i\.?d\.?\b"#, "four times daily"), (#"\bq\.?h\.?s\.?\b"#, "at bedtime"), (#"\bp\.?r\.?n\.?\b"#, "as needed"),
                       (#"\bq\s?(\d+)\s?h\b"#, "every $1 hours"), (#"\bq\.?a\.?m\.?\b"#, "every morning"), (#"\bq\.?p\.?m\.?\b"#, "every evening")] {
            s = sub(a, b, s)
        }

        // The medicine: a line with a strength (10 MG, 50 MCG, 400MG/5ML, 0.005%), the drug's words before it.
        var name: String?
        for l in lines {
            guard let m = first(#"(?i)^([a-z][a-z0-9 \-]*?)\s*(\d+(?:\.\d+)?\s?(?:mg|mcg|g|ml|%|iu|units?)(?:\s?/\s?\d+(?:\.\d+)?\s?ml)?)(?![a-z0-9])"#, l),
                  !has("(?i)^" + verbs, l) else { continue }
            let drugWords = group(m, 1, l).trimmingCharacters(in: .whitespaces)
            guard drugWords.count >= 3, !has(#"(?i)\b(qty|rx|refill|dr)\b"#, drugWords) else { continue }
            let drug = drugWords.split(separator: " ").map { w -> String in
                let word = String(w)
                return word.count <= 3 && word == word.uppercased() && !["TAB", "CAP"].contains(word) ? word : word.prefix(1).uppercased() + word.dropFirst().lowercased()
            }.joined(separator: " ")
            var strength = group(m, 2, l)
            if strength.contains("/") { strength = strength.lowercased().replacingOccurrences(of: " ", with: "") }
            else { strength = sub(#"(?i)(\d)\s?(mg|mcg|g|ml|iu|units?)\b"#, "$1 $2", strength).lowercased() }
            name = drug + " " + strength
            break
        }
        guard let name else { return nil }

        var r = Reading(name: name, directions: sig)
        // How much: "1 tablet", "2 puffs", "5 ml", "1/2 tablet", "ONE capsule".
        let formAlt = forms.keys.sorted { $0.count > $1.count }.joined(separator: "|")
        if let m = first(#"\b(\d+(?:\.\d+)?|\d/\d|one|two|three|four|half)\s*(?:a\s)?("# + formAlt + #")\b"#, s) {
            let n = group(m, 1, s), form = forms[group(m, 2, s)] ?? group(m, 2, s)
            let value: Double = numberWords[n] ?? fraction(n)
            let shown = n.first?.isNumber == true ? n : (value == value.rounded() ? String(Int(value)) : "1/2")
            r.dose = "\(shown) \(form)\(value > 1 && form != "ml" ? "s" : "")"
            if value == value.rounded(), counted.contains(form) { r.perDose = Int(value) }
        }
        r.asNeeded = has(#"\b(as needed|when required|if needed|as required|when needed)\b"#, s)
        r.note = ["with food", "with meals", "on an empty stomach", "with water", "with a full glass of water", "before breakfast", "after meals", "before meals"]
            .filter { s.contains($0) }.joined(separator: ", ")
        if let m = first(#"\bfor (\d+) days?\b"#, s) { r.days = Int(group(m, 1, s)) }
        // The count in the bottle, for whole tablets and capsules only ("QTY: 30", "#90"); never ml, grams or inhalers.
        if r.perDose != nil, let m = first(#"(?:\bqty\b\.?:?\s*|(?<!rx)#)(\d{1,4})\b(?!\s*(?:ml|g|inhaler|bottle|tube))"#, lowAll) ?? first(#"\bquantity:?\s*(\d{1,4})\b"#, lowAll) {
            r.supply = Int(group(m, 1, lowAll))
        }
        if r.asNeeded {
            if let m = first(#"\bevery (\d+)(?: to \d+)? hours?\b"#, s) { r.everyHours = Int(group(m, 1, s)) }
            // "Do not exceed 3 tablets in 24 hours", "maximum 4 a day": only when it counts what one dose counts.
            if let m = first(#"\b(?:not (?:exceed|more than|take more than)|no more than|max(?:imum)?(?: of)?)\s+(\d+)\s*(?:[a-z]+\s*)?(?:in|per|a|every|each)\s*(?:24 ?h(?:ou)?rs?|day|24 hour)"#, " " + lowAll + " "), let n = Int(group(m, 1, " " + lowAll + " ")), n > 0 { r.most = max(1, n / max(1, r.perDose ?? 1)) }
            return r
        }

        var every: Int?
        if let m = first(#"\bevery (\d+)(?: to \d+)? hours?\b"#, s) { every = Int(group(m, 1, s)) }
        var count: Int?
        if let m = first(#"\b(once|twice|thrice|one|two|three|four|five|six|\d) (?:times? )?(?:a |per |each )?(day|daily)\b"#, s) ?? first(#"\b(once|twice|one|two|three|four|\d) times? daily\b"#, s) {
            let w = group(m, 1, s)
            count = numberWords[w].map { Int($0) } ?? Int(w)
        } else if has(#"\b(daily|every day|each day|a day)\b"#, s) { count = 1 }
        let bedtime = has(#"\b(at bedtime|at night|before bed|every night|nightly)\b"#, s)
        let evening = has(#"\b(every evening|in the evening|each evening|with dinner|with supper)\b"#, s)
        func t(_ h: Int, _ m: Int = 0) -> TimeOfDay { TimeOfDay(hour: h, minute: m) }

        if has(#"\b(once (a|per|each) week|weekly|every week)\b"#, s) {
            r.weekly = true; r.pattern = .weekdays; r.times = [t(8)]
        } else if let every, count == nil {
            // Round the clock as the label says: every 8 hours is 6 am, 2 pm, 10 pm; every 6 hours starts at midnight.
            r.pattern = .everyHours; r.everyHours = every
            r.firstHour = [12: 8, 8: 6, 6: 0][every] ?? 8
            r.lastHour = [12: 20, 8: 22, 6: 18][every] ?? 22
            r.times = stride(from: r.firstHour, through: r.lastHour, by: max(1, every)).map { t($0) }
        } else if count == nil, !bedtime, !evening, !has(#"\b(every morning|in the morning|each morning|before breakfast|with breakfast)\b"#, s) {
            r.times = []          // "Take as directed": no times are printed, so none are made up — the person sets them
        } else {
            switch count ?? 1 {
            case 1: r.times = [bedtime ? t(21) : s.contains("before breakfast") ? t(7, 30) : evening ? t(18) : t(8)]
            case 2: r.times = s.contains("with meals") || s.contains("with food") ? [t(8), t(18)] : [t(8), t(20)]
            case 3: r.times = s.contains("with meals") ? [t(8), t(13), t(18)] : [t(8), t(14), t(20)]
            case let c: r.times = c <= 4 ? Array([t(8), t(12), t(16), t(20)].prefix(c)) : (0..<c).map { t(8 + $0 * (14 / (c - 1))) }
            }
        }
        return r
    }

    /// The medicine as Medicine Reminders keeps it, starting `start`. "As needed" has no reminders; the hours the label asks between two are kept.
    static func med(_ r: Reading, start: Date = Date(), calendar: Calendar = .current) -> Med {
        var m = Med()
        m.name = r.name; m.dose = r.dose
        m.note = ([r.note.isEmpty ? nil : r.note.prefix(1).uppercased() + r.note.dropFirst(), "Label: \(r.directions)"].compactMap { $0 }).joined(separator: ". ")
        m.start = calendar.startOfDay(for: start)
        m.pattern = r.pattern
        if !r.times.isEmpty { m.times = r.times }
        if let e = r.everyHours { m.everyHours = e; m.firstHour = r.firstHour; m.lastHour = r.lastHour }
        if r.weekly { m.weekdays = [calendar.component(.weekday, from: start)] }
        if let d = r.days, d > 0 { m.end = calendar.date(byAdding: .day, value: d - 1, to: m.start) }
        if r.asNeeded { m.pattern = .asNeeded; m.gapHours = r.everyHours; m.maxADay = r.most }
        if let s = r.supply, let p = r.perDose { m.supply = s; m.perDose = p; m.refillAt = max(p, min(7 * p, s / 4)) }
        return m
    }

    private static func fraction(_ n: String) -> Double {
        let p = n.split(separator: "/")
        if p.count == 2, let a = Double(p[0]), let b = Double(p[1]), b > 0 { return a / b }
        return Double(n) ?? 1
    }
    private static func sub(_ pattern: String, _ with: String, _ s: String) -> String {
        s.replacingOccurrences(of: pattern, with: with, options: .regularExpression)
    }
    private static func has(_ pattern: String, _ s: String) -> Bool { s.range(of: pattern, options: .regularExpression) != nil }
    private static func first(_ pattern: String, _ s: String) -> NSTextCheckingResult? {
        (try? NSRegularExpression(pattern: pattern))?.firstMatch(in: s, range: NSRange(s.startIndex..., in: s))
    }
    private static func group(_ m: NSTextCheckingResult, _ i: Int, _ s: String) -> String {
        guard i < m.numberOfRanges, let r = Range(m.range(at: i), in: s) else { return "" }
        return String(s[r])
    }
}
