import Foundation
import EventKit
import UserNotifications

/// Tenzy Planner: the tasks and events read off whiteboards, calendars, lists and schedules, kept on the phone
/// so they can be checked, fixed and ticked off — Today, This week and by list — and sent on to Apple
/// Reminders and Calendar in one tap.
@MainActor final class PlannerStore: ObservableObject {
    static let shared = PlannerStore()

    struct Entry: Codable, Identifiable, Equatable {
        var id = UUID()
        var text: String
        var list: String
        var done = false
        var due: Date?
        var hasTime = false
        var person: String?
        var place = ""
        var isEvent = false
        var source = ""
        var added = Date()
        var repeats: Repeats?
        /// An alert at its time.
        var reminds: Bool?
        /// The day of the month it's meant for (a 31st that had to be the 30th once).
        var dayOfMonth: Int?
    }

    @Published private(set) var entries: [Entry] = []
    private let file: ListFile

    init(file: URL? = nil) {
        if let file { self.file = ListFile(file) } else {
            let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Planner", isDirectory: true)
            try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
            self.file = ListFile(d.appendingPathComponent("planner.json"))
        }
        read(); if self.file.locked { self.file.whenUnlocked { [weak self] in self?.catchUp() } }
    }
    private func read() {
        guard let d = file.read(), let was = try? SafeList.decode([Entry].self, from: d) else { return }
        entries = ListFile.joined(was, entries)
    }
    /// The phone is unlocked: the list as it really is, with anything added meanwhile.
    private func catchUp() { if file.locked { read(); save() } }
    private func save() {
        if file.locked { read() }
        file.write(try? JSONEncoder().encode(entries))
        Self.rescheduleAlerts(entries)
    }

    // MARK: adding

    /// Everything included on a board, as planner entries. People's days become entries named for the person.
    static func entries(from b: Understand.Board, source: String) -> [Entry] {
        var out: [Entry] = []
        for t in b.tasks where t.include && !t.text.isEmpty {
            out.append(Entry(text: t.text, list: t.section.isEmpty ? source : t.section, done: t.done, due: t.due, person: t.person, source: source))
        }
        for e in b.events where e.include {
            out.append(Entry(text: e.title, list: "Events", due: e.date, hasTime: e.hasTime, place: e.place, isEvent: true, source: source))
        }
        let cal = Calendar.current
        for p in b.people {
            let idx = Understand.weekdays.firstIndex(of: p.day.uppercased()).map { ($0 + 1) % 7 + 1 }     // Mon → 2
            let date = idx.flatMap { cal.nextDate(after: cal.startOfDay(for: Date()).addingTimeInterval(-1), matching: DateComponents(weekday: $0), matchingPolicy: .nextTime) }
            out.append(Entry(text: "\(p.person): \(p.what)", list: p.person, due: date, person: p.person, source: source))
        }
        return out
    }

    @discardableResult func add(_ new: [Entry]) -> Int {
        // Skip exact repeats (the same board read twice).
        let fresh = new.filter { n in !entries.contains { $0.text == n.text && $0.list == n.list && $0.due == n.due } }
        entries.append(contentsOf: fresh); save()
        Self.rescheduleMorning(entries)
        return fresh.count
    }

