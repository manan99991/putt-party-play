import SwiftUI
import PhotosUI

/// Tenzy Planner: snap a whiteboard, a wall calendar, a fridge list or a team schedule and it becomes a planner
/// you can tick off — Today, This week, and your lists — with a morning note of what's due, and one tap to put
/// it in Apple Reminders or Calendar.
struct PlannerView: View {
    @ObservedObject private var store = PlannerStore.shared
    private enum Tab: Int, CaseIterable { case today, week, lists
        var title: String { L(["Today", "This week", "Lists"][rawValue]) } }
    @State private var tab: Tab = .today
    @State private var pick: PhotosPickerItem?
    @State private var reading: PhotoBox?
    @State private var camera = false
    @AppStorage(PlannerStore.morningKey) private var morning = false
    @State private var notifOff = false

    var body: some View {
        ToolPage(title: "Photo to Checklist", subtitle: "A photo of a list, whiteboard or wall calendar becomes a planner you can tick off.") {
            HStack(spacing: HandySpacing.s8) {
                SmartPhotoButton(kind: .board, picked: { if let i = $0.first { reading = PhotoBox(image: i) } }) { Label(L("Read a photo"), systemImage: "photo").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("planner-photo")
                Button { camera = true } label: { Label(L("Take one"), systemImage: "camera").frame(maxWidth: .infinity) }.secondaryButton()
            }
            addRow
            if store.entries.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L("Works with")).font(HandyFont.bodyStrong)
                    ForEach(["A whiteboard of to-do lists — ticked items come in as done", "A wall calendar with notes and sticky notes — times become events", "A team or family week — who does what each day", "A handwritten list on paper or the fridge"], id: \.self) {
                        Label(L($0), systemImage: "checkmark").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
            } else {
                Segments("", selection: $tab) { ForEach(Tab.allCases, id: \.rawValue) { Text(L($0.title)).tag($0) } }
                switch tab {
                case .today: todayList
                case .week: weekList
                case .lists: listsView
                }
                morningCard
            }
        }
        .onChange(of: pick) { _, item in
            Task { if let d = await item?.loadData(), let img = BigPhoto.open(d) { reading = PhotoBox(image: img) } ; pick = nil }
        }
        .handoffEach("planner") { reading = PhotoBox(image: $0) }
        .sheet(item: $reading) { box in
            NavigationStack {
                ScrollView { BoardReview(photo: box.image).padding(HandySpacing.gutter) }
                    .background(Ground())
                    .navigationTitle(L("From your photo")).navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { reading = nil } } }
            }
        }
        .sheet(item: $editing) { e in PlannerItemPage(e: e, lists: store.lists.map(\.name)) }
        .sheet(item: $ordering) { l in PlannerOrderPage(name: l.id) }
        .fullScreenCover(isPresented: $camera) {
            SelfieCamera(front: false) { img in camera = false; if let img { reading = PhotoBox(image: img.normalizedUp()) } }.ignoresSafeArea()
        }
    }

    @State private var typing = ""
    @State private var editing: PlannerStore.Entry?
    @State private var ordering: ListName?
    private struct ListName: Identifiable { let id: String }

    /// Typed or pasted, a line for each thing: "Call the dentist Friday 3pm", "Water the plants every Sunday".
    private var addRow: some View {
        HStack(spacing: HandySpacing.s8) {
            TextField(L("Add: call the dentist Friday 3pm"), text: $typing, axis: .vertical).lineLimit(1...5).submitLabel(.done).accessibilityIdentifier("planner-add")
                .onChange(of: typing) { _, t in if t.hasSuffix("\n") { addTyped() } }
                .padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            Button { addTyped() } label: { Image(systemName: "plus").accessibilityLabel(L("Add")) }.compactButton().disabled(typing.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty).accessibilityIdentifier("planner-add-go")
        }
    }
    private func addTyped() {
        let new = PlannerStore.typed(typing, list: L("My list")); typing = ""
        guard !new.isEmpty else { return }
        store.add(new); HandyHaptics.success()
        tab = new.contains { $0.due.map(Calendar.current.isDateInToday) ?? false } ? .today : new.allSatisfy { $0.due != nil && $0.due! < Date().addingTimeInterval(6 * 86_400) } ? .week : .lists
        if new.contains(where: { $0.reminds == true }) { Task { if await NotifyPermission.ensure() { PlannerStore.rescheduleAlerts(store.entries) } else { notifOff = true } } }
    }
    private func tick(_ e: PlannerStore.Entry) {
        if let next = store.toggle(e) { CopyToast.shared.notice(LF("Done. Next: %@", next.formatted(.dateTime.weekday(.wide).day().month())), icon: "checkmark.circle.fill", seconds: 2.5) }
        HandyHaptics.light()
    }

    private struct PhotoBox: Identifiable { let id = UUID(); let image: UIImage }

    private func row(_ e: PlannerStore.Entry, showDate: Bool = false) -> some View {
        HStack(spacing: 10) {
            Button { tick(e) } label: {
                Image(systemName: e.done ? "checkmark.circle.fill" : (e.isEvent ? "calendar" : "circle"))
                    .foregroundStyle(e.done ? HandyColor.success : HandyColor.accent)
            }.buttonStyle(.plain).accessibilityLabel(L(e.done ? "Done" : "Mark done"))
            Button { editing = e } label: { VStack(alignment: .leading, spacing: 1) {
                Text(e.text).font(HandyFont.body).strikethrough(e.done).foregroundStyle(e.done ? HandyColor.textSecondary : HandyColor.textPrimary)
                let meta = [showDate ? e.due.map { $0.formatted(.dateTime.weekday(.abbreviated).day()) } : nil,
                            e.hasTime ? e.due.map { $0.formatted(date: .omitted, time: .shortened) } : nil,
                            e.list == e.person ? nil : e.person, e.place.isEmpty ? nil : e.place, e.repeats.map { L($0.title) }].compactMap { $0 }
                if !meta.isEmpty { Text(meta.joined(separator: " · ")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
            }.multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle()) }
                .buttonStyle(.plain).accessibilityHint(L("Change"))
            Button { store.remove(e) } label: { Image(systemName: "trash").foregroundStyle(HandyColor.textSecondary) }
                .buttonStyle(.plain).accessibilityLabel(L("Delete"))
        }
    }

    private var todayList: some View {
        let items = store.today()
        return VStack(alignment: .leading, spacing: 8) {
            if items.isEmpty { Text(L("Nothing dated for today. Your lists are under Lists.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            ForEach(items) { row($0) }
            if !items.isEmpty { sendButtons(items) }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    private var weekList: some View {
        VStack(alignment: .leading, spacing: 10) {
            let w = store.week()
            if w.isEmpty { Text(L("Nothing dated in the next 7 days.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            ForEach(Array(w.enumerated()), id: \.offset) { _, d in
                Text(d.day.formatted(.dateTime.weekday(.wide).day().month())).font(HandyFont.bodyStrong)
                ForEach(d.items) { row($0) }
            }
            if !w.isEmpty { sendButtons(w.flatMap(\.items)) }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    private var listsView: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(Array(store.lists.enumerated()), id: \.offset) { _, l in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(l.name).font(HandyFont.bodyStrong)
                        Spacer()
                        Text("\(l.items.filter { !$0.done }.count) \(L("left"))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    ForEach(l.items) { row($0, showDate: true) }
                    if l.items.count > 1 { Button { ordering = ListName(id: l.name) } label: { Label(L("Change the order"), systemImage: "arrow.up.arrow.down") }.textButton() }
                    sendButtons(l.items)
                }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
            }
        }
    }

    @State private var sendStatus: String?
    private func sendButtons(_ items: [PlannerStore.Entry]) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                if items.contains(where: { !$0.isEvent && !$0.done }) {
                    Button { Task { sendStatus = (try? await PlannerStore.toReminders(items)).map { "\($0) \(L("added to Reminders."))" } ?? L("Allow Reminders for Tenzy in Settings, then tap again.") } } label: {
                        Label(L("To Reminders"), systemImage: "checklist") }.compactButton()
                }
                if items.contains(where: \.isEvent) {
                    Button { Task { sendStatus = (try? await PlannerStore.toCalendar(items)).map { "\($0) \(L("added to Calendar."))" } ?? L("Allow Calendars for Tenzy in Settings, then tap again.") } } label: {
                        Label(L("To Calendar"), systemImage: "calendar.badge.plus") }.compactButton()
                }
                ShareButton(item: PlannerStore.words(items)) { Label(L("Share"), systemImage: "square.and.arrow.up") }.compactButton()
            }
            if let sendStatus { SayText(sendStatus).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
        }
    }

    private var morningCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Toggle(L("A note at 8:00 with what's due that day"), isOn: $morning).font(HandyFont.body).tint(HandyColor.accent)
                .onChange(of: morning) { _, on in
                    Task {
                        if on, !(await NotifyPermission.ensure()) { notifOff = true; morning = false; return }
                        PlannerStore.rescheduleMorning(store.entries)
                    }
                }
            if notifOff {
                Button(L("Notifications are off for Tenzy — open Settings")) { Permission.openSettings() }.textButton()
            }
            if morning {
                Button { PlannerStore.testMorning(store.entries); CopyToast.shared.flash(L("Test note in 5 seconds")) } label: { Label(L("Test run"), systemImage: "bell.badge") }.compactButton()
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }
}

/// One thing on the list, to change: its words, list, day, time, how often, an alert.
private struct PlannerItemPage: View {
    @State var e: PlannerStore.Entry
    let lists: [String]
    @State private var off = false
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            Form {
                TextField(L("What to do"), text: $e.text, axis: .vertical).accessibilityIdentifier("planner-text")
                if !e.isEvent {
                    TextField(L("List"), text: $e.list)
                    if lists.count > 1 { HandyFlow(spacing: 6) { ForEach(lists, id: \.self) { l in Button(l) { e.list = l }.buttonStyle(.bordered).tint(e.list == l ? HandyColor.accent : .gray) } } }
                }
                Toggle(L("On a day"), isOn: Binding(get: { e.due != nil }, set: { on in e.due = on ? (e.due ?? Calendar.current.startOfDay(for: Date())) : nil; if !on { e.hasTime = false; e.repeats = nil; e.reminds = nil } }))
                if e.due != nil {
                    DatePicker(L("Day"), selection: Binding(get: { e.due ?? Date() }, set: { e.due = $0; e.dayOfMonth = nil }), displayedComponents: .date)
                    Toggle(L("At a time"), isOn: Binding(get: { e.hasTime }, set: { on in
                        e.hasTime = on; let d = e.due ?? Date()
                        if on { e.due = Calendar.current.date(bySettingHour: min(23, Calendar.current.component(.hour, from: Date()) + 1), minute: 0, second: 0, of: d); alert(true) } else { e.due = Calendar.current.startOfDay(for: d); e.reminds = nil }
                    }))
                    if e.hasTime {
                        DatePicker(L("Time"), selection: Binding(get: { e.due ?? Date() }, set: { e.due = $0 }), displayedComponents: .hourAndMinute)
                        Toggle(L("Remind me at that time"), isOn: Binding(get: { e.reminds == true }, set: alert))
                        if off { Button(L("Notifications are off for Tenzy — open Settings")) { Permission.openSettings() } }
                    }
                    Picker(L("Repeats"), selection: $e.repeats) { Text(L("Never")).tag(PlannerStore.Repeats?.none); ForEach(PlannerStore.Repeats.allCases, id: \.self) { Text(L($0.title)).tag(Optional($0)) } }
                }
                TextField(L("Who"), text: Binding(get: { e.person ?? "" }, set: { e.person = $0.isEmpty ? nil : $0 }))
                TextField(L("Place"), text: $e.place)
            }
            .navigationTitle(L("Change")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(L("Keep")) { e.text = e.text.trimmingCharacters(in: .whitespacesAndNewlines); if e.list.trimmingCharacters(in: .whitespaces).isEmpty { e.list = L("My list") }; PlannerStore.shared.update(e); dismiss() }.disabled(e.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) }
            }
        }
    }
    private func alert(_ on: Bool) { e.reminds = on; if on { Task { off = !(await NotifyPermission.ensure()) } } }
}

private struct PlannerOrderPage: View {
    let name: String
    @ObservedObject private var store = PlannerStore.shared
    @Environment(\.dismiss) private var dismiss
    private var items: [PlannerStore.Entry] { store.lists.first { $0.name == name }?.items ?? [] }
    var body: some View {
        NavigationStack {
            List { ForEach(items) { Text($0.text) }.onMove { from, to in var ids = items.map(\.id); ids.move(fromOffsets: from, toOffset: to); store.reorder(ids) } }
                .environment(\.editMode, .constant(.active)).navigationTitle(name).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
}
