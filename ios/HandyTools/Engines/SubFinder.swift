import Foundation

/// Subscription Finder (11 Dec): screenshots of a bank or card statement (or App Store receipts) in, every
/// subscription out — what it costs a month and a year, when it last charged, when it should charge next, and how to
/// cancel. Known services are named from the statement's shorthand ("APPLE.COM/BILL", "SPOTIFY USA", "GOOGLE
/// *YouTubePremium"); anything else that charged the same amount on two different dates counts as a repeat charge.
/// Pure text in, so the same answer on every phone, and unit-tested on statement lines.
enum SubFinder {

    struct Service { let name: String; let match: [String]; let cancel: String? }

    /// What statements actually print, upper-cased, matched anywhere in a line.
    static let services: [Service] = [
        Service(name: "Apple (App Store, iCloud, Apple Music, TV+)", match: ["APPLE.COM/BILL", "APPLE.COM BILL", "ITUNES.COM", "APPLE SERVICES", "ICLOUD"], cancel: "https://apps.apple.com/account/subscriptions"),
        Service(name: "Netflix", match: ["NETFLIX"], cancel: nil),
        Service(name: "Spotify", match: ["SPOTIFY"], cancel: nil),
        Service(name: "Disney+", match: ["DISNEY PLUS", "DISNEYPLUS", "DISNEY+"], cancel: nil),
        Service(name: "Hulu", match: ["HULU"], cancel: nil),
        Service(name: "Amazon Prime", match: ["AMAZON PRIME", "AMZN PRIME", "PRIME VIDEO", "PRIME MEMBERSHIP", "AMAZON PRIME*"], cancel: nil),
        Service(name: "YouTube Premium", match: ["YOUTUBEPREMIUM", "YOUTUBE PREMIUM", "YOUTUBE MUSIC"], cancel: nil),
        Service(name: "YouTube TV", match: ["YOUTUBE TV", "YOUTUBETV"], cancel: nil),
        Service(name: "Max", match: ["HBO MAX", "HBOMAX", "MAX.COM"], cancel: nil),
        Service(name: "Paramount+", match: ["PARAMOUNT+", "PARAMOUNT PLUS", "PARAMOUNTPLUS"], cancel: nil),
        Service(name: "Peacock", match: ["PEACOCK"], cancel: nil),
        Service(name: "Audible", match: ["AUDIBLE"], cancel: nil),
        Service(name: "Microsoft 365", match: ["MICROSOFT 365", "MSFT *", "MICROSOFT*", "OFFICE 365"], cancel: nil),
        Service(name: "Xbox", match: ["XBOX"], cancel: nil),
        Service(name: "PlayStation Plus", match: ["PLAYSTATION", "SONY INTERACTIVE"], cancel: nil),
        Service(name: "Nintendo Switch Online", match: ["NINTENDO"], cancel: nil),
        Service(name: "Adobe", match: ["ADOBE"], cancel: nil),
        Service(name: "Dropbox", match: ["DROPBOX"], cancel: nil),
        Service(name: "Google One", match: ["GOOGLE ONE", "GOOGLE STORAGE", "GOOGLE *GOOGLE ONE"], cancel: nil),
        Service(name: "ChatGPT", match: ["OPENAI", "CHATGPT"], cancel: nil),
        Service(name: "Claude", match: ["ANTHROPIC", "CLAUDE.AI"], cancel: nil),
        Service(name: "Duolingo", match: ["DUOLINGO"], cancel: nil),
        Service(name: "Peloton", match: ["PELOTON"], cancel: nil),
        Service(name: "Planet Fitness", match: ["PLANET FITNESS", "PLANET FIT"], cancel: nil),
        Service(name: "The New York Times", match: ["NYTIMES", "NY TIMES", "NEW YORK TIMES"], cancel: nil),
        Service(name: "Uber One", match: ["UBER ONE"], cancel: nil),
        Service(name: "DashPass", match: ["DASHPASS", "DOORDASH DASHPASS"], cancel: nil),
        Service(name: "Instacart+", match: ["INSTACART+", "INSTACART PLUS", "INSTACART MEMBERSHIP"], cancel: nil),
        Service(name: "Walmart+", match: ["WALMART+", "WALMART PLUS", "WMT PLUS"], cancel: nil),
        Service(name: "Patreon", match: ["PATREON"], cancel: nil),
        Service(name: "Twitch", match: ["TWITCH"], cancel: nil),
        Service(name: "LinkedIn Premium", match: ["LINKEDIN"], cancel: nil),
        Service(name: "Canva", match: ["CANVA"], cancel: nil),
        Service(name: "Grammarly", match: ["GRAMMARLY"], cancel: nil),
        Service(name: "Norton", match: ["NORTON"], cancel: nil),
        Service(name: "McAfee", match: ["MCAFEE"], cancel: nil),
        Service(name: "SiriusXM", match: ["SIRIUSXM", "SIRIUS XM"], cancel: nil),
        Service(name: "Ring", match: ["RING BASIC", "RING PROTECT", "RING.COM", "RING LLC"], cancel: nil),
        Service(name: "Crunchyroll", match: ["CRUNCHYROLL"], cancel: nil),
        Service(name: "Sling TV", match: ["SLING.COM", "SLING TV"], cancel: nil),
        Service(name: "Headspace", match: ["HEADSPACE"], cancel: nil),
        Service(name: "Calm", match: ["CALM.COM", "CALM APP"], cancel: nil),
        Service(name: "NordVPN", match: ["NORDVPN", "NORD VPN"], cancel: nil),
        Service(name: "ExpressVPN", match: ["EXPRESSVPN"], cancel: nil),
        Service(name: "1Password", match: ["1PASSWORD", "AGILEBITS"], cancel: nil),
        Service(name: "Notion", match: ["NOTION"], cancel: nil),
        Service(name: "Zoom", match: ["ZOOM.US", "ZOOM VIDEO"], cancel: nil),
    ]