    /// Ticks it off, or back on. One that repeats moves on to its next day instead; that day is returned, to be said.
    @discardableResult func toggle(_ e: Entry, now: Date = Date()) -> Date? {
        guard let i = entries.firstIndex(where: { $0.id == e.id }) else { return nil }
        guard let r = entries[i].repeats, !entries[i].done, let d = entries[i].due else { entries[i].done.toggle(); save(); Self.rescheduleMorning(entries); return nil }
        let day = entries[i].dayOfMonth ?? Calendar.current.component(.day, from: d)
        let next = r.next(after: d, now: now, day: r == .monthly ? day : nil)
        entries[i].due = next; if r == .monthly { entries[i].dayOfMonth = day }
        save(); Self.rescheduleMorning(entries); return next
    }
    func remove(_ e: Entry) { AppBin.keep(.plan, title: e.text, item: e); entries.removeAll { $0.id == e.id }; save() }
    /// Back from Recently deleted.
    func restore(_ e: Entry) { if !entries.contains(where: { $0.id == e.id }) { entries.append(e); save() } }
    func update(_ e: Entry) { if let i = entries.firstIndex(where: { $0.id == e.id }) { entries[i] = e; save(); Self.rescheduleMorning(entries) } }
    /// A list in the order it was dragged into.
    func reorder(_ ids: [UUID]) {
        let at = entries.indices.filter { ids.contains(entries[$0].id) }, new = ids.compactMap { id in entries.first { $0.id == id } }
        guard at.count == new.count else { return }
        for (i, e) in zip(at, new) { entries[i] = e }
        save()
    }

    // MARK: views of it

    func today(_ now: Date = Date()) -> [Entry] {
        let cal = Calendar.current
        return entries.filter { e in guard let d = e.due else { return false }; return cal.isDate(d, inSameDayAs: now) || (d < cal.startOfDay(for: now) && !e.done) }
            .sorted { ($0.due ?? .distantFuture) < ($1.due ?? .distantFuture) }
    }
    func week(_ now: Date = Date()) -> [(day: Date, items: [Entry])] {
        let cal = Calendar.current
        let start = cal.startOfDay(for: now)
        return (0..<7).compactMap { i in
            guard let day = cal.date(byAdding: .day, value: i, to: start) else { return nil }
            let items = entries.filter { $0.due.map { cal.isDate($0, inSameDayAs: day) } ?? false }
            return items.isEmpty ? nil : (day, items)
        }
    }
    var lists: [(name: String, items: [Entry])] {
        var order: [String] = []
        for e in entries where !e.isEvent && !order.contains(e.list) { order.append(e.list) }
        return order.map { n in (n, entries.filter { $0.list == n && !$0.isEvent }) }
    }

    // MARK: Apple Reminders and Calendar

    enum SendError: Error { case denied, noList }

    /// Not-done tasks into Apple Reminders, in a list named after the board's section where one exists.
    static func toReminders(_ items: [Entry]) async throws -> Int {
        let store = EKEventStore()
        guard (try? await store.requestFullAccessToReminders()) ?? false else { throw SendError.denied }
        guard let fallback = store.defaultCalendarForNewReminders() else { throw SendError.noList }
        let existing = store.calendars(for: .reminder)
        var n = 0
        for e in items where !e.done && !e.isEvent {
            let r = EKReminder(eventStore: store)
            r.calendar = existing.first { $0.title.caseInsensitiveCompare(e.list) == .orderedSame } ?? fallback
            r.title = e.text
            if let d = e.due {
                r.dueDateComponents = Calendar.current.dateComponents(e.hasTime ? [.year, .month, .day, .hour, .minute] : [.year, .month, .day], from: d)
                if e.hasTime { r.addAlarm(EKAlarm(absoluteDate: d)) }
                if let w = e.repeats { r.addRecurrenceRule(w.rule) }
            }
            if let p = e.person { r.notes = "For \(p)" }
            try store.save(r, commit: false); n += 1
        }
        try store.commit()
        return n
    }

    /// Dated events into Calendar (write-only access).
    static func toCalendar(_ items: [Entry]) async throws -> Int {
        let store = EKEventStore()
        guard (try? await store.requestWriteOnlyAccessToEvents()) ?? false else { throw SendError.denied }
        guard let cal = store.defaultCalendarForNewEvents else { throw SendError.noList }
        var n = 0
        for e in items where e.isEvent {
            guard let d = e.due else { continue }
            let ev = EKEvent(eventStore: store)
            ev.title = e.text; ev.calendar = cal
            if e.hasTime { ev.startDate = d; ev.endDate = d.addingTimeInterval(3600) }
            else { ev.isAllDay = true; ev.startDate = Calendar.current.startOfDay(for: d); ev.endDate = ev.startDate.addingTimeInterval(86_399) }
            if !e.place.isEmpty { ev.location = e.place }
            try store.save(ev, span: .thisEvent, commit: false); n += 1
        }
        try store.commit()
        return n
    }

