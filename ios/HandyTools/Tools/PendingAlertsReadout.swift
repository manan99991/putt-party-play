import SwiftUI
import UserNotifications

/// UI tests only (-uitest): every local notification iPhone is holding for Tenzy, with when it fires next, so a test
/// can prove a reminder it set up is really scheduled — right time, right words — and count against iPhone's limit of
/// 64 pending notifications per app (29 Nov audit: "a reminder not sending a reminder").
struct PendingAlertsReadout: View {
    @State private var rows: [(id: String, next: String, title: String)] = []
    var body: some View {
        List {
            Text("ALERTS \(rows.count)").accessibilityIdentifier("alerts-count")
            // Every name on one line: a long list only shows the rows on screen to a test.
            Text(rows.map(\.id).joined(separator: ",")).font(.system(size: 2)).lineLimit(1).accessibilityIdentifier("alerts-ids")
            ForEach(rows, id: \.id) { r in
                Text("\(r.id) | \(r.next) | \(r.title)").font(.caption2).accessibilityIdentifier("alert-row")
            }
        }
        .task {
            let reqs = await UNUserNotificationCenter.current().pendingNotificationRequests()
            let f = ISO8601DateFormatter()
            rows = reqs.map { r in
                let next: Date? = (r.trigger as? UNCalendarNotificationTrigger)?.nextTriggerDate() ?? (r.trigger as? UNTimeIntervalNotificationTrigger)?.nextTriggerDate()
                return (r.identifier, next.map { f.string(from: $0) } ?? "-", r.content.title)
            }.sorted { $0.next < $1.next }
            for r in rows { print("ALERTS| \(r.id) | \(r.next) | \(r.title)") }
        }
    }
}