    struct Charge: Equatable { var line: String; var name: String; var amount: Double; var date: Date? }

    struct Sub: Identifiable, Equatable, Codable {
        var id: String { name }
        var name: String
        var amount: Double
        var yearly: Bool
        var lastCharged: Date?
        var times: Int
        var cancelURL: URL?
        var known: Bool
        var weekly: Bool?
        /// What it cost before, when the price has changed since.
        var was: Double?
        var perYear: Double { yearly ? amount : weekly == true ? amount * 52 : amount * 12 }
        var perMonth: Double { perYear / 12 }
        /// When it should charge again: a month (or a year) after the last charge.
        func next(cal: Calendar = .current) -> Date? { lastCharged.flatMap { cal.date(byAdding: yearly ? .year : weekly == true ? .day : .month, value: !yearly && weekly == true ? 7 : 1, to: $0) } }
    }

    /// "$15.49", "15.49", "-15.49", "15,49 €", "£7.99" → the number. Statement money always has two decimals.
    static func amounts(in line: String) -> [Double] {
        guard let re = try? NSRegularExpression(pattern: #"(?<![\d.,])-?[$£€]?\s?(\d{1,4}(?:[.,]\d{3})*[.,]\d{2})(?![\d])"#) else { return [] }
        return re.matches(in: line, range: NSRange(line.startIndex..., in: line)).compactMap { m in
            guard let r = Range(m.range(at: 1), in: line) else { return nil }
            var s = String(line[r])
            // 1,234.56 / 1.234,56 / 15,49 — the last separator is the decimal point.
            if let last = s.lastIndex(where: { $0 == "." || $0 == "," }) {
                let whole = s[..<last].filter(\.isNumber), cents = s[s.index(after: last)...]
                s = whole + "." + cents
            }
            return Double(s)
        }.filter { $0 > 0 && $0 < 2000 }
    }

    static func date(in line: String, now: Date) -> Date? {
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return nil }
        let ds = det.matches(in: line, range: NSRange(line.startIndex..., in: line)).compactMap(\.date)
        // Statements show "DEC 03" with no year: never a date in the future.
        return ds.first.map { d in d > now.addingTimeInterval(86_400 * 2) ? Calendar.current.date(byAdding: .year, value: -1, to: d) ?? d : d }
    }

    static func service(for line: String) -> Service? {
        let up = line.uppercased()
        return services.first { s in s.match.contains { up.contains($0) } }
    }

