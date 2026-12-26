import Foundation
import UserNotifications
import Darwin

/// Medication reminders — private, on device. Each medicine has a schedule (set times every day, set
/// times on chosen weekdays, or every N hours within waking hours), an optional start and end date, and
/// an optional follow-up ("refill / see the doctor in 3 months"). Reminders arrive with "Taken" and
/// "Snooze 10 min" buttons; every dose is logged so the screen shows what's done today and this week.
///
/// iPhone allows an app 64 scheduled alerts at once, so open-ended schedules use repeating alerts (one
/// per time, or per time-and-weekday), and dated ones (start later / end on a date) are put in as far ahead as
/// there's room: every medicine's next dose always, however far off. Topped up whenever Tenzy wakes. A reminder tool — not medical advice.
struct TimeOfDay: Codable, Hashable, Comparable {
    var hour: Int
    var minute: Int
    static func < (a: TimeOfDay, b: TimeOfDay) -> Bool { (a.hour, a.minute) < (b.hour, b.minute) }
    var label: String {
        let d = Calendar.current.date(bySettingHour: hour, minute: minute, second: 0, of: Date()) ?? Date()
        return d.saidTime
    }
}

struct Med: Identifiable, Codable, Equatable {
    /// How often, in plain words. The first four are the originals; the rest came 26 Dec (owner: "I take a medicine every
    /// 3 months, how would I set that up?"). Every case is saved by name, so lists from before still load.
    enum Pattern: String, Codable, CaseIterable {
        case daily, weekdays, everyHours, everyDays, everyWeeks, everyMonths, monthDay, cycle, once, asNeeded
        /// Due on some days only, far enough apart that a heads-up a few days before and a Calendar entry make sense.
        var longGap: Bool { [.everyWeeks, .everyMonths, .monthDay, .once].contains(self) }
        /// Booked as dated alerts, never as iPhone's repeating ones (a repeat can't say "every 3rd month" or "the 31st, or the last day").
        var dated: Bool { ![.daily, .weekdays, .everyHours, .asNeeded].contains(self) }
    }

    var id = UUID()
    var name: String = ""
    var dose: String = ""            // "1 tablet", "5 ml"
    var note: String = ""            // "with food"
    var pattern: Pattern = .daily
    var times: [TimeOfDay] = [TimeOfDay(hour: 8, minute: 0)]
    var weekdays: Set<Int> = [2, 3, 4, 5, 6]          // Calendar weekday: 1 = Sunday … 7 = Saturday
    var everyHours: Int = 8
    var firstHour: Int = 8
    var lastHour: Int = 22
    var start: Date = Calendar.current.startOfDay(for: Date())
    var end: Date?
    /// When it was put in Tenzy: an earlier dose that day was never Tenzy's to remind of, so it isn't "missed" (23 Dec).
    var added: Date?
    func counts(_ at: Date) -> Bool { added.map { at >= $0 } ?? true }
    var followUp: Date?
    var followUpNote: String = "Refill or check in with your doctor"
    var paused = false
    // Optional pill count (optional so medicines saved before this still load): how many are left, how many
    // each dose uses, and the count at which to say "time to refill".
    var supply: Int?
    var perDose: Int?
    var refillAt: Int?
    /// "As needed" only: what the label says, typed or read by the person. Tenzy counts, it never works a dose out.
    var gapHours: Int?
    var maxADay: Int?
    // 26 Dec, optional so lists from before still load:
    /// N for every N days / weeks / months.
    var every: Int?
    /// The date each month (1-31); a month without it uses its last day.
    var dayOfMonth: Int?
    /// Cycles: days taking it, then days off (21 on / 7 off), counted from the start date.
    var daysOn: Int?
    var daysOff: Int?
    /// Long gaps: an extra heads-up this many days before each dose, as well as the one on the day.
    var earlyDays: Int?
    /// From the name search: the strength on the pack ("150 mg/mL") and its form ("auto-injector").
    var strength: String?
    var form: String?

    /// The times it's due, without the words around them. Changed times say nothing about the days before.
    var timing: [String] { [pattern.rawValue, "\(times.sorted().map { [$0.hour, $0.minute] })", "\(weekdays.sorted())", "\(everyHours) \(firstHour) \(lastHour)", "\(every ?? 0) \(dayOfMonth ?? 0) \(daysOn ?? 0) \(daysOff ?? 0) \(pattern.dated ? start.timeIntervalSince1970 : 0)"] }
    /// What the alert says under the name: the dose, the strength, the note.
    var alertBody: String { [dose, strength ?? "", note].filter { !$0.isEmpty }.joined(separator: " · ") }
}

struct DoseLog: Codable, Identifiable, Equatable {
    var id = UUID()
    var medID: UUID
    var scheduled: Date
    var taken: Date?
    var skipped: Bool?        // left out on purpose: not taken, and not forgotten either
}

