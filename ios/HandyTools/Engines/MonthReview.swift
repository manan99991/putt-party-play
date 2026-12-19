import Foundation

/// Monthly review of the day logs — a simple but powerful look back over all the days a person logged in a
/// month: the few things that mattered most and how the month went overall. Pure, deterministic summarisation
/// (no model needed) so it can be tested off-device sample for sample; the warm write-up is layered on top by
/// `AIEngine` (Apple on-device / Private Cloud Compute), with this engine's `plainText` as the always-works
/// fallback. Nothing here touches the network or the model, so the review works on every phone.
///
/// Adaptive by design: a quiet, even month is described calmly — we never invent drama that wasn't there — and
/// a month with only a handful of entries still gives something useful instead of a dead end.
enum MonthReview {

    /// How the month went overall, from the shape of the logs alone.
    enum Trend: String, Equatable {
        case tooFew        // fewer than 3 days logged
        case quiet         // consistent one tone, nothing written down — a calm month
        case mostlyGood
        case mostlyHard
        case brightening   // the back half clearly lighter than the start
        case dimming       // the back half clearly heavier than the start
        case mixed         // good and hard in roughly equal measure
        case steady        // leans one way, but gently
    }

    /// A day that mattered — the person said why, in their own words.
    struct Highlight: Equatable {
        let dayKey: String
        let mood: DayDiary.Mood
        let text: String
    }

    /// Everything the review shows, worked out from the logs with no model.
    struct Result: Equatable {
        let year: Int
        let month: Int
        let daysInMonth: Int
        let logged: Int
        let good: Int
        let bad: Int
        let withNotes: Int
        let longestGoodRun: Int
        let trend: Trend
        let highlights: [Highlight]     // 0…3, the things that stood out
        let observations: [String]      // 0…2, gentle and useful
        /// Enough logged (3+) to say something real about the shape of the month.
        var hasEnough: Bool { logged >= 3 }
        /// Any days logged at all.
        var hasAny: Bool { logged > 0 }
    }

    // MARK: - Summarise (pure, deterministic)

    /// The whole review from a month's days. `days` need not be sorted. `cal` makes it testable across calendars.
    static func summarize(_ days: [DayDiary.Day], year: Int, month: Int, cal: Calendar = .current) -> Result {
        let daysInMonth = cal.range(of: .day, in: .month,
                                    for: cal.date(from: DateComponents(year: year, month: month, day: 1)) ?? Date())?.count ?? 30
        let sorted = days.sorted { $0.key < $1.key }
        let logged = sorted.count
        let good = sorted.filter { $0.mood == .good }.count
        let bad = logged - good
        let withNotes = sorted.filter { day in day.notes.contains { !cleanText($0.transcript).isEmpty } }.count

        let longestGoodRun = Self.longestGoodRun(sorted)
        let trend = Self.trend(sorted, good: good, bad: bad, withNotes: withNotes)
        let highlights = Self.highlights(sorted)
        let observations = Self.observations(sorted, trend: trend, good: good, bad: bad,
                                             logged: logged, daysInMonth: daysInMonth,
                                             longestGoodRun: longestGoodRun, cal: cal)

        return Result(year: year, month: month, daysInMonth: daysInMonth, logged: logged,
                      good: good, bad: bad, withNotes: withNotes, longestGoodRun: longestGoodRun,
                      trend: trend, highlights: highlights, observations: observations)
    }

    // MARK: - Pieces (each pure and testable)

    /// The longest run of consecutive calendar days that were all good.
    static func longestGoodRun(_ sorted: [DayDiary.Day]) -> Int {
        var best = 0, run = 0
        var prev: Date?
        for d in sorted {
            guard let date = dayDate(d.key) else { continue }
            if d.mood == .good {
                if let p = prev, Calendar.gregorianUTC.dateComponents([.day], from: p, to: date).day == 1 {
                    run += 1
                } else {
                    run = 1
                }
                best = max(best, run)
            } else {
                run = 0
            }
            prev = date
        }
        return best
    }

    static func trend(_ sorted: [DayDiary.Day], good: Int, bad: Int, withNotes: Int) -> Trend {
        let n = sorted.count
        guard n >= 3 else { return .tooFew }
        // A consistent month with nothing written down is a calm month — don't dramatise it.
        if withNotes == 0, good == n || bad == n { return .quiet }
        let goodRatio = Double(good) / Double(n)
        if goodRatio >= 0.8 { return .mostlyGood }
        if Double(bad) / Double(n) >= 0.65 { return .mostlyHard }
        if n >= 4 {
            let split = n / 2
            let first = sorted.prefix(split)
            let second = sorted.suffix(n - split)
            let fr = ratioGood(first)
            let sr = ratioGood(second)
            if sr - fr >= 0.34 { return .brightening }
            if fr - sr >= 0.34 { return .dimming }
        }
        if abs(good - bad) <= 1 { return .mixed }
        return .steady
    }

    private static func ratioGood<S: Sequence>(_ days: S) -> Double where S.Element == DayDiary.Day {
        let arr = Array(days)
        guard !arr.isEmpty else { return 0 }
        return Double(arr.filter { $0.mood == .good }.count) / Double(arr.count)
    }

