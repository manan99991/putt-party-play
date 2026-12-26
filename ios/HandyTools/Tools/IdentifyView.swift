import SwiftUI
import PhotosUI
import UIKit
import VisionKit
@preconcurrency import Translation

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

    /// The one thing in the photo that was tapped, and where it is.
    @State private var pointing = false
    @State private var tapped: (image: UIImage, area: CGRect)?
    /// Vision's names are English; shown in the person's language when this phone has it.
    @State private var names: [String: String] = [:]
    @State private var into: TranslationSession.Configuration?

    private var best: Identifier.Guess? { outcome?.guesses.first }

    var body: some View {
        ToolPage(title: "Identify", subtitle: "Point, snap, know. A best guess at what you're looking at — on-device — with a one-tap way to be sure.", working: busy, holds: image != nil) {
            HowTo("identify", [
                "Photograph the thing — a plant, an animal, an object, a barcode.",
                "See the best guesses, most likely first, with how confident each is.",
                "Tap to confirm with a quick web search for the top guess.",
            ])
            HStack(spacing: HandySpacing.s8) {
                Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").frame(maxWidth: .infinity) }.primaryButton()
                LinePhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Looking…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }

            if let image, outcome?.paper == nil {
                ZStack {
                    if let lookUp { LookUpPhoto(image: image, analysis: lookUp) } else { Image(uiImage: image).resizable().scaledToFit() }
                    GeometryReader { g in
                        let fit = VideoFormat.fitRect(source: image.size, target: g.size)
                        ZStack(alignment: .topLeading) {
                            Color.clear
                            if let a = tapped?.area {
                                RoundedRectangle(cornerRadius: 10).stroke(HandyColor.accent, lineWidth: 3).frame(width: a.width * fit.width, height: a.height * fit.height)
                                    .offset(x: fit.minX + a.minX * fit.width, y: fit.minY + a.minY * fit.height).allowsHitTesting(false)
                            }
                        }
                        .contentShape(Rectangle())
                        .simultaneousGesture(SpatialTapGesture().onEnded { v in
                            guard fit.contains(v.location), !busy else { return }
                            look(at: CGPoint(x: (v.location.x - fit.minX) / fit.width, y: (v.location.y - fit.minY) / fit.height), in: image)
                        })
                        .allowsHitTesting(lookUp == nil || pointing)
                    }
                }
                .frame(height: 280).frame(maxWidth: .infinity).clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous)).accessibilityIdentifier("identify-photo")
                if lookUp != nil {
                    // 10 Dec deep pass: the on-device classifier only knows broad kinds ("Food"). Apple's Visual Look Up
                    // knows the dish, the plant species, the dog breed — tap the ✦ badge on the photo.
                    Label(L("Apple recognised it — tap the ✦ badge on the photo for its exact name, recipes or care tips."), systemImage: "sparkle.magnifyingglass")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                    Toggle(L("Point at one thing instead"), isOn: $pointing).font(HandyFont.caption).tint(HandyColor.accent)
                }
                if tapped != nil { Button { tapped = nil; run(image) } label: { Label(L("The whole photo"), systemImage: "arrow.up.left.and.arrow.down.right") }.compactButton() }
                else if outcome != nil, lookUp == nil || pointing { Text(L("More than one thing? Tap the one you mean.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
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

                if let note = outcome.sceneNote, outcome.guesses.isEmpty, outcome.barcode == nil {
                    Label(L(outcome.subject == .person ? "A person" : "A photo of people"), systemImage: outcome.subject == .person ? "person.fill" : "person.2.fill").font(HandyFont.bodyStrong)
                        .accessibilityIdentifier("identify-person")
                    if let w = outcome.wearing { Label(LF("Wearing: %@", w), systemImage: "tshirt").font(HandyFont.caption) }
                    Text(L(note)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                } else if outcome.guesses.isEmpty && outcome.barcode == nil {
                    Text(L("No confident guess. Try filling the frame with the subject, in good light, against a plain background."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                } else if !outcome.guesses.isEmpty {
                    Text(L("Best guess")).font(HandyFont.bodyStrong)
                    ForEach(outcome.guesses) { g in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(names[g.label].map { $0.lowercased() == g.label.lowercased() ? $0 : "\($0) (\(g.label))" } ?? g.label).font(g.id == best?.id ? HandyFont.bodyStrong : HandyFont.body)
                                Spacer()
                                Text("\(Int(g.confidence * 100))%").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            }
                            ProgressView(value: g.confidence).tint(g.id == best?.id ? HandyColor.accent : HandyColor.textSecondary)
                        }.padding(.vertical, 2)
                    }
                    if let t = outcome.text { Label(LF("Reads: %@", t), systemImage: "text.viewfinder").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                    if let best {
                        ForEach(Identifier.steps(best.label, text: outcome.text, barcode: outcome.barcode, category: outcome.category)) { st in
                            Link(destination: st.url) { Label(L(st.title), systemImage: st.icon).frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("identify-step")
                        }
                        Link(destination: searchURL(best.label)) {
                            Label(L("Search the web for “\(best.label)”"), systemImage: "magnifyingglass").frame(maxWidth: .infinity)
                        }.secondaryButton()
                    }
                    Text(L("Best guess from on-device recognition — a quick search confirms the exact species or model."))
                        .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
            } else if !busy {
                Text(L("Works on plants, animals, food, everyday objects and barcodes. Nothing is uploaded to make the guess."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .translationTask(into) { session in
            let words = (outcome?.guesses.map(\.label) ?? []).filter { names[$0] == nil }
            for w in words { if let r = try? await session.translate(w) { names[w] = r.targetText } }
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
        .handoffEach("identify") { run($0) }   // a photo just taken from Home
    }

    private func run(_ img: UIImage) {
        image = img; outcome = nil; busy = true; lookUp = nil; tapped = nil; pointing = false
        Task {
            let result = await Identifier.identify(img)
            await MainActor.run { guard image === img else { return }; outcome = result; busy = false; nameThem() }   // a newer photo's answer is on its way
        }
        Task { @MainActor in
            guard ImageAnalyzer.isSupported, !Launch.uitest else { return }
            if let a = try? await ImageAnalyzer().analyze(img, configuration: ImageAnalyzer.Configuration([.visualLookUp])),
               a.hasResults(for: .visualLookUp), image === img { lookUp = a }
        }
    }

    /// Only what's under the finger, in full size.
    private func look(at p: CGPoint, in whole: UIImage) {
        busy = true
        Task {
            guard let part = await offMain({ Identifier.part(whole, at: p) }) else { busy = false; return }
            guard image === whole else { return }
            tapped = part
            let r = await Identifier.identify(part.image)
            guard image === whole, tapped?.image === part.image else { return }
            outcome = r; busy = false; nameThem(); HandyHaptics.light()
        }
    }
    /// Never a question about downloading a language: only one that's on the phone already.
    private func nameThem() {
        let to = Localizer.shared.language; guard to != "en", !(outcome?.guesses.isEmpty ?? true) else { return }
        Task {
            let (a, b) = (Locale.Language(identifier: "en"), Locale.Language(identifier: to == "zh" ? "zh-Hans" : to))
            guard await LanguageAvailability().status(from: a, to: b) == .installed else { return }
            if into == nil { into = .init(source: a, target: b) } else { into?.invalidate() }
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
