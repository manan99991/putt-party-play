import SwiftUI
import PhotosUI

/// Car Accident Kit: what to do first, the other driver's details from their licence and insurance card, photos,
/// where and when, and one report PDF for the insurer.
struct AccidentKitView: View {
    private enum Shot: String, Identifiable { case licence, insurance, plate, scene; var id: String { rawValue } }
    @State private var report = AccidentKit.Report()
    @State private var shot: Shot?
    @State private var busy = false
    @State private var note: String?
    @State private var made: AccidentKit.Made?
    @State private var problem: AccidentKit.Problem?
    @State private var making = false
    /// The photos' file names in the kept draft, one for each photo.
    @State private var names: [String] = []
    @State private var loaded = false
    @State private var askNew = false
    @State private var canBringBack = false
    private let draft = AccidentDraft.standard
    @StateObject private var whereAmI = WhereAmI()
    @State private var scenePicks: [PhotosPickerItem] = []
    @State private var checks: Set<Int> = []
    @State private var drawing = false
    /// Counts drawings, so a new one is kept like any other change.
    @State private var drawings = 0
    @State private var showMine = false

    private let safety = [
        "Are you or anyone hurt? Call emergency services first.",
        "Turn on your hazard lights. If you can, move the cars out of traffic.",
        "Stay calm and stick to the facts; don't argue about whose fault it was.",
    ]
    private var emergencyNumber: String { Locale.current.region?.identifier == "US" || Locale.current.region?.identifier == "CA" ? "911" : "112" }

