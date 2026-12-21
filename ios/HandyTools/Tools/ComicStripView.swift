import SwiftUI
import PhotosUI
import ImagePlayground

/// Comic Strip — pick 1 to 4 photos; each becomes an inked comic panel with a speech bubble you type,
/// framed like a newspaper strip, with an optional title. Square, Portrait or Story sized. On device.
struct ComicStripView: View {
    @State private var picks: [PhotosPickerItem] = []
    @State private var panels: [UIImage] = []           // already drawn (cartoon or inked)
    @State private var photos: [UIImage] = []           // the originals, so a new look redraws them
    @State private var look: CartoonMaker.Look = .cartoon
    @State private var canCartoon = true
    @State private var drawing = ""                     // "Drawing panel 2 of 3…"
    @State private var fellBack = false
    @State private var usedFreeGen = false
    /// 6 Dec (Manan: "Apple Intelligence is on, so why is this not working?"): iOS 27 removed the quiet way to draw
    /// (ImageCreator). Apple's own drawing sheet does it now — the person taps Create — so each panel waiting for its
    /// cartoon is drawn there, one after another, starting by itself.
    @Environment(\.supportsImagePlayground) private var supportsPlayground
    @State private var waiting: [Int] = []          // panels still to be drawn in Apple's sheet
    @State private var sheetPanel: Int?
    @State private var showSheet = false
    @State private var whyNot: String?
    private var usesSheet: Bool { if #available(iOS 27, *) { return true }; return false }
    /// One photo → a funny four-panel story starring that person (on by default).
    @State private var storyMode = true
    @State private var story: ComicStory.Story?
    @State private var words: [String] = []
    @State private var title = ""
    @State private var format: VideoFormat.Spec = VideoFormat.preset("portrait") ?? VideoFormat.presets[0]
    @State private var preview: UIImage?
    @State private var inking = false
    @State private var working = false
    @State private var resultURL: URL?
    @State private var errorText: String?

    private var formats: [VideoFormat.Spec] { VideoFormat.presets.filter { ["square", "portrait", "story"].contains($0.id) } }

    var body: some View {
        ToolPage(title: "Comic Strip", subtitle: "Turn photos into cartoon characters with speech bubbles.", working: inking || working) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if panels.isEmpty { pickCard } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .onChange(of: picks) { _, items in load(items) }
        .task {
            if usesSheet { canCartoon = supportsPlayground; whyNot = supportsPlayground ? nil : "Cartoon characters need Apple Intelligence on this iPhone (Settings › Apple Intelligence & Siri) and Apple's Image Playground app. Comic ink works on every phone." }
            else { whyNot = await CartoonMaker.readiness(); canCartoon = whyNot == nil }
            if !canCartoon { look = .ink }
        }
        .imagePlaygroundSheet(isPresented: $showSheet, concepts: sheetConcepts, sourceImage: sheetPhoto.map { Image(uiImage: $0) },
                              onCompletion: { url in drewInSheet(url) }, onCancellation: { sheetPanel = nil })
        .imagePlaygroundGenerationStyle(look == .illustration ? .illustration : .animation, in: [.animation, .illustration])
        .handoffPhotos("comicstrip") { imgs in ink(imgs.prefix(4).map { $0.resized(maxDimension: 1400).normalizedUp() }) }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Text("💥").font(.nunito(size: 52))
            Text(L("Pick 1 to 4 photos. Tenzy turns the people into cartoon characters and you add what everyone's saying."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            SmartPhotoButton(kind: .photo, max: 4, picked: { imgs in ink(imgs.prefix(4).map { $0.resized(maxDimension: 1400).normalizedUp() }) }) {
                Label(L("Choose photos"), systemImage: "photo.on.rectangle.angled").frame(maxWidth: .infinity)
            }.primaryButton()
            if inking { ToolProgressBar(label: drawing.isEmpty ? "Drawing your panels…" : drawing, showsTime: true) }
            if let e = errorText { Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .cardStyle(padding: HandySpacing.s16)
        .frame(maxWidth: .infinity)
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            ZStack {
                RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).fill(Color.white)
                if let p = preview { Image(uiImage: p).resizable().scaledToFit().opensFullSize(p) }
            }
            .aspectRatio(format.size.width / format.size.height, contentMode: .fit)
            .frame(maxWidth: .infinity, maxHeight: 420)
            if inking { ToolProgressBar(label: drawing.isEmpty ? "Drawing your panels…" : drawing, showsTime: true) }
            // The look: a real cartoon character (Apple's on-device model), an illustration, or Tenzy's comic ink.
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(CartoonMaker.Look.allCases) { l in
                    if l == .ink || canCartoon {
                        HChip(text: L(l.title), selected: look == l) { guard look != l else { return }; look = l; ink(photos) }
                    }
                }
            }
            if photos.count == 1 {
                HStack(spacing: HandySpacing.s8) {
                    HChip(text: L("Funny story · 4 panels"), selected: storyMode) { storyMode.toggle(); ink(photos) }
                    if storyMode { HChip(text: L("New story"), selected: false) { ink(photos) } }
                }
            }
            if look != .ink, canCartoon, let next = waiting.first {
                Button { openSheet(next) } label: {
                    Label(panels.count > 1 ? String(format: L("Draw panel %d of %d as a cartoon"), next + 1, panels.count) : L("Draw the cartoon"),
                          systemImage: "wand.and.stars").frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("comic-draw-apple")
                Text(L("Apple draws each cartoon in its own window — tap Create there, then Done. Until then the panel shows the comic ink look."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            if let whyNot, !canCartoon || fellBack {
                Text(L(whyNot)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else if fellBack {
                // The phone can draw cartoons but this one didn't come (Apple's daily cap, usually): say so.
                Text(L("Apple's cartoon drawing isn't available right now, so this is the comic ink look. Try the cartoon again tomorrow.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            if usedFreeGen {
                Text(L("Apple's sharper cartoon is used up for today, so these are Tenzy's free ones — they match the scene more than the exact face. Apple's refreshes tomorrow. Always free, no charge."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(formats) { f in HChip(text: "\(f.name) · \(f.ratio)", selected: format == f) { format = f } }
            }
            TextField(L("Title (optional)"), text: $title).textFieldStyle(.handy)
            ForEach(words.indices, id: \.self) { i in
                TextField("\(L("Panel")) \(i + 1) — \(L("what are they saying?"))",
                          text: Binding(get: { words[i] }, set: { words[i] = String($0.prefix(90)) }))
                    .textFieldStyle(.handy)
            }
            if let e = errorText { Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let url = resultURL {
                KeepShare(url, tool: "Comic strip")
            } else {
                Button { make() } label: { Label(L("Make comic"), systemImage: "checkmark").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(working)
            }
            SmartPhotoButton(kind: .photo, max: 4, picked: { imgs in ink(imgs.prefix(4).map { $0.resized(maxDimension: 1400).normalizedUp() }) }) { Label(L("Choose different photos"), systemImage: "photo") }
                .textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
        }
        .onChange(of: words) { _, _ in refresh() }
        .onChange(of: title) { _, _ in refresh() }
        .onChange(of: format) { _, _ in refresh() }
    }

    private func load(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        inking = true; errorText = nil; resultURL = nil
        Task {
            var raw: [UIImage] = []
            for item in items.prefix(4) {
                if let d = await item.loadData(), let img = UIImage(data: d) { raw.append(img.resized(maxDimension: 1400).normalizedUp()) }
            }
            await MainActor.run { ink(raw) }
        }
    }

    /// Draw the photos into panels (shared by picking here and a hand-off): cartoon characters when the phone can,
    /// one panel at a time with its progress, else the inked comic look.
    private func ink(_ raw: [UIImage]) {
        guard !raw.isEmpty else { return }
        inking = true; errorText = nil; resultURL = nil; fellBack = false; usedFreeGen = false
        photos = raw
        let chosen = look
        if storyMode, raw.count == 1 { tellStory(raw[0], look: chosen); return }
        Task {
            var out: [UIImage] = []
            var missed = false
            var freeUsed = false
            for (i, photo) in raw.enumerated() {
                await MainActor.run { drawing = raw.count > 1 ? String(format: L("Drawing panel %d of %d…"), i + 1, raw.count) : L("Drawing your cartoon…") }
                if chosen != .ink, let r = await CartoonMaker.drawBestEffort(photo, look: chosen) { out.append(r.image); freeUsed = freeUsed || r.fromFree; continue }
                if chosen != .ink, !usesSheet { missed = true }
                let inked = await Task.detached(priority: .userInitiated) { ChainFun.art(photo, style: "comic", long: 1100) }.value
                if let inked { out.append(inked) }
            }
            await MainActor.run {
                inking = false; drawing = ""; fellBack = missed; usedFreeGen = freeUsed
                guard !out.isEmpty else { errorText = "Couldn't open those photos — try others."; return }
                panels = out
                if words.count != out.count { words = Array(repeating: "", count: out.count) }
                refresh()
                queueSheet(chosen, count: out.count)
            }
        }
    }

    /// A brand-new funny story each time: written first, then each panel drawn as its own scene with the same person.
    private func tellStory(_ photo: UIImage, look chosen: CartoonMaker.Look) {
        let last = story?.title
        Task {
            await MainActor.run { drawing = L("Writing a funny story…") }
            let s = await ComicStory.write(previous: last)
            var out: [UIImage] = []
            var missed = false
            var freeUsed = false
            for (i, p) in s.panels.enumerated() {
                await MainActor.run { drawing = String(format: L("Drawing panel %d of %d…"), i + 1, s.panels.count) }
                if chosen != .ink, let r = await CartoonMaker.drawBestEffort(photo, look: chosen, hint: p.scene) { out.append(r.image); freeUsed = freeUsed || r.fromFree; continue }
                if chosen != .ink, !usesSheet { missed = true }
                // No cartoon drawing here: the inked photo, framed closer in each panel so the four still differ.
                let zoom = [1.0, 0.8, 0.65, 0.9][i % 4]
                let crop = ComicStripView.zoomed(photo, by: zoom)
                if let inked = await Task.detached(priority: .userInitiated, operation: { ChainFun.art(crop, style: "comic", long: 1100) }).value { out.append(inked) }
            }
            await MainActor.run {
                inking = false; drawing = ""; fellBack = missed; usedFreeGen = freeUsed
                guard !out.isEmpty else { errorText = "Couldn't open that photo — try another."; return }
                story = s
                panels = out
                words = s.panels.prefix(out.count).map(\.line)
                title = s.title
                refresh()
                queueSheet(chosen, count: out.count)
            }
        }
    }

    // MARK: Apple's drawing sheet (iOS 27)

    private var sheetPhoto: UIImage? { sheetPanel.flatMap { i in photos.indices.contains(i) ? photos[i] : photos.first } }
    private var sheetConcepts: [ImagePlaygroundConcept] {
        guard let i = sheetPanel else { return [] }
        let scene = story.flatMap { s in s.panels.indices.contains(i) ? s.panels[i].scene : nil } ?? ""
        return [.text(scene.isEmpty ? "a friendly cartoon character, same pose and outfit" : "cartoon character, \(scene)")]
    }

    private func queueSheet(_ chosen: CartoonMaker.Look, count: Int) {
        guard usesSheet, chosen != .ink, canCartoon, count > 0 else { waiting = []; return }
        waiting = Array(0..<count)
        openSheet(0)
    }

    private func openSheet(_ i: Int) { sheetPanel = i; showSheet = true }

    private func drewInSheet(_ url: URL) {
        guard let i = sheetPanel else { return }
        let img = (try? Data(contentsOf: url)).flatMap(UIImage.init(data:))
        sheetPanel = nil
        if let img, panels.indices.contains(i) { panels[i] = img; refresh() }
        waiting.removeAll { $0 == i }
        // The next panel opens by itself, so a four-panel strip is four taps of Create, nothing more.
        if let next = waiting.first { Task { try? await Task.sleep(nanoseconds: 600_000_000); await MainActor.run { openSheet(next) } } }
    }

    /// The middle of a photo, [k] of its size (1 = whole photo).
    static func zoomed(_ img: UIImage, by k: Double) -> UIImage {
        guard k < 1, let cg = img.cgImage else { return img }
        let w = Double(cg.width) * k, h = Double(cg.height) * k
        let r = CGRect(x: (Double(cg.width) - w) / 2, y: (Double(cg.height) - h) * 0.35, width: w, height: h)
        return cg.cropping(to: r).map { UIImage(cgImage: $0) } ?? img
    }

    private func refresh() {
        resultURL = nil
        guard !panels.isEmpty else { return }
        preview = ComicStrip.render(panels: panels, words: words, title: title,
                                    canvas: CGSize(width: format.size.width / 2, height: format.size.height / 2))
    }

    private func make() {
        working = true
        let p = panels, w = words, t = title, size = format.size
        Task {
            let url: URL? = await Task.detached(priority: .userInitiated) {
                let img = ComicStrip.render(panels: p, words: w, title: t, canvas: size)
                guard let d = img.jpegData(compressionQuality: 0.92) else { return nil }
                let u = FileManager.default.temporaryDirectory.appendingPathComponent("Tenzy comic.jpg")
                try? FileManager.default.removeItem(at: u)
                return (try? d.write(to: u)) != nil ? u : nil
            }.value
            await MainActor.run {
                working = false
                if let url { resultURL = url; HandyHaptics.success() } else { errorText = "Couldn't save the comic — try again." }
            }
        }
    }
}