enum MedSchedule {
    static let category = "MED"
    static let takenAction = "MED_TAKEN"
    static let snoozeAction = "MED_SNOOZE"
    /// Leave room under iPhone's 64 for Tenzy's other reminders.
    /// At most 56; less when Tenzy's other switched-on alerts need the room (25 Dec: medicines must never take the
    /// diary's or bedtime's place). Set by `MedStore.reschedule` from what is booked.
    nonisolated(unsafe) static var budget = 56
    static let most = 56
    /// What medicines may use: iPhone's 64, less every other alert Tenzy has booked, less the ones switched on that may
    /// be on their way in (diary, bedtime, monthly review), less one spare. Pure.
    static func room(others: Int, switchedOn: Int) -> Int { max(8, min(most, 64 - others - switchedOn - 1)) }
    static let lookaheadDays = 60

    /// The clock times a med is due on any day it's due.
    static func clockTimes(_ m: Med) -> [TimeOfDay] {
        switch m.pattern {
        case .asNeeded: return []
        case .daily, .weekdays, .everyDays, .everyWeeks, .everyMonths, .monthDay, .cycle, .once:
            return Array(Set(m.times)).sorted()
        case .everyHours:
            let step = max(1, min(24, m.everyHours))
            let last = m.lastHour >= m.firstHour ? m.lastHour : m.firstHour
            return stride(from: m.firstHour, through: last, by: step).map { TimeOfDay(hour: $0 % 24, minute: 0) }
        }
    }

    /// Is the med due at all on `day`?
    static func isDue(_ m: Med, on day: Date, cal: Calendar = .current) -> Bool {
        guard !m.paused else { return false }
        let d = cal.startOfDay(for: day)
        if d < cal.startOfDay(for: m.start) { return false }
        if let e = m.end, d > cal.startOfDay(for: e) { return false }
        let first = cal.startOfDay(for: m.start)
        switch m.pattern {
        case .weekdays: return m.weekdays.contains(cal.component(.weekday, from: d))
        case .daily, .everyHours, .asNeeded: return true
        case .everyDays: return daysBetween(first, d, cal) % max(1, m.every ?? 2) == 0
        case .everyWeeks: return daysBetween(first, d, cal) % (7 * max(1, m.every ?? 1)) == 0
        case .everyMonths: return isMonthStep(from: first, to: d, every: max(1, m.every ?? 1), cal)
        case .monthDay:
            let want = min(max(1, m.dayOfMonth ?? cal.component(.day, from: first)), cal.range(of: .day, in: .month, for: d)?.count ?? 28)
            return cal.component(.day, from: d) == want
        case .cycle:
            let on = max(1, m.daysOn ?? 21), off = max(0, m.daysOff ?? 7)
            return daysBetween(first, d, cal) % (on + off) < on
        case .once: return d == first
        }
    }

    /// Whole calendar days from `a` to `b` (both start-of-day). Counted on the calendar, so a clock change never shifts it.
    static func daysBetween(_ a: Date, _ b: Date, _ cal: Calendar) -> Int {
        cal.dateComponents([.day], from: cal.startOfDay(for: a), to: cal.startOfDay(for: b)).day ?? 0
    }
    /// Every N months from the first day, always counted from the first day (never from the last dose), so the 31st
    /// stays the 31st: Jan 31 → Apr 30 → Jul 31. A month without that date uses its last day.
    static func isMonthStep(from first: Date, to d: Date, every n: Int, _ cal: Calendar) -> Bool {
        let rough = cal.dateComponents([.month], from: first, to: d).month ?? 0
        for k in [rough - 1, rough, rough + 1] where k >= 0 && k % n == 0 {
            if let x = cal.date(byAdding: .month, value: k, to: first), cal.isDate(x, inSameDayAs: d) { return true }
        }
        return false
    }

    /// The next `count` doses after `after`, however far off (looked for up to 5 years ahead). Pure.
    static func next(_ m: Med, after: Date, count: Int = 3, cal: Calendar = .current) -> [Date] {
        guard m.pattern != .asNeeded, !m.paused else { return [] }
        var out: [Date] = [], day = max(cal.startOfDay(for: after), cal.startOfDay(for: m.start))
        let stop = cal.date(byAdding: .year, value: 5, to: day) ?? day
        while out.count < count, day <= stop {
            if let e = m.end, day > cal.startOfDay(for: e) { break }
            out += doses(m, on: day, cal: cal).filter { $0 > after }.prefix(count - out.count)
            guard let n = cal.date(byAdding: .day, value: 1, to: day) else { break }
            day = n
        }
        return out
    }

    /// The row under it, short so it never wraps: "then Mar 25 · Jun 25" (a year only when it isn't this one).
    static func previewThen(_ m: Med, now: Date = Date(), cal: Calendar = .current) -> String? {
        let n = next(m, after: now, count: 3, cal: cal).dropFirst()
        guard !n.isEmpty else { return nil }
        let loc = Localizer.shared.locale
        return LF("then %@", n.map { d in cal.isDate(d, equalTo: now, toGranularity: .year)
            ? d.formatted(Date.FormatStyle(locale: loc).month(.abbreviated).day())
            : d.formatted(Date.FormatStyle(locale: loc).month(.abbreviated).day().year()) }.joined(separator: " · "))
    }

