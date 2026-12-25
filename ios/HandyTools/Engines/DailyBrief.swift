import Foundation
import UserNotifications
import Contacts

/// Daily brief: one short notification each morning with what matters today — your medicines, letters and
/// bills coming due, birthdays, and one tidy-up nudge — then tap to see it all with the weather and what to wear.
/// It's re-written each time Tenzy opens (and when iPhone gives a background refresh), so it's never stale.
enum DailyBrief {
    static let id = "daily-brief"
    static var on: Bool { UserDefaults.standard.bool(forKey: "brief.on") }
    static var hour: Int { let h = UserDefaults.standard.integer(forKey: "brief.hour"); return h == 0 ? 7 : h }
    static var minute: Int { UserDefaults.standard.integer(forKey: "brief.minute") }

    /// Everything the brief can mention, gathered for one day.
    struct Facts: Equatable {
        var doses: [(name: String, time: Date)] = []
        var due: [(title: String, date: Date, amount: String?)] = []
        var birthdays: [(name: String, today: Bool)] = []
        var screenshots: Int?
        var screenshotLimit: Int?
        var freeGB: Double?
        /// The day's forecast, when there is one: said first in the alert, with what to wear.
        var weather: BriefWeather.Day?
        static func == (a: Facts, b: Facts) -> Bool {
            a.doses.map(\.name) == b.doses.map(\.name) && a.due.map(\.title) == b.due.map(\.title) && a.birthdays.map(\.name) == b.birthdays.map(\.name)
                && a.screenshots == b.screenshots && a.freeGB == b.freeGB && a.weather == b.weather
        }
    }

    /// The brief in words: a title, a short body for the notification, and the full lines for the screen.
    static func compose(_ f: Facts, for day: Date, cal: Calendar = .current) -> (title: String, body: String, lines: [String]) {
        // 22 Dec: in the person's language. The summary was English in all nine.
        let loc = Localizer.shared.locale
        var lines: [String] = []
        if !f.doses.isEmpty {
            var at = Date.FormatStyle(date: .omitted, time: .shortened, locale: loc); at.timeZone = cal.timeZone
            let times = f.doses.sorted { $0.time < $1.time }.map { "\($0.name) \($0.time.formatted(at))" }
            lines.append("💊 " + (f.doses.count == 1 ? L("Medicine:") : String(format: L("%d doses:"), f.doses.count)) + " " + times.prefix(4).joined(separator: ", ") + (times.count > 4 ? "…" : ""))
        }
        for d in f.due.sorted(by: { $0.date < $1.date }).prefix(3) {
            let days = cal.dateComponents([.day], from: cal.startOfDay(for: day), to: cal.startOfDay(for: d.date)).day ?? 0
            let when = days < 0 ? L("overdue") : days == 0 ? L("due today") : days == 1 ? L("due tomorrow") : String(format: L("due in %d days"), days)
            lines.append("📄 \(d.title)\(d.amount.map { " (\($0))" } ?? "") — \(when)")
        }
        for b in f.birthdays.prefix(3) { lines.append("🎂 " + String(format: L(b.today ? "%@'s birthday is today" : "%@'s birthday is tomorrow"), b.name)) }
        if let s = f.screenshots, let lim = f.screenshotLimit, s > lim { lines.append("🧹 " + String(format: L("%1$d screenshots — tidy up to your %2$d"), s, lim)) }
        else if let g = f.freeGB, g < 5 { lines.append("🧹 " + String(format: L("Only %@ GB free on your phone"), g.formatted(.number.precision(.fractionLength(1)).locale(loc)))) }
        var date = Date.FormatStyle(locale: loc).weekday(.wide).day().month(.abbreviated); date.timeZone = cal.timeZone
        let title = L("Your day") + " · " + day.formatted(date)
        let body: String
        if let w = f.weather { body = ([BriefWeather.line(w, locale: loc)] + lines.prefix(3)).joined(separator: "\n") }
        else { body = lines.isEmpty ? L("Nothing pressing today. Tap for the weather and what to wear.") : lines.prefix(4).joined(separator: "\n") }
        return (title, body, lines)
    }

    /// The next time the brief goes out (today if that time hasn't passed yet).
    static func nextFire(after now: Date = Date(), hour: Int, minute: Int, cal: Calendar = .current) -> Date {
        let today = cal.date(bySettingHour: hour, minute: minute, second: 0, of: now) ?? now
        return today > now ? today : (cal.date(byAdding: .day, value: 1, to: today) ?? today)
    }

    // MARK: - Gathering (on the phone)

