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

    var body: some View {
        ToolPage(title: "Can I Park Here?", subtitle: "Snap the parking sign. Get yes, no, or until when.", working: busy) {
            HowTo("parksign", [
                "Photograph the sign, or the whole stack of signs on the pole.",
                "See yes, no, or yes until a time, for right now.",
                "Got a time limit? Start a parking timer in one tap.",
            ])
            // Ways in (kind A): the camera is the main way (lime); Photos and a file sit side by side under it.
            Button { showCamera = true } label: { Label(L("Photograph the sign"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity) }
                .mainButton(answer == nil).accessibilityIdentifier("parksign-camera")
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                PictureIn(title: "Pick a photo of the sign", id: "parksign", camera: .scene, maxCount: 1, pickToo: false, cameraToo: false) { imgs in
                    if let img = imgs.first { run(img) }
                }
            }
            if answer == nil && image == nil && text.isEmpty && !busy { example }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Reading the sign…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let a = answer { verdict(a) }
            if let image {
                Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 180).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            }
            if answer != nil || !text.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Text(L("What the sign says (fix it if a word was misread)")).font(HandyFont.caption.weight(.semibold))
                    TextEditor(text: $text).focused($editing).frame(minHeight: 80)
                        .padding(6).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                        .onChange(of: text) { _, t in answer = ParkSign.answer(t); timerSet = false }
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
        .handoffPhotos("parksign") { imgs in if let img = imgs.first { run(img) } }
    }

    /// Before the first sign: what the answer looks like (made up, marked as an example).
    private var example: some View {
        ExampleCard(id: "parksign-example") {
            HStack(spacing: 12) {
                Image(systemName: "clock.badge.exclamationmark.fill").font(.system(size: 34, weight: .semibold)).foregroundStyle(Color(hex: 0xF59E0B))
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("Yes, until") + " 6:00 PM").font(HandyFont.title).foregroundStyle(Color(hex: 0xF59E0B)).lineLimit(1).minimumScaleFactor(0.7)
                    Text(L("Time limit:") + " " + minutes(120)).font(HandyFont.body).lineLimit(1).minimumScaleFactor(0.8)
                }
            }
            ExampleRow(icon: "parkingsign", label: "2 hour parking, 8 AM to 6 PM")
            ExampleRow(icon: "nosign", tint: HandyColor.danger, label: "Street cleaning: Tue 9 to 11 AM")
        }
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
                    .font(.system(size: 40, weight: .semibold)).foregroundStyle(color(a.verdict))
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
            if case .yesUntil(let until) = a.verdict {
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
        case .no: return L("No, not now")
        case .permitOnly: return L("Only with a permit")
        case .loadingOnly: return L("Only for loading")
        case .unknown: return L("I couldn't read a parking rule")
        }
    }

    private func detail(_ a: ParkSign.Answer) -> String? {
        switch a.verdict {
        case .unknown: return L("Get closer so the sign fills the photo, and keep it straight.")
        case .yes: return L("None of these rules apply right now.")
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
            text = t
            answer = ParkSign.answer(t)
            busy = false
        }
    }
}
