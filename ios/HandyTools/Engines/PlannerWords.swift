import Foundation
import UserNotifications

extension PlannerStore {
    enum Repeats: String, Codable, CaseIterable {
        case daily, weekdays, weekly, monthly, yearly
        var title: String { switch self { case .daily: return "Every day"; case .weekdays: return "Weekdays"; case .weekly: return "Every week"; case .monthly: return "Every month"; case .yearly: return "Every year" } }

        /// The next time after the one just done, never one that has passed already. A bill on the 31st stays on the 31st, or the last day of a short month.
        func next(after d: Date, now: Date = Date(), day: Int? = nil) -> Date {
            let cal = Calendar.current; var t = d, n = 0
            repeat {
                n += 1
                switch self {
                case .daily: t = cal.date(byAdding: .day, value: n, to: d) ?? d
                case .weekdays: repeat { t = cal.date(byAdding: .day, value: 1, to: t) ?? t } while cal.isDateInWeekend(t)
                case .weekly: t = cal.date(byAdding: .day, value: 7 * n, to: d) ?? d
                case .monthly:
                    t = cal.date(byAdding: .month, value: n, to: d) ?? d
                    if let day, let last = cal.range(of: .day, in: .month, for: t)?.count { t = cal.date(bySetting: .day, value: min(day, last), of: cal.date(from: cal.dateComponents([.year, .month], from: t)) ?? t).flatMap { cal.date(bySettingHour: cal.component(.hour, from: d), minute: cal.component(.minute, from: d), second: 0, of: $0) } ?? t }
                case .yearly: t = cal.date(byAdding: .year, value: n, to: d) ?? d
                }
            } while t < cal.startOfDay(for: now) && n < 5000
            return t
        }
    }

    /// "Call the dentist Friday 3pm", "water the plants every Sunday", one a line: what to do, when, and how often. The words stay as typed. Pure.
    static func typed(_ text: String, list: String, now: Date = Date()) -> [Entry] {
        let cal = Calendar.current
        return text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: CharacterSet(charactersIn: "•-*☐ \t")) }.filter { !$0.isEmpty }.map { line in
            let low = line.lowercased(); var e = Entry(text: line, list: list, source: list)
            func has(_ p: String) -> Bool { low.range(of: p, options: .regularExpression) != nil }
            let names = ["sun", "mon", "tue", "wed", "thu", "fri", "sat"]
            let day = names.firstIndex { has("\\b\($0)(day|s|rs|sday|nesday|rsday|urday|days?|sdays|nesdays|rsdays|urdays)?\\b") && !($0 == "sun" && has("\\b(the sun|sun ?screen)\\b")) && !($0 == "sat" && has("\\bsat (down|on)\\b")) }
            if has(#"\bevery (day|morning|evening|night)\b|\bdaily\b"#) { e.repeats = .daily }
            else if has(#"\b(every weekday|on weekdays|weekdays)\b"#) { e.repeats = .weekdays }
            else if has(#"\b(every week|weekly)\b"#) || (day != nil && has(#"\bevery (sun|mon|tue|wed|thu|fri|sat)"#)) { e.repeats = .weekly }
            else if has(#"\b(every month|monthly)\b"#) { e.repeats = .monthly } else if has(#"\b(every year|yearly|annually)\b"#) { e.repeats = .yearly }
            var due = Understand.due(in: line, now: now)
            if due == nil, let day { due = cal.nextDate(after: cal.startOfDay(for: now).addingTimeInterval(-1), matching: DateComponents(weekday: day + 1), matchingPolicy: .nextTime) }
            if let t = UntanglePlan.clock(in: line, after: due.map { cal.isDate($0, inSameDayAs: now) ? now : cal.startOfDay(for: $0) } ?? now) { due = t; e.hasTime = true }
            else if let d = due { due = cal.startOfDay(for: d) }
            if due == nil, let r = e.repeats { due = r == .weekdays && cal.isDateInWeekend(now) ? r.next(after: cal.startOfDay(for: now), now: now) : cal.startOfDay(for: now) }
            e.due = due; e.reminds = e.hasTime ? true : nil
            return e
        }
    }

    /// To send to someone: a list they can read and tick off anywhere.
    static func words(_ items: [Entry], title: String? = nil) -> String {
        let rows = items.map { e -> String in
            let when = e.due.map { e.hasTime ? $0.formatted(date: .abbreviated, time: .shortened) : $0.formatted(date: .abbreviated, time: .omitted) }
            return (e.done ? "☑ " : "☐ ") + e.text + ([when, e.repeats.map { L($0.title) }, e.person == e.list ? nil : e.person, e.place.isEmpty ? nil : e.place].compactMap { $0 }.map { " · " + $0 }.joined())
        }
        return ((title.map { [$0] } ?? []) + rows).joined(separator: "\n")
    }

    /// The ones with a time that ring by themselves, soonest first: iPhone keeps 64 alerts for an app, and medicines and others need theirs too.
    static func ringing(_ all: [Entry], now: Date = Date()) -> [Entry] {
        Array(all.filter { !$0.done && $0.hasTime && $0.reminds == true && ($0.due ?? .distantPast) > now }.sorted { $0.due! < $1.due! }.prefix(20))
    }
    static func rescheduleAlerts(_ all: [Entry]) {
        let c = UNUserNotificationCenter.current(), want = ringing(all)
        c.getPendingNotificationRequests { had in
            c.removePendingNotificationRequests(withIdentifiers: had.map(\.identifier).filter { $0.hasPrefix("planner.item.") })
            for e in want {
                let n = UNMutableNotificationContent(); n.title = e.text; n.body = e.place.isEmpty ? e.list : e.place; n.sound = .default; n.userInfo = ["open": "planner"]
                c.add(UNNotificationRequest(identifier: "planner.item.\(e.id)", content: n, trigger: UNCalendarNotificationTrigger(dateMatching: Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: e.due!), repeats: false)))
            }
        }
    }
}
