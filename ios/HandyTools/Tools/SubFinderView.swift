import SwiftUI
import PhotosUI
import UserNotifications

/// Subscription Finder: screenshots of a bank or card statement in, every subscription and what it costs a year out,
/// with how to cancel each one and a reminder before the next charge.
struct SubFinderView: View {
    @State private var busy = false
    @State private var progress: Double = 0
    @ObservedObject private var store = SubStore.shared
    private var subs: [SubFinder.Sub]? { store.subs }
    @State private var editing: EditSub?
    @State private var nothing = false
    private struct EditSub: Identifiable { let id = UUID(); let sub: SubFinder.Sub? }
    @State private var reminded: Set<String> = []
    @State private var note: String?


    var body: some View {
        ToolPage(title: "Subscriptions", subtitle: "Find every subscription you pay for, and what it costs a year", working: busy) {
            HowTo("subfinder", [
                "Screenshot or photograph your statement, or open its PDF.",
                "A month or two of payments is enough.",
                "See every subscription, what it costs a year, and how to cancel.",
            ])
            PictureIn(title: subs == nil ? "Pick statement screenshots" : "Pick other screenshots", id: "subfinder") { read($0) }
                .handoffPhotos("subfinder") { read($0) }
            Button { editing = EditSub(sub: nil) } label: { Label(L("Add one by hand"), systemImage: "plus").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("subfinder-add")
            if subs == nil && !busy { example }
            if busy { ToolProgressBar(value: progress, label: "Reading your statement…") }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if let subs, !busy {
                if nothing || subs.isEmpty {
                    Text(L("No subscriptions found in these screenshots. Try a statement page with a month of card payments.")).font(HandyFont.body)
                }
                if !subs.isEmpty {
                    VStack(spacing: 4) {
                        if let checkedAt = store.at {
                            Text(L("Last checked") + " " + checkedAt.formatted(date: .abbreviated, time: .omitted))
                                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        }
                        Text(L("You pay about")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        ForEach(Array(SubFinder.totals(subs).enumerated()), id: \.offset) { _, t in Text(SubFinder.money(t.year, t.currency)).font(HandyFont.display).foregroundStyle(HandyColor.accent) }
                        Text(L("a year for") + " \(subs.count) " + L(subs.count == 1 ? "subscription" : "subscriptions")).font(HandyFont.bodyStrong)
                    }.frame(maxWidth: .infinity).cardStyle()
                    ForEach(subs) { s in row(s) }
                    ShareButton(item: SubFinder.text(subs)) { Label(L("Share the list"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    Text(L("Read from your screenshots on your phone; nothing is uploaded. Prices are what your statement shows."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .sheet(item: $editing) { e in SubEditPage(sub: e.sub) }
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

    /// In parts: GitHub's Macs gave up type-checking it inside the view (25 Dec).
    static func costLine(_ s: SubFinder.Sub) -> String {
        let month: String = SubFinder.money(s.perMonth, s.currency) + " " + L("a month")
        let year: String = SubFinder.money(s.perYear, s.currency) + " " + L("a year")
        if s.rate == .monthly { return month + " · " + year }
        let paid: String = SubFinder.money(s.amount, s.currency) + " " + L(s.rate.title).lowercased()
        return paid + " · " + month + " · " + year
    }
    private func row(_ s: SubFinder.Sub) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.name).font(HandyFont.bodyStrong)
                    Text(Self.costLine(s))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    if let w = s.was, w != s.amount {
                        Text(String(format: L(s.amount > w ? "Went up from %@: %@ more a year" : "Went down from %@: %@ less a year"), SubFinder.money(w, s.currency), SubFinder.money(abs(s.amount - w) * s.rate.perYear, s.currency))).font(HandyFont.micro).foregroundStyle(s.amount > w ? HandyColor.danger : HandyColor.success).fixedSize(horizontal: false, vertical: true)
                    }
                    if let n = s.next(), n > Date() {
                        Text(L("Next charge about") + " " + n.formatted(date: .abbreviated, time: .omitted)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                Spacer()
                Button { editing = EditSub(sub: s) } label: { Image(systemName: "pencil").frame(width: 40, height: 40).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel(L("Change"))
                Button { store.remove(s) } label: { Image(systemName: "trash").frame(width: 40, height: 40).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Delete"))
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
            nothing = found.isEmpty; store.take(found)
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
            c.body = SubFinder.money(s.amount, s.currency) + ". " + L("Tap to see how to cancel if you don't need it.")
            c.sound = .default; c.userInfo = ["open": "subfinder"]
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "subfinder-\(s.name)", content: c,
                trigger: UNCalendarNotificationTrigger(dateMatching: cal.dateComponents([.year, .month, .day, .hour, .minute], from: at), repeats: false)))
            reminded.insert(s.name)
        }
    }
}

/// One subscription, typed in or put right.
private struct SubEditPage: View {
    let sub: SubFinder.Sub?
    @State private var name = ""
    @State private var price = ""
    @State private var every = PayEvery.monthly
    @State private var currency = Invoice.localCurrency
    @State private var next = Date()
    @State private var known = false
    @Environment(\.dismiss) private var dismiss
    private var amount: Double { Amount.parse(price) ?? 0 }
    var body: some View {
        NavigationStack {
            Form {
                TextField(L("Name"), text: $name).accessibilityIdentifier("sub-name")
                HStack {
                    TextField(L("Price"), text: $price).keyboardType(.decimalPad).accessibilityIdentifier("sub-price")
                    Picker("", selection: $currency) { ForEach(Array(Set(Invoice.currencies + [currency])).sorted(), id: \.self) { Text($0).tag($0) } }.labelsHidden()
                }
                Picker(L("How often"), selection: $every) { ForEach(PayEvery.allCases, id: \.self) { Text(L($0.title)).tag($0) } }
                Toggle(L("I know the next date"), isOn: $known)
                if known { DatePicker(L("Next charge"), selection: $next, displayedComponents: .date) }
            }
            .navigationTitle(L(sub == nil ? "Add one by hand" : "Change")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(L("Keep"), action: keep).disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || amount <= 0).accessibilityIdentifier("sub-keep") }
            }
        }
        .onAppear {
            guard let s = sub, name.isEmpty else { return }
            name = s.name; price = Amount.typed(s.amount); every = s.rate; currency = s.currency ?? currency; if let n = s.next() { next = n; known = true }
        }
    }
    private func keep() {
        let n = name.trimmingCharacters(in: .whitespaces), svc = SubFinder.service(for: n)
        var s = sub ?? SubFinder.Sub(name: n, amount: amount, yearly: false, lastCharged: nil, times: 1, cancelURL: svc?.cancel.flatMap(URL.init(string:)), known: svc != nil)
        if s.amount != amount { s.was = sub == nil ? nil : s.amount }
        s.name = n; s.amount = amount; s.every = every; s.yearly = every == .yearly; s.currency = currency; s.byHand = true
        // The date of the last charge that makes the next one fall on the day given.
        if known { s.lastCharged = PayEvery.before(next, every) } else { s.lastCharged = nil }
        SubStore.shared.put(s, for: sub?.name); dismiss()
    }
}
