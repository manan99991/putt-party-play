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
    @State private var pdfURL: URL?
    @StateObject private var whereAmI = WhereAmI()
    @State private var scenePicks: [PhotosPickerItem] = []
    @State private var checks: Set<Int> = []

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
            photosCard
            detailsCard
            if let note { Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            Button { makeReport() } label: { Label(L("Make the report"), systemImage: "doc.richtext.fill").frame(maxWidth: .infinity) }
                .primaryButton().disabled(report.other.isEmpty && report.photos.isEmpty).accessibilityIdentifier("accident-report")
            if let pdfURL, let data = try? Data(contentsOf: pdfURL) {
                PDFPreview(data: data).frame(height: 360).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input))
                ShareLink(item: pdfURL) { Label(L("Send the report"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
            }
        }
        .sheet(item: $shot) { k in
            CameraShot { img in shot = nil; if let img { handle(img, k) } }.ignoresSafeArea()
        }
        .onChange(of: scenePicks) { _, items in
            Task {
                for it in items { if let d = await it.loadData(), let img = UIImage(data: d) { report.photos.append(img) } }
                scenePicks = []
            }
        }
        .onAppear { if report.place.isEmpty { whereAmI.find { t in if let t { report.place = t } } } }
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
                // One lime action on the page ("Make the report"); the emergency call is an outlined pill with a red phone.
                Label { Text(L("Call") + " " + emergencyNumber).lineLimit(1) } icon: { Image(systemName: "phone.fill").foregroundStyle(HandyColor.danger) }
                    .frame(maxWidth: .infinity)
            }.secondaryButton()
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
        }.cardStyle()
    }

    private var photosCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Photos of the scene")).font(HandyFont.bodyStrong)
            Text(L("Both cars from all sides, the damage up close, the road, signs and anything that shows what happened."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 8) {
                Button { shot = .scene } label: { Label(L("Take a photo"), systemImage: "camera.fill").lineLimit(1).minimumScaleFactor(0.8).frame(maxWidth: .infinity) }.secondaryButton()
                PhotosPicker(selection: $scenePicks, maxSelectionCount: 20, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).minimumScaleFactor(0.8).frame(maxWidth: .infinity) }.secondaryButton()
            }
            if !report.photos.isEmpty {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 6)], spacing: 6) {
                    ForEach(report.photos.indices, id: \.self) { i in
                        Image(uiImage: report.photos[i]).resizable().scaledToFill().frame(height: 72).clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8)).contentShape(RoundedRectangle(cornerRadius: 8))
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
            TextEditor(text: $report.notes).frame(minHeight: 70).padding(6)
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
            case .scene: report.photos.append(img)
            case .licence:
                if let raw = await AccidentKit.barcode(in: img), let d = AccidentKit.licence(fromBarcode: raw) {
                    report.other.name = d.name; report.other.licence = d.licence; report.other.state = d.state; report.other.address = d.address
                    note = "Read from the licence's barcode."
                } else { note = "Couldn't read the barcode. Photograph the back of the licence, close and flat, or type the details." }
                report.photos.append(img)
            case .insurance:
                let t = await AIEngine.recognizeText(img)
                let i = AccidentKit.insurance(fromText: t)
                if !i.insurer.isEmpty { report.other.insurer = i.insurer }
                if !i.policy.isEmpty { report.other.policy = i.policy }
                report.photos.append(img)
            case .plate:
                let t = await AIEngine.recognizeText(img)
                let p = AccidentKit.plate(fromText: t)
                if !p.isEmpty { report.other.plate = p }
                report.photos.append(img)
            }
            busy = false
        }
    }

    private func makeReport() {
        let data = AccidentKit.pdf(report)
        let name = "Accident report " + report.when.formatted(.iso8601.year().month().day()) + ".pdf"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        do { try data.write(to: url); pdfURL = url } catch { note = "Couldn't make the report. Try again." }
    }
}