    @MainActor static func gather(for day: Date, cal: Calendar = .current) async -> Facts {
        var f = Facts()
        // 6 Dec (again): the hang watch still caught Home's main thread 100% busy inside this function, so the dose
        // schedule and the alert-rule read now run off the main thread too; only the plain list of meds is read here.
        let meds = MedStore.shared.meds
        f.doses = await Task.detached(priority: .utility) { () -> [(name: String, time: Date)] in
            MedSchedule.today(meds, now: day, cal: cal).map { ($0.med.name, $0.at) }
        }.value
        let horizon = cal.date(byAdding: .day, value: 3, to: cal.startOfDay(for: day)) ?? day
        // 6 Dec: the app froze on Home with the main thread 100% busy in here (CI hang watch). Every bit of real
        // work, the sorting and the birthday maths included, now runs off the main thread; only the results come back.
        f.due = await Task.detached(priority: .utility) { () -> [(title: String, date: Date, amount: String?)] in
            SortedStore.readItems().filter { !$0.done }.compactMap { i in i.due.flatMap { $0 <= horizon ? (i.title, $0, i.amount) : nil } }
        }.value
        // 7 Dec: the hang watch caught Home stuck in the contacts permission check itself (its first call sets up the
        // system's permission cache and can wait on the loader), so that check runs off the main thread too.
        do {
            f.birthdays = await Task.detached(priority: .utility) { () -> [(name: String, today: Bool)] in
                guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { return [] }
                var out: [(name: String, today: Bool)] = []
                for (p, date) in ContactBook.upcoming(ContactBook.load().people, now: day, limit: 6, cal: cal) {
                    if cal.isDate(date, inSameDayAs: day) { out.append((p.name, true)) }
                    else if let t = cal.date(byAdding: .day, value: 1, to: day), cal.isDate(date, inSameDayAs: t) { out.append((p.name, false)) }
                }
                return out
            }.value
        }
        if let rule = await Task.detached(priority: .utility, operation: { AlertStore.rule(.screenshots) }).value, rule.on {
            f.screenshotLimit = Int(rule.limit)
            f.screenshots = await Task.detached(priority: .utility) { SmartAlerts.read(.screenshots) }.value.map { Int($0) }
        }
        f.freeGB = await Task.detached(priority: .utility) { SmartAlerts.read(.lowSpace) }.value
        return f
    }

    /// How many mornings are written ahead. 23 Dec: only the next one was, so if Tenzy wasn't opened that day (and iPhone
    /// gave it no time in the background) the summary stopped coming after a single morning.
    static let ahead = 5
    static let ids = (0..<ahead).map { $0 == 0 ? id : "\(id)-\($0)" }

    /// The next mornings, soonest first.
    static func mornings(after now: Date = Date(), hour: Int, minute: Int, cal: Calendar = .current) -> [Date] {
        let first = nextFire(after: now, hour: hour, minute: minute, cal: cal)
        return (0..<ahead).compactMap { cal.date(byAdding: .day, value: $0, to: first).flatMap { cal.date(bySettingHour: hour, minute: minute, second: 0, of: $0) } }
    }

    /// What one of those mornings will say. What the phone looks like now (screenshots, free space) is only true for the next
    /// one; the last one asks for a visit, because nothing is written after it.
    static func morning(_ n: Int, facts: Facts, for day: Date, cal: Calendar = .current) -> (title: String, body: String) {
        var f = facts
        if n > 0 { f.screenshots = nil; f.screenshotLimit = nil; f.freeGB = nil }
        let m = compose(f, for: day, cal: cal)
        return (m.title, n == ahead - 1 ? m.body + "\n" + L("Open Tenzy to keep these coming.") : m.body)
    }

    /// Re-write the coming mornings with fresh facts. Off → removed.
    @MainActor static func refresh(now: Date = Date()) async {
        let center = UNUserNotificationCenter.current()
        guard on, await NotifyPermission.state() == .allowed else { center.removePendingNotificationRequests(withIdentifiers: ids); return }
        // iPhone holds 64 alerts for an app: medicines and bills come before mornings further ahead.
        let others = await center.pendingNotificationRequests().filter { !ids.contains($0.identifier) }.count
        let days = mornings(after: now, hour: hour, minute: minute).prefix(max(1, min(ahead, 60 - others)))
        var made: [UNNotificationRequest] = []
        // The coming days' weather, fetched now so each morning's alert carries it and fires on time with no network.
        let forecast = await BriefWeather.forecast(days: ahead)
        for (n, fire) in days.enumerated() {
            var f = await gather(for: fire); f.weather = forecast?[Calendar.current.startOfDay(for: fire)]
            let m = morning(n, facts: f, for: fire)
            let c = UNMutableNotificationContent()
            c.title = m.title; c.body = m.body; c.sound = .default
            c.userInfo = ["open": "brief"]
            let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
            made.append(UNNotificationRequest(identifier: ids[n], content: c, trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)))
        }
        // Switched off while the facts were being gathered: nothing is booked.
        center.removePendingNotificationRequests(withIdentifiers: ids)
        guard on else { return }
        for r in made { try? await center.add(r) }
    }

    /// Today's brief, right now — what tomorrow morning will look like.
    @MainActor static func testRun() async {
        let now = Date()
        var f = await gather(for: now); f.weather = await BriefWeather.forecast(days: 1)?[Calendar.current.startOfDay(for: now)]
        let m = compose(f, for: now)
        let c = UNMutableNotificationContent()
        c.title = L("Test") + " · " + m.title; c.body = m.body; c.sound = .default
        c.userInfo = ["open": "brief"]
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "brief-test-\(UUID().uuidString)", content: c, trigger: nil))
    }
}
