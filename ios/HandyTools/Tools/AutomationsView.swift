import SwiftUI
import UserNotifications

/// The personal-assistant hub: everything Tenzy does for you on its own, in one place — every reminder and alert that
/// is set, when it next fires, a Test run that proves it reaches you, the count alerts with an on/off, and the
/// automations you could set up next. Each tool still owns its own settings; this page reads what the phone is
/// actually holding, so what it shows is always true.
enum AutomationGroups {
    struct Group: Equatable { let key: String; let title: String; let icon: String; let tool: String }

    /// Which tool a waiting reminder belongs to, from its identifier (each tool names its own) or its "open" hint.
    static func group(id: String, open: String? = nil) -> Group {
        let table: [(prefixes: [String], g: Group)] = [
            (["med-", "medfu-", "medrefill-"], Group(key: "med", title: "Medicines", icon: "pills.fill", tool: "medreminder")),
            (["daily-brief"], Group(key: "brief", title: "Morning Summary", icon: "sun.max.fill", tool: "brief")),
            (["bday-"], Group(key: "bday", title: "Birthdays", icon: "gift.fill", tool: "contacts")),
            (["contacts-backup"], Group(key: "backup", title: "Contacts backup", icon: "person.crop.circle.badge.checkmark", tool: "contacts")),
            (["plan-", "arrive-", "untangle-"], Group(key: "plans", title: "Plans and arrivals", icon: "mappin.and.ellipse", tool: "untangle")),
            (["sorted-"], Group(key: "bills", title: "Bills and letters", icon: "doc.text.fill", tool: "sorted")),
            (["warranty-", "return-"], Group(key: "warranty", title: "Warranties and returns", icon: "shield.lefthalf.filled", tool: "warranty")),
            (["vault-exp-"], Group(key: "vault", title: "Documents expiring", icon: "lock.doc.fill", tool: "vault")),
            (["tool-"], Group(key: "tools", title: "Tool reminders", icon: "square.stack.3d.up.fill", tool: "builder")),
            (["watch-", "pricewatch"], Group(key: "watch", title: "Tell me when · Price Watch", icon: "bell.badge.fill", tool: "pricewatch")),
            (["park-meter"], Group(key: "park", title: "Parking meter", icon: "parkingsign.circle.fill", tool: "gpsdash")),
            (["rest-"], Group(key: "rest", title: "Bedtime", icon: "moon.zzz.fill", tool: "rest")),
            (["planner."], Group(key: "planner", title: "Morning plan", icon: "list.bullet.clipboard", tool: "planner")),
            (["daydiary-"], Group(key: "diary", title: "Mood Diary", icon: "book.closed.fill", tool: "daydiary")),
            (["smart-"], Group(key: "smart", title: "Phone alerts", icon: "iphone.gen3", tool: "cleaner")),
            (["own-"], Group(key: "own", title: "My reminders", icon: "bell.fill", tool: "myreminders")),
        ]
        for row in table where row.prefixes.contains(where: { id.hasPrefix($0) }) { return row.g }
        if let open, let row = table.first(where: { $0.g.tool == open }) { return row.g }
        return Group(key: "other", title: "Other reminders", icon: "bell.fill", tool: open ?? "")
    }

    /// Reminders that are only part of a test or a one-off (a snooze, a Test run) — not shown as set-up automations.
    static func isOneOff(_ id: String) -> Bool { id.contains("test") || id.hasPrefix("med-snooze") || id.hasPrefix("done-") }

