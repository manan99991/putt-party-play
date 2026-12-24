import Foundation

/// "Remind me to call Mum at 6", "remind me every Monday to put the bins out", "remind me in 20 minutes to check the
/// oven", "tomorrow at 9 remind me to pay rent" — a remind-me sentence in the ask box becomes a set reminder in one tap
/// (26 Nov, Manan: reminders that are genuinely easy). Pure: the sentence and the time now go in, the reminder comes
/// out, so every way of saying it is unit-tested. nil when the sentence isn't a reminder.
///
/// 10 Dec: scored on 64 everyday phrasings plus 22 held back (tools/remindcheck). Now also reads dates ("on the 15th",
/// "December 20", "3rd January"), "in 3 days" / "in two weeks", "next week", "the weekend", "half past 3",
/// "quarter to 7", "5 o'clock", "18:30", and day words ("before bed", "after work", "first thing", "end of the day").
/// Keep tools/remindcheck/sim.py and the Kotlin copy in step with this file.
enum ReminderWords {
    static func isReminder(_ text: String) -> Bool {
        let s = " " + text.lowercased().replacingOccurrences(of: "’", with: "'") + " "
        return [" remind me", " reminder to", " reminder for", " reminder about", " set a reminder", " set reminder",
                " don't let me forget", " dont let me forget", " remind us", " ping me", " nudge me", " i need a reminder"].contains { s.contains($0) }
    }

