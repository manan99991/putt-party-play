import SwiftUI
import UserNotifications

/// Monthly review of the day logs — opened from its own notification (on the 1st, reviewing the month just gone)
/// or from the Mood Diary. Looking back is private, so it's behind the diary's own lock (PIN or Face ID), the same
/// one the colour calendar uses. On unlock it lands on the review for the most recent month worth looking back on.
struct MonthlyReviewView: View {
    var body: some View {
        // The month a month-end review is about is the one just gone; fall back to the newest month with entries,
        // then to this month, so the page is never blank-by-accident.
        let m = MonthlyReviewView.monthToShow()
        DiaryReviewGate(titleWhenUnlocked: "Your month") {
            MonthlyReviewScreen(year: m.year, month: m.month)
        }
    }

    /// The month to open on. Prefer last month (that's what the 1st-of-the-month notification reviews); if it has
    /// nothing, the newest month that does; otherwise this month.
    static func monthToShow(now: Date = Date(), cal: Calendar = .current, store: DiaryStore = .shared) -> (year: Int, month: Int) {
        let thisC = cal.dateComponents([.year, .month], from: now)
        let thisYM = (thisC.year ?? 2026, thisC.month ?? 1)
        if let last = cal.date(byAdding: .month, value: -1, to: now) {
            let lc = cal.dateComponents([.year, .month], from: last)
            let lastYM = (lc.year ?? thisYM.0, lc.month ?? thisYM.1)
            if !store.days(inMonthOf: lastYM.0, lastYM.1).isEmpty { return lastYM }
        }
        // Newest month with any entries.
        var newest: (Int, Int)?
        for k in store.allKeys() {
            let p = k.split(separator: "-")
            guard p.count == 3, let y = Int(p[0]), let mo = Int(p[1]) else { continue }
            if newest == nil || (y, mo) > (newest!.0, newest!.1) { newest = (y, mo) }
        }
        if let n = newest { return n }
        return thisYM
    }
}

/// The review itself: the shape of the month, the warm write-up, the things that stood out, a couple of gentle
/// observations, a preview-before-share, and a set-once monthly reminder. Everything stays on the phone.
struct MonthlyReviewScreen: View {
    @State var year: Int
    @State var month: Int
    @Environment(\.dismiss) private var dismiss

    @State private var result: MonthReview.Result?
    @State private var days: [String: DayDiary.Day] = [:]
    @State private var writeup: String = ""
    @State private var writing = false
    @State private var fromModel = false
    @State private var picked: DayDiary.Day?
    @State private var sharing = false

    @State private var remind = UserDefaults.standard.bool(forKey: MonthReviewNotify.onKey)
    @State private var remindAt: Date = MonthReviewNotify.savedTime()
    @State private var notifOff = false
    @State private var testNote: String?