    /// "Next: Mar 25, 2027 at 9:00 AM" — the live line under the schedule (the later ones go on their own row, `previewThen`).
    static func preview(_ m: Med, now: Date = Date(), cal: Calendar = .current) -> String? {
        let n = next(m, after: now, count: 3, cal: cal)
        guard let first = n.first else { return nil }
        let loc = Localizer.shared.locale
        let s = LF("Next: %@", first.formatted(Date.FormatStyle(locale: loc).month(.abbreviated).day().year()) + " " + L("at") + " " + first.saidTime)
        return s
    }

    /// Every dose of `m` on `day`, as exact dates.
    static func doses(_ m: Med, on day: Date, cal: Calendar = .current) -> [Date] {
        guard isDue(m, on: day, cal: cal) else { return [] }
        return clockTimes(m).compactMap { cal.date(bySettingHour: $0.hour, minute: $0.minute, second: 0, of: day) }
    }

    /// Today's doses across all meds, in time order.
    static func today(_ meds: [Med], now: Date = Date(), cal: Calendar = .current) -> [(med: Med, at: Date)] {
        meds.flatMap { m in doses(m, on: now, cal: cal).map { (m, $0) } }.sorted { $0.at < $1.at }
    }

    /// What should be scheduled with the system, in priority order (soonest first), within the budget.
    struct Plan: Equatable {
        let id: String
        let medID: UUID
        let title: String
        let body: String
        let components: DateComponents
        let repeats: Bool
        let at: Date?         // for one-off alerts
        /// More medicines at the same moment, said in the same alert.
        var also: [UUID] = []
        /// A heads-up days before a dose (long gaps): no Taken button, it isn't the dose.
        var early = false
        /// For a heads-up: the dose it is about.
        var dose: Date? = nil
    }

    /// The heads-up line: "Skyrizi in 2 days" / "Skyrizi tomorrow".
    static func earlyTitle(_ m: Med, days: Int) -> String { days == 1 ? LF("%@ tomorrow", m.name) : LF("%1$@ in %2$d days", m.name, days) }

