import UserNotifications
import WidgetKit

/// Hands the "Next up" widget the reminders iPhone is holding for Tenzy. One source for all of them (own reminders, medicine,
/// parking, bills, tools on a schedule), so nothing can be in one list and missing from the other.
enum NextUpFeed {
    static func refresh() async {
        let held = await UNUserNotificationCenter.current().pendingNotificationRequests()
        if NextUp.save(board(held)) { WidgetCenter.shared.reloadTimelines(ofKind: NextUp.kind) }
    }

    static func board(_ held: [UNNotificationRequest]) -> NextUp {
        var n = NextUp(items: held.compactMap(item).sorted { $0.id < $1.id })
        n.heading = L("Next up"); n.empty = L("Nothing coming up"); n.tomorrow = L("Tomorrow")
        return n
    }

    static func item(_ r: UNNotificationRequest) -> NextUp.Item? {
        // A test alert, a snooze already ringing or "your file is ready" isn't something coming up.
        guard !r.identifier.contains("test"), !r.identifier.hasPrefix("done-") else { return nil }
        let c = r.content, info = c.userInfo
        var i = NextUp.Item(id: r.identifier, title: c.title)
        if let t = r.trigger as? UNCalendarNotificationTrigger {
            if t.repeats { i.every = t.dateComponents } else { i.at = t.nextTriggerDate() }
        } else if let t = r.trigger as? UNTimeIntervalNotificationTrigger, !t.repeats { i.at = t.nextTriggerDate() }
        guard i.at != nil || i.every != nil else { return nil }       // a place, not a time
        if c.categoryIdentifier == MedSchedule.category || r.identifier.hasPrefix("med") {
            // Anyone can see a Home Screen: the medicine isn't named there.
            i.title = L("Medicine"); i.icon = "pills.fill"; i.link = "tenzy://tool/medreminder"
        } else if r.identifier.hasPrefix("vault-exp") { i.title = L("Something in your vault expires soon"); i.icon = "lock.fill"; i.link = "tenzy://tool/vault" }
        else if r.identifier.hasPrefix("park-meter") { i.icon = "car.fill"; i.link = "tenzy://tool/gpsdash" }
        else if let id = info["tool"] as? String { i.icon = "wand.and.stars"; i.link = "tenzy://run/\(id)" }
        else if let id = info["open"] as? String, TOOLS.contains(where: { $0.id == id }) { i.link = "tenzy://tool/\(id)" }
        if i.title.isEmpty { i.title = L("Reminder") }
        return i
    }
}
