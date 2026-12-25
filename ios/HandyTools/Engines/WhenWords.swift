import Foundation

/// "last summer", "im März 2024", "去年": the time in a search, in the app's nine languages, and the words that are left. Pure.
enum WhenWords {
    private static let rel: [(String, String)] = [
        ("today", "today|hoy|aujourd'hui|aujourd’hui|heute|oggi|hoje|आज|今日|今天"),
        ("yesterday", "yesterday|ayer|hier|gestern|ieri|ontem|昨日|昨天"),
        ("lastweek", "last week|la semana pasada|semana pasada|la semaine dernière|semaine dernière|letzte woche|letzter woche|la settimana scorsa|settimana scorsa|semana passada|पिछले हफ़्ते|पिछले हफ्ते|先週|上周|上星期"),
        ("thisweek", "this week|esta semana|cette semaine|diese woche|questa settimana|इस हफ़्ते|इस हफ्ते|今週|本周|这周"),
        ("lastmonth", "last month|el mes pasado|mes pasado|le mois dernier|mois dernier|letzten monat|letzter monat|il mese scorso|mese scorso|mês passado|पिछले महीने|先月|上个月"),
        ("thismonth", "this month|este mes|ce mois-ci|ce mois|diesen monat|questo mese|este mês|इस महीने|今月|这个月|本月"),
        ("lastyear", "last year|el año pasado|año pasado|l'année dernière|l’année dernière|année dernière|letztes jahr|letzten jahres|l'anno scorso|l’anno scorso|anno scorso|ano passado|पिछले साल|去年|昨年"),
        ("thisyear", "this year|este año|cette année|dieses jahr|quest'anno|quest’anno|este ano|इस साल|今年"),
        ("spring", "last spring|la primavera pasada|primavera pasada|printemps dernier|letzten frühling|letztes frühjahr|primavera scorsa|primavera passada|पिछले वसंत|去年春天|去年の春|昨春"),
        ("summer", "last summer|el verano pasado|verano pasado|été dernier|letzten sommer|estate scorsa|verão passado|पिछली गर्मी|पिछली गर्मियों|去年夏天|去年の夏|昨夏"),
        ("autumn", "last autumn|last fall|el otoño pasado|otoño pasado|automne dernier|letzten herbst|autunno scorso|outono passado|पिछले पतझड़|去年秋天|去年の秋|昨秋"),
        ("winter", "last winter|el invierno pasado|invierno pasado|hiver dernier|letzten winter|inverno scorso|inverno passado|पिछली सर्दी|पिछली सर्दियों|去年冬天|去年の冬|昨冬"),
    ]
    /// Each language's month names, long ones first, kept once.
    private static let months: [(name: String, month: Int)] = ["en", "es", "fr", "de", "it", "pt", "hi"].flatMap { l -> [(String, Int)] in
        let f = DateFormatter(); f.locale = Locale(identifier: l)
        return (f.monthSymbols.enumerated().map { ($1.lowercased(), $0 + 1) }) + (f.standaloneMonthSymbols.enumerated().map { ($1.lowercased(), $0 + 1) })
    }.sorted { $0.0.count > $1.0.count }.map { (name: $0.0, month: $0.1) }

