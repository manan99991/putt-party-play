import SwiftUI
import UserNotifications

/// Tool reminders: "run my receipt tool every Friday at 6". iOS does not let an app start work by itself at a set
/// time, so a schedule is an honest reminder. Tapping it opens the tool ready to run.
enum ToolSchedules {
    static let prefix = "tool-"
    private static let pendingKey = "builder.pendingTool"
    /// iOS keeps at most 64 waiting reminders per app; stay under it and leave room for the app's other ones.
    static let limit = 56

    /// Does this phone show time as 18:30 rather than 6:30 PM?
    static var uses24h: Bool {
        !(DateFormatter.dateFormat(fromTemplate: "j", options: 0, locale: .current) ?? "").contains("a")
    }

    /// What the phone should be holding for these tools: one entry per reminder, capped at the limit. Pure, so it is tested.
    static func plan(for chains: [Chain]) -> [(id: String, tool: Chain, when: DateComponents)] {
        var out: [(id: String, tool: Chain, when: DateComponents)] = []
        for c in chains {
            // A tool that runs on its own says when it has finished (in the day's sweep), so no "time to run it" reminder as well.
            guard let s = c.schedule, !CustomRuns.isOn(c) else { continue }
            for (i, when) in s.triggers.enumerated() where out.count < limit {
                out.append((id: "\(prefix)\(c.id)-\(i)", tool: c, when: when))
            }
        }
        return out
    }

    /// Replace every tool reminder with what the saved tools now ask for. Asks for permission only if a tool has one.
    static func sync(_ chains: [Chain]) {
        let wanted = plan(for: chains)
        Task { @MainActor in SmartRunWorker.scheduleBackground() }   // a tool set to run on its own needs the background run booked
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { pending in
            let old = pending.map(\.identifier).filter { $0.hasPrefix(prefix) }
            if !old.isEmpty { center.removePendingNotificationRequests(withIdentifiers: old) }
            guard !wanted.isEmpty else { return }
            center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
                guard granted else { return }
                for w in wanted {
                    let c = UNMutableNotificationContent()
                    c.title = w.tool.name
                    c.body = L("Time to run this tool. Tap to open it.")
                    c.sound = .default
                    c.userInfo = ["tool": w.tool.id]
                    center.add(UNNotificationRequest(identifier: w.id, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: w.when, repeats: true)))
                }
            }
        }
    }

    /// Are reminders switched off for Tenzy in Settings? The editor says so instead of promising one that never arrives.
    /// Test run: the reminder exactly as it will arrive, in 5 seconds. Tapping it opens the tool (once it's saved).
    static func testRun(name: String, toolID: String?) async {
        let c = UNMutableNotificationContent()
        c.title = AlertWords.test + (name.isEmpty ? L("My tool") : L(name))
        c.body = L("Time to run this tool. Tap to open it.")
        c.sound = .default
        if let toolID { c.userInfo = ["tool": toolID] }
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "tool-test-\(UUID().uuidString)", content: c,
                                                                                trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
    }

    static func blocked(_ done: @escaping (Bool) -> Void) {
        UNUserNotificationCenter.current().getNotificationSettings { s in
            let off = s.authorizationStatus == .denied
            DispatchQueue.main.async { done(off) }
        }
    }

    static func setPending(_ id: String) { UserDefaults.standard.set(id, forKey: pendingKey) }
    static var hasPending: Bool { UserDefaults.standard.string(forKey: pendingKey) != nil }
    static func takePending() -> String? {
        let id = UserDefaults.standard.string(forKey: pendingKey)
        UserDefaults.standard.removeObject(forKey: pendingKey)
        return id
    }
}

/// Hears a tapped reminder and sends the person to that tool.
final class ToolNotifications: NSObject, UNUserNotificationCenterDelegate {
    static let shared = ToolNotifications()

