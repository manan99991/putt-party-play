import SwiftUI
import UserNotifications

/// Settings › Alerts (10 Dec deep pass: nowhere showed what Tenzy will notify you about). Every alert iPhone is
/// holding for Tenzy — medicine, reminders, bills, autoruns — by day, with its words and time; turn any one off, send a
/// test, and see when notifications are switched off for Tenzy. iPhone keeps at most 64 per app, so the count shows.
struct UpcomingAlertsView: View {
    struct Row: Identifiable, Equatable { let id: String; let next: Date?; let title: String; let body: String; let repeats: Bool }

    @State private var rows: [Row] = []
    @State private var notificationsOff = false
    @State private var loaded = false
    @State private var tested = false

    private var byDay: [(String, [Row])] {
        let cal = Calendar.current
        let f = DateFormatter(); f.locale = Localizer.shared.locale; f.setLocalizedDateFormatFromTemplate("EEEEMMMd")
        let groups = Dictionary(grouping: rows) { r -> String in
            guard let d = r.next else { return L("When something happens") }
            if cal.isDateInToday(d) { return L("Today") }
            if cal.isDateInTomorrow(d) { return L("Tomorrow") }
            return f.string(from: d)
        }
        return groups.sorted { ($0.value.first?.next ?? .distantFuture) < ($1.value.first?.next ?? .distantFuture) }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                NotificationsOffCard(isOff: $notificationsOff)
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(String(format: L("%d alerts coming up"), rows.count)).font(HandyFont.title)
                        Text(L("iPhone holds up to 64 for each app. Tenzy keeps the soonest.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer()
                }
                Button { sendTest() } label: {
                    Label(L(tested ? "Test sent — it arrives in 5 seconds" : "Send a test alert"), systemImage: "bell.badge").frame(maxWidth: .infinity)
                }.secondaryButton().disabled(tested).accessibilityIdentifier("alerts-test")
                if loaded && rows.isEmpty {
                    Text(L("Nothing scheduled. Medicine reminders, bill and warranty dates, and autoruns show up here once you set them."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).cardStyle(padding: HandySpacing.s16)
                }
                ForEach(byDay, id: \.0) { day, items in
                    SectionLabel(text: day, icon: "calendar")
                    ForEach(items) { r in row(r) }
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Alerts")).navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private func row(_ r: Row) -> some View {
        HStack(alignment: .top, spacing: HandySpacing.s12) {
            Text(r.next.map { $0.formatted(date: .omitted, time: .shortened) } ?? "—")
                .font(HandyFont.caption.weight(.semibold)).monospacedDigit().foregroundStyle(HandyColor.accent).frame(width: 64, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.title.isEmpty ? L("Tenzy") : r.title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                if !r.body.isEmpty { Text(r.body).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2) }
                if r.repeats { Label(L("Repeats"), systemImage: "repeat").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            }
            Spacer(minLength: 0)
            Button {
                UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [r.id])
                withAnimation { rows.removeAll { $0.id == r.id } }
            } label: { Image(systemName: "bell.slash").frame(width: 44, height: 44) }
            .buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Turn off this alert"))
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private func load() async {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        notificationsOff = settings.authorizationStatus == .denied
        let reqs = await center.pendingNotificationRequests()
        rows = reqs.map { r in
            let cal = r.trigger as? UNCalendarNotificationTrigger, ti = r.trigger as? UNTimeIntervalNotificationTrigger
            return Row(id: r.identifier, next: cal?.nextTriggerDate() ?? ti?.nextTriggerDate(), title: r.content.title, body: r.content.body,
                       repeats: r.trigger?.repeats ?? false)
        }
        .sorted { ($0.next ?? .distantFuture) < ($1.next ?? .distantFuture) }
        loaded = true
    }

    private func sendTest() {
        let c = UNMutableNotificationContent()
        c.title = L("Tenzy test alert"); c.body = L("Alerts reach you. Medicine, bills and autoruns will arrive like this."); c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "tenzy-test-\(UUID().uuidString)", content: c,
                                                                     trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
        tested = true
        Task { try? await Task.sleep(for: .seconds(8)); tested = false; await load() }
    }
}