    /// A merchant name for a line no known service matched: the words before the amount, minus card noise.
    static func merchant(_ line: String) -> String? {
        var s = line.uppercased()
        if let r = s.range(of: #"-?[$£€]?\s?\d{1,4}(?:[.,]\d{3})*[.,]\d{2}"#, options: .regularExpression) { s = String(s[..<r.lowerBound]) }
        s = s.replacingOccurrences(of: #"\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\.?\s*\d{1,2}\b"#, with: " ", options: .regularExpression)
        s = s.replacingOccurrences(of: #"\b\d{1,2}[/-]\d{1,2}([/-]\d{2,4})?\b"#, with: " ", options: .regularExpression)
        s = s.replacingOccurrences(of: #"\b(POS|PURCHASE|DEBIT|CARD|RECURRING|PAYMENT|ACH|ONLINE|WWW|COM|INC|LLC)\b"#, with: " ", options: .regularExpression)
        s = s.replacingOccurrences(of: #"[^A-Z0-9+& ]"#, with: " ", options: .regularExpression)
        let words: [String] = s.split(separator: " ").map(String.init).filter { w in w.count >= 2 && !w.allSatisfy { $0.isNumber } }
        guard !words.isEmpty else { return nil }
        let name: String = words.prefix(3).joined(separator: " ")
        return name.capitalized
    }

    /// Every charge line in the text: a known service, or any line with a merchant and an amount.
    static func charges(in text: String, now: Date = Date()) -> [Charge] {
        let lines = text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        var out: [Charge] = []
        for (i, l) in lines.enumerated() {
            // Many statements print the amount on the next line.
            var amts = amounts(in: l)
            if amts.isEmpty, i + 1 < lines.count, service(for: l) != nil { amts = amounts(in: lines[i + 1]) }
            guard let amt = amts.last else { continue }
            let d = date(in: l, now: now) ?? (i > 0 ? date(in: lines[i - 1], now: now) : nil)
            if let s = service(for: l) { out.append(Charge(line: l, name: s.name, amount: amt, date: d)) }
            else if let m = merchant(l) { out.append(Charge(line: l, name: m, amount: amt, date: d)) }
        }
        return out
    }

    static let ignore = ["Balance", "Total", "Thank You", "Interest", "Transfer", "Deposit", "Atm", "Zelle", "Venmo", "Cash"]

    /// How often it's charged, from the days it was: a week, a month or a year apart. nil: not enough to tell.
    enum Every { case week, month, year }
    static func every(_ days: [Date]) -> Every? {
        let d = Array(Set(days.map { Calendar.current.startOfDay(for: $0) })).sorted()
        guard d.count >= 2 else { return nil }
        let gaps = zip(d.dropFirst(), d).map { $0.timeIntervalSince($1) / 86_400 }.sorted(), mid = gaps[gaps.count / 2]
        if mid > 5.5, mid < 8.5, d.count >= 3 { return .week }      // twice in one week is only shopping
        if mid > 330 { return .year }
        return mid > 19 ? .month : nil
    }

    /// The subscriptions: known services, plus unknown merchants that charged the same amount again a month (or a week, three times) later.
    static func find(in text: String, now: Date = Date()) -> [Sub] {
        let cs = charges(in: text, now: now), known = Set(services.map(\.name))
        var out: [Sub] = []
        for (name, all) in Dictionary(grouping: cs.filter { known.contains($0.name) }, by: \.name) {
            // One service can bill twice in a month (Apple charges each app apart): those are two subscriptions. Another amount in
            // another month is a new price.
            let by = Dictionary(grouping: all) { String(format: "%.2f", $0.amount) }.values.map { g in (g, g.compactMap(\.date).max()) }
                .sorted { ($0.1 ?? .distantPast, $0.0[0].amount) > ($1.1 ?? .distantPast, $1.0[0].amount) }
            var kept: [(charges: [Charge], last: Date?, was: Double?)] = []
            for (g, last) in by {
                if let i = kept.firstIndex(where: { k in guard let a = k.last, let b = last else { return false }; return abs(a.timeIntervalSince(b)) > 20 * 86_400 && !g.contains { c in k.charges.contains { d in d.date == c.date } } }) {
                    if kept[i].was == nil { kept[i].was = g[0].amount }
                    kept[i].charges += g
                } else { kept.append((g, last, nil)) }
            }
            let link = services.first { $0.name == name }?.cancel.flatMap(URL.init(string:))
            for k in kept {
                let amount = k.charges[0].amount, how = every(k.charges.compactMap(\.date))
                let said = k.charges.contains { let u = $0.line.uppercased(); return u.contains("ANNUAL") || u.contains("YEARLY") }
                out.append(Sub(name: kept.count == 1 ? name : "\(name) · \(money(amount))", amount: amount, yearly: said || how == .year, lastCharged: k.last, times: k.charges.count,
                               cancelURL: link, known: true, weekly: how == .week ? true : nil, was: k.was))
            }
        }
        // Unknown merchants: the same name and the same amount, coming back.
        let others = cs.filter { c in !known.contains(c.name) && !ignore.contains { c.name.localizedCaseInsensitiveContains($0) } }
        for (_, group) in Dictionary(grouping: others, by: { "\($0.name)|\(String(format: "%.2f", $0.amount))" }) {
            guard let how = every(group.compactMap(\.date)), let c = group.first else { continue }
            out.append(Sub(name: c.name, amount: c.amount, yearly: how == .year, lastCharged: group.compactMap(\.date).max(), times: group.count, cancelURL: nil, known: false, weekly: how == .week ? true : nil))
        }
        return out.sorted { ($0.perYear, $1.name) > ($1.perYear, $0.name) }
    }

    /// A second card or an older page adds to what's here; the newer charge of the same subscription wins.
    static func merged(_ old: [Sub], _ new: [Sub], hidden: Set<String> = []) -> [Sub] {
        var by = Dictionary(old.map { ($0.name, $0) }, uniquingKeysWith: { a, _ in a })
        for n in new where !hidden.contains(n.name) {
            guard let o = by[n.name] else { by[n.name] = n; continue }
            var (late, early) = (n.lastCharged ?? .distantPast) >= (o.lastCharged ?? .distantPast) ? (n, o) : (o, n)
            if abs(late.amount - early.amount) > 0.005 { late.was = early.amount } else if late.was == nil { late.was = early.was }
            if let a = late.lastCharged, let b = early.lastCharged, a != b { let how = every([a, b]); if how == .year { late.yearly = true } }
            late.times = max(o.times, n.times)
            by[n.name] = late
        }
        return by.values.sorted { ($0.perYear, $1.name) > ($1.perYear, $0.name) }
    }
    /// The list in words, to send or keep.
    static func words(_ subs: [Sub]) -> String {
        (subs.map { "\($0.name): \(money($0.amount)) \(L($0.yearly ? "a year" : $0.weekly == true ? "a week" : "a month"))" } + ["", "\(L("Total")): \(money(subs.reduce(0) { $0 + $1.perYear })) \(L("a year"))"]).joined(separator: "\n")
    }

    static func howToCancel(_ s: Sub) -> URL {
        if let u = s.cancelURL { return u }
        var c = URLComponents(string: "https://www.google.com/search")!
        c.queryItems = [URLQueryItem(name: "q", value: "how to cancel \(s.name) subscription")]
        return c.url!
    }

    /// When to remind someone about a renewal: 9 in the morning two days before, or the next chance there still is (the day
    /// before, that morning, or in an hour). nil once the day is over. 22 Dec: anything renewing within two days got no
    /// reminder and no word about it.
    static func reminder(before next: Date, now: Date = Date(), cal: Calendar = .current) -> (at: Date, days: Int)? {
        for days in [2, 1, 0] {
            if let day = cal.date(byAdding: .day, value: -days, to: next), let at = cal.date(bySettingHour: 9, minute: 0, second: 0, of: day), at > now { return (at, days) }
        }
        let soon = now.addingTimeInterval(3600)
        return cal.isDate(soon, inSameDayAs: next) ? (soon, 0) : nil
    }

    static func money(_ v: Double) -> String {
        let f = NumberFormatter(); f.numberStyle = .currency; f.locale = .current; f.maximumFractionDigits = 2
        return f.string(from: NSNumber(value: v)) ?? String(format: "%.2f", v)
    }
}
