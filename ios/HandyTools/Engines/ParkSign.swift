import Foundation

/// Can I park here? (11 Dec). Reads the words on a parking sign (or a stack of them) and answers for right now:
/// yes, no, or yes until a time, with every rule written out plainly so the person can check it. Pure text in, so it
/// is the same on every phone and unit-tested on real sign wording.
enum ParkSign {

    enum Kind: Equatable {
        case noStopping, noStanding, noParking, towAway, cleaning, loading, permit(String?), limit(Int), reserved(String), paid
        var banned: Bool { switch self { case .noStopping, .noStanding, .noParking, .towAway, .cleaning, .reserved: return true; default: return false } }
        /// A limit and a meter stand on one sign.
        var shares: Bool { switch self { case .limit, .paid: return true; default: return false } }
        var words: String {
            switch self {
            case .noStopping: return "No stopping"
            case .noStanding: return "No standing"
            case .noParking: return "No parking"
            case .towAway: return "Tow-away zone"
            case .cleaning: return "Street cleaning: no parking"
            case .loading: return "Loading only"
            case .reserved(let w): return w
            case .paid: return "Pay to park"
            case .permit(let z): return z.map { "Permit holders only (zone \($0))" } ?? "Permit holders only"
            case .limit(let m): return m % 60 == 0 ? "\(m / 60)-hour parking" : "\(m)-minute parking"
            }
        }
    }

    struct Rule: Equatable {
        var kind: Kind
        /// Weekdays it applies, 1 = Sunday … 7 = Saturday.
        var days: Set<Int> = Set(1...7)
        /// Minutes after midnight; nil = all day. `end` before `start` means it runs past midnight.
        var start: Int?
        var end: Int?
        var allDay: Bool { start == nil }

        func applies(at date: Date, cal: Calendar = .current) -> Bool {
            let wd = cal.component(.weekday, from: date)
            let m = cal.component(.hour, from: date) * 60 + cal.component(.minute, from: date)
            guard let s = start, let e = end else { return days.contains(wd) }
            if s <= e { return days.contains(wd) && m >= s && m < e }
            // Overnight: the evening part on its day, the morning part on the next day.
            let yesterday = wd == 1 ? 7 : wd - 1
            return (days.contains(wd) && m >= s) || (days.contains(yesterday) && m < e)
        }

        var plain: String {
            var s = kind.words
            if let a = start, let b = end { s += ", " + ParkSign.clock(a) + "–" + ParkSign.clock(b) } else { s += ", all day" }
            if days != Set(1...7) { s += ", " + ParkSign.dayWords(days) }
            return s
        }
    }

    struct Answer: Equatable {
        enum Verdict: Equatable { case yes, yesUntil(Date), no, permitOnly, loadingOnly, unknown }
        var verdict: Verdict
        var headline: String
        var detail: String
        var limitMinutes: Int?
        var rules: [Rule]
        /// Parking has to be paid for at that time.
        var paid = false
    }

    // MARK: reading the sign

    static let dayNames = ["SUN": 1, "MON": 2, "TUE": 3, "WED": 4, "THU": 5, "FRI": 6, "SAT": 7]

    private static func day(_ w: Substring) -> Int? { dayNames[String(w.prefix(3))] }

    /// "MON-FRI", "MONDAY THRU FRIDAY", "SAT & SUN", "EXCEPT SUNDAY", "DAILY", "SCHOOL DAYS".
    static func days(in s: String) -> Set<Int>? {
        let u = s.uppercased()
        var out = Set<Int>()
        let d = #"(SUN|MON|TUE|WED|THU|FRI|SAT)[A-Z]*\.?"#
        if let re = try? NSRegularExpression(pattern: d + #"\s*(?:-|–|THRU|THROUGH|TO)\s*"# + d) {
            for m in re.matches(in: u, range: NSRange(u.startIndex..., in: u)) {
                guard let a = Range(m.range(at: 1), in: u), let b = Range(m.range(at: 2), in: u),
                      var i = day(u[a]), let j = day(u[b]) else { continue }
                out.insert(i); while i != j { i = i % 7 + 1; out.insert(i) }
            }
        }
        let ranged = out
        if let re = try? NSRegularExpression(pattern: #"\b"# + d + #"(?![A-Z])"#) {
            for m in re.matches(in: u, range: NSRange(u.startIndex..., in: u)) {
                guard let a = Range(m.range(at: 1), in: u), let i = day(u[a]) else { continue }
                // A single day inside "EXCEPT …" is taken away below, not added.
                let before = u[..<a.lowerBound].suffix(12)
                if !before.contains("EXCEPT") { out.insert(i) }
            }
        }
        if out.isEmpty && ranged.isEmpty {
            if u.contains("SCHOOL DAYS") { out = Set(2...6) }
            else if u.contains("EXCEPT") || u.contains("DAILY") || u.contains("EVERY DAY") || u.contains("7 DAYS") { out = Set(1...7) }
        }
        if let r = u.range(of: "EXCEPT") {
            let after = u[r.upperBound...]
            if let re = try? NSRegularExpression(pattern: d) {
                let ns = String(after)
                for m in re.matches(in: ns, range: NSRange(ns.startIndex..., in: ns)) {
                    if let a = Range(m.range(at: 1), in: ns), let i = day(ns[a]) {
                        if out.isEmpty { out = Set(1...7) }
                        out.remove(i)
                    }
                }
                if after.contains("HOLIDAY") && out.isEmpty { out = Set(1...7) }
            }
        }
        return out.isEmpty ? nil : out
    }