    /// Up to three days that mattered — the ones the person wrote about, longest note first, balanced across
    /// a good and a hard day when both were written about.
    static func highlights(_ sorted: [DayDiary.Day]) -> [Highlight] {
        var candidates: [Highlight] = []
        for d in sorted {
            // The fullest thing said that day.
            let best = d.notes.map { cleanText($0.transcript) }.filter { !$0.isEmpty }.max(by: { $0.count < $1.count })
            if let best { candidates.append(Highlight(dayKey: d.key, mood: d.mood, text: snippet(best))) }
        }
        guard !candidates.isEmpty else { return [] }
        candidates.sort { $0.text.count > $1.text.count }
        var picked = Array(candidates.prefix(3))
        // If the top picks are all one mood but the other mood was written about too, make room for it.
        if picked.count == 3, Set(picked.map(\.mood)).count == 1,
           let other = candidates.first(where: { $0.mood != picked[0].mood }) {
            picked[2] = other
        }
        // Show them in the order the days happened, not by length.
        return picked.sorted { $0.dayKey < $1.dayKey }
    }

    /// One or two gentle, useful observations. A quiet month gets only the calm one — never invented drama.
    static func observations(_ sorted: [DayDiary.Day], trend: Trend, good: Int, bad: Int,
                             logged: Int, daysInMonth: Int, longestGoodRun: Int, cal: Calendar) -> [String] {
        guard logged >= 3 else {
            // Few entries: one honest, encouraging line, no shape-claims.
            return [logged == 1 ? "One day logged this month — a start." : "A couple of days logged this month — a start."]
        }
        let consistency: String? = {
            guard logged >= 5 else { return nil }
            if logged >= Int((Double(daysInMonth) * 0.8).rounded()) { return "You checked in almost every day." }
            if logged >= Int((Double(daysInMonth) * 0.5).rounded()) { return "You checked in on about half the days." }
            return nil
        }()
        let streak: String? = longestGoodRun >= 3 ? "Your best stretch was \(longestGoodRun) good days in a row." : nil
        let shift: String? = {
            switch trend {
            case .brightening: return "Things lifted as the month went on."
            case .dimming:     return "The back half felt heavier than the start."
            default:           return nil
            }
        }()
        let weekday = weekdayNote(sorted, good: good, bad: bad, cal: cal)

        if trend == .quiet {
            return [consistency].compactMap { $0 }
        }
        // Priority: the shift of the month, then the best stretch, then a weekday pattern, then how often.
        let ordered = [shift, streak, weekday, consistency].compactMap { $0 }
        return Array(ordered.prefix(2))
    }

    /// A weekday that clearly leaned one way, against the month's grain — only when the signal is strong.
    static func weekdayNote(_ sorted: [DayDiary.Day], good: Int, bad: Int, cal: Calendar) -> String? {
        guard good + bad > 0 else { return nil }
        let monthLeansGood = good >= bad
        var byWeekday: [Int: (good: Int, total: Int)] = [:]
        for d in sorted {
            guard let date = dayDate(d.key) else { continue }
            let w = Calendar.gregorianUTC.component(.weekday, from: date)   // 1 = Sunday
            var e = byWeekday[w] ?? (0, 0)
            e.total += 1; if d.mood == .good { e.good += 1 }
            byWeekday[w] = e
        }
        var best: (w: Int, strength: Double, good: Bool)?
        for (w, e) in byWeekday where e.total >= 3 {
            let gr = Double(e.good) / Double(e.total)
            // Clearly one-sided, and against (or notably stronger than) the month's overall lean.
            if gr >= 0.75, !monthLeansGood {
                let s = gr
                if best == nil || s > best!.strength { best = (w, s, true) }
            } else if gr <= 0.25, monthLeansGood {
                let s = 1 - gr
                if best == nil || s > best!.strength { best = (w, s, false) }
            }
        }
        guard let b = best else { return nil }
        let name = Self.weekdayNames[b.w] ?? "Some days"
        return b.good ? "\(name) were mostly good." : "\(name) were often hard."
    }

    // MARK: - Words (deterministic fallback + AI seed)

    static func monthTitle(year: Int, month: Int, cal: Calendar = .current) -> String {
        guard let date = cal.date(from: DateComponents(year: year, month: month, day: 1)) else { return "\(year)-\(month)" }
        return date.formatted(.dateTime.month(.wide).year())
    }

    /// One warm line for the month, from its shape. Also seeds the model.
    static func headline(_ r: Result) -> String {
        switch r.trend {
        case .tooFew:      return "A quiet start on the diary."
        case .quiet:       return "A calm, even month."
        case .mostlyGood:  return "A good month, mostly."
        case .mostlyHard:  return "A heavy month — and you kept showing up."
        case .brightening: return "It started rough and lifted."
        case .dimming:     return "A bright start that got heavier."
        case .mixed:       return "A real mix of days."
        case .steady:      return "A steady month, give or take."
        }
    }