    func install() {
        Localizer.changed = { AlertWords.rebook() }
        // A language picked before 22 Dec was never told to the Share sheet.
        Task.detached(priority: .utility) { if AppGroup.defaults.string(forKey: Localizer.key) != Localizer.chosen { AppGroup.defaults.set(Localizer.chosen, forKey: Localizer.key) } }
        UNUserNotificationCenter.current().delegate = self
        UNUserNotificationCenter.current().setNotificationCategories([MedSchedule.registerCategory(), DayDiary.registerCategory(), DayDiary.savedCategoryDef(), ContactPlans.registerCategory()])
        // UI tests (-openafter <page>): the alert's tap arrives 6 s after launch, while whatever the test opened (a sheet)
        // is still showing — the case that landed a tapped Sleep alert back on the tool being used.
        if Launch.uitest, let i = Launch.args.firstIndex(of: "-openafter"), Launch.args.indices.contains(i + 1) {
            let page = Launch.args[i + 1]
            OnboardingFlag.seen = true
            DispatchQueue.main.asyncAfter(deadline: .now() + 6) { OpenFromAlert.go(page) }
        }
        // UI tests (-sharedready <path>): what the Share sheet's "Open in Tenzy" does — the file into the inbox and the same
        // "Ready in Tenzy" alert, in 12 s — so the test can close Tenzy, tap the real alert and see the file page with the file.
        if Launch.uitest, let urls = FileLanding.testURLs("-sharedready") {
            OnboardingFlag.seen = true
            UserDefaults.standard.set(true, forKey: "uitest.marker")   // the tap relaunches Tenzy with no arguments: keep the page marker on
            let n = SharedFileInbox.put(urls)
            print("DIAG| -sharedready: \(n) file(s) in the inbox at \(SharedFileInbox.folder?.path ?? "none")")
            let c = SharedFileInbox.readyAlert(title: L("Ready in Tenzy"), body: L(n == 1 ? "Tap to open your file." : "Tap to open your files."))
            UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in
                UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "uitest-shared", content: c,
                    trigger: UNTimeIntervalNotificationTrigger(timeInterval: 12, repeats: false)))
            }
        }
        // UI tests (-sendalert <page>): an alert for that page in 12 s (after the test has closed Tenzy; a shorter wait fired while Tenzy was still open and showed no banner), to be tapped from the Lock Screen with Tenzy closed.
        if Launch.uitest, let i = Launch.args.firstIndex(of: "-sendalert"), Launch.args.indices.contains(i + 1) {
            let c = UNMutableNotificationContent()
            OnboardingFlag.seen = true   // a real person has seen the welcome; without this the relaunch after a tap would sit on it
            UserDefaults.standard.set(true, forKey: "uitest.marker")   // the tap relaunches Tenzy with no arguments: keep the page marker on
            c.title = "Test alert"; c.body = "Opens \(Launch.args[i + 1])"; c.userInfo = ["open": Launch.args[i + 1]]
            // "autorun-dayCollage": the real alert an autorun sends once its result is made, so the tap is the real one.
            if Launch.args[i + 1].hasPrefix("autorun-"), let k = SmartRuns.Kind(rawValue: String(Launch.args[i + 1].dropFirst(8))) {
                if let real = SmartRunAlerts.digest([(k, 2)]) {
                    c.userInfo = real.userInfo; c.threadIdentifier = real.threadIdentifier; c.summaryArgument = real.summaryArgument
                }
            }
            UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in
                UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "uitest-open", content: c,
                    trigger: UNTimeIntervalNotificationTrigger(timeInterval: 12, repeats: false)))
            }
        }
        // The coming medicine alerts go in at every launch.
        // UI tests (-everythingon): diary, bedtime, monthly review, every autorun and 30 medicines all switched on.
        if Launch.uitest, Launch.args.contains("-everythingon"), !UserDefaults.standard.bool(forKey: "uitest.everythingon") {
            let d = UserDefaults.standard
            d.set(true, forKey: "uitest.everythingon")
            d.set(true, forKey: "daydiary.remind"); d.set(21, forKey: "daydiary.hour"); d.set(true, forKey: MonthReviewNotify.onKey)
            d.set(true, forKey: "rest.bedtime.on"); d.set(22, forKey: "rest.bedtime.hour")
            Task { @MainActor in
                for k in SmartRuns.Kind.allCases { var p = SmartRunStore.shared.plan(k); p.on = true; SmartRunStore.shared.set(k, p) }
                MedStore.shared.add((0..<30).map { i in var m = Med(); m.name = "Test med \(i)"; m.dose = "1"; m.times = [TimeOfDay(hour: 6 + i % 15, minute: (i * 7) % 60)]; m.start = Calendar.current.startOfDay(for: Date()); return m })
            }
        }
        Task { @MainActor in AlertKeep.rebook(); try? await Task.sleep(nanoseconds: 300_000_000); MedStore.shared.wake() }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let content = response.notification.request.content
        if content.categoryIdentifier == MedSchedule.category {
            let medID = (content.userInfo["med"] as? String).flatMap(UUID.init(uuidString:))
            switch response.actionIdentifier {
            case MedSchedule.takenAction:
                let ids = (content.userInfo["meds"] as? [String])?.compactMap(UUID.init(uuidString:)) ?? [medID].compactMap { $0 }
                Task { @MainActor in for id in ids { MedStore.shared.takenFromAlert(medID: id) } }
            case MedSchedule.snoozeAction:
                MedSchedule.snooze(content)
            case MedCare.textAction:
                Task { @MainActor in
                    let name = medID.flatMap { id in MedStore.shared.meds.first { $0.id == id }?.name } ?? "medicine"
                    let due = content.userInfo["dose"] as? Double
                    let body = MedCare.missedNote(name, due: due.map { Date(timeIntervalSince1970: $0) }, to: MedCare.caregiverName)
                    if let u = MedCare.smsURL(MedCare.caregiverPhone, body: body) { _ = await UIApplication.shared.open(u) }
                }
            default:
                OpenFromAlert.go("medreminder")
            }
            completionHandler(); return
        }
        if content.categoryIdentifier == DayDiary.category || content.categoryIdentifier == DayDiary.savedCategory {
            switch response.actionIdentifier {
            case DayDiary.talkAction:
                // Straight to recording — the day's answer (if given) is kept, the message is added to it.
                OpenFromAlert.go("daydiary-record")
            case DayDiary.goodAction:
                DiaryStore.shared.log(.good); DayDiary.confirm(.good)
            case DayDiary.badAction:
                DiaryStore.shared.log(.bad); DayDiary.confirm(.bad)
            default:
                OpenFromAlert.go("daydiary")
            }
            completionHandler(); return
        }
        if content.categoryIdentifier == ContactPlans.category, let u = ContactPlans.handle(action: response.actionIdentifier, info: content.userInfo) {
            DispatchQueue.main.async { UIApplication.shared.open(u) }   // Call or Directions, straight from the alert
            completionHandler(); return
        }
        if let tool = content.userInfo["open"] as? String {
            if let k = (content.userInfo["kind"] as? String).flatMap(SmartRuns.Kind.init(rawValue:)), tool == "smartruns" {
                Task { @MainActor in SmartRunsView.showKind = k }
            }
            OpenFromAlert.seen(tool)
            OpenFromAlert.go(content.userInfo["finished"] as? Bool == true ? OpenFromAlert.finished(tool) : tool)
            completionHandler(); return
        }
        if let id = response.notification.request.content.userInfo["tool"] as? String {
            ToolSchedules.setPending(id)
            OpenFromAlert.go("builder")
        }
        completionHandler()
    }

    /// With Tenzy already open, still show the reminder instead of swallowing it.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .sound])
    }
}