    /// "7AM-9AM", "8:00 AM TO 6:00 PM", "12-3PM", "NOON - 4PM", "10PM-6AM". Minutes after midnight.
    static func hours(in s: String) -> (Int, Int)? {
        var u = s.uppercased().replacingOccurrences(of: ".", with: "")
        u = u.replacingOccurrences(of: "NOON", with: "12PM").replacingOccurrences(of: "MIDNIGHT", with: "12AM")
        let p = #"(\d{1,2})(?::(\d{2}))?\s*(AM|PM)?\s*(?:-|–|TO|THRU)\s*(\d{1,2})(?::(\d{2}))?\s*(AM|PM)"#
        guard let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: u, range: NSRange(u.startIndex..., in: u)) else { return hours24(in: s) }
        func g(_ i: Int) -> String? { Range(m.range(at: i), in: u).map { String(u[$0]) } }
        guard let h1 = g(1).flatMap(Int.init), let h2 = g(4).flatMap(Int.init), let mer2 = g(6), h1 <= 12, h2 <= 12 else { return nil }
        let m1 = g(2).flatMap(Int.init) ?? 0, m2 = g(5).flatMap(Int.init) ?? 0
        func to24(_ h: Int, _ mer: String) -> Int { mer == "AM" ? (h == 12 ? 0 : h) : (h == 12 ? 12 : h + 12) }
        let end = to24(h2, mer2) * 60 + m2
        var mer1 = g(3) ?? mer2
        // "12-3PM" and "11-2PM": the start is the other half of the day when the same half would come after the end.
        if g(3) == nil, to24(h1, mer1) * 60 + m1 > end { mer1 = mer2 == "PM" ? "AM" : "PM" }
        if g(3) == nil, h1 == 12, mer2 == "PM" { mer1 = "PM" }
        return (to24(h1, mer1) * 60 + m1, end)
    }

    static func kind(in s: String) -> Kind? {
        let u = s.uppercased()
        if u.contains("TOW") { return .towAway }
        if let r = reserved.first(where: { u.range(of: $0.0, options: .regularExpression) != nil }) { return .reserved(r.1) }
        if u.range(of: "^(PAY |METERED|PAID PARKING|PARKING METER)", options: .regularExpression) != nil { return .paid }
        if u.contains("NO STOPPING") || u.contains("NO STOP ") { return .noStopping }
        if u.contains("NO STANDING") { return .noStanding }
        if u.contains("STREET CLEANING") || u.contains("STREET SWEEPING") || u.contains("STREET CLEAN") { return .cleaning }
        if u.contains("NO PARKING") || u.contains("NO PARK") { return .noParking }
        if u.contains("LOADING") || u.contains("COMMERCIAL VEHICLES ONLY") { return .loading }
        if u.contains("PERMIT") {
            let z = u.range(of: #"(?:ZONE|AREA|DISTRICT)\s*([A-Z0-9]{1,4})"#, options: .regularExpression).map { r -> String in
                String(u[r]).components(separatedBy: .whitespaces).last ?? "" }
            return .permit(z)
        }
        if let r = u.range(of: #"(\d{1,3})\s*(HOUR|HR|MINUTE|MIN)S?\b"#, options: .regularExpression) {
            let t = String(u[r]); let n = Int(t.prefix { $0.isNumber }) ?? 0
            return .limit(t.contains("H") ? n * 60 : n)
        }
        return nil
    }

    static let reserved = [("DISABLED|HANDICAP|BLUE BADGE", "Disabled badge holders only"), ("FIRE LANE", "Fire lane: no parking"), ("BUS (STOP|ZONE)", "Buses only"), ("TAXI", "Taxis only"), ("ELECTRIC VEHICLE|EV CHARGING|EV ONLY", "Electric cars charging only"), ("VALET", "Valet only")]

    /// Splits the sign into its rules: each starts at a rule word ("NO PARKING", "2 HOUR", "TOW-AWAY"…) and keeps
    /// the times and days written after it, up to the next rule word.
    static func rules(in text: String) -> [Rule] {
        let u = plainEnglish(text).replacingOccurrences(of: "\n", with: " ")
        let starts = #"(\b(?:DISABLED|HANDICAP\w*) (?:PARKING|PERMIT|PLACARD|BADGE)|BLUE BADGE|FIRE LANE|BUS (?:STOP|ZONE)|TAXI (?:STAND|ZONE|RANK)S?|ELECTRIC VEHICLES?|EV CHARGING|EV ONLY|VALET|PAY (?:AT|BY|HERE|TO)|METERED PARKING|PAID PARKING|PARKING METERS?|(?:MAX(?:IMUM)?(?: STAY)?|LIMIT|PARKING)\s*:?\s*\d{1,3}\s*(?:HOUR|HR|MINUTE|MIN)S?\b|TOW[- ]?AWAY|NO STOPPING|NO STANDING|NO PARKING|STREET (?:CLEANING|SWEEPING)|LOADING ZONE|COMMERCIAL VEHICLES ONLY|PERMIT (?:PARKING|ONLY|HOLDERS)|\d{1,3}\s*(?:HOUR|HR|MINUTE|MIN)S?\s*(?:FREE )?(?:PARKING|LIMIT|METERS?|MAX))"#
        guard let re = try? NSRegularExpression(pattern: starts) else { return [] }
        let ms = re.matches(in: u, range: NSRange(u.startIndex..., in: u))
        var out: [Rule] = []
        var carry: Kind?   // "TOW-AWAY" printed above "NO STOPPING 7AM-9AM": one rule, the stricter name
        for (i, m) in ms.enumerated() {
            guard let r = Range(m.range, in: u) else { continue }
            let endIdx = i + 1 < ms.count ? (Range(ms[i + 1].range, in: u)?.lowerBound ?? u.endIndex) : u.endIndex
            let chunk = String(u[r.lowerBound..<endIdx])
            guard var k = kind(in: String(u[r])) else { continue }
            if case .permit = k { k = kind(in: chunk) ?? k }
            let rest = String(u[r.upperBound..<endIdx])
            let bare = hours(in: rest) == nil && days(in: rest) == nil && !rest.contains("ANYTIME") && !rest.contains("ALL TIMES")
            if bare, i + 1 < ms.count, rest.trimmingCharacters(in: .whitespacesAndNewlines).count < 12, k.banned {
                carry = (carry == .towAway || k == .towAway) ? .towAway : k; continue
            }
            if let c = carry, k.banned { k = c == .towAway ? .towAway : k }
            carry = nil
            // "TOW-AWAY ZONE" or "STREET CLEANING" with no times of its own, below a ban: it says what happens then or why, not another rule.
            if k == .towAway || k == .cleaning, bare, out.last?.kind.banned == true { continue }
            var rule = Rule(kind: k)
            if let h = hours(in: chunk) { rule.start = h.0; rule.end = h.1 }
            if let d = days(in: chunk) { rule.days = d }
            // "2 HOUR PARKING 9AM-6PM · PAY AT METER": the times are said once, for both.
            if bare, let l = out.last, l.kind.shares, k.shares { rule.days = l.days; rule.start = l.start; rule.end = l.end }
            out.append(rule)
        }
        if let c = carry { out.append(Rule(kind: c)) }
        // A tow-away line with no times of its own belongs to the rule above it.
        return out
    }

    // MARK: the answer

    static func answer(_ text: String, now: Date = Date(), cal: Calendar = .current) -> Answer {
        let rs = rules(in: text)
        guard !rs.isEmpty else {
            return Answer(verdict: .unknown, headline: "I couldn't read a parking rule", detail: "Get closer so the sign fills the photo, and keep it straight.", rules: [])
        }
        let active = rs.filter { $0.applies(at: now, cal: cal) }
        if let b = active.first(where: { $0.kind.banned }) {
            let until = endTime(b, from: now, cal: cal)
            return Answer(verdict: .no, headline: "No, not now", detail: b.plain + (until.map { ". Allowed again at " + clock(at: $0, cal: cal) + "." } ?? "."), rules: rs)
        }
        if let p = active.first(where: { isPermit($0.kind) }) {
            let until = endTime(p, from: now, cal: cal)
            return Answer(verdict: .permitOnly, headline: "Only with a permit", detail: p.plain + (until.map { ". Open to everyone at " + clock(at: $0, cal: cal) + "." } ?? "."), rules: rs)
        }
        if let l = active.first(where: { $0.kind == .loading }) {
            return Answer(verdict: .loadingOnly, headline: "Only for loading", detail: l.plain + ".", rules: rs)
        }
        let paid = active.contains { $0.kind == .paid }
        // Allowed now: how long until something forbids it, and any time limit.
        var limit: Int?
        var cut: Date?
        if let lim = active.first(where: { if case .limit = $0.kind { return true }; return false }), case .limit(let m) = lim.kind {
            limit = m; cut = cal.date(byAdding: .minute, value: m, to: now)
            if let e = endTime(lim, from: now, cal: cal), let c = cut, e < c { cut = nil; limit = nil }   // limit ends first: no limit after that
        }
        if let nextBan = rs.filter({ $0.kind.banned || isPermit($0.kind) })
            .compactMap({ nextStart($0, after: now, cal: cal) }).min(), nextBan.timeIntervalSince(now) < 24 * 3600 {
            if cut == nil || nextBan < cut! { cut = nextBan }
        }
        if let c = cut {
            var why = "Until a restriction starts"
            if let m = limit {
                if m % 60 != 0 { why = "Up to \(m) minutes" }
                else if m == 60 { why = "Up to 1 hour" }
                else { why = "Up to \(m / 60) hours" }
            }
            return Answer(verdict: .yesUntil(c), headline: "Yes, until " + clock(at: c, cal: cal), detail: why + ".", limitMinutes: limit, rules: rs, paid: paid)
        }
        return Answer(verdict: .yes, headline: "Yes, you can park", detail: paid ? "Pay to park." : "None of these rules apply right now.", rules: rs, paid: paid)
    }

    static func isPermit(_ k: Kind) -> Bool { if case .permit = k { return true }; return false }

    /// When an active rule stops applying (same day, or next morning for overnight rules).
    static func endTime(_ r: Rule, from now: Date, cal: Calendar) -> Date? {
        guard let e = r.end else {
            // All day: until midnight, or later if the next days are covered too.
            var d = cal.startOfDay(for: now)
            for _ in 0..<7 { d = cal.date(byAdding: .day, value: 1, to: d)!; if !r.days.contains(cal.component(.weekday, from: d)) { return d } }
            return nil
        }
        var at = cal.date(bySettingHour: e / 60, minute: e % 60, second: 0, of: now)!
        if at <= now { at = cal.date(byAdding: .day, value: 1, to: at)! }
        return at
    }

    /// When a rule next starts after `now`, looking up to a week ahead.
    static func nextStart(_ r: Rule, after now: Date, cal: Calendar) -> Date? {
        for off in 0..<8 {
            guard let day = cal.date(byAdding: .day, value: off, to: cal.startOfDay(for: now)), r.days.contains(cal.component(.weekday, from: day)) else { continue }
            let at = r.start.map { cal.date(bySettingHour: $0 / 60, minute: $0 % 60, second: 0, of: day)! } ?? day
            if at > now { return at }
        }
        return nil
    }

    static func clock(_ minutes: Int) -> String {
        let h = (minutes / 60) % 24, m = minutes % 60
        let h12 = h % 12 == 0 ? 12 : h % 12
        return m == 0 ? "\(h12) \(h < 12 ? "AM" : "PM")" : String(format: "%d:%02d %@", h12, m, h < 12 ? "AM" : "PM")
    }

    static func clock(at d: Date, cal: Calendar) -> String {
        let s = clock(cal.component(.hour, from: d) * 60 + cal.component(.minute, from: d))
        return cal.isDate(d, inSameDayAs: Date()) ? s : s + " " + d.formatted(.dateTime.weekday(.abbreviated))
    }

    static func dayWords(_ d: Set<Int>) -> String {
        let n = ["", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]
        if d == Set(2...6) { return "Mon–Fri" }
        if d == Set(2...7) { return "Mon–Sat" }
        if d == [1, 7] { return "Sat & Sun" }
        return d.sorted().map { n[$0] }.joined(separator: ", ")
    }
}