    static func plans(_ meds: [Med], now: Date = Date(), cal: Calendar = .current) -> (plans: [Plan], dropped: Int, later: [Plan]) {
        var all: [Plan] = [], goesOn: Set<UUID> = []       // goesOn: doses beyond what is put in now
        for m in meds where !m.paused && !m.name.trimmingCharacters(in: .whitespaces).isEmpty {
            let title = LF("Time for %@", m.name)
            let body = m.alertBody
            let openEnded = !m.pattern.dated && m.end == nil && cal.startOfDay(for: m.start) <= cal.startOfDay(for: now)
            if openEnded {
                for t in clockTimes(m) {
                    if m.pattern == .weekdays {
                        for wd in m.weekdays.sorted() {
                            all.append(Plan(id: "med-\(m.id.uuidString)-w\(wd)-\(t.hour)-\(t.minute)", medID: m.id, title: title,
                                            body: body, components: DateComponents(hour: t.hour, minute: t.minute, weekday: wd),
                                            repeats: true, at: nil))
                        }
                    } else {
                        all.append(Plan(id: "med-\(m.id.uuidString)-d-\(t.hour)-\(t.minute)", medID: m.id, title: title, body: body,
                                        components: DateComponents(hour: t.hour, minute: t.minute), repeats: true, at: nil))
                    }
                }
            } else {
                // Its next dose, however far off, and then as far ahead as there may be room for.
                // Long gaps (every 3 months, the 1st of the month…): the next three doses, however far off, so a phone that
                // isn't opened for months still rings; the rest go in each time Tenzy wakes (opened or in the background).
                var found = 0, from = max(cal.startOfDay(for: now), cal.startOfDay(for: m.start)), lastAt: Date?
                let least = m.pattern.longGap || m.pattern == .everyDays ? 3 : 1
                let last = m.end ?? .distantFuture, far = cal.date(byAdding: .day, value: lookaheadDays, to: from) ?? from
                let early = m.pattern.longGap ? max(0, m.earlyDays ?? 0) : 0
                while from <= last, found < least || (from < far && found < budget) {
                    for at in doses(m, on: from, cal: cal) where at > now {
                        found += 1; lastAt = at
                        all.append(Plan(id: "med-\(m.id.uuidString)-o\(Int(at.timeIntervalSince1970))", medID: m.id, title: title,
                                        body: body, components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at),
                                        repeats: false, at: at))
                        if early > 0, let soon = cal.date(byAdding: .day, value: -early, to: at), soon > now {
                            all.append(Plan(id: "med-\(m.id.uuidString)-e\(Int(at.timeIntervalSince1970))", medID: m.id, title: earlyTitle(m, days: early),
                                            body: LF("Due %@", at.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated).month(.abbreviated).day()) + " " + L("at") + " " + at.saidTime),
                                            components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: soon), repeats: false, at: soon, early: true, dose: at))
                        }
                    }
                    guard let next = cal.date(byAdding: .day, value: 1, to: from), next.timeIntervalSince(now) < 5 * 366 * 86_400 else { break }
                    from = next
                }
                if !next(m, after: lastAt ?? now, count: 1, cal: cal).isEmpty { goesOn.insert(m.id) }
            }
            if let f = m.followUp, f > now {
                let at = cal.date(bySettingHour: 10, minute: 0, second: 0, of: f) ?? f
                all.append(Plan(id: "med-\(m.id.uuidString)-follow", medID: m.id, title: "\(m.name): \(L(m.followUpNote))",
                                body: L("The follow-up you set in Tenzy."), components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at),
                                repeats: false, at: at))
            }
        }
        // More than there's room for: medicines due at the same moment share one alert, that names them all.
        if all.count > budget { all = together(all) }
        // Still too many: every dose becomes its own alert at its own time, and the nearest ones go in. A dose is never moved, not even by a minute (24 Dec:
        // grouping doses an hour apart rang early, wrong for something like insulin). What doesn't fit is put in when Tenzy wakes, and the page says from when.
        if all.count > budget - 1, all.contains(where: \.repeats) {
            var dated = all.filter { !$0.repeats }
            for p in all where p.repeats {
                var n = 0
                cal.enumerateDates(startingAfter: now, matching: p.components, matchingPolicy: .nextTime) { d, _, stop in
                    guard let d, d.timeIntervalSince(now) < 15 * 86_400, n < budget else { stop = true; return }
                    n += 1
                    dated.append(Plan(id: "\(p.id)-o\(Int(d.timeIntervalSince1970))", medID: p.medID, title: p.title, body: p.body,
                                      components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: d), repeats: false, at: d, also: p.also))
                }
            }
            all = dated
        }
        let line = all.filter(\.repeats) + all.filter { !$0.repeats }.sorted { ($0.at ?? now) < ($1.at ?? now) }
        var kept = Array(line.prefix(line.count > budget || !goesOn.isEmpty ? budget - 1 : budget)); let out = Array(line.dropFirst(kept.count))
        // Doses that aren't in yet: Tenzy puts them in whenever it wakes. If it never does, an alert just after the last one in says so.
        let missing = goesOn.union(out.flatMap { [$0.medID] + $0.also })
        let gap = out.isEmpty ? missing.compactMap({ id in kept.filter { $0.medID == id || $0.also.contains(id) }.compactMap(\.at).max() }).min() : kept.compactMap(\.at).max()
        if let gap {
            let at = gap.addingTimeInterval(60)
            kept.append(Plan(id: "med-more", medID: meds.first?.id ?? UUID(), title: L("Open Tenzy to keep your medicine reminders coming"), body: L("The next ones are put in when you open it."),
                             components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at), repeats: false, at: at))
        }
        return (kept, out.count, out)
    }
    private static func together(_ all: [Plan]) -> [Plan] {
        var order: [String] = [], groups: [String: [Plan]] = [:]
        for p in all {
            let c = p.components, key = p.id.hasSuffix("-follow") || p.early ? p.id : "\(p.repeats) \(c.year ?? 0) \(c.month ?? 0) \(c.day ?? 0) \(c.weekday ?? 0) \(c.hour ?? 0) \(c.minute ?? 0)"
            if groups[key] == nil { order.append(key) }; groups[key, default: []].append(p)
        }
        return order.map { key in
            let g = groups[key]!; guard g.count > 1, let f = g.first else { return g[0] }
            let names = g.map { p in p.title.replacingOccurrences(of: LF("Time for %@", ""), with: "") + (p.body.isEmpty ? "" : " (\(p.body))") }
            return Plan(id: f.id + "-all", medID: f.medID, title: LF("Time for %d medicines", g.count), body: names.joined(separator: ", "), components: f.components, repeats: f.repeats, at: f.at, also: g.dropFirst().map(\.medID))
        }
    }

    // MARK: - A dose while the phone was off

    /// When this phone was switched on.
    static var switchedOn: Date {
        var t = timeval(), n = MemoryLayout<timeval>.size, what = [CTL_KERN, KERN_BOOTTIME]
        return sysctl(&what, 2, &t, &n, nil, 0) == 0 && t.tv_sec > 0 ? Date(timeIntervalSince1970: Double(t.tv_sec)) : .distantPast
    }
    /// iPhone doesn't give an alert whose time went by while it was off. The doses of the last day before it was switched on that aren't marked taken, since Tenzy last looked.
    static func whileOff(_ meds: [Med], taken: (Med, Date) -> Bool, on: Date, lastLook: Date, now: Date = Date(), cal: Calendar = .current) -> [(med: Med, at: Date)] {
        guard on > lastLook, on <= now else { return [] }
        let from = max(lastLook, on.addingTimeInterval(-86_400))
        return [-1, 0].compactMap { cal.date(byAdding: .day, value: $0, to: now) }.flatMap { d in meds.flatMap { m in doses(m, on: d, cal: cal).map { (m, $0) } } }
            .filter { $0.1 > from && $0.1 < on && $0.0.counts($0.1) && !taken($0.0, $0.1) }.sorted { $0.1 < $1.1 }
    }

    // MARK: - Pill count

    /// Doses a week, from the schedule (a "some days" medicine counts only its days).
    static func dosesPerWeek(_ m: Med) -> Int { Int(dosesPerDay(m) * 7) }
    /// Doses a day on average (every 3 months is about 1/91 a day), so a pill count lasts the right number of days.
    static func dosesPerDay(_ m: Med) -> Double {
        let t = Double(clockTimes(m).count)
        switch m.pattern {
        case .daily, .everyHours: return t
        case .weekdays: return t * Double(m.weekdays.count) / 7
        case .everyDays: return t / Double(max(1, m.every ?? 2))
        case .everyWeeks: return t / Double(7 * max(1, m.every ?? 1))
        case .everyMonths: return t / (30.44 * Double(max(1, m.every ?? 1)))
        case .monthDay: return t / 30.44
        case .cycle: let on = Double(max(1, m.daysOn ?? 21)); return t * on / (on + Double(max(0, m.daysOff ?? 7)))
        case .once, .asNeeded: return 0
        }
    }
    /// Roughly how many days the pills last, or nil when not counting.
    static func daysLeft(_ m: Med) -> Int? {
        guard let left = m.supply else { return nil }
        let perDay = dosesPerDay(m) * Double(max(1, m.perDose ?? 1))
        return perDay > 0 ? Int((Double(left) / perDay).rounded(.down)) : nil
    }
    /// The count after a dose is logged (+1 dose back when it's un-logged). Never below zero.
    static func counted(_ m: Med, taken: Bool) -> Med {
        var x = m
        guard let left = m.supply else { return x }
        let n = max(1, m.perDose ?? 1)
        x.supply = max(0, taken ? left - n : left + n)
        return x
    }
    /// True only on the dose that takes the count down to the refill point — so the alert comes once, not every dose.
    static func crossedRefill(from old: Med, to new: Med) -> Bool {
        guard let a = old.supply, let b = new.supply else { return false }
        let at = old.refillAt ?? 7
        return a > at && b <= at
    }
    static func refillMessage(_ m: Med) -> (title: String, body: String) {
        let left = m.supply ?? 0
        let days = daysLeft(m).map { $0 <= 0 ? L("That's less than a day.") : $0 == 1 ? L("That's about 1 day.") : LF("That's about %d days.", $0) }
        return (LF("Time to refill %@", m.name), [LF("%d left.", left), days, L("Order more or ask your pharmacy, then update the count in Tenzy.")].compactMap { $0 }.joined(separator: " "))
    }
    static func postRefill(_ m: Med) {
        let msg = refillMessage(m)
        let c = UNMutableNotificationContent()
        c.title = msg.title; c.body = msg.body; c.sound = .default
        c.userInfo = ["open": "medreminder"]; c.threadIdentifier = "medicine"
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "medrefill-\(m.id.uuidString)", content: c, trigger: nil))
    }

    /// "Mon, Wed, Fri at 8:00 AM and 8:00 PM" — plain words for the schedule.
    static func summary(_ m: Med) -> String {
        let times = MedSchedule.clockTimes(m).map(\.label)
        let timeText = times.count <= 4 ? times.joined(separator: ", ") : LF("%d times a day", times.count)
        var s: String
        switch m.pattern {
        case .asNeeded:
            s = L("When you need it")
            if let g = m.gapHours { s += " · " + LF("at least %d hours apart", g) }
            if let n = m.maxADay { s += " · " + LF("at most %d a day", n) }
        case .daily: s = LF("Every day at %@", timeText)
        case .everyHours: s = LF("Every %1$d hours: %2$@", m.everyHours, timeText)
        case .everyDays: s = LF("Every %1$d days at %2$@", max(1, m.every ?? 2), timeText)
        case .everyWeeks: s = (m.every ?? 1) <= 1 ? LF("Every week at %@", timeText) : LF("Every %1$d weeks at %2$@", m.every ?? 1, timeText)
        case .everyMonths: s = (m.every ?? 1) <= 1 ? LF("Every month at %@", timeText) : LF("Every %1$d months at %2$@", m.every ?? 1, timeText)
        case .monthDay: s = LF("Day %1$d of each month at %2$@", m.dayOfMonth ?? Calendar.current.component(.day, from: m.start), timeText)
        case .cycle: s = LF("%1$d days on, %2$d off, at %3$@", max(1, m.daysOn ?? 21), max(0, m.daysOff ?? 7), timeText)
        case .once: s = LF("Once, %1$@ at %2$@", m.start.saidDay, timeText)
        case .weekdays:
            var week = Calendar.current; week.locale = Localizer.shared.locale
            let names = [2, 3, 4, 5, 6, 7, 1].filter { m.weekdays.contains($0) }.map { week.shortWeekdaySymbols[$0 - 1] }
            s = LF("%1$@ at %2$@", names.joined(separator: ", "), timeText)
        }
        if let e = m.end, m.pattern != .once { s += " · " + LF("until %@", e.saidDay) }
        if m.pattern.longGap, let n = m.earlyDays, n > 0 { s += " · " + (n == 1 ? L("heads-up the day before") : LF("heads-up %d days before", n)) }
        if let f = m.followUp { s += " · " + LF("follow-up %@", f.saidDay) }
        if let left = m.supply { s += " · " + (daysLeft(m).map { LF("%1$d left (about %2$d days)", left, $0) } ?? LF("%d left", left)) }
        return s
    }

    // MARK: - System scheduling

    static func registerCategory() -> UNNotificationCategory {
        UNNotificationCategory(identifier: category,
                               actions: [UNNotificationAction(identifier: takenAction, title: L("Taken ✓"), options: []),
                                         UNNotificationAction(identifier: snoozeAction, title: L("Snooze 10 min"), options: [])]
                                    + (MedCare.caregiverName.isEmpty ? [] : [UNNotificationAction(identifier: MedCare.textAction, title: LF("Text %@", MedCare.caregiverName), options: [.foreground])]),
                               intentIdentifiers: [], options: [])
    }

    /// Replace every Tenzy med alert with `plans`.
    static func apply(_ plans: [Plan]) {
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { pending in
            let old = pending.map(\.identifier).filter { $0.hasPrefix("med-") && !$0.hasPrefix("med-snooze") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            for p in plans {
                let c = UNMutableNotificationContent()
                c.title = p.title
                c.body = p.body
                c.sound = .default
                c.threadIdentifier = "medicine"   // its own stack: a dose is never folded in with autoruns or results
                c.categoryIdentifier = category
                c.userInfo = p.id == "med-more" ? ["open": "medreminder"] : ["med": p.medID.uuidString, "meds": ([p.medID] + p.also).map(\.uuidString)]
                if let at = p.at, p.id != "med-more" { c.userInfo["dose"] = at.timeIntervalSince1970 }
                if p.id == "med-more" { c.categoryIdentifier = "" }
                // A heads-up isn't the dose: no Taken button; a tap opens that medicine.
                if p.early, let at = p.at { c.categoryIdentifier = ""; c.userInfo = ["open": "medreminder", "med": p.medID.uuidString, "soon": true, "dose": (p.dose ?? at).timeIntervalSince1970] }
                let trigger = UNCalendarNotificationTrigger(dateMatching: p.components, repeats: p.repeats)
                center.add(UNNotificationRequest(identifier: p.id, content: c, trigger: trigger))
            }
        }
    }

    static func snooze(_ content: UNNotificationContent, minutes: Int = 10) {
        let c = (content.mutableCopy() as? UNMutableNotificationContent) ?? UNMutableNotificationContent()
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(minutes * 60), repeats: false)
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "med-snooze-\(UUID().uuidString)", content: c, trigger: trigger))
    }
}