/// After a Test run: waits for the test alert to land, then says plainly what happened — so "it arrives in 5 seconds"
/// is never a promise nobody checked. A Focus (Sleep, Do Not Disturb) silences alerts without blocking them, so the
/// alert still lands in Notification Center and the person is told where to look.
enum NotifyCheck {
    static func report(after seconds: Double = 7) async -> String {
        let since = Date().addingTimeInterval(-1)
        try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
        let center = UNUserNotificationCenter.current()
        let landed = await center.deliveredNotifications().contains { $0.date >= since && ($0.request.content.title.hasPrefix("Test") || $0.request.identifier.lowercased().contains("test")) }
        let settings = await center.notificationSettings()
        if landed {
            if settings.alertSetting != .enabled {
                return L("It arrived ✓ — but banners are off for Tenzy, so it went straight to Notification Center. Turn on Banners in Settings › Notifications › Tenzy to see them pop up.")
            }
            return L("It arrived ✓ — that's exactly what you'll get. Didn't see it pop up? A Focus like Sleep (the bed at the top of your screen) keeps alerts quiet; it's waiting in Notification Center — swipe down from the top.")
        }
        if settings.authorizationStatus == .denied {
            return L("It didn't arrive — notifications are off for Tenzy. Turn them on in Settings › Notifications › Tenzy.")
        }
        return L("It didn't arrive yet. Check Settings › Notifications › Tenzy (Allow Notifications on) and that a Focus or Scheduled Summary isn't holding it.")
    }
}

/// "Remind me": a switch, a time, and the days. Lives at the bottom of the builder.
struct ScheduleCard: View {
    @Binding var schedule: ChainSchedule?
    var name = ""
    var toolID: String?
    /// Runs on its own (25 Dec): nil binding where the card is shown for something else.
    var ownRun: Binding<ChainOwnRun?>? = nil
    var tool: Chain? = nil
    @State private var blocked = false
    @State private var testNote: String?
    @State private var testing = false

