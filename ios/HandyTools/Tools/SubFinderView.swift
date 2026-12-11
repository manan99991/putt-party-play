import SwiftUI
import PhotosUI
import UserNotifications

/// Subscription Finder: screenshots of a bank or card statement in, every subscription and what it costs a year out,
/// with how to cancel each one and a reminder before the next charge.
struct SubFinderView: View {
    @State private var picks: [PhotosPickerItem] = []
    @State private var busy = false
    @State private var progress: Double = 0
    @State private var subs: [SubFinder.Sub]?
    @State private var reminded: Set<String> = []
    @State private var note: String?

    private var yearTotal: Double { (subs ?? []).reduce(0) { $0 + $1.perYear } }

    var body: some View {
        ToolPage(title: "Subscriptions", subtitle: "Find every subscription you pay for, and what it costs a year", working: busy) {
            HowTo("subfinder", [
                "Screenshot your bank or card statement, a month or two of it.",
                "Pick the screenshots here.",
                "See every subscription, what it costs a year, and how to cancel.",
            ])
            PhotosPicker(selection: $picks, maxSelectionCount: 12, matching: .images) {
                Label(L(subs == nil ? "Pick statement screenshots" : "Pick other screenshots"), systemImage: "photo.stack").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("subfinder-pick")
            if busy { ToolProgressBar(value: progress, label: "Reading your statement…") }
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if let subs, !busy {
                if subs.isEmpty {
                    Text(L("No subscriptions found in these screenshots. Try a statement page with a month of card payments.")).font(HandyFont.body)
                } else {
                    VStack(spacing: 4) {
                        Text(L("You pay about")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        Text(SubFinder.money(yearTotal)).font(HandyFont.display).foregroundStyle(HandyColor.accent)
                        Text(L("a year for") + " \(subs.count) " + L(subs.count == 1 ? "subscription" : "subscriptions")).font(HandyFont.bodyStrong)
                    }.frame(maxWidth: .infinity).cardStyle()
                    ForEach(subs) { s in row(s) }
                    Text(L("Read from your screenshots on your phone; nothing is uploaded. Prices are what your statement shows."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .onChange(of: picks) { _, items in if !items.isEmpty { read(items) } }
    }

    private func row(_ s: SubFinder.Sub) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.name).font(HandyFont.bodyStrong)
                    Text(SubFinder.money(s.perMonth) + " " + L("a month") + " · " + SubFinder.money(s.perYear) + " " + L("a year"))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    if let n = s.next(), n > Date() {
                        Text(L("Next charge about") + " " + n.formatted(date: .abbreviated, time: .omitted)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                Spacer()
            }
            HStack(spacing: 8) {
                Link(destination: SubFinder.howToCancel(s)) { Label(L("How to cancel"), systemImage: "xmark.circle").frame(maxWidth: .infinity) }
                    .compactButton()
                if let n = s.next(), n > Date() {
                    Button { remind(s, n) } label: {
                        Label(L(reminded.contains(s.name) ? "Reminder set" : "Remind me first"), systemImage: reminded.contains(s.name) ? "checkmark" : "bell").frame(maxWidth: .infinity)
                    }.compactButton().disabled(reminded.contains(s.name))
                }
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func read(_ items: [PhotosPickerItem]) {
        busy = true; progress = 0; note = nil
        Task {
            var text = ""
            for (i, it) in items.enumerated() {
                if let d = await it.loadData(), let img = UIImage(data: d) { text += await AIEngine.recognizeText(img) + "\n" }
                progress = Double(i + 1) / Double(items.count)
            }
            subs = SubFinder.find(in: text)
            picks = []
            busy = false
        }
    }

    /// Two days before the next charge, at 9 am, so there's time to cancel.
    private func remind(_ s: SubFinder.Sub, _ next: Date) {
        Task {
            let ok = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
            guard ok else { note = "Notifications are off for Tenzy. Turn them on in Settings to get the reminder."; return }
            let cal = Calendar.current
            guard let day = cal.date(byAdding: .day, value: -2, to: next), let at = cal.date(bySettingHour: 9, minute: 0, second: 0, of: day), at > Date() else { return }
            let c = UNMutableNotificationContent()
            c.title = s.name + " " + L("renews in 2 days")
            c.body = SubFinder.money(s.amount) + ". " + L("Tap to see how to cancel if you don't need it.")
            c.sound = .default; c.userInfo = ["open": "subfinder"]
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "subfinder-\(s.name)", content: c,
                trigger: UNCalendarNotificationTrigger(dateMatching: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at), repeats: false)))
            reminded.insert(s.name)
        }
    }
}
