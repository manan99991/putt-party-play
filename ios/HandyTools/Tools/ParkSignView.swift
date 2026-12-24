import SwiftUI
import PhotosUI

/// Can I park here? Photograph the sign (or the whole stack of signs) and get yes, no, or yes until a time, with every
/// rule written out to check, and a parking timer when there's a time limit.
struct ParkSignView: View {
    @State private var image: UIImage?
    @State private var pickerItem: PhotosPickerItem?
    @State private var showCamera = false
    @State private var busy = false
    @State private var text = ""
    @State private var answer: ParkSign.Answer?
    @State private var timerSet = false
    @FocusState private var editing: Bool
    /// nil: right now.
    @State private var arrive: Date?
    @State private var hours: Double?

    var body: some View {
        ToolPage(title: "Can I Park Here?", subtitle: "Snap the parking sign. Get yes, no, or until when.", working: busy, holds: answer != nil) {
            HowTo("parksign", [
                "Photograph the sign, or the whole stack of signs on the pole.",
                "See yes, no, or yes until a time, for right now.",
                "Got a time limit? Start a parking timer in one tap.",
            ])
            HStack(spacing: HandySpacing.s8) {
                Button { showCamera = true } label: { Label(L("Photograph the sign"), systemImage: "camera.fill").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("parksign-camera")
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the sign…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let a = answer { verdict(a); if !a.rules.isEmpty { whenCard } }
            if let image {
                Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 180).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            }
            if answer != nil || !text.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L("What the sign says (fix it if a word was misread)")).font(HandyFont.caption.weight(.semibold))
                    TextEditor(text: $text).scrollContentBackground(.hidden).focused($editing).frame(minHeight: 80, maxHeight: 260)
                        .padding(6).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                        .onChange(of: text) { _, t in answer = ParkSign.answer(t, now: arrive ?? Date()); timerSet = false }
                }
            } else {
                Button(L("Type what the sign says instead")) { text = " "; editing = true }.textButton().frame(maxWidth: .infinity)
            }
            Text(L("Always check the sign yourself. Hydrants, driveways, bus stops and local rules still apply."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { run(img) } }.ignoresSafeArea() }
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            busy = true
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                pickerItem = nil
                if let img { run(img) } else { busy = false }
            }
        }
        .handoffEach("parksign") { run($0) }
    }

    /// Another day or time, and for how long.
    private var whenCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Toggle(L("Another day or time"), isOn: Binding(get: { arrive != nil }, set: { arrive = $0 ? Date().addingTimeInterval(3600) : nil })).font(HandyFont.body).tint(HandyColor.accent).accessibilityIdentifier("parksign-when")
            if arrive != nil { DatePicker(L("Arrive"), selection: Binding(get: { arrive ?? Date() }, set: { arrive = $0 })) }
            Text(L("How long will you stay?")).font(HandyFont.bodyStrong)
            HandyFlow(spacing: HandySpacing.s8) { ForEach([1.0, 2, 4, 8, 12, 24], id: \.self) { h in Button { hours = hours == h ? nil : h } label: { Text(minutes(Int(h) * 60)).font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8).background(Capsule().fill(hours == h ? HandyColor.accent : HandyColor.accent.opacity(0.12))).foregroundStyle(hours == h ? HandyColor.onAccent : HandyColor.textPrimary) }.buttonStyle(.plain) } }
            if let h = hours {
                switch ParkSign.stay(text, from: arrive ?? Date(), hours: h) {
                case .fine: Label(L("Fine for that long."), systemImage: "checkmark.circle.fill").foregroundStyle(HandyColor.success).font(HandyFont.bodyStrong)
                case .moveBy(let d): Label(LF("Move the car by %@.", d.formatted(date: Calendar.current.isDateInToday(d) ? .omitted : .abbreviated, time: .shortened)), systemImage: "clock.badge.exclamationmark.fill").foregroundStyle(HandyColor.amber).font(HandyFont.bodyStrong)
                case .notAtAll: Label(L("Not at that time."), systemImage: "xmark.octagon.fill").foregroundStyle(HandyColor.danger).font(HandyFont.bodyStrong)
                }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .onChange(of: arrive) { _, d in answer = ParkSign.answer(text, now: d ?? Date()); timerSet = false }
    }

    private func color(_ v: ParkSign.Answer.Verdict) -> Color {
        switch v {
        case .yes: return HandyColor.success
        case .yesUntil: return Color(hex: 0xF59E0B)
        case .no: return HandyColor.danger
        case .permitOnly, .loadingOnly: return Color(hex: 0xF97316)
        case .unknown: return HandyColor.textSecondary
        }
    }

    private func verdict(_ a: ParkSign.Answer) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: 12) {
                Image(systemName: a.verdict == .no ? "xmark.octagon.fill" : a.verdict == .yes ? "checkmark.circle.fill" : a.verdict == .unknown ? "questionmark.circle.fill" : "clock.badge.exclamationmark.fill")
                    .font(.nunito(size: 40, weight: .semibold)).foregroundStyle(color(a.verdict))
                VStack(alignment: .leading, spacing: 2) {
                    Text(headline(a)).font(HandyFont.title).foregroundStyle(color(a.verdict))
                    if let d = detail(a) { Text(d).font(HandyFont.body).fixedSize(horizontal: false, vertical: true) }
                }
            }
            if !a.rules.isEmpty {
                Text(L("The rules on this sign")).font(HandyFont.bodyStrong)
                ForEach(Array(a.rules.enumerated()), id: \.offset) { _, r in
                    Label(plain(r), systemImage: r.kind.banned ? "nosign" : "parkingsign").font(HandyFont.caption)
                }
            }
            if a.paid { Label(L("Pay to park at that time."), systemImage: "dollarsign.circle.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.amber) }
            if case .yesUntil(let until) = a.verdict, until > Date() {
                Button {
                    Task { await ParkingMeter.schedule(ends: until, lead: 10, walk: nil); timerSet = true }
                } label: {
                    Label(L(timerSet ? "Timer set — you'll get a nudge 10 minutes before" : "Start a parking timer"), systemImage: timerSet ? "checkmark" : "timer").frame(maxWidth: .infinity)
                }.primaryButton().disabled(timerSet)
            }
        }
        .cardStyle()
        .accessibilityIdentifier("parksign-answer")
    }

    // Said in the person's language: fixed words through L(), times and days as the phone writes them.
    private func time(_ d: Date) -> String { d.formatted(date: Calendar.current.isDateInToday(d) ? .omitted : .abbreviated, time: .shortened) }

    private func headline(_ a: ParkSign.Answer) -> String {
        switch a.verdict {
        case .yes: return L("Yes, you can park")
        case .yesUntil(let d): return L("Yes, until") + " " + time(d)
        case .no: return L(arrive == nil ? "No, not now" : "No, not then")
        case .permitOnly: return L("Only with a permit")
        case .loadingOnly: return L("Only for loading")
        case .unknown: return L("I couldn't read a parking rule")
        }
    }

    private func detail(_ a: ParkSign.Answer) -> String? {
        switch a.verdict {
        case .unknown: return L("Get closer so the sign fills the photo, and keep it straight.")
        case .yes: return a.paid ? nil : L(arrive == nil ? "None of these rules apply right now." : "None of these rules apply then.")
        case .yesUntil: return a.limitMinutes.map { L("Time limit:") + " " + minutes($0) } ?? L("Until a restriction starts.")
        default: return nil
        }
    }

    private func minutes(_ m: Int) -> String {
        Duration.seconds(m * 60).formatted(.units(allowed: [.hours, .minutes], width: .wide))
    }

    private func plain(_ r: ParkSign.Rule) -> String {
        let kind: String
        switch r.kind {
        case .noStopping: kind = L("No stopping")
        case .noStanding: kind = L("No standing")
        case .noParking: kind = L("No parking")
        case .towAway: kind = L("Tow-away zone")
        case .cleaning: kind = L("Street cleaning: no parking")
        case .loading: kind = L("Loading only")
        case .reserved(let w): kind = L(w)
        case .paid: kind = L("Pay to park")
        case .permit(let z): kind = L("Permit holders only") + (z.map { " (\($0))" } ?? "")
        case .limit(let m): kind = L("Parking limit:") + " " + minutes(m)
        }
        let cal = Calendar.current
        var out = kind
        if let a = r.start, let b = r.end {
            let base = cal.startOfDay(for: Date())
            let f = { (m: Int) in cal.date(byAdding: .minute, value: m, to: base)!.formatted(date: .omitted, time: .shortened) }
            out += ", " + f(a) + "–" + f(b)
        } else { out += ", " + L("all day") }
        if r.days != Set(1...7) {
            let names = cal.shortWeekdaySymbols
            out += ", " + r.days.sorted { ($0 + 5) % 7 < ($1 + 5) % 7 }.map { names[$0 - 1] }.joined(separator: " ")
        }
        return out
    }

    private func run(_ img: UIImage) {
        image = img; busy = true; answer = nil
        Task {
            let t = await AIEngine.recognizeText(img)
            guard image === img else { return }
            text = t
            answer = ParkSign.answer(t, now: arrive ?? Date())
            busy = false
        }
    }
}
