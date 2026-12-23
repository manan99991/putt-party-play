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
    @State private var job: Task<Void, Never>?
    @State private var removed: SubFinder.Sub?
    @State private var hidden = Set(UserDefaults.standard.stringArray(forKey: "subfinder.hidden") ?? [])

    private var yearTotal: Double { (subs ?? []).reduce(0) { $0 + $1.perYear } }

    var body: some View {
        ToolPage(title: "Subscriptions", subtitle: "Find every subscription you pay for, and what it costs a year", working: busy) {
            HowTo("subfinder", [
                "Screenshot or photograph your statement, or open its PDF.",
                "A month or two of payments is enough.",
                "See every subscription, what it costs a year, and how to cancel.",
            ])
            PictureIn(title: (subs ?? []).isEmpty ? "Pick statement screenshots" : "Add another card or month", id: "subfinder") { read($0) }
            if subs == nil && !busy { example }
            if busy { ToolProgressBar(value: progress, label: "Reading your statement…"); StopJob { job?.cancel(); busy = false } }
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
                    if let removed {
                        Button { put(back: removed) } label: { Label("\(L("Put it back")) · \(removed.name)", systemImage: "arrow.uturn.backward") }.compactButton().accessibilityIdentifier("subfinder-undo")
                    }
                    ForEach(subs) { s in row(s) }
                    HStack(spacing: 8) {
                        ShareButton(item: SubFinder.words(subs)) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                        Button { self.subs = nil; checkedAt = nil; keep() } label: { Label(L("Start again"), systemImage: "arrow.counterclockwise").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                    Text(L("Read from your screenshots on your phone; nothing is uploaded. Prices are what your statement shows."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        // Reminders already set are shown as set, also after Tenzy was closed.
        .task { for r in await UNUserNotificationCenter.current().pendingNotificationRequests() where r.identifier.hasPrefix("subfinder-") { reminded.insert(String(r.identifier.dropFirst(10))) } }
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
                    if let was = s.was, abs(was - s.amount) > 0.005 {
                        Text(String(format: L(s.amount > was ? "Price went up from %@" : "Price went down from %@"), SubFinder.money(was))).font(HandyFont.micro).foregroundStyle(s.amount > was ? HandyColor.amber : HandyColor.success)
                    }
                    if let n = s.next(), n > Date() {
                        Text(L("Next charge about") + " " + n.formatted(date: .abbreviated, time: .omitted)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                Spacer()
                Button { remove(s) } label: { Image(systemName: "xmark").frame(width: 44, height: 44).contentShape(Rectangle()) }
                    .buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Not a subscription"))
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
        busy = true; progress = 0; note = nil; removed = nil
        job = Task {
            var text = ""
            for (i, img) in images.enumerated() {
                // Read in rows, as printed: a shop's name and its amount at the far side of the page stay on one line.
                text += (await Deadline.wait(for: .vision, 30) { await OffPool.run { ChainText.documentText(img) } } ?? "") + "\n"
                if Task.isCancelled { return }
                progress = Double(i + 1) / Double(images.count)
            }
            let found = SubFinder.find(in: text), before = subs ?? []
            let all = SubFinder.merged(before, found, hidden: hidden)
            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { note = L("Nothing could be read on that. Try a sharper photo or a screenshot.") }
            else if !before.isEmpty { let n = all.count - before.count; note = n > 0 ? String(format: L("%d more found."), n) : L("Nothing new on these.") }
            subs = all
            if !all.isEmpty { checkedAt = Date(); keep(); HandyHaptics.success() }
            busy = false
        }
    }

    private func keep() {
        if let subs, !subs.isEmpty, let d = try? JSONEncoder().encode(Saved(subs: subs, at: checkedAt ?? Date())) { UserDefaults.standard.set(d, forKey: Self.key) }
        else { UserDefaults.standard.removeObject(forKey: Self.key) }
        UserDefaults.standard.set(Array(hidden), forKey: "subfinder.hidden")
    }
    /// Not a subscription after all: it goes, its reminder too, and it stays away.
    private func remove(_ s: SubFinder.Sub) {
        removed = s; hidden.insert(s.name); subs?.removeAll { $0.name == s.name }; keep()
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["subfinder-\(s.name)"]); reminded.remove(s.name)
    }
    private func put(back s: SubFinder.Sub) { hidden.remove(s.name); subs = SubFinder.merged(subs ?? [], [s]); removed = nil; keep() }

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
