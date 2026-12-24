import SwiftUI
import PhotosUI
import ImagePlayground

/// Comic Strip — pick 1 to 6 photos; each becomes an inked comic panel with a speech bubble you type,
/// framed like a newspaper strip, with an optional title. Square, Portrait or Story sized. On device.
struct ComicStripView: View {
    @State private var picks: [PhotosPickerItem] = []
    @State private var panels: [UIImage] = []           // already drawn (cartoon or inked)
    @State private var photos: [UIImage] = []           // the originals, so a new look redraws them
    @State private var look: CartoonMaker.Look = .cartoon
    @State private var canCartoon = true
    @State private var drawing = ""
    @State private var drawn = 0.0                      // how much of the whole strip is drawn, 0…1
    @State private var fellBack = false
    /// 6 Dec (Manan: "Apple Intelligence is on, so why is this not working?"): iOS 27 removed the quiet way to draw
    /// (ImageCreator); only Apple's own drawing window can do it now. 21 Dec (Manan): that window opening by itself for
    /// every panel, with its bubble and steps, is not a comic strip. The strip is always finished here in one go; Apple's
    /// window opens only when the person asks for a panel to be redrawn in it.
    @Environment(\.supportsImagePlayground) private var supportsPlayground
    @State private var waiting: [Int] = []          // panels still to be drawn in Apple's sheet
    @State private var sheetPanel: Int?
    @State private var showSheet = false
    @State private var whyNot: String?
    private var usesSheet: Bool { CartoonMaker.usesAppleWindow }
    /// One photo → a funny four-panel story starring that person (on by default).
    @State private var storyMode = true
    @State private var story: ComicStory.Story?
    @State private var words: [String] = []
    @State private var title = ""
    @State private var format: VideoFormat.Spec = VideoFormat.preset("portrait") ?? VideoFormat.presets[0]
    @State private var preview: UIImage?
    /// The face in each panel, so bubbles keep off it and point at the mouth, and the bubbles that were moved by hand.
    @State private var faces: [CGRect?] = []
    @State private var moved: [Int: CGPoint] = [:]
    @State private var dragging: (panel: Int, from: CGPoint)?
    @State private var inking = false
    @State private var job: Task<Void, Never>?
    @State private var working = false
    @State private var resultURL: URL?
    @State private var errorText: String?

    private var formats: [VideoFormat.Spec] { VideoFormat.presets.filter { ["square", "portrait", "story"].contains($0.id) } }

