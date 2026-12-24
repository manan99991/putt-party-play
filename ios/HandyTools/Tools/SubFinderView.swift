import SwiftUI
import PhotosUI
import UserNotifications

/// Subscription Finder: screenshots of a bank or card statement in, every subscription and what it costs a year out,
/// with how to cancel each one and a reminder before the next charge.
struct SubFinderView: View {
    @State private var busy = false
    @State private var progress: Double = 0
    @State private var subs: [SubFinder.Sub]? = SubFinderView.saved()?.subs
    @State private var checkedAt: Date? = SubFinderView.saved()?.at
    @State private var reminded: Set<String> = []
    @State private var note: String?

    private var yearTotal: Double { (subs ?? []).reduce(0) { $0 + $1.perYear } }

    var body: some View {
        ToolPage(title: "Subscriptions", subtitle: "Find every subscription you pay for, and what it costs a year", working: busy) {
            HowTo("subfinder", [
                "Screenshot or photograph your statement, or open its PDF.",
                "A month or two of payments is enough.",
                "See every subscription, what it costs a year, and how to cancel.",
            ])
            PictureIn(title: subs == nil ? "Pick statement screenshots" : "Pick other screenshots", id: "subfinder") { read($0) }
                .handoffPhotos("subfinder") { read($0) }
            if subs == nil && !busy { example }
            if busy { ToolProgressBar(value: progress, label: "Reading your statement…") }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if let subs, !busy {
                if subs.isEmpty {
                    Text(L("No subscriptions found in these screenshots. Try a statement page with a month of card payments.")).font(HandyFont.body)
                } else {
                    VStack(spacing: 4) {
                        if let checkedAt {
                            Text(L("Last checked") + " " + checkedAt.formatted(date: .abbreviated, time: .omitted))
                                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        }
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
    }

    /// Before the first check: what the answer looks like, so the page shows its purpose on open (made-up figures,
    /// marked as an example).
    private var example: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Example")).font(HandyFont.micro).foregroundStyle(HandyColor.accent)
            VStack(spacing: 2) {
                Text(L("You pay about")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Text(SubFinder.money(527.76)).font(HandyFont.display).foregroundStyle(HandyColor.accent)
                Text(L("a year for") + " 3 " + L("subscriptions")).font(HandyFont.bodyStrong)
            }.frame(maxWidth: .infinity)
            ForEach([("Video streaming", 15.49), ("Music", 11.99), ("Cloud storage", 9.99)], id: \.0) { name, m in
                HStack {
                    Text(L(name)).font(HandyFont.body)
                    Spacer()
                    Text(SubFinder.money(m * 12) + " " + L("a year")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
            }
        }
        .cardStyle()
        .opacity(0.85)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("subfinder-example")
    }

    private struct Saved: Codable { var subs: [SubFinder.Sub]; var at: Date }
    private static let key = "subfinder.last"
    /// The last check, kept on this phone only, so the answer is still here next time.
    private static func saved() -> Saved? {
        guard let d = UserDefaults.standard.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(Saved.self, from: d)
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

    private func read(_ images: [UIImage]) {
        busy = true; progress = 0; note = nil
        Task {
            var text = ""
            for (i, img) in images.enumerated() {
                text += await AIEngine.recognizeText(img) + "\n"
                progress = Double(i + 1) / Double(images.count)
            }
            let found = SubFinder.find(in: text)
            subs = found
            if !found.isEmpty {
                checkedAt = Date()
                if let d = try? JSONEncoder().encode(Saved(subs: found, at: Date())) { UserDefaults.standard.set(d, forKey: Self.key) }
            }
            busy = false
        }
    }

    /// Two days before the next charge, at 9 am, so there's time to cancel.
    private func remind(_ s: SubFinder.Sub, _ next: Date) {
        Task {
            let ok = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
            guard ok else { note = "Notifications are off for Tenzy. Turn them on in Settings to get the reminder."; return }
            let cal = Calendar.current
            guard let when = SubFinder.reminder(before: next) else { note = "This one renews today, so there's no time left for a reminder. Cancel it now if you don't need it."; return }
            let at = when.at
            let c = UNMutableNotificationContent()
            c.title = s.name + " " + L(when.days == 2 ? "renews in 2 days" : when.days == 1 ? "renews tomorrow" : "renews today")
            c.body = SubFinder.money(s.amount) + ". " + L("Tap to see how to cancel if you don't need it.")
            c.sound = .default; c.userInfo = ["open": "subfinder"]
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "subfinder-\(s.name)", content: c,
                trigger: UNCalendarNotificationTrigger(dateMatching: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at), repeats: false)))
            reminded.insert(s.name)
        }
    }
}
