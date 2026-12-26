import SwiftUI
import PhotosUI
import UIKit
import Contacts
import ContactsUI
import MessageUI
import UserNotifications
import EventKit
import EventKitUI

/// Medicine Reminders — add a medicine once (name, dose, when), get a reminder with "Taken ✓" and
/// "Snooze" buttons, and see today's doses ticked off plus how this week went. Every schedule people
/// actually need: set times daily, set days of the week, every N hours while awake, start/end dates, and
/// a "remind me in 3 months" follow-up for refills or check-ins. Private: stays on this phone.
struct MedRemindersView: View {
    @ObservedObject private var store = MedStore.shared
    @State private var editing: Med?
    /// A medicine label handed over from the file page: the new medicine opens reading it.
    @State private var label: UIImage?
    @State private var blocked = false
    @State private var history = false
    @State private var early: (med: Med, why: String)?
    @State private var timing: MedReport.Dose?

    // In parts: GitHub's Macs gave up type-checking these inside the view (25 Dec).
    private var laterFromText: String {
        guard let d = store.laterFrom else { return "—" }
        let day: String = d.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated))
        return day + " " + d.saidTime
    }
    private var laterNote: String {
        let head: String = L("iPhone keeps only 64 alerts for an app. Every alert rings at the exact time; the later ones are added each time Tenzy opens.")
        if store.laterNames.isEmpty { return head }
        return head + " " + L("Next without an alert:") + " " + store.laterNames.joined(separator: ", ") + "."
    }

    var body: some View {
        ToolPage(title: "Medicine Reminders",
                 subtitle: "Reminders for every medicine, with a Taken button and a week view.",
                 working: false) {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                NotificationsOffCard(isOff: $blocked)
                if let list = store.offered { MedOfferCard(store: store, list: list) }
                if let f = store.focus { MedDueCard(store: store, focus: f) }
                if store.meds.isEmpty { emptyCard } else {
                    if store.meds.contains(where: { $0.pattern != .asNeeded }) { todayCard }
                    if store.meds.contains(where: { $0.pattern == .asNeeded && !$0.paused }) { neededCard }
                    medsList
                    Button { history = true } label: { Label(L("Look back, or show your doctor"), systemImage: "calendar").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("med-history")
                }
                CareCard(store: store)
                if store.droppedAlerts > 0 {
                    VStack(alignment: .leading, spacing: 4) {
                        Label(String(format: L("Doses from %@ on won't alert until you open Tenzy."), laterFromText), systemImage: "exclamationmark.triangle.fill")
                            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true)
                        Text(laterNote)
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    .accessibilityElement(children: .combine).accessibilityIdentifier("med-later")
                }
                Text(L("A reminder tool, not medical advice — always follow your doctor's or pharmacist's instructions. Stays on this phone."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .sheet(item: $editing) { m in
            MedEditor(med: m, isNew: !store.meds.contains { $0.id == m.id }, label: label) { saved in
                store.save(saved); editing = nil; askPermission()
            } onDelete: { gone in
                store.delete(gone); editing = nil
            } onCancel: { editing = nil }
        }
        .sheet(isPresented: $history) { MedHistory(store: store) }
        .sheet(item: $timing) { d in TakenAt(dose: d) { t in store.setTaken(d.med, at: d.at, true, when: t); timing = nil; HandyHaptics.success() } cancel: { timing = nil }.presentationDetents([.height(300)]) }
        .confirmationDialog(early?.why ?? "", isPresented: Binding(get: { early != nil }, set: { if !$0 { early = nil } }), titleVisibility: .visible) {
            Button(L("I took it anyway, write it down")) { if let m = early?.med { store.took(m); HandyHaptics.success() }; early = nil }
            Button(L("Not now"), role: .cancel) { early = nil }
        } message: { Text(L("Tenzy only counts what you typed in. If you're unsure, ask your doctor or pharmacist.")) }
        .onChange(of: blocked) { _, off in resumeIfAllowed(off) }
        .handoffEach("medreminder") { label = $0; editing = Med() }
        .onChange(of: editing == nil) { _, closed in if closed { label = nil } }
        .onAppear {
            checkBlocked(); store.addSampleIfEmpty()
            // UI tests: the card a tapped alert opens, for the first medicine (-medfocus).
            if Launch.uitest, ProcessInfo.processInfo.arguments.contains("-medfocus"), let m = store.meds.first { store.focus = .init(med: m.id, dose: nil, soon: false) }
            // 29 Nov (reminder test: 0 alerts held): medicines on the list but notifications never asked for — a
            // medicine put back from Recently deleted, or a list from before — meant no reminder at all, silently.
            // Ask now; the alerts are set the moment it's allowed.
            if !store.meds.isEmpty {
                UNUserNotificationCenter.current().getNotificationSettings { s in
                    if s.authorizationStatus == .notDetermined { DispatchQueue.main.async { askPermission() } }
                    else if s.authorizationStatus == .authorized { DispatchQueue.main.async { MedStore.shared.reschedule() } }
                }
            }
        }
    }

    private var emptyCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "pills.fill").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Add your first medicine — name, dose and when. Tenzy reminds you, and you tap Taken right from the alert."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button { editing = Med() } label: {
                Label(L("Add a medicine"), systemImage: "plus").frame(maxWidth: .infinity)
            }.primaryButton()
        }
        .cardStyle(padding: HandySpacing.s16)
        .frame(maxWidth: .infinity)
    }

    private var todayCard: some View {
        let doses = MedSchedule.today(store.meds)
        let w = store.week()
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Text(L("Today")).font(HandyFont.bodyStrong)
                Spacer()
                if w.due > 0 {
                    Text("\(L("This week")): \(w.taken)/\(w.due)")
                        .font(HandyFont.caption).foregroundStyle(w.taken == w.due ? HandyColor.success : HandyColor.textSecondary)
                }
            }
            if doses.isEmpty {
                Text(L("Nothing due today.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            ForEach(Array(doses.enumerated()), id: \.offset) { _, d in
                let taken = store.isTaken(d.med, at: d.at), skipped = store.isSkipped(d.med, at: d.at)
                HStack(spacing: 0) {
                Button { store.setTaken(d.med, at: d.at, !taken); if !taken { HandyHaptics.success() } } label: {
                    HStack(spacing: HandySpacing.s12) {
                        Image(systemName: taken ? "checkmark.circle.fill" : skipped ? "minus.circle" : "circle")
                            .font(.nunito(size: 24)).foregroundStyle(taken ? HandyColor.success : HandyColor.textSecondary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(d.med.name).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                .strikethrough(taken)
                            Text([d.at.formatted(date: .omitted, time: .shortened), d.med.dose].filter { !$0.isEmpty }.joined(separator: " · "))
                                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        Spacer()
                        if skipped { Text(L("Skipped")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                        if !taken && !skipped && d.at < Date().addingTimeInterval(-3600) && d.med.counts(d.at) {
                            Text(L("Missed?")).font(HandyFont.micro).foregroundStyle(HandyColor.danger)
                        }
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(d.med.name), \(d.at.formatted(date: .omitted, time: .shortened)), \(taken ? L("taken") : skipped ? L("skipped") : L("not taken yet"))")
                Menu {
                    Button(L("Taken at another time")) { timing = MedReport.Dose(med: d.med, at: d.at, state: .open) }
                    Button(L(skipped ? "Not skipped" : "Skip this one")) { store.skip(d.med, at: d.at, !skipped) }
                } label: { Image(systemName: "ellipsis").foregroundStyle(HandyColor.textSecondary).frame(width: 40, height: 44).contentShape(Rectangle()) }
                    .accessibilityLabel("\(L("More")), \(d.med.name)")
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    /// Medicines taken only when needed: how long ago the last one was, and one tap to write down the next.
    private var neededCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("When you need it")).font(HandyFont.bodyStrong)
            TimelineView(.periodic(from: .now, by: 60)) { t in
                VStack(spacing: HandySpacing.s8) {
                    ForEach(store.meds.filter { $0.pattern == .asNeeded && !$0.paused }) { m in
                        let all = store.taken(m), today = all.filter { Calendar.current.isDate($0, inSameDayAs: t.date) }.count
                        HStack(spacing: HandySpacing.s12) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(m.name).font(HandyFont.bodyStrong)
                                Text(all.last.map { LF("Last one %1$@ ago, at %2$@", MedReport.since($0, now: t.date), $0.saidTime) } ?? L("None written down yet")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                                if today > 0 { Text(LF("%d today", today)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                                if let why = MedReport.early(m, taken: all, now: t.date) { Text(why).font(HandyFont.micro).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true) }
                            }
                            Spacer(minLength: 0)
                            VStack(spacing: 2) {
                                Button { if let why = MedReport.early(m, taken: all) { early = (m, why) } else { store.took(m); HandyHaptics.success() } } label: { Text(L("I took one")).lineLimit(1).fixedSize() }.compactButton().accessibilityIdentifier("med-took")
                                if let last = all.last, t.date.timeIntervalSince(last) < 3600 { Button(L("Undo")) { store.setTaken(m, at: last, false) }.textButton().font(HandyFont.micro) }
                            }
                        }
                    }
                }
            }
        }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
    }

    private var medsList: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack {
                Text(L("Your medicines")).font(HandyFont.bodyStrong)
                Spacer()
                Button { editing = Med() } label: { Label(L("Add"), systemImage: "plus").font(HandyFont.caption) }
                    .buttonStyle(.bordered).accessibilityIdentifier("med-add")
            }
            ForEach(store.meds) { m in
                Button { editing = m } label: {
                    HStack(spacing: HandySpacing.s12) {
                        Image(systemName: "pills").foregroundStyle(m.paused ? HandyColor.textSecondary : HandyColor.accent)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(m.name).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                            Text(MedSchedule.summary(m)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                        }
                        Spacer()
                        if m.paused { Text(L("Paused")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .cardStyle(padding: HandySpacing.s12)
            }
        }
    }

    private func askPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in
            DispatchQueue.main.async { checkBlocked(); MedStore.shared.reschedule() }
        }
    }

    private func checkBlocked() { ToolSchedules.blocked { blocked = $0 } }
    // When notifications come back on (from Settings), put every dose alert back.
    private func resumeIfAllowed(_ off: Bool) { if !off { MedStore.shared.reschedule() } }
}

/// "Taken at another time": the real time, for a dose marked later.
private struct TakenAt: View {
    let dose: MedReport.Dose
    let save: (Date) -> Void
    let cancel: () -> Void
    @State private var at = Date()
    var body: some View {
        VStack(spacing: HandySpacing.s16) {
            Text(dose.med.name).font(HandyFont.cardTitle)
            DatePicker(L("Taken at"), selection: $at, in: ...Date(), displayedComponents: [.date, .hourAndMinute]).font(HandyFont.body)
            Button { save(at) } label: { Text(L("Save")).frame(maxWidth: .infinity) }.primaryButton()
            Button(L("Cancel"), action: cancel).textButton()
        }.padding(HandySpacing.gutter).onAppear { at = min(Date(), dose.at) }
    }
}

/// Every day looked back on: a month in colours, one day's doses to put right, and a PDF for the doctor.
private struct MedHistory: View {
    @ObservedObject var store: MedStore
    @Environment(\.dismiss) private var dismiss
    @State private var month = Calendar.current.dateInterval(of: .month, for: Date())?.start ?? Date()
    @State private var picked = Calendar.current.startOfDay(for: Date())
    @State private var span = 30
    @State private var file: URL?
    private var cal: Calendar { Calendar.current }
    private var days: [Date?] {
        guard let n = cal.range(of: .day, in: .month, for: month)?.count else { return [] }
        let lead = (cal.component(.weekday, from: month) - cal.firstWeekday + 7) % 7
        return Array(repeating: nil, count: lead) + (0..<n).map { cal.date(byAdding: .day, value: $0, to: month) }
    }
    private var weekdays: [String] { let s = cal.veryShortWeekdaySymbols; return (0..<7).map { s[(cal.firstWeekday - 1 + $0) % 7] } }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: HandySpacing.s16) {
                    calendar.cardStyle(padding: HandySpacing.s12)
                    dayList.cardStyle(padding: HandySpacing.s12)
                    paper.cardStyle(padding: HandySpacing.s12)
                    Text(L("Days count from when a medicine was put in Tenzy, or its times were last changed.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
                }.padding(HandySpacing.gutter)
            }
            .background(Ground())
            .navigationTitle(L("Looking back")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
        .task(id: "\(span) \(store.log.count)") { await make() }
    }

    private var calendar: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack {
                Button { go(-1) } label: { Image(systemName: "chevron.left").frame(width: 44, height: 40) }.accessibilityLabel(L("Previous month"))
                Spacer()
                Text(month.formatted(Date.FormatStyle(locale: Localizer.shared.locale).month(.wide).year())).font(HandyFont.bodyStrong)
                Spacer()
                Button { go(1) } label: { Image(systemName: "chevron.right").frame(width: 44, height: 40) }.disabled(cal.isDate(month, equalTo: Date(), toGranularity: .month)).accessibilityLabel(L("Next month"))
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 7), spacing: 4) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { _, w in Text(w).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                ForEach(Array(days.enumerated()), id: \.offset) { _, d in if let d { cell(d) } else { Color.clear.frame(height: 40) } }
            }
            HStack(spacing: HandySpacing.s12) { key(HandyColor.success, "All taken"); key(HandyColor.amber, "Some taken"); key(HandyColor.danger, "None taken") }.font(HandyFont.micro)
        }
    }
    private func key(_ c: Color, _ t: String) -> some View { HStack(spacing: 4) { Circle().fill(c).frame(width: 8, height: 8); Text(L(t)).foregroundStyle(HandyColor.textSecondary) } }
    private func cell(_ d: Date) -> some View {
        let all = d > Date() ? [] : MedReport.day(d, meds: store.meds, log: store.log)
        let taken = all.filter { if case .taken = $0.state { return true }; return false }.count, open = all.filter { $0.state == .open }.count
        let tint: Color? = taken + open == 0 ? nil : open == 0 ? HandyColor.success : taken > 0 ? HandyColor.amber : HandyColor.danger
        return Button { picked = d } label: {
            VStack(spacing: 2) {
                Text("\(cal.component(.day, from: d))").font(HandyFont.caption).foregroundStyle(d > Date() ? HandyColor.textSecondary : HandyColor.textPrimary)
                Circle().fill(tint ?? .clear).frame(width: 7, height: 7)
            }.frame(maxWidth: .infinity, minHeight: 40)
                .background(cal.isDate(d, inSameDayAs: picked) ? HandyColor.accentSoft : .clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
        }.buttonStyle(.plain).disabled(d > Date())
            .accessibilityLabel("\(d.saidDay), " + (taken + open == 0 ? L("nothing due") : LF("%1$d of %2$d taken", taken, taken + open)))
    }
    private func go(_ n: Int) { if let m = cal.date(byAdding: .month, value: n, to: month) { month = m } }

    private var dayList: some View {
        let all = MedReport.day(picked, meds: store.meds, log: store.log)
        return VStack(alignment: .leading, spacing: 6) {
            Text(picked.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.wide).day().month(.wide))).font(HandyFont.bodyStrong)
            if all.isEmpty { Text(L("Nothing for this day.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            ForEach(all) { x in
                HStack(spacing: HandySpacing.s8) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(x.med.name).font(HandyFont.body)
                        Text(said(x)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                    if x.state != .ahead {
                        Menu {
                            Button(L("Taken")) { store.setTaken(x.med, at: x.at, true, when: x.at) }
                            Button(L("Skipped")) { store.skip(x.med, at: x.at, true) }
                            Button(L("Not taken")) { store.skip(x.med, at: x.at, false) }
                        } label: { Text(L("Change")).font(HandyFont.caption).frame(minHeight: 40) }
                    }
                }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
    private func said(_ x: MedReport.Dose) -> String {
        switch x.state {
        case .taken(let t): return abs(t.timeIntervalSince(x.at)) < 300 ? "\(x.at.saidTime) · \(L("taken"))" : "\(x.at.saidTime) · " + LF("taken at %@", t.saidTime)
        case .skipped: return "\(x.at.saidTime) · \(L("skipped"))"
        case .open: return "\(x.at.saidTime) · \(L("not marked"))"
        case .ahead: return x.at.saidTime
        }
    }

    private var paper: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("For your doctor")).font(HandyFont.bodyStrong)
            Text(L("A PDF with every medicine, how often it was taken, and each day.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Segments("For your doctor", selection: $span) { ForEach([30, 90, 365], id: \.self) { n in Text(n == 365 ? L("A year") : LF("%d days", n)).tag(n) } }
            if let file {
                PDFFirstPage(url: file)
                KeepShare(file, lead: .share, tool: "Medicine Reminders")
            } else { ToolProgressBar(label: "Making the PDF…") }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
    private func make() async {
        file = nil
        let meds = store.meds, log = store.log, n = span, d = MyDetails.load(), who = [d.first, d.last].filter { !$0.isEmpty }.joined(separator: " ")
        let u: URL? = await offMain { let u = ResultFile.spot("\(L("Medicine record")).pdf"); return (try? MedReport.pdf(meds: meds, log: log, days: n, name: who).write(to: u, options: .completeFileProtection)) != nil ? u : nil }
        if !Task.isCancelled { file = u }
    }
}

/// The first page of a finished PDF, made off the main thread.
struct PDFFirstPage: View {
    let url: URL
    @State private var img: UIImage?
    var body: some View {
        Group { if let img { Image(uiImage: img).resizable().scaledToFit() } else { Color.clear.frame(height: 200) } }
            .frame(maxWidth: .infinity, maxHeight: 340).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            .accessibilityLabel(L("Preview of the first page"))
            .task(id: url) { let u = url; img = await Task.detached(priority: .userInitiated) { (try? Data(contentsOf: u)).flatMap { PageImages($0, maxWidth: 1000) }?.first }.value }
    }
}

/// Add or edit one medicine.
struct MedEditor: View {
    @State var med: Med
    let isNew: Bool
    let onSave: (Med) -> Void
    let onDelete: (Med) -> Void
    let onCancel: () -> Void
    @StateObject private var leaving = LeaveGuard()
    @State private var asIs: Med?
    @State private var hasEnd: Bool
    @State private var hasFollowUp: Bool
    @State private var labelPhoto: PhotosPickerItem?
    @State private var readingLabel = false
    @State private var labelNote: String?
    @State private var amount: String
    @State private var unit: String
    /// A dose typed before 26 Dec that isn't "number + unit" ("half in the morning"): kept as it is unless a number is typed.
    @State private var freeDose: String
    @State private var calendar = false
    @State private var testNote: String?

    /// Every way to take a medicine, in plain words, as one drop-down (no sideways rows).
    static let often: [(Med.Pattern, String)] = [
        (.daily, "Every day"), (.weekdays, "Some days of the week"), (.everyHours, "Every few hours"),
        (.everyDays, "Every few days"), (.everyWeeks, "Every few weeks"), (.everyMonths, "Every few months"),
        (.monthDay, "Same date each month"), (.cycle, "Days on, days off"), (.once, "Just once"), (.asNeeded, "When I need it")]

    /// The label's photo it was opened with, read once.
    private let label: UIImage?
    init(med: Med, isNew: Bool, label: UIImage? = nil, onSave: @escaping (Med) -> Void, onDelete: @escaping (Med) -> Void, onCancel: @escaping () -> Void) {
        let split = MedNames.splitDose(med.dose)
        _amount = State(initialValue: split?.amount ?? "")
        _unit = State(initialValue: split.map { $0.unit.isEmpty ? (med.form.map(MedNames.unit(forForm:)) ?? "tablet") : $0.unit } ?? (med.form.map(MedNames.unit(forForm:)) ?? "tablet"))
        _freeDose = State(initialValue: split == nil ? med.dose : "")
        _med = State(initialValue: med)
        self.label = label; self.isNew = isNew; self.onSave = onSave; self.onDelete = onDelete; self.onCancel = onCancel
        _hasEnd = State(initialValue: med.end != nil)
        _hasFollowUp = State(initialValue: med.followUp != nil)
    }

    private let week = [2, 3, 4, 5, 6, 7, 1]   // Monday first

    var body: some View {
        NavigationStack {
            Form {
                // Snap the pharmacy label and the medicine fills itself in (RxLabel): name, dose, times, days, pill count.
                Section {
                    HStack(spacing: HandySpacing.s8) {
                        CameraButton(took: { t in if case .photo(let img) = t { Task { await readLabel(img) } } }) {
                            Label(L("Scan the label"), systemImage: "camera.viewfinder").frame(maxWidth: .infinity)
                        }.primaryButton().accessibilityIdentifier("med-scan-label")
                        PhotosPicker(selection: $labelPhoto, matching: .images) {
                            Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                        }.secondaryButton()
                    }
                    .listRowBackground(Color.clear)
                    if readingLabel { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the label…")).font(HandyFont.caption) } }
                    if let labelNote { Text(labelNote).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
                Section(L("Medicine")) {
                    MedNameField(name: $med.name, picked: { e in pick(e) })
                    if let e = known, !e.s.isEmpty || !e.f.isEmpty {
                        if !e.f.isEmpty {
                            Picker(L("Form"), selection: Binding(get: { med.form ?? "" }, set: { f in med.form = f.isEmpty ? nil : f; if !f.isEmpty { unit = MedNames.unit(forForm: f) } })) {
                                Text(L("Not set")).tag("")
                                ForEach(e.f, id: \.self) { Text($0.capitalizedFirst).tag($0) }
                            }.accessibilityIdentifier("med-form")
                        }
                        if !e.s.isEmpty {
                            Picker(L("Strength"), selection: Binding(get: { med.strength ?? "" }, set: { med.strength = $0.isEmpty ? nil : $0 })) {
                                Text(L("Not set")).tag("")
                                ForEach(e.s, id: \.self) { Text($0).tag($0) }
                            }.accessibilityIdentifier("med-strength")
                        }
                    }
                    // The dose, clearly: how many, and of what. Tenzy never suggests an amount — it's what the label says.
                    HStack(spacing: HandySpacing.s8) {
                        Text(L("Dose")).lineLimit(1)
                        Spacer(minLength: 4)
                        TextField(L("How many"), text: $amount).keyboardType(.decimalPad).multilineTextAlignment(.trailing)
                            .frame(maxWidth: 90).accessibilityIdentifier("med-amount")
                        Picker(L("Unit"), selection: $unit) {
                            ForEach(MedNames.units, id: \.self) { Text(L($0)).tag($0) }
                        }.labelsHidden().pickerStyle(.menu).fixedSize().accessibilityIdentifier("med-unit")
                    }
                    if amount.isEmpty && !freeDose.isEmpty {
                        Text(LF("Saved as “%@”. Type a number to change it.", freeDose)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    TextField(L("Note (e.g. with food)"), text: $med.note)
                }
                Section {
                    Picker(L("How often"), selection: $med.pattern) {
                        ForEach(Self.often.indices, id: \.self) { i in Text(L(Self.often[i].1)).tag(Self.often[i].0) }
                    }.pickerStyle(.menu).accessibilityIdentifier("med-often")
                    when
                    if med.pattern != .asNeeded {
                        VStack(alignment: .leading, spacing: 4) {
                            if let line = MedSchedule.preview(med) {
                                Text(line).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent).lineLimit(1).minimumScaleFactor(0.8)
                                    .accessibilityIdentifier("med-preview")
                                if let then = MedSchedule.previewThen(med) {
                                    Text(then).font(HandyFont.caption).foregroundStyle(HandyColor.accent).lineLimit(1).minimumScaleFactor(0.8)
                                }
                            } else {
                                Text(L("No dose ahead with these dates. Check the start and last day.")).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                            }
                        }.accessibilityElement(children: .combine)
                    }
                } header: { Text(L("When")) } footer: { Text(MedSchedule.summary(med)) }
                if med.pattern.longGap {
                    Section {
                        Toggle(L("Heads-up a few days before"), isOn: Binding(get: { (med.earlyDays ?? 0) > 0 }, set: { med.earlyDays = $0 ? 2 : nil }))
                            .accessibilityIdentifier("med-early")
                        if let n = med.earlyDays, n > 0 {
                            Picker(L("How early"), selection: Binding(get: { med.earlyDays ?? 2 }, set: { med.earlyDays = $0 })) {
                                ForEach([1, 2, 3, 7, 14], id: \.self) { d in Text(d == 1 ? L("1 day before") : LF("%d days before", d)).tag(d) }
                            }
                        }
                        Button { calendar = true } label: { Label(L("Add to Calendar"), systemImage: "calendar.badge.plus") }
                            .accessibilityIdentifier("med-calendar")
                    } header: { Text(L("Long gaps")) } footer: {
                        Text((med.earlyDays ?? 0) > 0 ? L("You get the heads-up and the alert on the day, with Taken and Snooze.") : L("You get an alert on the day, with Taken and Snooze."))
                    }
                }
                if med.pattern != .asNeeded && med.pattern != .once {
                    Section(L("Dates")) {
                        Toggle(L("End on a date"), isOn: $hasEnd)
                        if hasEnd {
                            DatePicker(L("Last day"), selection: Binding(get: { med.end ?? Calendar.current.date(byAdding: .day, value: 7, to: med.start) ?? med.start },
                                                                      set: { med.end = $0 }),
                                       in: med.start..., displayedComponents: .date)
                        }
                    }
                }
                Section {
                    Button { testRun() } label: { Label(L("Test run"), systemImage: "checkmark.seal") }.disabled(med.name.trimmingCharacters(in: .whitespaces).isEmpty)
                        .accessibilityIdentifier("med-test")
                    if let testNote { Text(testNote).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                } footer: { Text(L("Sends this medicine's alert now, with Taken and Snooze, exactly as it will come.")) }
                Section {
                    Toggle(L("Count my pills and tell me when to refill"), isOn: Binding(get: { med.supply != nil },
                                                                                       set: { med.supply = $0 ? (med.supply ?? 30) : nil }))
                    if let left = med.supply {
                        Stepper("\(L("Pills left now:")) \(left)", value: Binding(get: { med.supply ?? 0 }, set: { med.supply = max(0, $0) }), in: 0...2000)
                        Stepper("\(L("Pills per dose:")) \(med.perDose ?? 1)", value: Binding(get: { med.perDose ?? 1 }, set: { med.perDose = $0 }), in: 1...10)
                        VStack(alignment: .leading, spacing: 6) {
                            Text("\(L("Tell me when")) \(med.refillAt ?? 7) \(L("are left"))").font(HandyFont.body)
                            HStack {
                                ForEach([3, 7, 10, 14], id: \.self) { n in
                                    HChip(text: "\(n)", selected: (med.refillAt ?? 7) == n) { med.refillAt = n }
                                }
                            }.buttonStyle(.borderless)   // in a Form row, each chip must be its own tap target
                        }
                        if let d = MedSchedule.daysLeft(med) {
                            Text("\(L("At this schedule that's about")) \(d) \(L(d == 1 ? "day" : "days")). \(L("Each Taken counts one dose off; undoing it puts it back."))")
                                .font(HandyFont.caption).foregroundStyle(left <= (med.refillAt ?? 7) ? HandyColor.amber : HandyColor.textSecondary)
                        }
                        if left <= (med.refillAt ?? 7) {
                            Label(L("You're already at your refill point — time to order more."), systemImage: "exclamationmark.circle")
                                .font(HandyFont.caption).foregroundStyle(HandyColor.amber)
                        }
                    }
                } header: { Text(L("Refill")) } footer: {
                    Text(L("You get one alert when the count reaches your number. Tenzy never orders or suggests doses — ask your pharmacist about refills."))
                }
                Section(L("Follow-up")) {
                    Toggle(L("Remind me later (refill, check-in)"), isOn: $hasFollowUp)
                    if hasFollowUp {
                        HStack {
                            ForEach([1, 3, 6], id: \.self) { months in
                                Button("\(months) \(months == 1 ? L("month") : L("months"))") {
                                    med.followUp = Calendar.current.date(byAdding: .month, value: months, to: Date())
                                }.buttonStyle(.bordered).font(HandyFont.caption)
                            }
                        }
                        DatePicker(L("On"), selection: Binding(get: { med.followUp ?? Calendar.current.date(byAdding: .month, value: 3, to: Date()) ?? Date() },
                                                               set: { med.followUp = $0 }),
                                   in: Date()..., displayedComponents: .date)
                        TextField(L("What for"), text: $med.followUpNote)
                    }
                }
                if !isNew {
                    Section {
                        Toggle(L("Pause reminders"), isOn: $med.paused)
                        Button(L("Delete this medicine"), role: .destructive) { onDelete(med) }
                    }
                }
            }
            .navigationTitle(isNew ? L("Add medicine") : med.name)
            .onAppear { if asIs == nil { asIs = med; if let label { Task { await readLabel(label) } } } }
            .asksBeforeLeaving(asIs != nil && asIs != med, change: med.name, with: leaving) { onCancel() }
            .navigationBarTitleDisplayMode(.inline)
            .onChange(of: med.pattern) { _, p in defaults(for: p) }
            .sheet(isPresented: $calendar) { MedCalendarSheet(med: finished).ignoresSafeArea() }
            .onChange(of: labelPhoto) { _, item in
                guard let item else { return }
                Task {
                    let img = (await item.loadData()).flatMap(UIImage.init)
                    await MainActor.run { labelPhoto = nil }
                    if let img { await readLabel(img) }
                }
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { leaving.leave { onCancel() } } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L("Save")) { onSave(finished) }
                        .disabled(med.name.trimmingCharacters(in: .whitespaces).isEmpty).accessibilityIdentifier("med-save")
                }
            }
        }
    }

    /// The list entry for the name in the field, so its forms and strengths can be picked.
    private var known: MedName? { MedNames.entry(med.name) }

    /// A suggestion was picked: its name, and its usual form and strength when there's only one to choose.
    private func pick(_ e: MedName) {
        med.name = e.n
        if !e.f.contains(med.form ?? "") { med.form = e.f.count == 1 ? e.f[0] : e.f.first }
        if !e.s.contains(med.strength ?? "") { med.strength = e.s.count == 1 ? e.s[0] : nil }
        if let f = med.form { unit = MedNames.unit(forForm: f) }
        if amount.isEmpty && freeDose.isEmpty { amount = "1" }
        // An injectable taken every few weeks or months: start the schedule there, the person picks how many.
        if isNew, med.pattern == .daily, unit == "injection", !(med.form ?? "").contains("vial") {
            med.pattern = .everyMonths; med.every = med.every ?? 3
        }
    }

    /// The controls for the chosen "How often", and when it starts.
    @ViewBuilder private var when: some View {
        switch med.pattern {
        case .asNeeded:
            Text(L("No alerts. You tap when you take one, and Tenzy shows how long ago that was.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Toggle(L("Hours between two, from the label"), isOn: Binding(get: { med.gapHours != nil }, set: { med.gapHours = $0 ? 4 : nil }))
            if med.gapHours != nil { Stepper(LF("At least %d hours", med.gapHours ?? 4), value: Binding(get: { med.gapHours ?? 4 }, set: { med.gapHours = $0 }), in: 1...72) }
            Toggle(L("Most in a day, from the label"), isOn: Binding(get: { med.maxADay != nil }, set: { med.maxADay = $0 ? 4 : nil }))
            if med.maxADay != nil { Stepper(LF("At most %d", med.maxADay ?? 4), value: Binding(get: { med.maxADay ?? 4 }, set: { med.maxADay = $0 }), in: 1...24) }
        case .everyHours:
            Stepper("\(L("Every")) \(med.everyHours) \(L("hours"))", value: $med.everyHours, in: 1...12)
            Stepper("\(L("From")) \(TimeOfDay(hour: med.firstHour, minute: 0).label)", value: $med.firstHour, in: 0...23)
            Stepper("\(L("Until")) \(TimeOfDay(hour: med.lastHour, minute: 0).label)", value: $med.lastHour, in: med.firstHour...23)
            DatePicker(L("Start"), selection: $med.start, displayedComponents: .date)
        default:
            switch med.pattern {
            case .weekdays: weekRow
            case .everyDays:
                Stepper(LF("Every %d days", med.every ?? 2), value: Binding(get: { med.every ?? 2 }, set: { med.every = $0 }), in: 2...90).accessibilityIdentifier("med-every")
            case .everyWeeks:
                Stepper((med.every ?? 1) == 1 ? L("Every week") : LF("Every %d weeks", med.every ?? 1), value: Binding(get: { med.every ?? 1 }, set: { med.every = $0 }), in: 1...52).accessibilityIdentifier("med-every")
            case .everyMonths:
                Stepper((med.every ?? 1) == 1 ? L("Every month") : LF("Every %d months", med.every ?? 1), value: Binding(get: { med.every ?? 1 }, set: { med.every = $0 }), in: 1...24).accessibilityIdentifier("med-every")
            case .monthDay:
                Stepper(LF("On day %d", med.dayOfMonth ?? Calendar.current.component(.day, from: med.start)), value: Binding(get: { med.dayOfMonth ?? Calendar.current.component(.day, from: med.start) }, set: { med.dayOfMonth = $0 }), in: 1...31)
                    .accessibilityIdentifier("med-day")
            case .cycle:
                Stepper(LF("%d days on", med.daysOn ?? 21), value: Binding(get: { med.daysOn ?? 21 }, set: { med.daysOn = $0 }), in: 1...120)
                Stepper(LF("then %d days off", med.daysOff ?? 7), value: Binding(get: { med.daysOff ?? 7 }, set: { med.daysOff = $0 }), in: 1...120)
            default: EmptyView()
            }
            DatePicker(L(startWord), selection: $med.start, displayedComponents: .date).accessibilityIdentifier("med-start")
            if [.everyMonths, .monthDay].contains(med.pattern), monthEnd {
                Text(L("Months without that date use their last day.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            ForEach(med.times.indices, id: \.self) { i in
                HStack {
                    DatePicker(med.times.count == 1 ? L("Time") : "\(L("Dose")) \(i + 1)", selection: timeBinding(i), displayedComponents: .hourAndMinute)
                    if med.times.count > 1 {
                        Button { med.times.remove(at: i) } label: { Image(systemName: "minus.circle.fill").foregroundStyle(HandyColor.danger) }
                            .buttonStyle(.plain).accessibilityLabel(L("Remove this time"))
                    }
                }
            }
            if med.times.count < 8 {
                Button(L("Add another time")) {
                    let last = med.times.max() ?? TimeOfDay(hour: 8, minute: 0)
                    med.times.append(TimeOfDay(hour: min(23, last.hour + 4), minute: last.minute))
                }
            }
        }
    }
    private var startWord: String {
        switch med.pattern { case .once: return "On"; case .daily, .weekdays, .cycle: return "Start"; default: return "First dose" }
    }
    /// The schedule's date is past the 28th, so some months don't have it.
    private var monthEnd: Bool { (med.pattern == .monthDay ? med.dayOfMonth ?? Calendar.current.component(.day, from: med.start) : Calendar.current.component(.day, from: med.start)) > 28 }

    private var weekRow: some View {
        HStack(spacing: 6) {
            ForEach(week, id: \.self) { d in
                let on = med.weekdays.contains(d)
                Button {
                    if on { if med.weekdays.count > 1 { med.weekdays.remove(d) } } else { med.weekdays.insert(d) }
                } label: {
                    Text(String(Calendar.current.veryShortWeekdaySymbols[d - 1]))
                        .font(HandyFont.caption).frame(maxWidth: .infinity, minHeight: 36)
                        .background(on ? HandyColor.accent : HandyColor.surface, in: Circle())
                        .foregroundStyle(on ? HandyColor.onAccent : HandyColor.textPrimary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Calendar.current.weekdaySymbols[d - 1])
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }

    /// Picking "Every few months" starts at 3 (the owner's every-3-months), weeks at 2, days at 2.
    private func defaults(for p: Med.Pattern) {
        switch p {
        case .everyMonths: if med.every == nil { med.every = 3 }
        case .everyWeeks, .everyDays: if med.every == nil { med.every = 2 }
        case .monthDay: if med.dayOfMonth == nil { med.dayOfMonth = Calendar.current.component(.day, from: med.start) }
        case .cycle: if med.daysOn == nil { med.daysOn = 21; med.daysOff = 7 }
        default: break
        }
    }

    /// The medicine as it will be saved: the dose put together from how many + unit.
    private var finished: Med {
        var m = med
        m.name = m.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !amount.trimmingCharacters(in: .whitespaces).isEmpty { m.dose = MedNames.dose(amount: amount, unit: unit) } else { m.dose = freeDose }
        if m.pattern == .once { m.end = nil }
        else if !hasEnd { m.end = nil } else if m.end == nil { m.end = Calendar.current.date(byAdding: .day, value: 7, to: m.start) }
        if !hasFollowUp { m.followUp = nil } else if m.followUp == nil { m.followUp = Calendar.current.date(byAdding: .month, value: 3, to: Date()) }
        if !m.pattern.longGap { m.earlyDays = nil }
        return m
    }

    /// This medicine's alert now (Taken and Snooze on it), and its heads-up a few seconds later when one is set.
    private func testRun() {
        let m = finished
        Task {
            guard await NotifyPermission.ensure() else { testNote = L("Notifications are off for Tenzy — turn them on to get reminders."); return }
            let at = MedSchedule.next(m, after: Date(), count: 1).first ?? Date()
            let c = UNMutableNotificationContent()
            c.title = AlertWords.test + LF("Time for %@", m.name.isEmpty ? L("your medicine") : m.name); c.body = m.alertBody; c.sound = .default
            c.threadIdentifier = "medicine"; c.categoryIdentifier = MedSchedule.category
            c.userInfo = ["med": m.id.uuidString, "meds": [m.id.uuidString], "dose": at.timeIntervalSince1970, "test": true]
            try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "medtest-\(UUID().uuidString)", content: c, trigger: nil))
            if m.pattern.longGap, let n = m.earlyDays, n > 0 {
                let e = UNMutableNotificationContent()
                e.title = AlertWords.test + MedSchedule.earlyTitle(m, days: n); e.body = LF("Due %@", at.formatted(date: .abbreviated, time: .shortened)); e.sound = .default
                e.threadIdentifier = "medicine"; e.userInfo = ["open": "medreminder", "med": m.id.uuidString, "soon": true, "dose": at.timeIntervalSince1970]
                try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "medtest-e-\(UUID().uuidString)", content: e, trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
            }
            testNote = (m.pattern.longGap && (m.earlyDays ?? 0) > 0) ? L("Sent: the dose alert now, and the heads-up in 5 seconds. Long-press it to see Taken and Snooze.") : L("Sent. Long-press the alert to see Taken and Snooze.")
            HandyHaptics.success()
        }
    }

    /// A pharmacy label, taken or picked: read it into this medicine, keeping its identity, and say what to check.
    private func readLabel(_ img: UIImage) async {
        await MainActor.run { readingLabel = true; labelNote = nil }
        let text = await AIEngine.recognizeText(img)
        await MainActor.run {
            readingLabel = false
            guard let r = RxLabel.read(text) else {
                labelNote = L("Couldn't find the directions on that. Try a closer, flatter shot of the label, or type it in below.")
                return
            }
            var filled = RxLabel.med(r, start: med.start)
            filled.id = med.id
            med = filled
            if let sp = MedNames.splitDose(filled.dose) { amount = sp.amount; if !sp.unit.isEmpty { unit = sp.unit }; freeDose = "" } else { amount = ""; freeDose = filled.dose }
            hasEnd = filled.end != nil
            labelNote = r.asNeeded
                ? L("Filled in from the label. It says “as needed”, so there are no alerts, just a button for when you take one. Check every line against the bottle.")
                : (r.times.isEmpty
                    ? L("Filled in from the label. It doesn't say what times, so set them below. Check every line against the bottle.")
                    : L("Filled in from the label — check every line against the bottle before you save."))
            HandyHaptics.success()
        }
    }

    private func timeBinding(_ i: Int) -> Binding<Date> {
        Binding(get: {
            let t = med.times.indices.contains(i) ? med.times[i] : TimeOfDay(hour: 8, minute: 0)
            return Calendar.current.date(bySettingHour: t.hour, minute: t.minute, second: 0, of: Date()) ?? Date()
        }, set: { d in
            guard med.times.indices.contains(i) else { return }
            let c = Calendar.current.dateComponents([.hour, .minute], from: d)
            med.times[i] = TimeOfDay(hour: c.hour ?? 8, minute: c.minute ?? 0)
        })
    }
}

/// Family & caregiver, in three plain steps: (1) a second nudge if a dose isn't marked Taken; (2) someone who helps —
/// they're one tap from the missed-dose alert, and Tenzy writes them a real update (how the week went, today's doses,
/// the medicines) that you send, with an optional Sunday reminder to do it; (3) setting up someone else's medicines on
/// their phone. Tenzy never texts anyone on its own — iPhone doesn't allow it — so every message is shown first.
private struct CareCard: View {
    @ObservedObject var store: MedStore
    @AppStorage("medcare.followup") private var followUp = 0
    @AppStorage("medcare.name") private var name = ""
    @AppStorage("medcare.phone") private var phone = ""
    @AppStorage("medcare.weekly") private var weekly = false
    @State private var pasteFound: [Med]?
    @State private var note: String?
    @State private var picking = false
    @State private var composing: TextDraft?
    @State private var notifOff = false
    @State private var showQR = false
    @State private var clipboardHasLink = false

    private var hasPhone: Bool { !phone.filter(\.isNumber).isEmpty }
    private var who: String { name.trimmingCharacters(in: .whitespaces).isEmpty ? L("them") : name }
    private var update: String {
        let w = store.week()
        let today = MedSchedule.today(store.meds).map { (name: $0.med.name, at: $0.at, taken: store.isTaken($0.med, at: $0.at)) }
        return MedCare.update(to: name, meds: store.meds, taken: w.taken, due: w.due, missed: store.missedThisWeek(), today: today, lastTaken: { store.taken($0).last })
    }

    var body: some View {
        DisclosureGroup {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                Text(L("Tenzy reminds you on this phone. It never texts anyone by itself — iPhone doesn't allow that — so every message is shown to you first and you tap Send."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)

                step(1, "If a dose isn't marked Taken, nudge again") {
                    Segments(L("Nudge again"), selection: $followUp) {
                        Text(L("Off")).tag(0); Text("15 min").tag(15); Text("30 min").tag(30); Text("1 hour").tag(60)
                    }.accessibilityIdentifier("care-followup")
                    Text(L(followUp == 0 ? "Off — one alert per dose." : "A second alert comes if Taken wasn't tapped. Tapping Taken on either one stops the other."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }

                step(2, "Keep someone who helps in the loop") {
                    Text(L("A son, a daughter, a nurse. When a dose is missed, the follow-up alert gets a \"Text\" button for them, and Tenzy writes them an update whenever you want to send one."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    Button { picking = true } label: { Label(L("Pick from my contacts"), systemImage: "person.crop.circle.badge.plus").frame(maxWidth: .infinity) }
                        .secondaryButton().accessibilityIdentifier("care-pick")
                    TextField(L("Their name"), text: $name).textFieldStyle(.handy)
                    TextField(L("Their mobile number"), text: $phone).textFieldStyle(.handy).keyboardType(.phonePad)
                    if hasPhone {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(L("The text")) \(who) \(L("gets"))").font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                            Text(update).font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary)
                                .padding(10).frame(maxWidth: .infinity, alignment: .leading)
                                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("care-update")
                        }
                        Button { composing = TextDraft(to: [phone], body: update) } label: {
                            Label("\(L("Text")) \(who) \(L("this update"))", systemImage: "message.fill").frame(maxWidth: .infinity)
                        }.primaryButton().accessibilityIdentifier("care-send")
                        Toggle(isOn: $weekly) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(L("Remind me every Sunday to send")) \(who) \(L("an update"))").font(HandyFont.caption.weight(.semibold))
                                Text(L("Sunday at 6 pm. Open the alert and it's written for you.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            }
                        }.tint(HandyColor.accent).accessibilityIdentifier("care-weekly")
                        NotificationsOffCard(isOff: $notifOff)
                    }
                }

                step(3, "Set up medicines on someone else's phone") {
                    Text(L("Add their medicines here, then send the link. On their phone, one tap on it adds them all.")).font(HandyFont.caption)
                        .foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: HandySpacing.s8) {
                        ShareButton(item: MedCare.linkMessage(store.meds) + "\n" + MedCare.shareLink(store.meds).absoluteString) {
                            Label(L("Send the list"), systemImage: "paperplane.fill").lineLimit(1).frame(maxWidth: .infinity)
                        }.secondaryButton().disabled(store.meds.isEmpty).accessibilityIdentifier("care-share")
                        Button { showQR = true } label: { Label(L("Show QR"), systemImage: "qrcode").lineLimit(1).frame(maxWidth: .infinity) }
                            .secondaryButton().disabled(store.meds.isEmpty).accessibilityIdentifier("care-qr")
                    }
                    // Got one? A link that was copied shows up here by itself; iPhone's own Paste button reads it without a prompt.
                    if clipboardHasLink {
                        PasteButton(payloadType: String.self) { got in
                            Task { @MainActor in
                                if let found = got.lazy.compactMap(MedCare.imported).first { store.offered = found }
                                else { note = "That isn't a Tenzy medicine list. Ask them to send it again." }
                            }
                        }.accessibilityIdentifier("meds-import")
                        Text(L("Copied a medicine list? Paste it here.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    Button { testRun() } label: { Label(L("Test run"), systemImage: "checkmark.seal").frame(maxWidth: .infinity) }
                        .secondaryButton().disabled(store.meds.isEmpty).accessibilityIdentifier("care-test")
                    Text(L("Sends you a dose alert now and its follow-up a few seconds later, exactly as they'll come.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
                if let note { Label(L(note), systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.accent).fixedSize(horizontal: false, vertical: true) }
            }
            .padding(.top, HandySpacing.s8)
            .frame(maxWidth: .infinity, alignment: .leading)
        } label: { Label(L("Family & caregiver"), systemImage: "figure.2.and.child.holdinghands").font(HandyFont.bodyStrong) }
        .tint(HandyColor.accent)
        .cardStyle(padding: HandySpacing.s12)
        .onChange(of: followUp) { _, _ in store.reschedule() }
        .onChange(of: name) { _, _ in ToolNotifications.shared.install(); if weekly { Task { await MedCare.setWeekly(true, name: name) } } }
        .onChange(of: weekly) { _, on in
            Task {
                if on, !(await NotifyPermission.ensure()) { notifOff = true }
                await MedCare.setWeekly(on, name: name)
                note = on ? "On — every Sunday at 6 pm." : nil
            }
        }
        .sheet(isPresented: $showQR) { MedQRSheet(url: MedCare.shareLink(store.meds), count: store.meds.count) }
        .task { await checkClipboard() }
        .onReceive(NotificationCenter.default.publisher(for: UIPasteboard.changedNotification)) { _ in Task { await checkClipboard() } }
        .sheet(isPresented: $picking) {
            PersonPicker { n, p in picking = false; if let n { name = n }; if let p { phone = p } }.ignoresSafeArea()
        }
        .sheet(item: $composing) { d in
            if TextComposer.canSend {
                TextComposer(draft: d) { composing = nil }.ignoresSafeArea()
            } else {
                // No Messages on this device (an iPad without a phone): share the same words instead.
                NavigationStack {
                    VStack(alignment: .leading, spacing: HandySpacing.s12) {
                        Text(d.body).font(HandyFont.caption).padding(10).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12))
                        ShareButton(item: d.body) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.primaryButton()
                        Spacer()
                    }.padding(HandySpacing.gutter)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { composing = nil } } }
                }
            }
        }
    }

    /// Looks (without reading it, so no paste prompt) whether the clipboard holds a link.
    private func checkClipboard() async {
        let found = (try? await UIPasteboard.general.detectedPatterns(for: [\UIPasteboard.DetectionPattern.probableWebURL])) ?? []
        clipboardHasLink = !found.isEmpty
    }

    private func step<Content: View>(_ n: Int, _ title: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("\(n)").font(.nunito(size: 12, weight: .bold)).foregroundStyle(HandyColor.onAccent)
                    .frame(width: 22, height: 22).background(HandyColor.accent, in: Circle())
                Text(L(title)).font(HandyFont.bodyStrong).fixedSize(horizontal: false, vertical: true)
            }
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func testRun() {
        guard let m = store.meds.first else { return }
        Task {
            guard await NotifyPermission.ensure() else { note = "Notifications are off for Tenzy — turn them on to get reminders."; notifOff = true; return }
            let now = Date()
            let fu = MedCare.followUpMessage(m, dose: now, caregiver: name)
            let msgs: [(String, String)] = [(AlertWords.test + LF("Time for %@", m.name), [m.dose, m.note].filter { !$0.isEmpty }.joined(separator: " · ")), (fu.title, fu.body)]
            for (i, msg) in msgs.enumerated() {
                let c = UNMutableNotificationContent()
                c.title = i == 0 ? msg.0 : AlertWords.test + msg.0; c.body = msg.1; c.sound = .default
                c.categoryIdentifier = MedSchedule.category
                c.userInfo = ["med": m.id.uuidString, "dose": now.timeIntervalSince1970]
                let trigger = i == 0 ? nil : UNTimeIntervalNotificationTrigger(timeInterval: 6, repeats: false)
                try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "medtest-\(i)-\(UUID().uuidString)", content: c, trigger: trigger))
            }
            note = "Sent — the dose alert now and its follow-up in a few seconds. Long-press one to see its buttons."
        }
    }
}

/// A text ready to send: who to, and the words.
struct TextDraft: Identifiable { let id = UUID(); let to: [String]; let body: String }

/// Messages' own compose screen, filled in — so the words are always there and the person taps Send.
struct TextComposer: UIViewControllerRepresentable {
    static var canSend: Bool { MFMessageComposeViewController.canSendText() }
    let draft: TextDraft
    let done: () -> Void
    func makeCoordinator() -> Coordinator { Coordinator(done: done) }
    func makeUIViewController(context: Context) -> MFMessageComposeViewController {
        let vc = MFMessageComposeViewController()
        vc.messageComposeDelegate = context.coordinator
        vc.recipients = draft.to.map { $0.filter { $0.isNumber || $0 == "+" } }.filter { !$0.isEmpty }
        vc.body = draft.body
        return vc
    }
    func updateUIViewController(_ vc: MFMessageComposeViewController, context: Context) {}
    final class Coordinator: NSObject, MFMessageComposeViewControllerDelegate {
        let done: () -> Void
        init(done: @escaping () -> Void) { self.done = done }
        func messageComposeViewController(_ controller: MFMessageComposeViewController, didFinishWith result: MessageComposeResult) { done() }
    }
}

/// Apple's contact picker for one person's name and mobile number. Needs no permission.
struct PersonPicker: UIViewControllerRepresentable {
    let done: (String?, String?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(done: done) }
    func makeUIViewController(context: Context) -> Host {
        let h = Host()
        h.picker.delegate = context.coordinator
        h.picker.displayedPropertyKeys = [CNContactPhoneNumbersKey]
        h.picker.predicateForEnablingContact = NSPredicate(format: "phoneNumbers.@count > 0")
        return h
    }
    func updateUIViewController(_ vc: Host, context: Context) {}
    final class Host: UIViewController {
        let picker = CNContactPickerViewController()
        private var shown = false
        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            if !shown { shown = true; present(picker, animated: false) }
        }
    }
    final class Coordinator: NSObject, CNContactPickerDelegate {
        let done: (String?, String?) -> Void
        init(done: @escaping (String?, String?) -> Void) { self.done = done }
        func contactPicker(_ picker: CNContactPickerViewController, didSelect contact: CNContact) {
            let name = CNContactFormatter.string(from: contact, style: .fullName)
            let mobile = contact.phoneNumbers.first { ContactBook.kind(CNLabeledValue<NSString>.localizedString(forLabel: $0.label ?? "")) == "mobile" } ?? contact.phoneNumbers.first
            done(name, mobile?.value.stringValue)
        }
        /// Tapping one number picks that number.
        func contactPicker(_ picker: CNContactPickerViewController, didSelect prop: CNContactProperty) {
            done(CNContactFormatter.string(from: prop.contact, style: .fullName), (prop.value as? CNPhoneNumber)?.stringValue)
        }
        func contactPickerDidCancel(_ picker: CNContactPickerViewController) { done(nil, nil) }
    }
}

/// The medicine name with suggestions as it's typed (on-phone list, brand and generic, typos allowed). Free text stays
/// allowed: a name that isn't in the list is saved exactly as typed.
struct MedNameField: View {
    @Binding var name: String
    let picked: (MedName) -> Void
    @FocusState private var typing: Bool
    @State private var hits: [MedName] = []
    @State private var chosen = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TextField(L("Name (e.g. Skyrizi, metformin)"), text: $name)
                .textInputAutocapitalization(.words).autocorrectionDisabled()
                .focused($typing).submitLabel(.done)
                .accessibilityIdentifier("med-name")
            if typing && !hits.isEmpty {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(hits, id: \.self) { e in
                        Button {
                            chosen = e.n; name = e.n; hits = []; typing = false; picked(e); HandyHaptics.light()
                        } label: {
                            HStack(spacing: HandySpacing.s8) {
                                Image(systemName: e.isBrand ? "pills.fill" : "pills").foregroundStyle(HandyColor.accent).frame(width: 22)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(e.n).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                                    if !e.detail.isEmpty { Text(e.detail).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1) }
                                }
                                Spacer(minLength: 0)
                            }
                            .frame(minHeight: 44).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("med-suggest-\(e.n)")
                    }
                    Text(L("Not in the list? Just type it — it's saved as you write it.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).padding(.top, 4)
                }
                .padding(.top, HandySpacing.s8)
                .accessibilityIdentifier("med-suggestions")
            }
        }
        .onChange(of: name) { _, t in
            // A name just picked doesn't open the list again; typing more does.
            if t == chosen { hits = []; return }
            let q = t
            Task.detached(priority: .userInitiated) {
                let found = MedNames.search(q)
                await MainActor.run { if name == q { hits = found.count == 1 && MedNames.fold(found[0].n) == MedNames.fold(q) ? [] : found } }
            }
        }
    }
}

/// Calendar's own "new event" screen, filled in with the medicine and how often it repeats. It only adds what the person
/// saves there, so Tenzy needs no calendar permission.
struct MedCalendarSheet: UIViewControllerRepresentable {
    let med: Med
    @Environment(\.dismiss) private var dismiss
    func makeCoordinator() -> Coordinator { Coordinator(dismiss: { dismiss() }) }
    func makeUIViewController(context: Context) -> EKEventEditViewController {
        let store = EKEventStore()
        let vc = EKEventEditViewController()
        vc.eventStore = store
        let e = EKEvent(eventStore: store)
        e.title = [med.name, med.dose].filter { !$0.isEmpty }.joined(separator: " · ")
        let first = MedSchedule.next(med, after: Date().addingTimeInterval(-60), count: 1).first ?? med.start
        e.startDate = first; e.endDate = first.addingTimeInterval(15 * 60)
        e.notes = [MedSchedule.summary(med), med.note, L("Set in Tenzy Medicine Reminders.")].filter { !$0.isEmpty }.joined(separator: "\n")
        if let r = MedCalendar.rule(med, first: first) { e.recurrenceRules = [r] }
        if med.pattern.longGap, let n = med.earlyDays, n > 0 { e.addAlarm(EKAlarm(relativeOffset: -Double(n) * 86_400)) }
        e.addAlarm(EKAlarm(relativeOffset: 0))
        e.calendar = store.defaultCalendarForNewEvents
        vc.event = e
        vc.editViewDelegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ vc: EKEventEditViewController, context: Context) {}
    final class Coordinator: NSObject, EKEventEditViewDelegate {
        let dismiss: () -> Void
        init(dismiss: @escaping () -> Void) { self.dismiss = dismiss }
        func eventEditViewController(_ c: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) { dismiss() }
    }
}

/// How a schedule repeats in Calendar. Pure, so it's unit-tested.
enum MedCalendar {
    static func rule(_ m: Med, first: Date, cal: Calendar = .current) -> EKRecurrenceRule? {
        let end = m.end.map { EKRecurrenceEnd(end: $0) }
        let day = cal.component(.day, from: first), lastDay = cal.range(of: .day, in: .month, for: first)?.count ?? 31
        switch m.pattern {
        case .everyDays: return EKRecurrenceRule(recurrenceWith: .daily, interval: max(1, m.every ?? 2), end: end)
        case .everyWeeks: return EKRecurrenceRule(recurrenceWith: .weekly, interval: max(1, m.every ?? 1), end: end)
        case .everyMonths, .monthDay:
            let n = m.pattern == .monthDay ? 1 : max(1, m.every ?? 1)
            let want = m.pattern == .monthDay ? (m.dayOfMonth ?? day) : cal.component(.day, from: m.start)
            // The 31st (or a start on a month's last day) is "the last day" in Calendar too, so short months aren't skipped.
            let days: [NSNumber] = want >= 31 || (want > 28 && want == lastDay && m.pattern == .everyMonths) ? [-1] : [NSNumber(value: want)]
            return EKRecurrenceRule(recurrenceWith: .monthly, interval: n, daysOfTheWeek: nil, daysOfTheMonth: days, monthsOfTheYear: nil,
                                    weeksOfTheYear: nil, daysOfTheYear: nil, setPositions: nil, end: end)
        case .daily: return EKRecurrenceRule(recurrenceWith: .daily, interval: 1, end: end)
        default: return nil
        }
    }
}

/// The medicine a tapped alert was about, at the top of the page: Taken, Snooze 10 min, or close.
struct MedDueCard: View {
    @ObservedObject var store: MedStore
    let focus: MedStore.Focus
    var body: some View {
        if let due = store.focusDose(focus) {
            let m = due.med, at = due.at, taken = store.isTaken(m, at: at)
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(focus.soon ? L("Coming up") : L("This dose")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        Text(m.name).font(HandyFont.cardTitle).lineLimit(1)
                        Text([at.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated).month(.abbreviated).day()) + " · " + at.saidTime, m.alertBody].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                    Button { store.focus = nil } label: { Image(systemName: "xmark").frame(width: 36, height: 36).contentShape(Rectangle()) }
                        .buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Close"))
                }
                if taken {
                    Label(L("Taken"), systemImage: "checkmark.circle.fill").foregroundStyle(HandyColor.success).font(HandyFont.bodyStrong)
                } else {
                    HStack(spacing: HandySpacing.s8) {
                        Button { store.setTaken(m, at: at, true); store.focus = nil; HandyHaptics.success() } label: { Label(L("Taken"), systemImage: "checkmark").frame(maxWidth: .infinity) }
                            .primaryButton().accessibilityIdentifier("due-taken")
                        Button { store.snooze(m, at: at) } label: { Text(L("Snooze 10 min")).lineLimit(1).frame(maxWidth: .infinity) }
                            .secondaryButton().accessibilityIdentifier("due-snooze")
                    }
                }
            }
            .cardStyle(padding: HandySpacing.s12)
            .accessibilityIdentifier("med-due")
        }
    }
}

private extension String {
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}

/// "Add these medicines?" — a list that came in a link or from the clipboard. One tap adds them all, reminders on.
struct MedOfferCard: View {
    @ObservedObject var store: MedStore
    let list: [Med]
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(list.count == 1 ? L("Add this medicine?") : LF("Add these %d medicines?", list.count)).font(HandyFont.cardTitle)
            ForEach(list) { m in
                VStack(alignment: .leading, spacing: 1) {
                    Text(m.name).font(HandyFont.bodyStrong).lineLimit(1)
                    Text(MedSchedule.summary(m)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                }
            }
            HStack(spacing: HandySpacing.s8) {
                Button { store.add(list); store.offered = nil; HandyHaptics.success() } label: { Label(L("Add all"), systemImage: "plus").lineLimit(1).frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("offer-add")
                Button { store.offered = nil } label: { Text(L("Not now")).lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityIdentifier("med-offer")
    }
}

/// The list as a QR code, for setting up a phone in the same room: their camera opens the link.
struct MedQRSheet: View {
    let url: URL
    let count: Int
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s16) {
                if let img = QRStyle.render(url.absoluteString, look: QRStyle.Look(), side: 900) {
                    Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 300)
                        .padding(12).background(Color.white, in: RoundedRectangle(cornerRadius: 16)).accessibilityIdentifier("care-qr-image")
                }
                Text(LF("Point their camera at this. Tapping the link adds %d medicines to Tenzy.", count)).font(HandyFont.body).multilineTextAlignment(.center)
                Text(L("No Tenzy on their phone? The page shows how to get it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                Spacer()
            }
            .padding(HandySpacing.gutter)
            .navigationTitle(L("Show QR")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
    }
}