    static func read(_ q: String, now: Date = Date(), calendar: Calendar = .current) -> (when: DateInterval?, rest: String) {
        var s = " " + q.lowercased() + " "
        func take(_ p: String) -> Bool {
            // In scripts without spaces a word needs no room around it.
            let wide = p.unicodeScalars.contains { $0.value > 0x2E80 }, pat = wide ? NSRegularExpression.escapedPattern(for: p) : "(?<![\\p{L}\\p{N}\\p{M}])" + NSRegularExpression.escapedPattern(for: p) + "(?![\\p{L}\\p{N}\\p{M}])"
            guard let r = s.range(of: pat, options: .regularExpression) else { return false }
            s.replaceSubrange(r, with: " "); return true
        }
        func out(_ i: DateInterval?) -> (DateInterval?, String) { (i, s.split(whereSeparator: \.isWhitespace).joined(separator: " ")) }
        func span(_ c: Calendar.Component, _ back: Int) -> DateInterval? { calendar.date(byAdding: c, value: -back, to: now).flatMap { calendar.dateInterval(of: c, for: $0) } }
        /// The three months of a season that ended last (or is under way), north of the equator or, by the person's region, south of it.
        func season(_ first: Int) -> DateInterval? {
            let south = ["AU", "NZ", "ZA", "AR", "CL", "UY", "PY", "BR"].contains(Locale.current.region?.identifier ?? ""), m = south ? (first + 5) % 12 + 1 : first, y = calendar.component(.year, from: now)
            for back in 0...2 {
                guard let a = calendar.date(from: DateComponents(year: y - back, month: m)), let b = calendar.date(byAdding: .month, value: 3, to: a), b <= now else { continue }
                return DateInterval(start: a, end: b)
            }
            return nil
        }
        // The longest words first: "last summer" before anything shorter, 去年夏天 before 去年.
        let all = rel.flatMap { k, w in w.split(separator: "|").map { (k, String($0)) } }.sorted { $0.1.count > $1.1.count }
        for (k, w) in all where take(w) {
            switch k {
            case "today": return out(span(.day, 0)); case "yesterday": return out(span(.day, 1))
            case "thisweek": return out(span(.weekOfYear, 0)); case "lastweek": return out(span(.weekOfYear, 1))
            case "thismonth": return out(span(.month, 0)); case "lastmonth": return out(span(.month, 1))
            case "thisyear": return out(span(.year, 0)); case "lastyear": return out(span(.year, 1))
            case "spring": return out(season(3)); case "summer": return out(season(6)); case "autumn": return out(season(9)); default: return out(season(12))
            }
        }
        // 2024年3月 / 3月
        var year: Int?, month: Int?
        if let r = s.range(of: #"(19|20)\d{2}\s*年?"#, options: .regularExpression), Int(s[r].prefix(4))! <= calendar.component(.year, from: now) {
            let before = s[..<r.lowerBound].last, after = s[r.upperBound...].first
            // 年 closes the year, so the month may follow straight on (2024年3月, 24 Dec: the year was lost).
            if !(before?.isNumber ?? false), s[r].hasSuffix("年") || !(after?.isNumber ?? false) { year = Int(s[r].prefix(4)); s.replaceSubrange(r, with: " ") }
        }
        if let r = s.range(of: #"(?<!\d)(1[0-2]|[1-9])\s*月"#, options: .regularExpression) { month = Int(s[r].filter(\.isNumber)); s.replaceSubrange(r, with: " ") }
        // "may" and "march" are also words: a month alone counts when it stands with a year or an "in".
        if month == nil { for m in months where s.range(of: "(?<![\\p{L}\\p{M}])" + NSRegularExpression.escapedPattern(for: m.name) + "(?![\\p{L}\\p{M}])", options: .regularExpression) != nil {
            let lone = ["may", "march", "mars", "mai", "august"].contains(m.name) && year == nil
            if lone, s.range(of: "(in|im|en|em|a|last|since) " + m.name, options: .regularExpression) == nil { continue }
            _ = take(m.name); month = m.month; break
        } }
        for w in ["in", "im", "en", "em", "de", "from", "since", "last", "में"] where year != nil || month != nil { if s.contains(" \(w) ") { s = s.replacingOccurrences(of: " \(w) ", with: " ") } }
        guard year != nil || month != nil else { return out(nil) }
        if let year, month == nil { return out(calendar.date(from: DateComponents(year: year)).flatMap { calendar.dateInterval(of: .year, for: $0) }) }
        // A month alone: the last one that has begun.
        var y = year ?? calendar.component(.year, from: now)
        if year == nil, let d = calendar.date(from: DateComponents(year: y, month: month)), d > now { y -= 1 }
        return out(calendar.date(from: DateComponents(year: y, month: month)).flatMap { calendar.dateInterval(of: .month, for: $0) })
    }
}