    private let cal = Calendar.current

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                header
                if let r = result {
                    if r.hasAny {
                        shapeRow(r)
                        writeupCard
                        if !r.highlights.isEmpty { highlightsSection(r) }
                        if !r.observations.isEmpty { observationsSection(r) }
                        if !r.hasEnough { fewEntriesNote(r) }
                        shareButton
                    } else {
                        emptyCard
                    }
                    reminderCard
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, HandySpacing.s48)
                }
            }
            .padding(HandySpacing.gutter)
            .padding(.bottom, HandySpacing.s24)
        }
        .background { TenzyBackdrop() }
        .navigationTitle(L("Your month"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() }.accessibilityIdentifier("month-done") } }
        .onAppear(perform: load)
        .sheet(item: Binding(get: { picked.map { DayBox(day: $0) } }, set: { picked = $0?.day })) { DiaryDayView(day: $0.day) }
        .sheet(isPresented: $sharing) { if let r = result { MonthSharePreview(result: r, writeup: writeup) } }
    }

    private struct DayBox: Identifiable { let day: DayDiary.Day; var id: String { day.key } }

    // MARK: - Header (month + headline, with month navigation)

    private var header: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Button { shift(-1) } label: { Image(systemName: "chevron.left").frame(width: 40, height: 40) }
                    .accessibilityLabel(L("Previous month"))
                Spacer()
                Text(MonthReview.monthTitle(year: year, month: month)).font(HandyFont.title).multilineTextAlignment(.center)
                Spacer()
                Button { shift(1) } label: { Image(systemName: "chevron.right").frame(width: 40, height: 40) }
                    .disabled(isCurrentMonth).accessibilityLabel(L("Next month"))
            }
            if let r = result {
                Text(L(MonthReview.headline(r)))
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(HandySpacing.s16)
        .background {
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(LinearGradient(colors: [Color(hex: 0x6A20D9).opacity(0.55), Color(hex: 0x4C68FF).opacity(0.35)],
                                     startPoint: .topLeading, endPoint: .bottomTrailing))
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        }
    }

    // MARK: - The shape of the month (a few calm tiles, not a wall of stats)

    private func shapeRow(_ r: MonthReview.Result) -> some View {
        HStack(spacing: HandySpacing.s8) {
            MonthStatTile(value: "\(r.logged)", label: L("days logged"), tint: HandyColor.accent)
            MonthStatTile(value: "\(r.good)", label: L("good"), tint: Color(hex: 0x2FBF71))
            MonthStatTile(value: "\(r.bad)", label: L("hard"), tint: Color(hex: 0xFF5A5F))
            if r.longestGoodRun >= 2 {
                MonthStatTile(value: "\(r.longestGoodRun)", label: L("best run"), tint: HandyColor.amber)
            }
        }
    }

    // MARK: - The write-up (centrepiece)

    private var writeupCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s4) {
                Image(systemName: "text.quote").foregroundStyle(HandyColor.accent)
                Text(L("Your month, in a few words")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                if writing {
                    HStack(spacing: 4) { ProgressView().scaleEffect(0.7); Text(L("Polishing…")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                }
            }
            Text(writeup)
                .font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .animation(.easeInOut(duration: 0.25), value: writeup)
            // Listen / share the words, same pattern as every summary in the app.
            SummaryActions(title: L("My month"), text: writeup).padding(.top, HandySpacing.s4)
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - What stood out

    private func highlightsSection(_ r: MonthReview.Result) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("What stood out")).font(HandyFont.cardTitle)
            ForEach(Array(r.highlights.enumerated()), id: \.offset) { _, h in
                Button { picked = days[h.dayKey] } label: { highlightRow(h) }
                    .buttonStyle(.plain).disabled(days[h.dayKey] == nil)
            }
        }
    }

    private func highlightRow(_ h: MonthReview.Highlight) -> some View {
        let good = h.mood == .good
        return HStack(alignment: .top, spacing: HandySpacing.s12) {
            Circle().fill(good ? Color(hex: 0x2FBF71) : Color(hex: 0xFF5A5F)).frame(width: 12, height: 12).padding(.top, 5)
            VStack(alignment: .leading, spacing: 3) {
                Text(MonthReview.dayName(h.dayKey).capitalizedFirst).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                Text("\u{201C}\(h.text)\u{201D}").font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            if days[h.dayKey]?.notes.contains(where: { $0.audio != nil }) == true {
                Image(systemName: "waveform").font(.system(size: 13)).foregroundStyle(HandyColor.textSecondary).padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Gentle observations

    private func observationsSection(_ r: MonthReview.Result) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            ForEach(Array(r.observations.enumerated()), id: \.offset) { _, o in
                Label { Text(L(o)).font(HandyFont.body).fixedSize(horizontal: false, vertical: true) }
                    icon: { Image(systemName: "sparkle").foregroundStyle(HandyColor.accent) }
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(HandySpacing.s12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
    }

    private func fewEntriesNote(_ r: MonthReview.Result) -> some View {
        Label {
            Text(L("Only a few days logged this month — this will get richer the more you check in. Even a tap a day is enough."))
                .font(HandyFont.caption).fixedSize(horizontal: false, vertical: true)
        } icon: { Image(systemName: "leaf").foregroundStyle(Color(hex: 0x2FBF71)) }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    private var emptyCard: some View {
        VStack(spacing: HandySpacing.s12) {
            Image(systemName: "calendar.badge.clock").font(.system(size: 40)).foregroundStyle(HandyColor.accent)
            Text(L("Nothing logged this month yet")).font(HandyFont.title).multilineTextAlignment(.center)
            Text(L("Tap a day Good or Bad in the Mood Diary, and your month builds its own review here — the few things that mattered, and how it all felt."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity).cardStyle(padding: HandySpacing.s24)
    }

    // MARK: - Share (preview first)

    private var shareButton: some View {
        Button { sharing = true } label: {
            Label(L("Share this review"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
        }
        .primaryButton().accessibilityIdentifier("month-share")
    }

    // MARK: - Set-once monthly reminder, with a Test run

    private var reminderCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Toggle(isOn: $remind) { Label(L("Send me the month's review"), systemImage: "bell.badge").font(HandyFont.bodyStrong) }
                .tint(HandyColor.accent).accessibilityIdentifier("month-remind")
            if remind {
                NotificationsOffCard(isOff: $notifOff)
                DatePicker(L("On the 1st, at"), selection: $remindAt, displayedComponents: .hourAndMinute)
                Text(L("On the 1st of each month, a gentle look back at the month just gone. Tap it and this page opens."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                Button { testRun() } label: { Label(L("Test run"), systemImage: "paperplane").font(HandyFont.caption) }
                    .textButton().accessibilityIdentifier("month-test")
                if let t = testNote {
                    Text(L(t)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .onChange(of: remind) { _, on in applyReminder(on) }
        .onChange(of: remindAt) { _, _ in if remind { applyReminder(true) } }
        .onChange(of: notifOff) { _, off in if !off, remind { applyReminder(true) } }
        .task { if remind { notifOff = await NotifyPermission.state() == .off } }
    }

    // MARK: - Loading and the write-up

    private func load() {
        days = DiaryStore.shared.days(inMonthOf: year, month)
        let r = MonthReview.summarize(Array(days.values), year: year, month: month, cal: cal)
        result = r
        // The deterministic words show at once, so the page is never blank; the model then warms them up.
        writeup = MonthReview.plainText(r)
        fromModel = false
        guard r.hasAny else { return }
        writing = AIEngine.isAvailable
        Task {
            let better = await MonthReview.aiWriteup(r)
            await MainActor.run {
                writing = false
                if let better, !better.isEmpty {
                    withAnimation { writeup = better; fromModel = true }
                }
            }
        }
    }

    private var isCurrentMonth: Bool {
        let c = cal.dateComponents([.year, .month], from: Date())
        return year == (c.year ?? 0) && month == (c.month ?? 0)
    }

    private func shift(_ by: Int) {
        var c = DateComponents(); c.year = year; c.month = month; c.day = 1
        guard let base = cal.date(from: c), let moved = cal.date(byAdding: .month, value: by, to: base) else { return }
        let mc = cal.dateComponents([.year, .month], from: moved)
        year = mc.year ?? year; month = mc.month ?? month
        load()
    }

    private func applyReminder(_ on: Bool) {
        UserDefaults.standard.set(on, forKey: MonthReviewNotify.onKey)
        guard on else { MonthReviewNotify.cancel(); return }
        let c = cal.dateComponents([.hour, .minute], from: remindAt)
        UserDefaults.standard.set(c.hour ?? 10, forKey: MonthReviewNotify.hourKey)
        UserDefaults.standard.set(c.minute ?? 0, forKey: MonthReviewNotify.minuteKey)
        Task {
            let ok = await NotifyPermission.ensure()
            await MainActor.run {
                notifOff = !ok
                MonthReviewNotify.schedule(hour: c.hour ?? 10, minute: c.minute ?? 0)
            }
        }
    }

    private func testRun() {
        testNote = L("Sending a test…")
        Task {
            _ = await NotifyPermission.ensure()
            MonthReviewNotify.sendTest()
            let report = await NotifyCheck.report()
            await MainActor.run { testNote = report }
        }
    }
}

/// One calm tile in the "shape of the month" row — a number and a word, no chart junk.
struct MonthStatTile: View {
    let value: String
    let label: String
    let tint: Color
    var body: some View {
        VStack(spacing: 2) {
            Text(value).font(.system(size: 24, weight: .bold, design: .rounded)).foregroundStyle(tint).monospacedDigit()
            Text(label).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, HandySpacing.s12)
        .background {
            if Look.aurora { GlassPanel(radius: HandyRadius.card) }
            else { RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).fill(HandyColor.surface).overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1)) }
        }
    }
}

// MARK: - Share preview

/// The review rendered as a clean card, shown before anything is shared (preview-before-share). Shares a PNG.
struct MonthSharePreview: View {
    let result: MonthReview.Result
    let writeup: String
    @Environment(\.dismiss) private var dismiss
    @State private var shareURL: URL?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: HandySpacing.s16) {
                    Text(L("This is what you'll share")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    MonthShareCard(result: result, writeup: writeup)
                        .frame(width: 320)
                        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                        .shadow(color: .black.opacity(0.25), radius: 16, y: 8)
                    if let url = shareURL {
                        ShareButton(item: url) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                            .primaryButton()
                    } else {
                        ProgressView()
                    }
                }
                .padding(HandySpacing.gutter)
            }
            .background { TenzyBackdrop() }
            .navigationTitle(L("Share your month"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
        .onAppear(perform: render)
    }

    @MainActor private func render() {
        let card = MonthShareCard(result: result, writeup: writeup).frame(width: 540)
        let renderer = ImageRenderer(content: card)
        renderer.scale = 3
        guard let ui = renderer.uiImage, let data = ui.pngData() else { return }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-month-\(result.year)-\(result.month).png")
        do { try data.write(to: url, options: .atomic); shareURL = url } catch { shareURL = nil }
    }
}

/// The share artwork: month, headline, the words, and a small tally — on the aurora ground, lime mark.
struct MonthShareCard: View {
    let result: MonthReview.Result
    let writeup: String
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text(MonthReview.monthTitle(year: result.year, month: result.month)).font(.system(size: 22, weight: .bold))
                    .foregroundStyle(Color(hex: 0xF5F3FF))
                Spacer()
                Text("Tenzy").font(.system(size: 13, weight: .semibold)).foregroundStyle(Color(hex: 0xC8F560))
            }
            Text(MonthReview.headline(result)).font(.system(size: 16, weight: .semibold)).foregroundStyle(Color(hex: 0xC8F560))
            Text(writeup).font(.system(size: 15)).foregroundStyle(Color(hex: 0xF5F3FF).opacity(0.95))
                .fixedSize(horizontal: false, vertical: true)
            if result.hasEnough {
                HStack(spacing: 16) {
                    shareTally("\(result.good)", "good", 0x2FBF71)
                    shareTally("\(result.bad)", "hard", 0xFF5A5F)
                    shareTally("\(result.logged)", "logged", 0xC8F560)
                }
            }
        }
        .padding(22)
        .background {
            ZStack {
                Color(hex: 0x070620)
                RadialGradient(colors: [Color(hex: 0x6A20D9).opacity(0.7), .clear], center: .topLeading, startRadius: 0, endRadius: 320)
                RadialGradient(colors: [Color(hex: 0x4C68FF).opacity(0.5), .clear], center: .bottomTrailing, startRadius: 0, endRadius: 320)
            }
        }
    }

    private func shareTally(_ value: String, _ label: String, _ hex: UInt32) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.system(size: 20, weight: .bold, design: .rounded)).foregroundStyle(Color(hex: hex))
            Text(label).font(.system(size: 11)).foregroundStyle(Color(hex: 0xC9C2F5))
        }
    }
}

// MARK: - The monthly notification

/// Schedules the month-end review notification (on the 1st, repeating), cancels it, and fires a Test run. Routes
/// through the shared "open" handler to this page — never Home.
enum MonthReviewNotify {
    // Prefixed "daydiary-" so the automations hub groups it under Mood Diary alongside the daily check-in.
    static let reminderID = "daydiary-month-review"
    static let onKey = "monthreview.remind"
    static let hourKey = "monthreview.hour"
    static let minuteKey = "monthreview.minute"

    static func savedTime() -> Date {
        let h = UserDefaults.standard.object(forKey: hourKey) as? Int ?? 10
        let m = UserDefaults.standard.object(forKey: minuteKey) as? Int ?? 0
        return Calendar.current.date(from: DateComponents(hour: h, minute: m)) ?? Date()
    }

    static func schedule(hour: Int, minute: Int) {
        let c = UNMutableNotificationContent()
        c.title = L("Your month, looked back on")
        c.body = L("A gentle look back at the month just gone — the few things that mattered, and how it felt. Only you can read it.")
        c.sound = .default
        c.userInfo = ["open": "daydiary-month"]
        var dc = DateComponents(); dc.day = 1; dc.hour = hour; dc.minute = minute
        let trigger = UNCalendarNotificationTrigger(dateMatching: dc, repeats: true)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [reminderID])
        center.add(UNNotificationRequest(identifier: reminderID, content: c, trigger: trigger))
    }

    static func cancel() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [reminderID])
    }

    static func sendTest() {
        let c = UNMutableNotificationContent()
        c.title = AlertWords.test + L("Your month, looked back on")
        c.body = L("This is what you'll get on the 1st. Tap it and your month's review opens.")
        c.sound = .default
        c.userInfo = ["open": "daydiary-month"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "month-review-test-\(UUID().uuidString)",
            content: c, trigger: UNTimeIntervalNotificationTrigger(timeInterval: 3, repeats: false)))
    }
}

extension MonthReview {
    /// The warm write-up from Tenzy's free brain (Apple on-device / Private Cloud Compute). Kept on the phone —
    /// the diary is private and promised never to leave it — so `cloud: false`. Returns nil when the model can't
    /// run; the caller already shows `plainText`, so there's never a blank or an error.
    static func aiWriteup(_ r: Result) async -> String? {
        guard AIEngine.isAvailable, r.hasAny else { return nil }
        let text = try? await AIEngine.run(instructions: aiInstructions, prompt: aiPrompt(r), timeout: 45, cloud: false)
        let t = (text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }
}

private extension String {
    /// "the 14th" → "The 14th" for a label.
    var capitalizedFirst: String { isEmpty ? self : prefix(1).uppercased() + dropFirst() }
}