    /// Things with a beginning and an end (a planned day).
    static func toCalendar(events: [(title: String, start: Date, end: Date, notes: String)]) async throws -> Int {
        let store = EKEventStore()
        guard (try? await store.requestWriteOnlyAccessToEvents()) ?? false else { throw SendError.denied }
        guard let cal = store.defaultCalendarForNewEvents else { throw SendError.noList }
        for e in events {
            let ev = EKEvent(eventStore: store); ev.title = e.title; ev.calendar = cal; ev.startDate = e.start; ev.endDate = e.end; if !e.notes.isEmpty { ev.notes = e.notes }
            try store.save(ev, span: .thisEvent, commit: false)
        }
        try store.commit(); return events.count
    }

    // MARK: morning summary (set once, with a Test run)

    static let morningKey = "planner.morning"
    static var morningOn: Bool { UserDefaults.standard.bool(forKey: morningKey) }

    /// The 8:00 note: how many things are due today, named. Rebuilt whenever the planner changes.
    static func rescheduleMorning(_ all: [Entry]) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: (0..<7).map { "planner.morning.\($0)" })
        guard morningOn else { return }
        let cal = Calendar.current
        for i in 0..<7 {
            guard let day = cal.date(byAdding: .day, value: i, to: cal.startOfDay(for: Date())),
                  let at = cal.date(bySettingHour: 8, minute: 0, second: 0, of: day), at > Date() else { continue }
            let due = all.filter { !$0.done && ($0.due.map { cal.isDate($0, inSameDayAs: day) } ?? false) }
            guard !due.isEmpty else { continue }
            let c = UNMutableNotificationContent()
            c.title = things(due.count); c.userInfo = ["open": "planner"]
            c.body = due.prefix(4).map(\.text).joined(separator: " · ")
            c.sound = .default
            center.add(UNNotificationRequest(identifier: "planner.morning.\(i)", content: c,
                                             trigger: UNCalendarNotificationTrigger(dateMatching: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at), repeats: false)))
        }
    }

    static func things(_ n: Int) -> String { n == 0 ? L("Nothing due today") : n == 1 ? L("1 thing today") : LF("%d things today", n) }

    static func testMorning(_ all: [Entry]) {
        let today = all.filter { !$0.done && ($0.due.map { Calendar.current.isDateInToday($0) } ?? false) }
        let c = UNMutableNotificationContent()
        c.userInfo = ["open": "planner"]
        c.title = AlertWords.test + things(today.count)
        c.body = today.isEmpty ? L("This is how your 8:00 note will look.") : today.prefix(4).map(\.text).joined(separator: " · ")
        c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "planner.test", content: c, trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
    }
}

extension PlannerStore.Repeats {
    var rule: EKRecurrenceRule {
        switch self {
        case .daily: return EKRecurrenceRule(recurrenceWith: .daily, interval: 1, end: nil)
        case .weekdays: return EKRecurrenceRule(recurrenceWith: .weekly, interval: 1, daysOfTheWeek: [2, 3, 4, 5, 6].compactMap { EKWeekday(rawValue: $0) }.map { EKRecurrenceDayOfWeek($0) }, daysOfTheMonth: nil, monthsOfTheYear: nil, weeksOfTheYear: nil, daysOfTheYear: nil, setPositions: nil, end: nil)
        case .weekly: return EKRecurrenceRule(recurrenceWith: .weekly, interval: 1, end: nil)
        case .monthly: return EKRecurrenceRule(recurrenceWith: .monthly, interval: 1, end: nil)
        case .yearly: return EKRecurrenceRule(recurrenceWith: .yearly, interval: 1, end: nil)
        }
    }
}