    /// The full review in plain, warm words — built with no model, so it always works. Used on its own when the
    /// phone has no AI, and as the seed the model rewrites.
    static func plainText(_ r: Result) -> String {
        guard r.hasAny else { return "No days logged this month yet. Tap a day Good or Bad and your review builds itself." }
        var parts: [String] = [headline(r)]
        if r.hasEnough {
            parts.append("You logged \(r.logged) of \(r.daysInMonth) days — \(r.good) good, \(r.bad) hard.")
        } else {
            parts.append("You logged \(r.logged) \(r.logged == 1 ? "day" : "days") this month — enough to start a habit.")
        }
        if let h = r.highlights.first {
            let more = r.highlights.count > 1 ? " You also wrote about \(dayName(r.highlights[1].dayKey))." : ""
            parts.append("What stood out: \u{201C}\(h.text)\u{201D}.\(more)")
        }
        parts.append(contentsOf: r.observations)
        return parts.joined(separator: " ")
    }

    /// The role we give the model — warm, plain, human, never a wall of stats, never invented.
    static let aiInstructions = """
    You write a short, warm monthly reflection for someone's private mood diary. Speak to them as "you", like a kind \
    friend who has noticed how their month went. Use the facts given and nothing else — never invent events, people, \
    numbers or feelings that aren't there. Keep it to 3–5 short sentences of plain, human language. Name the one or \
    two things that mattered most and how the month felt overall. If the month was quiet or steady, say so gently — \
    do not manufacture drama. No bullet points, no statistics dump, no advice unless it's a soft, obvious kindness. \
    Warm, calm, honest.
    """

    /// The facts handed to the model to reword warmly. Kept on the phone (diary is private); the quotes are the
    /// person's own words.
    static func aiPrompt(_ r: Result) -> String {
        var lines: [String] = []
        lines.append("Month: \(monthTitle(year: r.year, month: r.month))")
        lines.append("Overall feel: \(trendPhrase(r.trend))")
        if r.hasEnough {
            lines.append("Days logged: \(r.logged) of \(r.daysInMonth) (\(r.good) good, \(r.bad) hard)")
            if r.longestGoodRun >= 3 { lines.append("Longest run of good days: \(r.longestGoodRun)") }
        } else {
            lines.append("Days logged: \(r.logged) (only a few)")
        }
        if r.highlights.isEmpty {
            lines.append("They didn't write any notes this month.")
        } else {
            lines.append("What they wrote about:")
            for h in r.highlights {
                lines.append("- (\(h.mood == .good ? "good day" : "hard day")) \"\(h.text)\"")
            }
        }
        if !r.observations.isEmpty {
            lines.append("Patterns noticed: " + r.observations.joined(separator: " "))
        }
        lines.append("Write the reflection now.")
        return lines.joined(separator: "\n")
    }

    private static func trendPhrase(_ t: Trend) -> String {
        switch t {
        case .tooFew:      return "only a few days logged — just getting started"
        case .quiet:       return "calm and even, nothing dramatic"
        case .mostlyGood:  return "a mostly good month"
        case .mostlyHard:  return "a hard month overall"
        case .brightening: return "started hard, lifted toward the end"
        case .dimming:     return "started bright, got heavier toward the end"
        case .mixed:       return "a real mix of good and hard days"
        case .steady:      return "steady, leaning gently one way"
        }
    }

    // MARK: - Small helpers

    static func cleanText(_ s: String?) -> String {
        (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Trim a transcript to a short snippet on a word boundary.
    static func snippet(_ s: String, limit: Int = 160) -> String {
        let t = cleanText(s)
        if t.count <= limit { return t }
        let cut = String(t.prefix(limit))
        if let sp = cut.lastIndex(of: " ") { return String(cut[..<sp]) + "\u{2026}" }
        return cut + "\u{2026}"
    }

    static func dayDate(_ key: String, cal: Calendar = .gregorianUTC) -> Date? {
        let p = key.split(separator: "-")
        guard p.count == 3, let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]) else { return nil }
        return cal.date(from: DateComponents(year: y, month: m, day: d))
    }

    /// "the 14th" — a friendly reference to a day within a sentence.
    static func dayName(_ key: String) -> String {
        guard let d = dayDate(key) else { return "that day" }
        let day = Calendar.gregorianUTC.component(.day, from: d)
        return "the \(day)\(ordinalSuffix(day))"
    }

    private static func ordinalSuffix(_ n: Int) -> String {
        if (11...13).contains(n % 100) { return "th" }
        switch n % 10 { case 1: return "st"; case 2: return "nd"; case 3: return "rd"; default: return "th" }
    }

    static let weekdayNames: [Int: String] = [
        1: "Sundays", 2: "Mondays", 3: "Tuesdays", 4: "Wednesdays", 5: "Thursdays", 6: "Fridays", 7: "Saturdays"
    ]
}

extension Calendar {
    /// A fixed Gregorian/UTC calendar for the diary's date-key maths, so a review is identical regardless of the
    /// phone's time zone (the keys are already the phone's own calendar day).
    static let gregorianUTC: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        c.firstWeekday = 1
        return c
    }()
}