    /// "Remind me 2 days before my flight": which day that is can't be known, so nothing is set.
    static func isUnclear(_ text: String, now: Date = Date(), calendar: Calendar = .current) -> Bool { isReminder(text) && unclear(DayCount.read(text, now: now, year: false, calendar: calendar), now, calendar) }
    private static func unclear(_ r: DayCount.Read, _ now: Date, _ cal: Calendar) -> Bool {
        if r.unclear { return true }; guard r.counted else { return false }
        // Counted to a day that has gone: "14 days from Nov 28", said at Christmas.
        guard let m = Rx.of(#"\bon ([A-Z][a-z]+) (\d{1,2})\b"#).find(r.text) else { return false }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.calendar = cal; f.timeZone = cal.timeZone; f.dateFormat = "MMMM d yyyy"
        let y = cal.component(.year, from: now), today = cal.startOfDay(for: now)
        guard let near = (y - 1...y + 1).compactMap({ f.date(from: "\(m[1]) \(m[2]) \($0)") }).min(by: { abs($0.timeIntervalSince(today)) < abs($1.timeIntervalSince(today)) }) else { return false }
        return near < today
    }

    private static let months = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
    private static let wd = "(sun|mon|tues?|wed(nes)?|thu(rs)?|fri|sat(ur)?)"
    private static let numberWords: [(String, Int)] = [("forty five", 45), ("forty-five", 45), ("fifteen", 15), ("twenty", 20), ("thirty", 30),
        ("forty", 40), ("eleven", 11), ("twelve", 12), ("three", 3), ("seven", 7), ("eight", 8), ("four", 4), ("five", 5),
        ("nine", 9), ("one", 1), ("two", 2), ("six", 6), ("ten", 10)]

    static func parse(_ text: String, now: Date = Date(), calendar: Calendar = .current) -> OwnReminder? {
        guard isReminder(text) else { return nil }
        let days0 = DayCount.read(text, now: now, year: false, calendar: calendar); if unclear(days0, now, calendar) { return nil }
        let text = days0.text
        // Matched in lower case; what to be reminded of keeps the person's own capitals ("Call Mum").
        var said = " " + text.replacingOccurrences(of: "’", with: "'") + " "
        said = said.replacingOccurrences(of: #"[!?,;]"#, with: " ", options: .regularExpression)
        said = said.replacingOccurrences(of: #"\.(?!\d)"#, with: " ", options: .regularExpression)          // "7.30" keeps its dot
        said = said.replacingOccurrences(of: #"(\d)(st|nd|rd|th)\b"#, with: "$1", options: [.regularExpression, .caseInsensitive])
        for (w, n) in numberWords {
            said = said.replacingOccurrences(of: #"\b(in|at|for) "# + w + #"\b"#, with: "$1 \(n)", options: [.regularExpression, .caseInsensitive])
        }
        said = said.replacingOccurrences(of: #"\bo' ?clock\b|\boclock\b"#, with: " ", options: [.regularExpression, .caseInsensitive])
        let s = said.lowercased()
        var cut: [String] = []                      // the time words found, taken out of what's left to say

        // MARK: repeats
        let dayNames = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
        func dayNumber(_ w: String) -> Int? {
            for (i, n) in dayNames.enumerated() where w.hasPrefix(String(n.prefix(3))) { return i + 1 }
            return nil
        }
        func words(_ m: String) -> [String] { m.split(whereSeparator: { !$0.isLetter }).map(String.init) }
        var days: [Int] = []
        var repeats = false
        if let m = first(#" (every|each) (week ?days?|weekday)s? "#, in: s) ?? first(#" (on )?weekdays "#, in: s) {
            repeats = true; days = [2, 3, 4, 5, 6]; cut.append(m)
        } else if let m = first(#" (every|each|on) weekends? "#, in: s) {
            repeats = true; days = [1, 7]; cut.append(m)
        } else if let m = first(#" (every|each) ("# + wd + #"(day)?s?( and |, ?| & )?)+"#, in: s) {
            repeats = true; cut.append(m)
            days = words(m).compactMap { ["every", "each", "and"].contains($0) ? nil : dayNumber($0) }
        } else if let m = first(#" on ("# + wd + #"days( and |, ?| & )?)+"#, in: s) {
            repeats = true; cut.append(m)     // "on Mondays" repeats; "on Monday" is once
            days = words(m).compactMap { ["on", "and"].contains($0) ? nil : dayNumber($0) }
        } else if let m = first(#" (every|each) (day|morning|evening|night|afternoon) "#, in: s) ?? first(#" daily "#, in: s) ?? first(#" every single day "#, in: s) {
            repeats = true; cut.append(m)
        }

        // MARK: in N minutes / hours (a one-off from now), in N days / weeks
        var exact: Date?
        var daysAhead: Int?
        func count(_ m: String) -> Double {
            let w = m.split(separator: " ").map(String.init)
            if w.count > 1, let n = Double(w[1]) { return n }
            return m.contains("few") ? 3 : m.contains("couple") ? 2 : 1
        }
        if let m = first(#" in (an?|one|\d+|a few|a couple of|a couple) ?(half an? )?(minutes?|mins?|hours?|hrs?) "#, in: s) {
            cut.append(m)
            let n = count(m)
            let secs = m.contains("hour") || m.contains("hr") ? n * 3600 : n * 60
            exact = now.addingTimeInterval(m.contains("half an hour") ? 1800 : secs)
        } else if let m = first(#" in half an hour "#, in: s) {
            cut.append(m); exact = now.addingTimeInterval(1800)
        } else if let m = first(#" in (an?|one|\d+|a few|a couple of|a couple) (days?|weeks?) "#, in: s) {
            cut.append(m); daysAhead = Int(count(m)) * (m.contains("week") ? 7 : 1)
        } else if let m = first(#" (the )?day after tomorrow "#, in: s) {
            cut.append(m); daysAhead = 2
        }

        // MARK: the clock
        var hour: Int?, minute = 0, meridiem: String?
        if let m = first(#" (at )?(quarter|half) (past|after|to) (\d{1,2}) ?(am|pm)? "#, in: s) {
            cut.append(m)
            let h = Int(m.components(separatedBy: CharacterSet.decimalDigits.inverted).first { !$0.isEmpty } ?? "") ?? 12
            let q = m.contains("quarter") ? 15 : 30
            if m.contains(" to ") { hour = (h - 1) % 12 == 0 ? 12 : (h - 1) % 12; minute = 60 - q } else { hour = h; minute = q }
            if m.contains("pm") { meridiem = "pm" } else if m.contains("am") { meridiem = "am" }
        } else if let m = first(#" (at|by|around) (\d{1,2})([:.](\d{2}))? ?(am|pm|a m|p m)? "#, in: s)
                    ?? first(#" (\d{1,2})([:.](\d{2}))? ?(am|pm) "#, in: s) ?? first(#" (\d{1,2}):(\d{2}) "#, in: s) {
            // "for" is not a time word on its own: "a table for 4" is four people, not four o'clock.
            cut.append(m)
            let digits = m.components(separatedBy: CharacterSet.decimalDigits.inverted).filter { !$0.isEmpty }
            hour = digits.first.flatMap(Int.init)
            if digits.count > 1, let mm = Int(digits[1]) { minute = mm }
            if m.contains("pm") || m.contains("p m") { meridiem = "pm" } else if m.contains("am") || m.contains("a m") { meridiem = "am" }
        } else if let m = first(#" (at )?(noon|midday|lunchtime|lunch time) "#, in: s) { cut.append(m); hour = 12 }
        else if let m = first(#" at midnight "#, in: s) { cut.append(m); hour = 0 }

        // MARK: which day, for a one-off
        var dayOffset: Int?
        var onWeekday: Int?
        var weekdayMode: String?                     // "next" (next Friday) or "nextweek" (next week)
        var onDate: (month: Int?, day: Int)?
        let monthAlt = months.joined(separator: "|")
        func monthIn(_ m: String) -> Int? {
            for (i, x) in months.enumerated() where m.range(of: " " + x, options: .literal) != nil { return i + 1 }
            return nil
        }
        func numbers(_ m: String) -> [Int] { m.components(separatedBy: CharacterSet.decimalDigits.inverted).compactMap { Int($0) } }
        if let m = first(#" tomorrow "#, in: s) { cut.append(m); dayOffset = 1 }
        else if let m = first(#" (today|tonight) "#, in: s) { if !cut.contains(m) { cut.append(m) }; dayOffset = 0 }
        else if let m = first(#" (on )?(the )?(\d{1,2}) (of )?("# + monthAlt + #")[a-z]* "#, in: s), let mo = monthIn(m), let d = numbers(m).first {
            cut.append(m); onDate = (mo, d)
        } else if let m = first(#" (on )?("# + monthAlt + #")[a-z]* (the )?(\d{1,2}) "#, in: s), let mo = monthIn(m), let d = numbers(m).first {
            cut.append(m); onDate = (mo, d)
        } else if let m = first(#" on the (\d{1,2}) "#, in: s), let d = numbers(m).first {
            cut.append(m); onDate = (nil, d)
        } else if !repeats, let m = first(#" (on |next |this |coming )?"# + wd + #"day "#, in: s) {
            cut.append(m)
            onWeekday = words(m).compactMap { dayNumber($0) }.first
            if m.trimmingCharacters(in: .whitespaces).hasPrefix("next") { weekdayMode = "next" }
        } else if let m = first(#" next week "#, in: s) {
            cut.append(m); onWeekday = 2; weekdayMode = "nextweek"
        } else if let m = first(#" (this |on the |at the )?weekend "#, in: s) {
            cut.append(m); onWeekday = 7
        }

        // Parts of the day: also say which half of the clock a bare "at 7" means.
        var part: String?
        for (w, p) in [(" tonight ", "night"), (" this evening ", "evening"), (" in the evening ", "evening"), (" every evening ", "evening"),
                       (" this morning ", "morning"), (" in the morning ", "morning"), (" every morning ", "morning"),
                       (" first thing ", "first"), (" when i wake up ", "first"),
                       (" this afternoon ", "afternoon"), (" in the afternoon ", "afternoon"), (" every afternoon ", "afternoon"),
                       (" every night ", "night"), (" at night ", "night"), (" before bed ", "bed"), (" at bedtime ", "bed"),
                       (" before i go to bed ", "bed"), (" after work ", "afterwork"), (" after lunch ", "afterlunch"),
                       (" after dinner ", "afterdinner"),
                       (" tomorrow morning ", "morning"), (" tomorrow afternoon ", "afternoon"), (" tomorrow evening ", "evening"),
                       (" tomorrow night ", "night")] where s.contains(w) {
            part = p; if !cut.contains(w) { cut.append(w) }; break
        }
        if part == nil, let m = first(#" (at |by )?(the )?end of (the )?(work ?)?day "#, in: s) { part = "eod"; cut.append(m) }
        if part == nil, let m = first(#" (on |next |this |every |each )?"# + wd + #"day (morning|afternoon|evening|night) "#, in: s) {
            part = m.split(separator: " ").last.map(String.init); cut.append(m)    // "Friday evening"
        }
        if var h = hour {
            if meridiem == "pm", h < 12 { h += 12 } else if meridiem == "am", h == 12 { h = 0 }
            else if meridiem == nil, h >= 1, h <= 11 {
                if ["evening", "night", "afternoon", "bed", "afterwork", "afterdinner"].contains(part ?? "") { h += 12 }
                else if part != "morning" && part != "first" {
                    // A bare "at 6": the next 6 o'clock that's still ahead — but nobody means 1–6 in the morning.
                    if h <= 6 { h += 12 }
                    else if !repeats, exact == nil, (dayOffset ?? 0) == 0, onWeekday == nil, onDate == nil, daysAhead == nil {
                        let am = calendar.date(bySettingHour: h, minute: minute, second: 0, of: now) ?? now
                        let pm = calendar.date(bySettingHour: h + 12, minute: minute, second: 0, of: now) ?? now
                        if am <= now && pm > now { h += 12 }
                    }
                }
            }
            hour = min(23, h)
        } else if let p = part {
            hour = ["morning": 8, "afternoon": 15, "evening": 19, "night": 21, "first": 7, "bed": 21, "afterwork": 17, "eod": 17,
                    "afterlunch": 13, "afterdinner": 19][p]
            if p == "bed" { minute = 30 }
        }

        // MARK: what to be reminded of
        var what = said
        for c in cut.sorted(by: { $0.count > $1.count }) { what = what.replacingOccurrences(of: c, with: " ", options: .caseInsensitive) }
        for lead in [" please ", " can you ", " could you ", " hey tenzy ", " tenzy ", " hey "] { what = what.replacingOccurrences(of: lead, with: " ", options: .caseInsensitive) }
        what = what.replacingOccurrences(of: #" +"#, with: " ", options: .regularExpression)
        for intro in [#"^ ?(can you |could you |please )?(set (a|me a|up a) |i need a |create a |add a )?reminder (to|for|about|that) "#,
                      #"^ ?(set (a|me a) )?reminder "#,
                      #"^ ?(don'?t let me forget) (to |about )?"#, #"^ ?make sure i "#,
                      #"^ ?(remind|ping|nudge|alert) (me|us) (to|about|that|of|i need to|i have to|we need to|i should|i must|i gotta) "#,
                      #"^ ?(remind|ping|nudge|alert) (me|us) "#, #" (and )?remind me (to|about|that|of) "#, #" (and )?remind me "#] {
            what = what.replacingOccurrences(of: intro, with: " ", options: [.regularExpression, .caseInsensitive])
        }
        what = what.replacingOccurrences(of: #"^ ?(to|about|that) "#, with: " ", options: [.regularExpression, .caseInsensitive])
        what = what.trimmingCharacters(in: .whitespaces)
        what = what.replacingOccurrences(of: #" (at|on|in|by|for|around)$"#, with: "", options: [.regularExpression, .caseInsensitive])
        what = what.replacingOccurrences(of: #" +"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        // "my" back to "your" is wrong in a note to yourself; keep the person's own words, capitalised.
        if what.isEmpty { what = "Reminder" }       // "remind me at 7": the time was the whole of it
        what = what.prefix(1).uppercased() + what.dropFirst()

        // MARK: put it together
        var r = OwnReminder(text: what)
        if let exact {
            r.once = true; r.onceAt = exact
            r.schedule.hour = calendar.component(.hour, from: exact); r.schedule.minute = calendar.component(.minute, from: exact)
            return r
        }
        let h = hour ?? 9
        r.schedule.hour = h; r.schedule.minute = minute
        if repeats {
            r.schedule.days = days
            return r
        }
        r.once = true
        func at(_ day: Date) -> Date { calendar.date(bySettingHour: h, minute: minute, second: 0, of: day) ?? day }
        var when: Date
        if let n = daysAhead {
            when = at(calendar.date(byAdding: .day, value: n, to: now) ?? now)
        } else if let off = dayOffset {
            when = at(calendar.date(byAdding: .day, value: off, to: now) ?? now)
            // "Today at 9" said at 10 means tomorrow — never a reminder in the past.
            if when <= now { when = calendar.date(byAdding: .day, value: 1, to: when) ?? when }
        } else if let d = onDate {
            // A date that's already gone this month (or year) means the next one.
            func make(_ y: Int, _ mo: Int) -> Date? {
                guard let date = calendar.date(from: DateComponents(year: y, month: mo, day: d.day, hour: h, minute: minute)),
                      calendar.component(.day, from: date) == d.day else { return nil }      // no 31 February
                return date
            }
            var y = calendar.component(.year, from: now)
            var mo = d.month ?? calendar.component(.month, from: now)
            if d.month == nil, (make(y, mo).map { $0 <= now } ?? true) { mo = mo % 12 + 1; if mo == 1 { y += 1 } }
            guard var date = make(y, mo) else { return nil }
            if date <= now { guard let next = make(y + 1, mo) else { return nil }; date = next }
            when = date
        } else if let wd = onWeekday {
            let today = calendar.component(.weekday, from: now)
            var ahead = (wd - today + 7) % 7
            if ahead == 0 && at(now) <= now { ahead = 7 }
            // Said on a Wednesday, "next Friday" is the Friday of next week; "next Monday" already is.
            if weekdayMode == "next", today + ahead <= 7 { ahead += 7 }
            if weekdayMode == "nextweek" { ahead = (2 - today + 7) % 7; if ahead == 0 { ahead = 7 } }
            when = at(calendar.date(byAdding: .day, value: ahead, to: now) ?? now)
        } else {
            when = OwnReminders.next(hour: h, minute: minute, after: now, calendar: calendar)
        }
        r.onceAt = when
        return r
    }

    /// The first match of a pattern, as it appears in the sentence.
    private static func first(_ pattern: String, in s: String) -> String? {
        guard let r = s.range(of: pattern, options: .regularExpression) else { return nil }
        return String(s[r])
    }
}
