import SwiftUI

/// After a photo is read: everything that was on it, in the shape it had — headings and their items (done ones
/// ticked), events on their dates, who's doing what each day — to check and fix, then send where it belongs:
/// Tenzy Planner, Apple Reminders, Calendar or a spreadsheet. Nothing is "copy all text".
struct BoardReview: View {
    let photo: UIImage
    var readNow = true
    @State private var board = Understand.Board()
    @State private var reading = true
    @State private var improving = false
    @State private var quickStart = Date()
    @State private var aiStart: Date?
    @State private var aiNote: String?
    /// The careful read was tried and gave nothing better (it used to just vanish, leaving the rough first read unexplained).
    @State private var aiMissed = false
    @State private var aiOffer: Understand.Board?
    @State private var status: String?
    @State private var bad = false
    @State private var busy = false
    @State private var zoom = false
    @State private var showPlanner = false

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if reading {
                EstimatedProgressBar(label: "Reading the photo — headings, ticks, dates and names…",
                                     expected: WorkClock.expected("board.quick", fallback: 5), startedAt: quickStart)
            } else if board.isEmpty {
                Label(L("Nothing readable was found. Try a straighter, closer photo in good light."), systemImage: "exclamationmark.triangle.fill")
                    .font(HandyFont.body).foregroundStyle(HandyColor.amber).cardStyle(padding: HandySpacing.s12)
            } else {
                if improving, let start = aiStart {
                    VStack(alignment: .leading, spacing: 6) {
                        Label(L("Here's the first read. A more careful AI read is on its way — you can start ticking now."), systemImage: "sparkles")
                            .font(HandyFont.caption.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                        EstimatedProgressBar(label: "", expected: WorkClock.expected("board.ai", fallback: 15), startedAt: start)
                    }
                    .cardStyle(padding: HandySpacing.s12)
                    .accessibilityIdentifier("board-ai-coming")
                }
                if aiMissed {
                    Label(L("The AI couldn't read this handwriting any better. Tap any item to fix it, or try a straighter, closer photo."), systemImage: "exclamationmark.circle")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                }
                if let n = aiNote {
                    Label(L(n), systemImage: "checkmark.seal.fill").font(HandyFont.caption).foregroundStyle(HandyColor.success)
                        .fixedSize(horizontal: false, vertical: true)
                }
                if let offer = aiOffer {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(L("The AI read is ready. You've already made changes, so it's here if you want it.")).font(HandyFont.caption)
                            .fixedSize(horizontal: false, vertical: true)
                        Button { withAnimation { board = offer; aiOffer = nil; aiNote = "Switched to the AI read." } } label: {
                            Label(L("Use the AI read instead"), systemImage: "sparkles").frame(maxWidth: .infinity)
                        }.secondaryButton()
                    }
                    .cardStyle(padding: HandySpacing.s12)
                }
                summary
                if !board.events.isEmpty { eventsCard }
                ForEach(groups, id: \.self) { g in sectionCard(g) }
                if !board.people.isEmpty { peopleCard }
                actions
            }
        }
        .task { if readNow { await read() } }
        .sheet(isPresented: $zoom) { ZoomPhoto(image: photo) }
        .sheet(isPresented: $showPlanner) { NavigationStack { PlannerView().toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { showPlanner = false } } } } }
    }

    /// Both reads start together (Manan, 22 Nov: "can both be triggered at the same time"). The quick one shows as
    /// soon as it's done; the AI one says it's coming, with its real time left, and takes over when it lands — unless
    /// the person has already started editing, in which case it's offered instead of replacing their work.
    private func read() async {
        reading = true
        let now = Date()
        quickStart = now
        if Understand.aiAvailable { aiStart = now; improving = true }
        async let ai: Understand.Board? = Understand.better(photo, ocr: [], rules: Understand.Board(), now: now)
        let t0 = Date()
        let (rules, _) = await Understand.quick(photo)
        WorkClock.record("board.quick", seconds: Date().timeIntervalSince(t0))
        board = rules
        reading = false
        let better = await ai
        if let s = aiStart { WorkClock.record("board.ai", seconds: Date().timeIntervalSince(s)) }
        improving = false
        guard let better else { if aiStart != nil { aiMissed = true }; return }
        if board == rules { withAnimation { board = better }; aiNote = "Updated with the AI read — check anything handwritten." }
        else { aiOffer = better }
    }

    // MARK: what was found

    private var summary: some View {
        HStack(alignment: .top, spacing: HandySpacing.s12) {
            Button { zoom = true } label: {
                Image(uiImage: photo).resizable().scaledToFill().frame(width: 72, height: 72).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous)).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityLabel(L("See the photo"))
            VStack(alignment: .leading, spacing: 4) {
                Text(headline).font(HandyFont.bodyStrong).fixedSize(horizontal: false, vertical: true)
                Label(L(board.byAI ? "Read by Apple Intelligence on your phone" : "Read by text recognition"), systemImage: board.byAI ? "sparkles" : "text.viewfinder")
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                ForEach(board.notes, id: \.self) { n in Text(L(n)).font(HandyFont.micro).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
            }
            Spacer(minLength: 0)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var headline: String {
        var parts: [String] = []
        let open = board.tasks.filter { !$0.done }.count, done = board.tasks.count - open
        if open > 0 { parts.append("\(open) \(L(open == 1 ? "thing to do" : "things to do"))") }
        if done > 0 { parts.append("\(done) \(L("already done"))") }
        if !board.events.isEmpty { parts.append("\(board.events.count) \(L(board.events.count == 1 ? "event" : "events"))") }
        let people = Set(board.people.map(\.person)).count
        if people > 0 { parts.append("\(people) \(L(people == 1 ? "person's week" : "people's week"))") }
        return parts.joined(separator: " · ")
    }

    private var groups: [String] {
        var g: [String] = []
        for t in board.tasks where !g.contains(t.section) { g.append(t.section) }
        return g
    }

    private func sectionCard(_ name: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(name.isEmpty ? L("To do") : name).font(HandyFont.bodyStrong)
            ForEach($board.tasks) { $t in
                if t.section == name {
                    HStack(spacing: 8) {
                        Button { t.done.toggle() } label: {
                            Image(systemName: t.done ? "checkmark.circle.fill" : "circle").foregroundStyle(t.done ? HandyColor.success : HandyColor.textSecondary)
                        }.buttonStyle(.plain).accessibilityLabel(L(t.done ? "Done" : "Not done"))
                        TextField(L("Task"), text: $t.text).font(HandyFont.body).strikethrough(t.done)
                            .foregroundStyle(t.include ? HandyColor.textPrimary : HandyColor.textSecondary)
                        if let d = t.due { Text(d.formatted(.dateTime.weekday(.abbreviated).day())).font(HandyFont.micro).foregroundStyle(HandyColor.accent) }
                        Button { t.include.toggle() } label: {
                            Image(systemName: t.include ? "xmark.circle" : "plus.circle").foregroundStyle(HandyColor.textSecondary)
                        }.buttonStyle(.plain).accessibilityLabel(L(t.include ? "Leave this out" : "Put it back"))
                    }
                    .opacity(t.include ? 1 : 0.45)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    private var eventsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(L("Events"), systemImage: "calendar").font(HandyFont.bodyStrong)
            ForEach($board.events) { $e in
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        TextField(L("Event"), text: $e.title).font(HandyFont.body)
                        Button { e.include.toggle() } label: { Image(systemName: e.include ? "xmark.circle" : "plus.circle").foregroundStyle(HandyColor.textSecondary) }
                            .buttonStyle(.plain).accessibilityLabel(L(e.include ? "Leave this out" : "Put it back"))
                    }
                    DatePicker(L("When"), selection: Binding(get: { e.date ?? Date() }, set: { e.date = $0; e.hasTime = true }),
                               displayedComponents: e.hasTime ? DatePickerComponents([.date, .hourAndMinute]) : DatePickerComponents.date)
                        .font(HandyFont.caption)
                }
                .opacity(e.include ? 1 : 0.45)
                Divider()
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var peopleCard: some View {
        let names = board.people.reduce(into: [String]()) { if !$0.contains($1.person) { $0.append($1.person) } }
        return VStack(alignment: .leading, spacing: 8) {
            Label(L("Who's doing what"), systemImage: "person.2").font(HandyFont.bodyStrong)
            ForEach(names, id: \.self) { n in
                VStack(alignment: .leading, spacing: 2) {
                    Text(n).font(HandyFont.body.weight(.semibold))
                    ForEach(board.people.filter { $0.person == n }) { p in
                        Text("\(L(p.day)) · \(p.what)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: where it goes

    private var chosen: [PlannerStore.Entry] { PlannerStore.entries(from: board, source: "Photo · " + Date().formatted(date: .abbreviated, time: .omitted)) }

    private var actions: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Where should it go?")).font(HandyFont.bodyStrong)
            Button {
                let n = PlannerStore.shared.add(chosen); HandyHaptics.success()
                status = n == 0 ? L("Already in your Planner.") : "\(n) \(L("added to Tenzy Planner."))"; bad = false
            } label: { Label(L("Add to Tenzy Planner"), systemImage: "list.bullet.rectangle").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("board-planner")
            if chosen.contains(where: { !$0.isEvent && !$0.done }) {
                Button { send(reminders: true) } label: { Label(L("Add to Reminders"), systemImage: "checklist").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(busy)
            }
            if chosen.contains(where: \.isEvent) {
                Button { send(reminders: false) } label: { Label(L("Add events to Calendar"), systemImage: "calendar.badge.plus").frame(maxWidth: .infinity) }
                    .secondaryButton().disabled(busy)
            }
            ShareLink(item: XLSXFile(rows: sheetRows, sheetName: "Board"),
                      preview: SharePreview("Board.xlsx")) {
                Label(L("Open as a spreadsheet"), systemImage: "tablecells").frame(maxWidth: .infinity)
            }.secondaryButton()
            if let status {
                HStack {
                    Text(L(status)).font(HandyFont.caption).foregroundStyle(bad ? HandyColor.amber : HandyColor.success).fixedSize(horizontal: false, vertical: true)
                    if !bad { Button(L("Open Planner")) { showPlanner = true }.textButton() }
                }
            }
        }
    }

    private var sheetRows: [[String]] {
        if !board.people.isEmpty {
            let days = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
            let names = board.people.reduce(into: [String]()) { if !$0.contains($1.person) { $0.append($1.person) } }
            return [["Name"] + days] + names.map { n in [n] + days.map { d in board.people.filter { $0.person == n && $0.day == d }.map(\.what).joined(separator: "; ") } }
        }
        var rows = [["List", "Item", "Done", "Date"]]
        for t in board.tasks where t.include { rows.append([t.section, t.text, t.done ? "Yes" : "", t.due.map { $0.formatted(date: .abbreviated, time: .omitted) } ?? ""]) }
        for e in board.events where e.include { rows.append(["Events", e.title, "", e.date.map { $0.formatted(date: .abbreviated, time: e.hasTime ? .shortened : .omitted) } ?? ""]) }
        return rows
    }

    private func send(reminders: Bool) {
        busy = true
        let items = chosen
        Task {
            do {
                let n = reminders ? try await PlannerStore.toReminders(items) : try await PlannerStore.toCalendar(items)
                status = reminders ? "\(n) \(L("added to Reminders."))" : "\(n) \(L("added to Calendar."))"; bad = false
                HandyHaptics.success()
            } catch {
                status = reminders ? L("Allow Reminders for Tenzy in Settings, then tap again.") : L("Allow Calendars for Tenzy in Settings, then tap again.")
                bad = true
            }
            busy = false
        }
    }
}

struct ZoomPhoto: View {
    let image: UIImage
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            ScrollView([.horizontal, .vertical]) { Image(uiImage: image).resizable().scaledToFit().frame(minWidth: 380) }
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
}
