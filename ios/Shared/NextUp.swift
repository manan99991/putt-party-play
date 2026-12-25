import Foundation

/// What the "Next up" widget shows: everything Tenzy will remind you of, soonest first. The app writes the list; the widget works
/// out by itself what is next as time passes, so it stays right on a day the app isn't opened.
struct NextUp: Codable, Equatable {
    struct Item: Codable, Equatable, Identifiable {
        let id: String
        var title: String
        var icon = "bell.fill"
        /// Where a tap goes.
        var link = "tenzy://run/none"
        /// Once, at this moment, or again and again at a time that matches.
        var at: Date? = nil
        var every: DateComponents? = nil
        func next(after now: Date, _ cal: Calendar) -> Date? {
            if let at { return at > now ? at : nil }
            return every.flatMap { cal.nextDate(after: now, matching: $0, matchingPolicy: .nextTime) }
        }
    }
    struct Row: Equatable, Identifiable { let item: Item; let when: Date; var id: String { item.id } }

    var items: [Item] = []
    /// The widget's own words, in the language picked in Tenzy.
    var heading = "Next up", empty = "Nothing coming up", tomorrow = "Tomorrow"

    func rows(at now: Date, limit: Int = 4, calendar: Calendar = .current) -> [Row] {
        Array(items.compactMap { i in i.next(after: now, calendar).map { Row(item: i, when: $0) } }.sorted { ($0.when, $0.item.title) < ($1.when, $1.item.title) }.prefix(limit))
    }
    /// The moments the widget has to change: now, the start of tomorrow ("Tomorrow" becomes a time), and an hour before each reminder (it starts counting down)
    /// and just after it.
    func moments(from now: Date, most: Int = 24, calendar: Calendar = .current) -> [Date] {
        var out: Set<Date> = [now], at = now
        let end = now.addingTimeInterval(2 * 86_400)
        if let midnight = calendar.dateInterval(of: .day, for: now)?.end { out.insert(midnight) }
        while out.count < most, let r = rows(at: at, limit: 1, calendar: calendar).first, r.when < end {
            let hour = r.when.addingTimeInterval(-3599)
            if hour > now { out.insert(hour) }
            at = r.when.addingTimeInterval(1); out.insert(at)
        }
        return out.sorted()
    }

    static let key = "nextup.v1", kind = "NextUpWidget"
    static func load(_ d: UserDefaults = AppGroup.defaults) -> NextUp { d.data(forKey: key).flatMap { try? JSONDecoder().decode(NextUp.self, from: $0) } ?? NextUp() }
    /// True when something changed, so the widget is only redrawn when there is something new to draw.
    @discardableResult static func save(_ n: NextUp, _ d: UserDefaults = AppGroup.defaults) -> Bool {
        guard load(d) != n, let data = try? JSONEncoder().encode(n) else { return false }
        d.set(data, forKey: key); return true
    }
}