    /// Monday first, Sunday last.
    private let week = [2, 3, 4, 5, 6, 7, 1]

    private var on: Binding<Bool> {
        Binding(get: { schedule != nil }, set: { schedule = $0 ? (schedule ?? ChainSchedule()) : nil })
    }
    private var time: Binding<Date> {
        Binding(get: {
            let s = schedule ?? ChainSchedule()
            return Calendar.current.date(bySettingHour: s.hour, minute: s.minute, second: 0, of: Date()) ?? Date()
        }, set: { d in
            var s = schedule ?? ChainSchedule()
            let c = Calendar.current.dateComponents([.hour, .minute], from: d)
            s.hour = c.hour ?? 9; s.minute = c.minute ?? 0
            schedule = s
        })
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Toggle(isOn: on) { Label(L("Remind me to run this"), systemImage: "bell").font(HandyFont.bodyStrong) }
                .accessibilityIdentifier("schedule-on")
            if let s = schedule {
                DatePicker("Time", selection: time, displayedComponents: .hourAndMinute).font(HandyFont.caption)
                    .accessibilityIdentifier("schedule-time")
                HStack(spacing: HandySpacing.s8) {
                    ForEach(week, id: \.self) { d in dayChip(d, picked: s.days.isEmpty || s.days.contains(d)) }
                }
                Text(s.label(uses24h: ToolSchedules.uses24h)).font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                ownRunControls
                if blocked {
                    NotificationsOffCard(isOff: $blocked)
                } else if ownRun?.wrappedValue == nil {
                    Text(L("Your phone shows a reminder at that time. Tap it and this tool opens, ready to run."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                if ownRun?.wrappedValue == nil { Button {
                    Task {
                        guard await NotifyPermission.ensure() else { blocked = true; return }
                        await ToolSchedules.testRun(name: name, toolID: toolID); testNote = L("Test sent — it arrives in 5 seconds."); testNote = await NotifyCheck.report()
                    }
                } label: { Label(L("Test run"), systemImage: "checkmark.seal").frame(maxWidth: .infinity) }.secondaryButton()
                    .accessibilityIdentifier("schedule-testrun") }
                if let testNote { Text(testNote).font(HandyFont.caption).foregroundStyle(HandyColor.success) }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .onAppear {
            ToolSchedules.blocked { blocked = $0 }
            // A tool described with its timing ("every evening…") opens with the reminder already on: ask now, once.
            if schedule != nil { Task { let ok = await NotifyPermission.ensure(); await MainActor.run { blocked = !ok } } }
        }
        .onChange(of: schedule != nil) { _, on in
            // Turning the reminder on is the moment to ask — and to show how to fix it if the answer was no.
            guard on else { return }
            Task { let ok = await NotifyPermission.ensure(); await MainActor.run { blocked = !ok } }
        }
    }

    /// "Run it on its own": only for a tool that starts from a photo or a video (what Tenzy can pick up by itself from Photos).
    @ViewBuilder private var ownRunControls: some View {
        if let own = ownRun, let tool {
            if CustomRuns.canRun(tool) {
                let what = CustomRuns.media(tool) == .video ? L("videos") : L("photos")
                Toggle(isOn: Binding(get: { own.wrappedValue != nil }, set: { own.wrappedValue = $0 ? (own.wrappedValue ?? ChainOwnRun()) : nil })) {
                    Label(L("Run it on its own"), systemImage: "bolt.badge.clock").font(HandyFont.bodyStrong)
                }.accessibilityIdentifier("ownrun-on")
                if let o = own.wrappedValue {
                    Text(LF("At that time it runs on your new %@ since the last run — never the same one twice — and tells you in the day's one summary.", what))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Picker(L("When it's done"), selection: Binding(get: { o.auto }, set: { own.wrappedValue?.auto = $0 })) {
                        Text(L("Let me look first")).tag(false)
                        Text(L("Save it for me")).tag(true)
                    }.pickerStyle(.segmented).accessibilityIdentifier("ownrun-mode")
                    Text(o.auto ? L("Each result is saved for you — photos and videos to Photos, anything else to Files › Tenzy — and the summary says where.")
                                : L("Each result waits on its page. Tap the summary, look, then Save or Skip."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Button {
                        Task {
                            testing = true; defer { testing = false }
                            guard await NotifyPermission.ensure() else { blocked = true; return }
                            let out = await CustomRunStore.shared.run(tool, test: true)
                            testNote = out.noAccess ? L("Tenzy can't see your photos, so it can't run on its own. Allow it in Settings › Apps › Tenzy › Photos.")
                                : out.made.isEmpty
                                ? LF("It works ✓ — nothing new in your %@ from the last day to run it on, so nothing was made.", what)
                                : LF("It works ✓ — made %d from the last day. Open the tool's results to look at them.", out.made.count)
                        }
                    } label: { Label(testing ? L("Running…") : L("Test run"), systemImage: "checkmark.seal").frame(maxWidth: .infinity) }
                        .secondaryButton().disabled(testing).accessibilityIdentifier("ownrun-testrun")
                }
            } else if let k = tool.startsWith {
                Text(LF("This tool starts from %@, which Tenzy can't pick up by itself — so your phone reminds you instead.", L(k.label)))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
    }

    private func dayChip(_ d: Int, picked: Bool) -> some View {
        let cal = Calendar.current
        return Button {
            var s = schedule ?? ChainSchedule()
            var days = Set(s.days.isEmpty ? Array(1...7) : s.days)
            if days.contains(d) { if days.count > 1 { days.remove(d) } } else { days.insert(d) }   // never zero days
            s.days = days.count == 7 ? [] : days.sorted()
            schedule = s
        } label: {
            Text(cal.veryShortWeekdaySymbols[d - 1]).font(HandyFont.caption)
                .frame(maxWidth: .infinity, minHeight: 44)
                .foregroundStyle(picked ? HandyColor.onAccent : HandyColor.textSecondary)   // dark on the bright accent; white elsewhere
                .background(picked ? HandyColor.accent : HandyColor.bg, in: RoundedRectangle(cornerRadius: 10))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(cal.weekdaySymbols[d - 1])
        .accessibilityAddTraits(picked ? .isSelected : [])
    }
}


/// 30 Nov (Manan: "when someone opens a notification, the app should go to the page that made it"): a tapped alert's
/// page is kept until Home is on screen, then opened. When Tenzy was closed, the alert's tap arrives before the
/// first screen is listening, and the page was lost — Tenzy opened on Home instead of the page.
@MainActor
enum OpenFromAlert {
    private(set) static var pending: String?
    private static var ready = false
    /// Sends the page to the screen that shows it. Tests listen here instead, so checking the routing doesn't really open
    /// eleven pages (camera, GPS, sleep sounds, sensors…) inside the test app: on a Mac with no sound hardware that hung.
    static let toScreen: (String) -> Void = { NotificationCenter.default.post(name: .openTool, object: $0) }
    static var open: (String) -> Void = toScreen

    nonisolated static func go(_ page: String) {
        Task { @MainActor in
            if ready { open(page) } else { pending = page }
        }
    }

    /// Once a result is open, the other notifications pointing at that same result go away.
    nonisolated static func seen(_ page: String) {
        let c = UNUserNotificationCenter.current()
        c.getDeliveredNotifications { list in
            let ids = list.filter { ($0.request.content.userInfo["open"] as? String) == page }.map(\.request.identifier)
            if !ids.isEmpty { c.removeDeliveredNotifications(withIdentifiers: ids) }
        }
    }

    nonisolated private static let finishedMark = "finished:"
    /// What a finished job's alert asks for: that page, kept as it is when it's still open.
    nonisolated static func finished(_ page: String) -> String { finishedMark + page }
    nonisolated static func page(_ named: String) -> String { named.hasPrefix(finishedMark) ? String(named.dropFirst(finishedMark.count)) : named }
    /// The open pages down to the one that finished, or nil when it isn't open (or this isn't about a finished job).
    nonisolated static func back(to named: String, in path: [String]) -> [String]? {
        guard named.hasPrefix(finishedMark), let i = path.lastIndex(of: page(named)) else { return nil }
        return Array(path[...i])
    }

    /// Closes every sheet and full-screen panel that is open on top of the app, so the page an alert names is the one
    /// that shows. Sheets belong to the tool that opened them and otherwise stay in front of the new page.
    static func closeEverythingOnTop() {
        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }) {
            for window in scene.windows {
                if let root = window.rootViewController, root.presentedViewController != nil {
                    root.dismiss(animated: false)
                }
            }
        }
    }

    /// For tests: back to "no screen listening yet", as on a cold start from a tapped alert.
    static func resetForTests() { ready = false; pending = nil }

    /// The first screen calls this once it's listening; it opens a page that arrived before it.
    static func screenIsListening() {
        ready = true
        if let p = pending { pending = nil; open(p) }
    }
}