    /// What can be set up next, each one tap to the tool that does it. Shown only for what isn't set yet.
    /// Most powerful first (Manan, 5 Dec): a new person sees the eight that do the most for them — the brief that
    /// pulls it all together, their own tools on a schedule, the phone watching itself — then the everyday ones.
    static let ideas: [(key: String, title: String, detail: String, icon: String, tool: String)] = [
        ("brief", "A morning brief", "Today's doses, bills, birthdays and weather in one note", "sun.max.fill", "brief"),
        ("tools", "Run one of my tools on a schedule", "e.g. 'scan my receipts every Friday at 6'", "square.stack.3d.up.fill", "builder"),
        ("smart", "Tell me when my phone fills up", "Screenshots piling up, space running low, big videos", "iphone.gen3", "cleaner"),
        ("bills", "Bill reminders", "Snap a bill; get told before it's due", "doc.text.fill", "sorted"),
        ("med", "Medicine reminders", "A Taken button, refills, a nudge if you miss one", "pills.fill", "medreminder"),
        ("bday", "Birthday reminders", "A day early, with a wish ready to send", "gift.fill", "contacts"),
        ("warranty", "Before a return or warranty ends", "Snap the receipt; told before the last day", "shield.lefthalf.filled", "warranty"),
        ("vault", "Before an ID or passport expires", "Told months ahead, so renewing is never a rush", "lock.doc.fill", "vault"),
        ("backup", "Back up my contacts every month", "A dated copy in Files, so a lost phone isn't lost contacts", "person.crop.circle.badge.checkmark", "contacts"),
        ("watch", "Watch a price", "Told when a price on a web page drops", "bell.badge.fill", "pricewatch"),
        ("planner", "A plan for my day", "Each morning: what's on, what's due, what to do first", "list.bullet.clipboard", "planner"),
        ("diary", "An evening mood check-in", "One tap a day; see your good and bad weeks", "book.closed.fill", "daydiary"),
        ("rest", "A bedtime nudge", "A wind-down reminder at the same time each night", "moon.zzz.fill", "rest"),
    ]

    /// The tiles shown: what isn't set yet, eight at most and always an even number, so the two-column grid has no
    /// gap (Manan, 5 Dec: seven tiles left a hole and looked unfinished).
    static func shown(excluding set: Set<String>) -> [(key: String, title: String, detail: String, icon: String, tool: String)] {
        let open = Array(ideas.filter { !set.contains($0.key) }.prefix(8))
        return open.count % 2 == 0 ? open : Array(open.dropLast())
    }
}

/// Everything switched on, counted the same way on Home and in My stuff (10 Dec, on Manan's iPhone: My stuff said
/// "4 autoruns on" while Home's "Working quietly for you" said Off — Home counted only the smart autoruns).
enum AutorunCount {
    @MainActor static func now() async -> Int {
        let pending = await UNUserNotificationCenter.current().pendingNotificationRequests()
        let keys = Set(pending.filter { !AutomationGroups.isOneOff($0.identifier) }
            .map { AutomationGroups.group(id: $0.identifier, open: $0.content.userInfo["open"] as? String).key })
        return keys.count + AlertStore.load().filter(\.on).count + SmartRunStore.shared.plans.values.filter(\.on).count
    }
}

struct AutomationsView: View {
    /// Shown as the My stuff tab: its own header with Settings, My tools and History above the reminders.
    var tab = false
    private struct Row: Identifiable { let id: String; let group: AutomationGroups.Group; let count: Int; let next: Date?; let sample: UNNotificationRequest }

