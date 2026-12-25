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
    enum Pattern: String, Codable, CaseIterable { case daily, weekdays, everyHours, asNeeded }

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

    /// The times it's due, without the words around them. Changed times say nothing about the days before.
    var timing: [String] { [pattern.rawValue, "\(times.sorted().map { [$0.hour, $0.minute] })", "\(weekdays.sorted())", "\(everyHours) \(firstHour) \(lastHour)"] }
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
        case .daily, .weekdays:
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
        if m.pattern == .weekdays { return m.weekdays.contains(cal.component(.weekday, from: d)) }
        return true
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
    }

    static func plans(_ meds: [Med], now: Date = Date(), cal: Calendar = .current) -> (plans: [Plan], dropped: Int, later: [Plan]) {
        var all: [Plan] = [], goesOn: Set<UUID> = []       // goesOn: doses beyond what is put in now
        for m in meds where !m.paused && !m.name.trimmingCharacters(in: .whitespaces).isEmpty {
            let title = LF("Time for %@", m.name)
            let body = [m.dose, m.note].filter { !$0.isEmpty }.joined(separator: " · ")
            let openEnded = m.end == nil && cal.startOfDay(for: m.start) <= cal.startOfDay(for: now)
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
                var found = 0, from = max(cal.startOfDay(for: now), cal.startOfDay(for: m.start))
                let last = m.end ?? .distantFuture, far = cal.date(byAdding: .day, value: lookaheadDays, to: from) ?? from
                while from <= last, found == 0 || (from < far && found < budget) {
                    for at in doses(m, on: from, cal: cal) where at > now {
                        found += 1
                        all.append(Plan(id: "med-\(m.id.uuidString)-o\(Int(at.timeIntervalSince1970))", medID: m.id, title: title,
                                        body: body, components: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at),
                                        repeats: false, at: at))
                    }
                    guard let next = cal.date(byAdding: .day, value: 1, to: from), next.timeIntervalSince(now) < 5 * 366 * 86_400 else { break }
                    from = next
                }
                if nextDay(m, after: from, last, cal) { goesOn.insert(m.id) }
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
    /// Is there a dose on `from` or later?
    private static func nextDay(_ m: Med, after from: Date, _ last: Date, _ cal: Calendar) -> Bool {
        for k in 0..<8 { guard let d = cal.date(byAdding: .day, value: k, to: from), d <= last else { return false }; if !doses(m, on: d, cal: cal).isEmpty { return true } }
        return false
    }
    private static func together(_ all: [Plan]) -> [Plan] {
        var order: [String] = [], groups: [String: [Plan]] = [:]
        for p in all {
            let c = p.components, key = p.id.hasSuffix("-follow") ? p.id : "\(p.repeats) \(c.year ?? 0) \(c.month ?? 0) \(c.day ?? 0) \(c.weekday ?? 0) \(c.hour ?? 0) \(c.minute ?? 0)"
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
    static func dosesPerWeek(_ m: Med) -> Int {
        clockTimes(m).count * (m.pattern == .weekdays ? m.weekdays.count : 7)
    }
    /// Roughly how many days the pills last, or nil when not counting.
    static func daysLeft(_ m: Med) -> Int? {
        guard let left = m.supply else { return nil }
        let perDay = Double(dosesPerWeek(m) * max(1, m.perDose ?? 1)) / 7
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
        case .weekdays:
            var week = Calendar.current; week.locale = Localizer.shared.locale
            let names = [2, 3, 4, 5, 6, 7, 1].filter { m.weekdays.contains($0) }.map { week.shortWeekdaySymbols[$0 - 1] }
            s = LF("%1$@ at %2$@", names.joined(separator: ", "), timeText)
        }
        if let e = m.end { s += " · " + LF("until %@", e.saidDay) }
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
                if p.id == "med-more" { c.categoryIdentifier = "" }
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
    func takenFromAlert(medID: UUID, now: Date = Date()) {
        if file.locked {
            var waiting = UserDefaults.standard.dictionary(forKey: Self.waitingKey) as? [String: Double] ?? [:]
            waiting["\(medID.uuidString) \(Int(now.timeIntervalSince1970))"] = now.timeIntervalSince1970
            UserDefaults.standard.set(waiting, forKey: Self.waitingKey)
            return
        }
        guard let m = meds.first(where: { $0.id == medID }) else { return }
        let nearest = MedSchedule.doses(m, on: now).min { abs($0.timeIntervalSince(now)) < abs($1.timeIntervalSince(now)) } ?? now
        setTaken(m, at: nearest, true)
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