    var body: some View {
        ToolPage(title: "Car Accident Kit", subtitle: "What to do, the other driver's details, photos and a report", working: busy) {
            HowTo("accident", [
                "Make sure everyone is safe first.",
                "Scan the other driver's licence and insurance card, and photograph the scene.",
                "Send the report to your insurer in one tap.",
            ])
            safetyCard
            otherCard
            ForEach(report.others.indices, id: \.self) { i in moreCard(i) }
            Button { report.others.append(.init()) } label: { Label(L("Another car"), systemImage: "plus").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("accident-add-car")
            mineCard
            photosCard
            sketchCard
            detailsCard
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            Button { makeReport() } label: { Label(L("Make the report"), systemImage: "doc.richtext.fill").frame(maxWidth: .infinity) }
                .primaryButton().disabled(report.isEmpty || making).accessibilityIdentifier("accident-report")
            if making { ToolProgressBar(label: L("Making the report…")) }
            if let problem { problemCard(problem) }
            if let made { result(made) }
            if !report.isEmpty { Button(L("Start a new report")) { askNew = true }.textButton().accessibilityIdentifier("accident-new") }
            else if canBringBack { Button(L("Bring back the last report")) { draft.bringBack(); Task { await open() } }.textButton().accessibilityIdentifier("accident-back") }
        }
        .confirmationDialog(L("Start a new report?"), isPresented: $askNew, titleVisibility: .visible) {
            Button(L("Start a new report")) { draft.startOver(); report = AccidentKit.Report(); if let m = AccidentKit.myDetails() { report.mine = m }; names = []; made = nil; problem = nil; note = nil; canBringBack = draft.canBringBack }
            Button(L("Cancel"), role: .cancel) {}
        } message: { Text(L("This one is kept, and you can bring it back until you start another.")) }
        .sheet(isPresented: $drawing) { AccidentSketchPage(cars: [L("Me")] + (0...report.others.count).map { $0 == 0 ? L("Other") : L("Other") + " \($0 + 1)" }) { report.sketch = $0; drawings += 1 } }
        .sheet(item: $shot) { k in
            CameraShot { img in shot = nil; if let img { handle(img, k) } }.ignoresSafeArea()
        }
        .onChange(of: scenePicks) { _, items in
            Task {
                for it in items { if let d = await it.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { add(img) } }
                scenePicks = []
            }
        }
        .task {
            await open()
            if report.place.isEmpty { whereAmI.find { t in if let t, report.place.isEmpty { report.place = t } } }
        }
        // Kept a moment after each change, and the report shown is only ever the one for what's on the page.
        .task(id: stamp) {
            guard loaded else { return }
            made = nil; problem = nil
            try? await Task.sleep(nanoseconds: 700_000_000)
            guard !Task.isCancelled, !report.isEmpty else { return }
            let r = report, n = names, d = draft
            await Task.detached(priority: .utility) { d.save(r, names: n) }.value
        }
    }

    private var safetyCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("First, safety")).font(HandyFont.bodyStrong)
            ForEach(safety.indices, id: \.self) { i in
                Button { if checks.contains(i) { checks.remove(i) } else { checks.insert(i) } } label: {
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: checks.contains(i) ? "checkmark.circle.fill" : "circle").foregroundStyle(checks.contains(i) ? HandyColor.success : HandyColor.textSecondary)
                        Text(L(safety[i])).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                    }
                }.buttonStyle(.plain)
            }
            Link(destination: URL(string: "tel://\(emergencyNumber)")!) {
                Label(L("Call") + " " + emergencyNumber, systemImage: "phone.fill").frame(maxWidth: .infinity)
            }.primaryButton()
            Toggle(L("Someone is hurt"), isOn: $report.injuries).font(HandyFont.body)
        }.cardStyle()
    }

    private var otherCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("The other driver")).font(HandyFont.bodyStrong)
            HandyFlow {
                Button { shot = .licence } label: { Label(L("Scan licence (back)"), systemImage: "barcode.viewfinder") }.compactButton()
                Button { shot = .insurance } label: { Label(L("Insurance card"), systemImage: "creditcard") }.compactButton()
                Button { shot = .plate } label: { Label(L("Number plate"), systemImage: "car.rear") }.compactButton()
            }
            field("Name", $report.other.name)
            field("Phone", $report.other.phone, .phonePad)
            field("Licence number", $report.other.licence)
            field("Insurer", $report.other.insurer)
            field("Policy number", $report.other.policy)
            field("Plate", $report.other.plate)
            field("Car (make, model, colour)", $report.other.car)
            DamagePicker(title: "Where is it damaged?", spots: $report.other.damage)
        }.cardStyle()
    }

    private func moreCard(_ i: Int) -> some View {
        let d = Binding(get: { report.others.indices.contains(i) ? report.others[i] : .init() }, set: { if report.others.indices.contains(i) { report.others[i] = $0 } })
        return VStack(alignment: .leading, spacing: 10) {
            HStack { Text(L("Another driver") + (report.others.count > 1 ? " \(i + 2)" : "")).font(HandyFont.bodyStrong); Spacer(); Button { report.others.remove(at: i) } label: { Image(systemName: "trash").frame(width: 40, height: 40).contentShape(Rectangle()) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Take this car out")) }
            field("Name", d.name); field("Phone", d.phone, .phonePad); field("Licence number", d.licence); field("Insurer", d.insurer); field("Policy number", d.policy); field("Plate", d.plate); field("Car (make, model, colour)", d.car)
            DamagePicker(title: "Where is it damaged?", spots: d.damage)
        }.cardStyle()
    }

    /// Your own side: typed once, there next time.
    private var mineCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Your car")).font(HandyFont.bodyStrong)
            DamagePicker(title: "Where is it damaged?", spots: $report.mine.damage)
            DisclosureGroup(L("Your details"), isExpanded: $showMine) {
                VStack(spacing: 10) {
                    field("Name", $report.mine.name); field("Phone", $report.mine.phone, .phonePad); field("Licence number", $report.mine.licence); field("Insurer", $report.mine.insurer); field("Policy number", $report.mine.policy); field("Plate", $report.mine.plate); field("Car (make, model, colour)", $report.mine.car)
                    Text(L("Kept on your phone for the next report.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }.padding(.top, 8)
            }.font(HandyFont.body).tint(HandyColor.accent)
        }.cardStyle()
        .onChange(of: report.mine) { _, m in if loaded { AccidentKit.myDetails(m) } }
    }

    private var sketchCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Sketch")).font(HandyFont.bodyStrong)
            if let s = report.sketch { Image(uiImage: s).resizable().scaledToFit().frame(maxHeight: 220).frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: 8)).overlay(RoundedRectangle(cornerRadius: 8).stroke(HandyColor.border)) }
            HStack(spacing: 8) {
                Button { drawing = true } label: { Label(L(report.sketch == nil ? "Draw what happened" : "Draw it again"), systemImage: "scribble.variable").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("accident-sketch")
                if report.sketch != nil { Button { report.sketch = nil; drawings += 1 } label: { Image(systemName: "trash").accessibilityLabel(L("Take the sketch out")) }.compactButton() }
            }
        }.cardStyle()
    }

    private var photosCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Photos of the scene")).font(HandyFont.bodyStrong)
            Text(L("Both cars from all sides, the damage up close, the road, signs and anything that shows what happened."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 8) {
                Button { shot = .scene } label: { Label(L("Take a photo"), systemImage: "camera.fill").frame(maxWidth: .infinity) }.secondaryButton()
                TenzyPhotosPicker(selection: $scenePicks, maxSelectionCount: 100, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if !report.photos.isEmpty {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 6)], spacing: 6) {
                    ForEach(Array(zip(names, report.photos)), id: \.0) { name, photo in
                        Image(uiImage: photo).resizable().scaledToFill().frame(height: 72).clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8)).contentShape(RoundedRectangle(cornerRadius: 8))
                            .opensFullSize(photo)
                            .overlay(alignment: .topTrailing) {
                                Button { if let i = names.firstIndex(of: name) { names.remove(at: i); report.photos.remove(at: i) } } label: {
                                    Image(systemName: "xmark.circle.fill").symbolRenderingMode(.palette).foregroundStyle(.white, .black.opacity(0.6)).frame(width: 32, height: 32)
                                }.buttonStyle(.plain).accessibilityLabel(L("Take this photo out"))
                            }
                    }
                }
            }
        }.cardStyle()
    }

    private var detailsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Where and when")).font(HandyFont.bodyStrong)
            Text(report.when.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.body)
            HStack {
                field("Place", $report.place)
                if whereAmI.looking { BusySpinner() } else {
                    Button { whereAmI.find { t in if let t { report.place = t } } } label: { Image(systemName: "location.fill") }.accessibilityLabel(L("Use my location"))
                }
            }
            field("Police report number", $report.police)
            field("Witness name and phone", $report.witness)
            Text(L("What happened")).font(HandyFont.caption.weight(.semibold))
            TextEditor(text: $report.notes).scrollContentBackground(.hidden).frame(minHeight: 70, maxHeight: 260).padding(6)
                .background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
        }.cardStyle()
    }

    private func field(_ label: String, _ text: Binding<String>, _ kb: UIKeyboardType = .default) -> some View {
        TextField(L(label), text: text).keyboardType(kb)
            .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
    }

    private func handle(_ img: UIImage, _ k: Shot) {
        busy = true; note = nil
        Task {
            switch k {
            case .scene: add(img)
            case .licence:
                if let raw = await AccidentKit.barcode(in: img), let d = AccidentKit.licence(fromBarcode: raw) {
                    report.other.name = d.name; report.other.licence = d.licence; report.other.state = d.state; report.other.address = d.address
                    note = "Read from the licence's barcode."
                } else { note = "Couldn't read the barcode. Photograph the back of the licence, close and flat, or type the details." }
                add(img)
            case .insurance:
                let t = await AIEngine.recognizeText(img)
                let i = AccidentKit.insurance(fromText: t)
                if !i.insurer.isEmpty { report.other.insurer = i.insurer }
                if !i.policy.isEmpty { report.other.policy = i.policy }
                add(img)
            case .plate:
                let t = await AIEngine.recognizeText(img)
                let p = AccidentKit.plate(fromText: t)
                if !p.isEmpty { report.other.plate = p }
                add(img)
            }
            busy = false
        }
    }

    private func add(_ img: UIImage) { report.photos.append(img); names.append(UUID().uuidString + ".jpg") }
    private var stamp: String { [report.place, report.other.all, report.mine.all, report.others.map(\.all).joined(), String(drawings), report.witness, report.notes, report.police, String(report.injuries), names.joined()].joined(separator: "\u{1}") }

    private func open() async {
        let d = draft
        let kept = await Task.detached(priority: .userInitiated) { d.load() }.value
        if let kept, report.isEmpty { report = kept.0; names = kept.1; if !kept.0.isEmpty { note = "Everything from before is still here." } }
        if report.mine.isEmpty, let m = AccidentKit.myDetails() { report.mine = m }
        canBringBack = d.canBringBack; loaded = true
    }

    private func makeReport() {
        making = true; made = nil; problem = nil
        let r = report, n = names, d = draft
        Task { @MainActor in
            let out = await Task.detached(priority: .userInitiated) { () -> Result<AccidentKit.Made, AccidentKit.Problem> in d.save(r, names: n); return AccidentKit.write(r) }.value
            making = false
            switch out {
            case .success(let m): made = m; HandyHaptics.success()
            case .failure(let p): problem = p
            }
        }
    }

    @ViewBuilder private func result(_ m: AccidentKit.Made) -> some View {
        if m.withoutPhotos { SayText(L("Your phone is nearly full, so this report has the facts but not the photos. Send the photos from the Photos app, or free some space and make it again.")).font(HandyFont.caption).foregroundStyle(HandyColor.amber) }
        else if m.leftOut > 0 { SayText(LF("%d of the photos couldn't be put in. The rest are.", m.leftOut)).font(HandyFont.caption).foregroundStyle(HandyColor.amber) }
        PDFFilePreview(url: m.url).frame(height: 360).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input)).accessibilityIdentifier("accident-preview")
        ShareButton(item: m.url) { Label(L("Send the report"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
    }
    private func problemCard(_ p: AccidentKit.Problem) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Label(L("The report isn't made yet"), systemImage: "exclamationmark.triangle.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.amber)
            Text(L(p.words)).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
            Button { makeReport() } label: { Label(L("Try again"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton()
            ShareButton(item: AccidentKit.text(report)) { Label(L("Send the details as text"), systemImage: "text.bubble").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("accident-text")
        }.cardStyle()
    }
}

/// The finished PDF, read from its file.
private struct PDFFilePreview: View {
    let url: URL
    @State private var data: Data?
    var body: some View {
        Group { if let data { PDFPreview(data: data) } else { BusySpinner().frame(maxWidth: .infinity, maxHeight: .infinity) } }
            .task(id: url) { let u = url; data = await Task.detached { try? Data(contentsOf: u) }.value }
    }
}