/// The meds and the dose log, saved privately in the app's own storage.
@MainActor
final class MedStore: ObservableObject {
    static let shared = MedStore()
    @Published private(set) var meds: [Med] = []
    @Published private(set) var log: [DoseLog] = []
    @Published private(set) var droppedAlerts = 0
    /// The first dose that won't alert until Tenzy is opened, and which ones, said on the page.
    @Published private(set) var laterFrom: Date?
    @Published private(set) var laterNames: [String] = []

    private struct Saved: Codable { var meds: [Med]; var log: [DoseLog] }
    private static var url: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("tenzy-meds.json")
    }

    /// One medicine or dose that can't be read never takes the others with it (see SafeList).
    nonisolated static func read(_ d: Data, aside: URL? = SafeList.asideFolder) -> ([Med], [DoseLog]) {
        if let s = try? JSONDecoder().decode(Saved.self, from: d) { return (s.meds, s.log) }
        struct Loose: Decodable { var meds: [SafeList.Maybe<Med>]?; var log: [SafeList.Maybe<DoseLog>]? }
        if let aside { SafeList.putAside(d, name: "Med", in: aside) }
        let s = try? JSONDecoder().decode(Loose.self, from: d)
        return ((s?.meds ?? []).compactMap(\.value), (s?.log ?? []).compactMap(\.value))
    }

    private let file: ListFile
    private static let waitingKey = "meds.takenWhileLocked"

    init(file url: URL? = nil) {
        file = ListFile(url ?? Self.url, whileLocked: true)
        read(); if file.locked { file.whenUnlocked { [weak self] in self?.catchUp() } }
    }
    private func read() {
        guard let d = file.read() else { return }
        let was = Self.read(d)
        meds = ListFile.joined(was.0, meds); log = ListFile.joined(was.1, log)
    }
    /// The phone is unlocked: the list as it really is, and the doses ticked off on the Lock Screen meanwhile.
    func catchUp() {
        guard file.locked else { return }
        read()
        guard !file.locked else { return }
        let waiting = UserDefaults.standard.dictionary(forKey: Self.waitingKey) as? [String: Double] ?? [:]
        UserDefaults.standard.removeObject(forKey: Self.waitingKey)
        for (id, at) in waiting { if let id = UUID(uuidString: String(id.prefix(36))) { takenFromAlert(medID: id, now: Date(timeIntervalSince1970: at)) } }
        persist(); reschedule()
    }

    /// Screenshots and UI tests only (-sample): two made-up everyday supplements, so the store pictures show the
    /// tool in use instead of an empty list. Never runs for a person.
    func addSampleIfEmpty() {
        guard Launch.sample, meds.isEmpty else { return }
        save(Med(name: "Vitamin D", dose: "1 capsule", note: "with breakfast", times: [TimeOfDay(hour: 8, minute: 0)], supply: 24, perDose: 1, refillAt: 7))
        save(Med(name: "Magnesium", dose: "1 tablet", note: "", times: [TimeOfDay(hour: 21, minute: 0)], supply: 5, perDose: 1, refillAt: 7))
        // This morning's dose already taken, the way a real day looks — not a red "Missed!".
        for (m, at) in MedSchedule.today(meds) where at <= Date() { setTaken(m, at: at, true) }
    }

    func save(_ m: Med) {
        var m = m; let was = meds.first { $0.id == m.id }
        // New, or due at other times from now on: the days before aren't judged by the new times (24 Dec: a dose moved from 8 to 9 made the whole week look missed).
        if was == nil ? m.added == nil : was?.timing != m.timing { m.added = Date() }
        if let i = meds.firstIndex(where: { $0.id == m.id }) { meds[i] = m } else { meds.append(m) }
        persist(); reschedule()
    }

    func delete(_ m: Med) {
        AppBin.keep(.medicine, title: m.name, item: m)
        meds.removeAll { $0.id == m.id }
        log.removeAll { $0.medID == m.id }
        persist(); reschedule()
    }

    func togglePaused(_ m: Med) {
        guard let i = meds.firstIndex(where: { $0.id == m.id }) else { return }
        meds[i].paused.toggle(); persist(); reschedule()
    }

    func isTaken(_ m: Med, at: Date) -> Bool {
        log.contains { $0.medID == m.id && abs($0.scheduled.timeIntervalSince(at)) < 60 && $0.taken != nil }
    }

    func isSkipped(_ m: Med, at: Date) -> Bool { log.contains { $0.medID == m.id && abs($0.scheduled.timeIntervalSince(at)) < 60 && $0.skipped == true } }
    /// Left out on purpose. The count stays, nothing nags, and it doesn't show as missed.
    func skip(_ m: Med, at: Date, _ on: Bool) {
        if isTaken(m, at: at) { setTaken(m, at: at, false) }
        log.removeAll { $0.medID == m.id && abs($0.scheduled.timeIntervalSince(at)) < 60 }
        if on { log.append(DoseLog(medID: m.id, scheduled: at, taken: nil, skipped: true)); MedCare.cancel(m.id, dose: at) }
        persist()
    }

    // "As needed": each one is written down when it's taken.
    func took(_ m: Med, at: Date = Date()) { setTaken(m, at: at, true, when: at) }
    func taken(_ m: Med) -> [Date] { log.filter { $0.medID == m.id }.compactMap(\.taken).sorted() }

    func setTaken(_ m: Med, at: Date, _ taken: Bool, when: Date = Date()) {
        // Count pills only when the logged state really changes (a second tap on Taken doesn't take two).
        if isTaken(m, at: at) != taken, let i = meds.firstIndex(where: { $0.id == m.id }), meds[i].supply != nil {
            let before = meds[i]
            meds[i] = MedSchedule.counted(before, taken: taken)
            if MedSchedule.crossedRefill(from: before, to: meds[i]) {
                let after = meds[i]
                Task { if await NotifyPermission.state() == .allowed { MedSchedule.postRefill(after) } }
            }
        }
        log.removeAll { $0.medID == m.id && abs($0.scheduled.timeIntervalSince(at)) < 60 }
        if taken { log.append(DoseLog(medID: m.id, scheduled: at, taken: when)); MedCare.cancel(m.id, dose: at) }
        let cutoff = Calendar.current.date(byAdding: .day, value: -400, to: Date()) ?? Date()      // a year to look back on, and to show a doctor
        log.removeAll { $0.scheduled < cutoff }
        persist()
    }

    /// From a notification's "Taken" button: log the dose nearest to now.
    func takenFromAlert(medID: UUID, now: Date = Date(), dose: Date? = nil) {
        if file.locked {
            var waiting = UserDefaults.standard.dictionary(forKey: Self.waitingKey) as? [String: Double] ?? [:]
            waiting["\(medID.uuidString) \(Int(now.timeIntervalSince1970))"] = now.timeIntervalSince1970
            UserDefaults.standard.set(waiting, forKey: Self.waitingKey)
            return
        }
        guard let m = meds.first(where: { $0.id == medID }) else { return }
        // The alert says which dose it was (26 Dec): an every-3-months dose marked the next morning is still that dose.
        let nearest = dose ?? MedSchedule.doses(m, on: now).min { abs($0.timeIntervalSince(now)) < abs($1.timeIntervalSince(now)) } ?? now
        setTaken(m, at: nearest, true)
        if focus?.med == medID { focus = nil }
    }

    /// Medicines that came in a link (or were found on the clipboard), waiting for "Add all".
    @Published var offered: [Med]?

    /// A tapped medicine alert: that medicine and dose, shown at the top of the page with Taken and Snooze.
    struct Focus: Equatable { let med: UUID; let dose: Date?; let soon: Bool }
    @Published var focus: Focus?
    /// The dose a tapped alert is about: the one it names, or the nearest one to now.
    func focusDose(_ f: Focus, now: Date = Date()) -> (med: Med, at: Date)? {
        guard let m = meds.first(where: { $0.id == f.med }) else { return nil }
        if let d = f.dose { return (m, d) }
        let near = [-1, 0, 1].compactMap { Calendar.current.date(byAdding: .day, value: $0, to: now) }.flatMap { MedSchedule.doses(m, on: $0) }
        return near.min { abs($0.timeIntervalSince(now)) < abs($1.timeIntervalSince(now)) }.map { (m, $0) } ?? MedSchedule.next(m, after: now, count: 1).first.map { (m, $0) }
    }
    /// Snooze from the page: the same alert, with Taken and Snooze, in `minutes`.
    func snooze(_ m: Med, at: Date, minutes: Int = 10) {
        let c = UNMutableNotificationContent()
        c.title = LF("Time for %@", m.name); c.body = m.alertBody; c.sound = .default
        c.threadIdentifier = "medicine"; c.categoryIdentifier = MedSchedule.category
        c.userInfo = ["med": m.id.uuidString, "meds": [m.id.uuidString], "dose": at.timeIntervalSince1970]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "med-snooze-\(UUID().uuidString)", content: c,
                                                                     trigger: UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(minutes * 60), repeats: false)))
        if focus?.med == m.id { focus = nil }
    }

    /// Doses taken vs. due over the last 7 days (up to now).
    func week(now: Date = Date()) -> (taken: Int, due: Int) {
        let cal = Calendar.current
        var due = 0, taken = 0
        for back in 0..<7 {
            guard let day = cal.date(byAdding: .day, value: -back, to: now) else { continue }
            for m in meds { for at in MedSchedule.doses(m, on: day) where at <= now && !isSkipped(m, at: at) && (m.counts(at) || isTaken(m, at: at)) { due += 1; if isTaken(m, at: at) { taken += 1 } } }
        }
        return (taken, due)
    }

    func reschedule() {
        if file.locked { return }      // a list that can't be read yet isn't an empty one: its reminders stay
        bookNow()   // straight away with the room last measured; booked again below if the other alerts need more
        UNUserNotificationCenter.current().getPendingNotificationRequests { pending in
            let ids = Set(pending.map(\.identifier))
            let others = ids.filter { !($0.hasPrefix("med-") && !$0.hasPrefix("med-snooze")) }
            let d = UserDefaults.standard
            let coming = [("daydiary.remind", DayDiary.reminderID), (MonthReviewNotify.onKey, MonthReviewNotify.reminderID), ("rest.bedtime.on", RestNight.id)]
                .filter { d.bool(forKey: $0.0) && !others.contains($0.1) }.count
            let room = MedSchedule.room(others: others.count, switchedOn: coming)
            Task { @MainActor in if room != MedSchedule.budget { MedSchedule.budget = room; self.bookNow() } }
        }
    }

    private func bookNow() {
        let r = MedSchedule.plans(meds)
        droppedAlerts = r.dropped
        laterFrom = r.later.first?.at
        laterNames = r.later.prefix(4).compactMap { p in p.at.map { "\(p.also.isEmpty ? p.title.replacingOccurrences(of: LF("Time for %@", ""), with: "") : p.body) \($0.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated))) \($0.saidTime)" } }
        MedSchedule.apply(r.plans)
        MedCare.refresh(self)
    }

    /// Whenever Tenzy wakes (opened, or for a background check): the coming doses go in, and one that fell while the phone was off is told about.
    func wake(now: Date = Date()) {
        reschedule()
        guard !file.locked else { return }
        let d = UserDefaults.standard, key = "meds.lastLook", last = d.object(forKey: key) as? Date ?? now; d.set(now, forKey: key)
        let off = MedSchedule.whileOff(meds, taken: { isTaken($0, at: $1) }, on: MedSchedule.switchedOn, lastLook: last, now: now); guard !off.isEmpty else { return }
        let c = UNMutableNotificationContent(); c.title = L("Medicine due while your phone was off")
        c.body = off.map { "\($0.med.name) \($0.at.saidTime)" }.joined(separator: ", ") + ". " + L("Mark it if you took it. If not, ask your pharmacist or doctor what to do."); c.sound = .default; c.userInfo = ["open": "medreminder"]; c.threadIdentifier = "medicine"
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "medoff-\(Int(now.timeIntervalSince1970))", content: c, trigger: nil))
    }
    nonisolated static var any: Bool { UserDefaults.standard.bool(forKey: "meds.any") }

    /// The doses missed in the last 7 days, as "Metformin Tue 8 PM".
    func missedThisWeek(now: Date = Date()) -> [String] {
        let cal = Calendar.current
        var out: [String] = []
        for back in (0..<7).reversed() {
            guard let day = cal.date(byAdding: .day, value: -back, to: now) else { continue }
            for m in meds { for at in MedSchedule.doses(m, on: day) where at <= now.addingTimeInterval(-3600) && m.counts(at) && !isTaken(m, at: at) && !isSkipped(m, at: at) {
                out.append("\(m.name) \(at.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated))) \(at.saidTime)")
            } }
        }
        return out
    }

    /// Medicines someone sent from their phone, added here (alerts set straight away).
    func add(_ list: [Med]) { meds += list; persist(); reschedule() }

    private func persist() {
        if file.locked { read() }
        UserDefaults.standard.set(meds.contains { !$0.paused }, forKey: "meds.any")
        file.write(try? JSONEncoder().encode(Saved(meds: meds, log: log)))
    }
}
