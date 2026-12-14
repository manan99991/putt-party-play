import SwiftUI
import PhotosUI
import UIKit
import VisionKit

/// Identify — point the camera at something and find out what it is. On-device recognition gives the
/// best guesses with confidence, reads a barcode if there is one, and offers a one-tap web search to
/// confirm the exact species, plant or product.
struct IdentifyView: View {
    @State private var image: UIImage?
    @State private var outcome: Identifier.Outcome?
    @State private var pickerItem: PhotosPickerItem?
    @State private var showCamera = false
    @State private var busy = false
    /// Apple's Visual Look Up on the same photo: names dishes, plants, pets, landmarks and art, with recipes and care.
    @State private var lookUp: ImageAnalysis?

    private var best: Identifier.Guess? { outcome?.guesses.first }

    var body: some View {
        ToolPage(title: "Identify", subtitle: "Point, snap, know. A best guess at what you're looking at — on-device — with a one-tap way to be sure.", working: busy) {
            HowTo("identify", [
                "Photograph the thing — a plant, an animal, an object, a barcode.",
                "See the best guesses, most likely first, with how confident each is.",
                "Tap to confirm with a quick web search for the top guess.",
            ])
            // Ways in (kind A): the camera is the main way (lime); Photos and a file side by side under it.
            Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity) }.primaryButton()
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                PictureIn(title: "Pick a photo", id: "identify", camera: .scene, maxCount: 1, pickToo: false, cameraToo: false) { imgs in
                    if let img = imgs.first { run(img) }
                }
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Looking…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }

            if let image, outcome?.paper == nil {
                if let lookUp {
                    // 10 Dec deep pass: the on-device classifier only knows broad kinds ("Food"). Apple's Visual Look Up
                    // knows the dish, the plant species, the dog breed — tap the ✦ badge on the photo.
                    LookUpPhoto(image: image, analysis: lookUp).frame(height: 240)
                        .frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    Label(L("Apple recognised it — tap the ✦ badge on the photo for its exact name, recipes or care tips."), systemImage: "sparkle.magnifyingglass")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                } else {
                    Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 240)
                        .frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                }
            }

            if let outcome, let paper = outcome.paper {
                PaperCard(read: paper, photo: image)
            } else if let outcome {
                if let code = outcome.barcode {
                    VStack(alignment: .leading, spacing: 4) {
                        Label(outcome.symbology ?? "Barcode", systemImage: "barcode.viewfinder").font(HandyFont.bodyStrong)
                        Text(code).font(.system(.body, design: .monospaced)).textSelection(.enabled)
                        Link(destination: searchURL(code)) { Label(L("Look up this product"), systemImage: "magnifyingglass").font(HandyFont.caption) }
                    }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                }

                if outcome.guesses.isEmpty && outcome.barcode == nil {
                    Text(L("No confident guess. Try filling the frame with the subject, in good light, against a plain background."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                } else if !outcome.guesses.isEmpty {
                    Text(L("Best guess")).font(HandyFont.bodyStrong)
                    ForEach(outcome.guesses) { g in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(g.label).font(g.id == best?.id ? HandyFont.bodyStrong : HandyFont.body)
                                Spacer()
                                Text("\(Int(g.confidence * 100))%").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            }
                            ProgressView(value: g.confidence).tint(g.id == best?.id ? HandyColor.accent : HandyColor.textSecondary)
                        }.padding(.vertical, 2)
                    }
                    if let best {
                        Link(destination: searchURL(best.label)) {
                            Label("Search the web for “\(best.label)”", systemImage: "magnifyingglass").frame(maxWidth: .infinity)
                        }.secondaryButton()
                    }
                    Text(L("Best guess from on-device recognition — a quick search confirms the exact species or model."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
            } else if !busy {
                if image == nil { example }
                Text(L("Works on plants, animals, food, everyday objects and barcodes. Nothing is uploaded to make the guess."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { run(img) } }.ignoresSafeArea() }
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            busy = true
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                pickerItem = nil
                if let img { run(img) } else { await MainActor.run { busy = false } }
            }
        }
        .onAppear { if Launch.sample, image == nil { run(SampleAssets.receipt()) } }
        .handoffPhotos("identify") { imgs in if let img = imgs.first { run(img) } }   // a photo just taken from Home
    }

    /// Before the first photo: what the answer looks like (made up, marked as an example).
    private var example: some View {
        ExampleCard(id: "identify-example") {
            Text(L("Best guess")).font(HandyFont.bodyStrong)
            ForEach([("Monstera plant", 0.92), ("Philodendron", 0.41), ("Houseplant", 0.30)], id: \.0) { name, c in
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(L(name)).font(c > 0.9 ? HandyFont.bodyStrong : HandyFont.body).lineLimit(1)
                        Spacer()
                        Text("\(Int(c * 100))%").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    ProgressView(value: c).tint(c > 0.9 ? HandyColor.accent : HandyColor.textSecondary)
                }
            }
        }
    }

    private func run(_ img: UIImage) {
        image = img; outcome = nil; busy = true; lookUp = nil
        Task {
            let result = await Identifier.identify(img)
            await MainActor.run { outcome = result; busy = false }
        }
        Task { @MainActor in
            guard ImageAnalyzer.isSupported, !Launch.uitest else { return }
            if let a = try? await ImageAnalyzer().analyze(img, configuration: ImageAnalyzer.Configuration([.visualLookUp])),
               a.hasResults(for: .visualLookUp), image === img { lookUp = a }
        }
    }

    private func searchURL(_ q: String) -> URL {
        URL(string: "https://www.google.com/search?q=\(q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q)") ?? URL(string: "https://www.google.com")!
    }
}

/// The photo with Apple's Visual Look Up badge on it.
private struct LookUpPhoto: UIViewRepresentable {
    let image: UIImage
    let analysis: ImageAnalysis
    func makeUIView(context: Context) -> UIImageView {
        let v = UIImageView(image: image)
        v.contentMode = .scaleAspectFit
        v.isUserInteractionEnabled = true
        let i = ImageAnalysisInteraction()
        i.preferredInteractionTypes = .visualLookUp
        i.analysis = analysis
        v.addInteraction(i)
        return v
    }
    func updateUIView(_ v: UIImageView, context: Context) {
        v.image = image
        (v.interactions.first { $0 is ImageAnalysisInteraction } as? ImageAnalysisInteraction)?.analysis = analysis
    }
}