    var body: some View {
        ToolPage(title: "Comic Strip", subtitle: "Turn photos into a comic with speech bubbles.", working: inking || working) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if panels.isEmpty { pickCard } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(!panels.isEmpty, change: words)
        .onChange(of: picks) { _, items in load(items) }
        .task {
            if usesSheet { canCartoon = supportsPlayground; whyNot = supportsPlayground ? nil : "Cartoon characters need Apple Intelligence on this iPhone (Settings › Apple Intelligence & Siri) and Apple's Image Playground app. Comic ink works on every phone." }
            else { whyNot = await CartoonMaker.readiness(); canCartoon = whyNot == nil }
            if !canCartoon || usesSheet { look = .ink }
        }
        .imagePlaygroundSheet(isPresented: $showSheet, concepts: sheetConcepts, sourceImage: sheetPhoto.map { Image(uiImage: $0) },
                              onCompletion: { url in drewInSheet(url) }, onCancellation: { sheetPanel = nil })
        .imagePlaygroundGenerationStyle(look == .illustration ? .illustration : .animation, in: [.animation, .illustration])
        .handoffPhotos("comicstrip") { imgs in ink(imgs.prefix(ComicStrip.most).map { $0.resized(maxDimension: 1400).normalizedUp() }); if imgs.count > ComicStrip.most { errorText = String(format: L("The first %d of %d photos are here."), ComicStrip.most, imgs.count) } }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Text("💥").font(.nunito(size: 52))
            Text(L("Pick 1 to 6 photos. They become a comic, and you add what everyone's saying."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            SmartPhotoButton(kind: .photo, max: ComicStrip.most, picked: { imgs in ink(imgs.prefix(ComicStrip.most).map { $0.resized(maxDimension: 1400).normalizedUp() }) }) {
                Label(L("Choose photos"), systemImage: "photo.on.rectangle.angled").frame(maxWidth: .infinity)
            }.primaryButton()
            if inking { ToolProgressBar(value: drawn, label: drawing.isEmpty ? "Drawing your comic…" : drawing) }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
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
            .overlay { bubbleHandles }
            .aspectRatio(format.size.width / format.size.height, contentMode: .fit)
            .frame(maxWidth: .infinity, maxHeight: 420)
            if inking { ToolProgressBar(value: drawn, label: drawing.isEmpty ? "Drawing your comic…" : drawing) }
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
                }.secondaryButton().accessibilityIdentifier("comic-draw-apple")
                Text(L("Optional. Your comic is finished; this redraws one panel in Apple's own window."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                if let place = CartoonMaker.whereDrawn() { Text(L(place)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("drawn-where") }
            }
            if let whyNot, !canCartoon || fellBack {
                Text(L(whyNot)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else if fellBack {
                // The phone can draw cartoons but this one didn't come (Apple's daily cap, usually): say so.
                Text(L(CartoonMaker.didNotCome)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(formats) { f in HChip(text: "\(f.name) · \(f.ratio)", selected: format == f) { format = f } }
            }
            TextField(L("Title (optional)"), text: $title).textFieldStyle(.handy)
            if words.contains(where: { !$0.trimmingCharacters(in: .whitespaces).isEmpty }) {
                HStack {
                    Text(L("Drag a bubble to move it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Spacer()
                    if !moved.isEmpty { Button(L("Put them back")) { moved = [:]; refresh() }.textButton().font(HandyFont.caption).accessibilityIdentifier("comic-bubbles-reset") }
                }
            }
            ForEach(words.indices, id: \.self) { i in
                TextField("\(L("Panel")) \(i + 1) — \(L("what are they saying?"))",
                          text: Binding(get: { words[i] }, set: { words[i] = String($0.prefix(90)) }))
                    .textFieldStyle(.handy)
            }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let url = resultURL {
                KeepShare(url, tool: "Comic strip")
            } else {
                Button { make() } label: { Label(L("Make comic"), systemImage: "checkmark").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(working)
            }
            SmartPhotoButton(kind: .photo, max: ComicStrip.most, picked: { imgs in ink(imgs.prefix(ComicStrip.most).map { $0.resized(maxDimension: 1400).normalizedUp() }) }) { Label(L("Choose different photos"), systemImage: "photo") }
                .textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
        }
        .onChange(of: words) { _, _ in refresh() }
        .onChange(of: title) { _, _ in refresh() }
        .onChange(of: format) { _, _ in refresh() }
    }

    /// Each bubble can be dragged on the comic itself; it stays inside its panel.
    private var bubbleHandles: some View {
        GeometryReader { g in
            let at = ComicStrip.frames(count: panels.count, title: title, canvas: g.size).panels
            ForEach(ComicStrip.bubbles(panels: at, pictures: panels.map(\.size), words: words, faces: faces, moved: moved), id: \.panel) { b in
                Color.clear.contentShape(Rectangle()).frame(width: max(44, b.box.width), height: max(44, b.box.height)).position(x: b.box.midX, y: b.box.midY)
                    .gesture(DragGesture(minimumDistance: 3).onChanged { d in
                        let p = at[b.panel]
                        if dragging?.panel != b.panel { dragging = (b.panel, CGPoint(x: b.box.midX, y: b.box.midY)) }
                        guard let from = dragging?.from else { return }
                        moved[b.panel] = CGPoint(x: min(1, max(0, (from.x + d.translation.width - p.minX) / p.width)), y: min(1, max(0, (from.y + d.translation.height - p.minY) / p.height)))
                        refresh()
                    }.onEnded { _ in dragging = nil })
                    .accessibilityLabel(b.text).accessibilityIdentifier("comic-bubble-\(b.panel)")
            }
        }
        .allowsHitTesting(!inking && !working)
    }

    private func load(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        inking = true; errorText = nil; resultURL = nil
        Task {
            var raw: [UIImage] = []
            for item in items.prefix(ComicStrip.most) {
                if let d = await item.loadData(), let img = BigPhoto.open(d) { raw.append(img.resized(maxDimension: 1400).normalizedUp()) }
            }
            await MainActor.run { ink(raw) }
        }
    }

    /// Draw the whole strip as one job and show it when it's finished (shared by picking here and a hand-off). One photo in
    /// story mode becomes a brand-new four-panel story, each panel its own shot of the same person.
    private func ink(_ raw: [UIImage]) {
        guard !raw.isEmpty else { return }
        job?.cancel()
        inking = true; errorText = nil; resultURL = nil; fellBack = false; drawn = 0
        photos = raw
        let chosen = look, telling = storyMode && raw.count == 1, last = story?.title
        drawing = telling ? "Writing a funny story…" : "Drawing your comic…"
        job = Task {
            var s: ComicStory.Story?
            if telling { s = await ComicStory.write(previous: last) }
            if Task.isCancelled { return }
            await MainActor.run { drawing = "Drawing your comic…" }
            let artist: ComicPanels.Artist? = chosen == .ink || usesSheet ? nil : { photo, hint in await CartoonMaker.draw(photo, look: chosen, hint: hint) }
            var shots = raw
            if telling { shots = await Task.detached(priority: .userInitiated) { ComicPanels.shots(raw[0]) }.value }
            // Apple draws a scene from the whole photo; comic ink needs the four different shots of it.
            var strip: ComicPanels.Strip?
            if telling, artist != nil {
                strip = await ComicPanels.draw(Array(repeating: raw[0], count: 4), hints: s?.panels.map(\.scene) ?? [], artist: artist) { p in Task { @MainActor in drawn = max(drawn, p * 0.9) } }
                if strip?.cartoon == false { strip = nil }
            }
            if strip == nil, !Task.isCancelled {
                strip = await ComicPanels.draw(shots, artist: telling ? nil : artist) { p in Task { @MainActor in drawn = max(drawn, p) } }
            }
            if Task.isCancelled { return }
            let written = s, finished = strip
            // Ink hides a face from the phone sometimes; the photo under it has the same face in the same place.
            var found: [CGRect?] = []
            if let made = finished { let look = made.cartoon ? made.panels : shots; found = await Task.detached(priority: .userInitiated) { look.map { p in autoreleasepool { ComicStrip.face(in: p) } } }.value }
            let seen = found
            if Task.isCancelled { return }
            await MainActor.run {
                inking = false; drawing = ""
                guard let strip = finished else { errorText = "Couldn't open those photos — try others."; return }
                fellBack = artist != nil && !strip.cartoon
                panels = strip.panels; faces = seen; moved = [:]
                if let s = written { story = s; words = s.panels.prefix(panels.count).map(\.line); title = s.title }
                else { story = nil; if words.count != panels.count { words = Array(repeating: "", count: panels.count) } }
                waiting = usesSheet && chosen != .ink && canCartoon ? Array(panels.indices) : []
                refresh()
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

    private func openSheet(_ i: Int) { sheetPanel = i; showSheet = true }

    private func drewInSheet(_ url: URL) {
        guard let i = sheetPanel else { return }
        let img = (try? Data(contentsOf: url)).flatMap(UIImage.init(data:))
        sheetPanel = nil
        if let img, panels.indices.contains(i) { panels[i] = img; if faces.indices.contains(i) { faces[i] = ComicStrip.face(in: img) }; refresh() }
        waiting.removeAll { $0 == i }
    }

    private func refresh() {
        resultURL = nil
        guard !panels.isEmpty else { return }
        preview = ComicStrip.render(panels: panels, words: words, title: title,
                                    canvas: CGSize(width: format.size.width / 2, height: format.size.height / 2), faces: faces, moved: moved)
    }

    private func make() {
        working = true
        let p = panels, w = words, t = title, size = format.size, f = faces, m = moved
        Task {
            let url: URL? = await Task.detached(priority: .userInitiated) {
                let img = ComicStrip.render(panels: p, words: w, title: t, canvas: size, faces: f, moved: m)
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