    @State private var rows: [Row] = []
    @State private var rules: [SmartAlerts.Rule] = AlertStore.load()
    @State private var denied = false
    @State private var loaded = false
    @State private var tested: String?
    @State private var adding = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if tab { tabHeader } else {
                    ToolHero(title: L("Your automations"), subtitle: L("Everything Tenzy does for you on its own, in one place."),
                             tint: HandyColor.accent, steps: [], hint: nil) {
                        Image(systemName: "bolt.badge.clock.fill").font(.nunito(size: 26, weight: .semibold)).foregroundStyle(HandyColor.accent)
                            .frame(width: 52, height: 52).background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
                if denied { notificationsOff }
                // 1. Your own first: the most powerful way in, made obvious. It opens the reminder maker itself (it used to
                // land on a copy of Home, which read as a wrong turn).
                Button { open("myreminders") } label: {
                    HStack(spacing: HandySpacing.s12) {
                        Image(systemName: "wand.and.stars").font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 48, height: 48)
                            .background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(L("Build your own reminder")).font(HandyFont.bodyStrong).foregroundStyle(.white)
                            Text(L("Say what and when — it reminds you, and can open the tool you need."))
                                .font(HandyFont.caption).foregroundStyle(.white.opacity(0.85)).fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.nunito(size: 13, weight: .semibold)).foregroundStyle(.white.opacity(0.85))
                    }
                    .padding(HandySpacing.s16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(PostTileGround(hex: 0x7B5CFF, icon: "bell.badge.fill"))
                    .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                }.buttonStyle(.plain).accessibilityIdentifier("auto-own")
                // 2. Ready-made ones, one tap to switch on (only the ones not set yet).
                // 11 Dec, Manan's iPhone: "Tell me when my phone fills up — Switch on" while his phone alerts were on (they
                // run as checks, not as waiting notifications, so they never showed up as set here).
                let ideas = AutomationGroups.shown(excluding: Set(rows.map(\.group.key)).union(rules.contains(where: \.on) ? ["smart"] : []))
                if !ideas.isEmpty {
                    SectionLabel(text: L("Switch one on"), icon: "plus.circle.fill")
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8)], spacing: HandySpacing.s8) {
                        ForEach(ideas, id: \.key) { i in ideaRow(i) }
                    }
                }
                // 3. What's already set, with Test run and Open on each.
                SectionLabel(text: L("Set and running"), icon: "checkmark.seal.fill")
                if !loaded {
                    HStack { BusySpinner(); Text(L("Looking at what's set…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                } else if rows.isEmpty && rules.filter(\.on).isEmpty {
                    Text(L("Nothing is set yet. Switch one on above — each takes a minute and has a Test run."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).cardStyle()
                }
                ForEach(rows) { r in running(r) }
                ForEach(rules.filter(\.on)) { r in ruleRow(r) }
                Text(L("Reminders come from iPhone itself, so they arrive even when Tenzy is closed. Turn one off inside its tool."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            .padding(HandySpacing.gutter)
        }
        .background { if tab { TenzyBackdrop() } else { Ground() } }
        .accessibilityIdentifier("automations")
        .task { await load() }
        .task { if tab { await countAll() } }
        .onAppear { if tab { Task { await countAll() } } }
        .sheet(isPresented: $adding, onDismiss: { Task { await load() } }) {
            NewAutomationSheet(already: Set(rows.map(\.group.key))) { tool in adding = false; open(tool) }
        }
    }

    /// My stuff: the tab's hero with what you have at a glance, then three tiles — your tools, everything they made, and
    /// the sheets they add to.
    /// Counted off the main thread each time the tab shows. It was counted while drawing, on every redraw: every sheet, every
    /// result and every deleted-contacts copy read again each time (22 Dec).
    @State private var counts = (tools: 0, made: 0, sheets: 0, deleted: 0)
    private func countAll() async {
        counts = await Task.detached(priority: .userInitiated) {
            (tools: ChainStore.load().count, made: RunHistory.all().count, sheets: RunningList.all().count, deleted: AppBin.all(purging: false).count + ContactsBin.bins().count)
        }.value
    }
    private var tabHeader: some View {
        let toolCount = counts.tools
        let onCount = rows.count + rules.filter(\.on).count + SmartRunStore.shared.plans.values.filter(\.on).count
        let made = counts.made
        return VStack(alignment: .leading, spacing: HandySpacing.s16) {
            // The tab's hero, in Tenzy's colours, with what you have at a glance inside it. A row of zeros greets a new
            // person with emptiness (23 Nov audit): the counts show once there's something to count.
            // Three tabs (Manan, 25 Nov): the counts ARE the buttons. Tap one to see that list.
            let sheetCount = counts.sheets
            TabHero(title: "My stuff", line: "Your helpers, autoruns, results and sheets, all in one place.", symbol: "tray.full.fill") {
                HStack(spacing: 0) {
                    chip(toolCount, toolCount == 1 ? "helper" : "helpers", "mytools")
                    Rectangle().fill(.white.opacity(0.3)).frame(width: 1, height: 28)
                    chip(onCount, onCount == 1 ? "autorun on" : "autoruns on", "automations")
                    Rectangle().fill(.white.opacity(0.3)).frame(width: 1, height: 28)
                    chip(made, made == 1 ? "result kept" : "results kept", "results")
                    Rectangle().fill(.white.opacity(0.3)).frame(width: 1, height: 28)
                    chip(sheetCount, sheetCount == 1 ? "sheet" : "sheets", "sheets")
                }
                .padding(.vertical, HandySpacing.s8)
                .background(.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(.white.opacity(0.22), lineWidth: 1))
            }
            // Make something new: a helper (a job Tenzy does on what you give it) or an autorun (something it does by
            // itself, at a time or when something happens).
            HStack(spacing: HandySpacing.s8) {
                bigTile("Build a helper", "Start from one of ours or say what you need", "wand.and.stars", 0x7B5CFF, "buildhelper")
                bigTile("Set an autorun", "Jobs Tenzy does for you each day, or a nudge at a time", "bolt.badge.clock.fill", 0xF97316, "smartruns")
            }
            NavigationLink(value: "askstuff") {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "text.magnifyingglass").foregroundStyle(HandyColor.accent)
                    Text(L("Ask your stuff")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }
                .frame(minHeight: 44).padding(.horizontal, HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("mine-askstuff")
            // Nothing deleted in Tenzy is gone for good (29 Nov, Manan): 30 days here, one tap to put back.
            NavigationLink(value: "recentlydeleted") {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "arrow.uturn.backward.circle.fill").foregroundStyle(HandyColor.accent)
                    Text(L("Recently deleted")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Spacer(minLength: 0)
                    let n = counts.deleted
                    if n > 0 { Text("\(n)").font(HandyFont.caption).monospacedDigit().foregroundStyle(HandyColor.textSecondary) }
                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }
                .frame(minHeight: 44).padding(.horizontal, HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("mine-recentlydeleted")
        }
    }

    /// A count in the My stuff bar that opens its list.
    private func chip(_ n: Int, _ label: String, _ route: String) -> some View {
        NavigationLink(value: route) {
            VStack(spacing: 1) {
                Text("\(n)").font(.nunito(size: 20, weight: .bold)).monospacedDigit().foregroundStyle(.white)
                Text(L(label)).font(.nunito(size: 11, weight: .medium)).foregroundStyle(.white.opacity(0.9)).lineLimit(1).minimumScaleFactor(0.7)
            }
            .frame(maxWidth: .infinity, minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityHint(L("Opens the list"))
        .accessibilityIdentifier("mine-\(route)")
    }

    private func bigTile(_ title: String, _ sub: String, _ icon: String, _ hex: UInt32, _ route: String) -> some View {
        NavigationLink(value: route) {
            VStack(alignment: .leading, spacing: 8) {
                Image(systemName: icon).font(.nunito(size: 20, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(Color(hex: hex), in: RoundedRectangle(cornerRadius: 13, style: .continuous))
                    .accessibilityHidden(true)
                Text(L(title)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                Text(L(sub)).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(3).fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(HandySpacing.s12)
            .frame(maxWidth: .infinity, minHeight: 150, alignment: .topLeading)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Color(hex: hex).opacity(0.5), lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain).accessibilityIdentifier("mine-\(route)")
    }

    private func stat(_ n: Int, _ label: String) -> some View {
        VStack(spacing: 1) {
            Text("\(n)").font(.nunito(size: 20, weight: .bold)).monospacedDigit().foregroundStyle(.white)
            Text(L(label)).font(.nunito(size: 11, weight: .medium)).foregroundStyle(.white.opacity(0.85)).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    private func shortcut(_ title: String, _ icon: String, _ hex: UInt32, sub: String, _ route: String) -> some View {
        NavigationLink(value: route) {
            PostTile(title: title, icon: icon, hex: hex, sub: sub)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(route == "settings" ? "settings-tab" : "mine-\(route)")
    }

    /// A ready-made reminder not set yet: phone alerts and the contacts backup are set right here; the rest open their tool.
    private func ideaRow(_ i: (key: String, title: String, detail: String, icon: String, tool: String)) -> some View {
        Button { if i.key == "smart" || i.key == "backup" { adding = true } else { open(i.tool) } } label: {
            VStack(alignment: .leading, spacing: 6) {
                Image(systemName: i.icon).font(.nunito(size: 15, weight: .bold)).foregroundStyle(HandyColor.accent)
                    .frame(width: 34, height: 34)
                    .background(HandyColor.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityHidden(true)
                Text(L(i.title)).font(.nunito(size: 14, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                Text(L(i.detail)).font(.nunito(size: 11)).foregroundStyle(HandyColor.textSecondary).lineLimit(3)
                Spacer(minLength: 0)
                Label(L("Switch on"), systemImage: "plus.circle.fill").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.accent)
            }
            .padding(HandySpacing.s12)
            .frame(maxWidth: .infinity, minHeight: 156, alignment: .topLeading)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }.buttonStyle(.plain).accessibilityIdentifier("auto-idea-\(i.key)")
    }

    private var notificationsOff: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Notifications are off for Tenzy"), systemImage: "bell.slash.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.danger)
            Text(L("Nothing below can reach you until they're on.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) } } label: {
                Label(L("Turn on notifications"), systemImage: "gearshape").frame(maxWidth: .infinity)
            }.primaryButton()
        }.cardStyle()
    }

    private func running(_ r: Row) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: r.group.icon).foregroundStyle(HandyColor.accent).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(r.group.title)).font(HandyFont.bodyStrong)
                    Text(when(r)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                Spacer(minLength: 0)
                Image(systemName: "checkmark.circle.fill").foregroundStyle(HandyColor.success)
            }
            HStack(spacing: HandySpacing.s8) {
                Button { testRun(r) } label: { Label(tested == r.id ? L("Sent — check the top of the screen") : L("Test run"), systemImage: "paperplane").frame(maxWidth: .infinity) }
                    .compactButton().accessibilityIdentifier("auto-test-\(r.group.key)")
                if !r.group.tool.isEmpty {
                    Button { open(r.group.tool) } label: { Label(L("Open"), systemImage: "arrow.up.right").frame(maxWidth: .infinity) }.compactButton()
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityIdentifier("auto-\(r.group.key)")
    }

    private func ruleRow(_ r: SmartAlerts.Rule) -> some View {
        let due = r.lastValue.map { SmartAlerts.crossed(r, value: $0) } ?? false
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: r.kind == .lowSpace ? "internaldrive" : r.kind == .screenshots ? "camera.viewfinder" : "film.stack")
                    .foregroundStyle(HandyColor.accent).frame(width: 28)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(r.kind.title)).font(HandyFont.bodyStrong).fixedSize(horizontal: false, vertical: true)
                    Text("\(L(r.kind.sentence.before)) \(SmartAlerts.number(r.limit, r.kind)) \(L(r.kind.sentence.after))")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Toggle("", isOn: Binding(get: { r.on }, set: { on in
                    var n = r; n.on = on; AlertStore.upsert(n); rules = AlertStore.load()
                })).labelsHidden().tint(HandyColor.accent)
            }
            if r.on, let v = r.lastValue {
                Label("\(SmartAlerts.number(v, r.kind)) \(L("now"))\(due ? " — " + L("due") : "")", systemImage: "circle.fill")
                    .font(HandyFont.caption.weight(.semibold)).foregroundStyle(due ? HandyColor.danger : HandyColor.success)
                    .accessibilityIdentifier("auto-progress-\(r.kind.rawValue)")
            }
            if r.on {
                Button { open(r.kind.opens) } label: { Label(L("Do it now"), systemImage: "sparkles").frame(maxWidth: .infinity) }.compactButton()
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityIdentifier("auto-rule-\(r.kind.rawValue)")
    }

    private func when(_ r: Row) -> String {
        let n = r.count == 1 ? L("1 reminder set") : "\(r.count) \(L("reminders set"))"
        guard let d = r.next else { return n }
        return "\(n) · \(L("next")) \(d.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute()))"
    }

    private func open(_ tool: String) { NotificationCenter.default.post(name: .openTool, object: tool, userInfo: ["from": "automations"]) }

    /// A copy of the next real reminder, delivered in a few seconds: proves notifications reach this phone.
    private func testRun(_ r: Row) {
        guard let c = r.sample.content.mutableCopy() as? UNMutableNotificationContent else { return }
        c.title = "\(L("Test")) · \(c.title)"
        let req = UNNotificationRequest(identifier: "auto-test-\(UUID().uuidString)", content: c,
                                        trigger: UNTimeIntervalNotificationTrigger(timeInterval: 3, repeats: false))
        UNUserNotificationCenter.current().add(req)
        tested = r.id
    }

    private func load() async {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        let pending = await center.pendingNotificationRequests()
        var by: [String: [UNNotificationRequest]] = [:]
        var groups: [String: AutomationGroups.Group] = [:]
        for p in pending where !AutomationGroups.isOneOff(p.identifier) {
            let g = AutomationGroups.group(id: p.identifier, open: p.content.userInfo["open"] as? String)
            by[g.key, default: []].append(p); groups[g.key] = g
        }
        func next(_ p: UNNotificationRequest) -> Date? {
            (p.trigger as? UNCalendarNotificationTrigger)?.nextTriggerDate() ?? (p.trigger as? UNTimeIntervalNotificationTrigger)?.nextTriggerDate()
        }
        let built: [Row] = by.compactMap { k, ps in
            guard let g = groups[k] else { return nil }
            let sorted = ps.sorted { (next($0) ?? .distantFuture) < (next($1) ?? .distantFuture) }
            return Row(id: k, group: g, count: ps.count, next: sorted.first.flatMap(next), sample: sorted[0])
        }.sorted { ($0.next ?? .distantFuture) < ($1.next ?? .distantFuture) }
        // Show what's set straight away; the count alerts' live numbers fill in after.
        await MainActor.run { rows = built; denied = settings.authorizationStatus == .denied; loaded = true }
        // The live number for each count alert, so the card shows where it stands right now.
        var fresh = AlertStore.load()
        for i in fresh.indices where fresh[i].on {
            let k = fresh[i].kind
            if let v = await Task.detached(priority: .utility, operation: { SmartAlerts.read(k) }).value {
                fresh[i].lastValue = v; fresh[i].lastChecked = Date()
            }
        }
        AlertStore.save(fresh)
        await MainActor.run {
            rows = built
            rules = fresh
            denied = settings.authorizationStatus == .denied
            loaded = true
        }
    }
}

/// "+ New automation", as in the approved prototype: when a count builds up, on a schedule, or your own. The count
/// alerts and the contacts backup are set right here with the same cards their tools use; the rest open the tool
/// that sets them up, already where the setting is.
struct NewAutomationSheet: View {
    let already: Set<String>
    var open: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var backup = ContactsBackup()
    @State private var testedBackup = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s16) {
                    Text(L("Pick what Tenzy should look after. Everything runs on your phone."))
                        .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)

                    SectionLabel(text: L("When a count builds up"), icon: "chart.bar.fill")
                    ForEach(SmartAlerts.Kind.allCases) { k in SmartAlertCard(kind: k).cardStyle(padding: HandySpacing.s12) }

                    SectionLabel(text: L("On a schedule"), icon: "calendar")
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        Label(L("Back up my contacts"), systemImage: "person.crop.circle.badge.checkmark").font(HandyFont.bodyStrong)
                        Text(L("A dated copy of everyone in Files, on the schedule you pick, with a nudge when it's saved."))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        Segments(L("How often"), selection: $backup.frequency) {
                            ForEach([BackupFrequency.off, .weekly, .monthly, .quarterly] + (backup.frequency == .custom ? [.custom] : []), id: \.self) { f in
                                Text(f == .custom ? String(format: L("Every %@ days"), String(backup.customDays ?? 0)) : L(f.title)).tag(f)
                            }
                        }
                        if backup.frequency != .off {
                            Button {
                                Task { await ContactBackupReminder.testRun(); testedBackup = true }
                            } label: { Label(testedBackup ? L("Sent — check the top of the screen") : L("Test run"), systemImage: "paperplane").frame(maxWidth: .infinity) }
                                .compactButton()
                        }
                    }.cardStyle(padding: HandySpacing.s12).accessibilityIdentifier("auto-new-backup")

                }
                .padding(HandySpacing.gutter)
            }
            .background(Ground())
            .navigationTitle(L("Alerts and backup")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
}
