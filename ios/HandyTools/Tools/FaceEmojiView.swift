import SwiftUI
import PhotosUI
import Vision

/// One face covered by an emoji (or left showing). Normalized, top-left origin.
struct FaceCover: Identifiable, Equatable {
    let id = UUID()
    var rect: CGRect
    var emoji: String?          // nil = this face stays visible
    var manual = false          // added by tapping, not found by the detector
    var angle = 0.0             // how far the head leans, in degrees, clockwise
    var size: CGFloat = 1       // its own size, on top of the one for all
}

enum FaceEmoji {
    static let palette = ["😀", "😎", "🥳", "😇", "🤡", "🐶", "🐱", "🦄", "👽", "🤖", "🙈", "⭐️", "❤️", "🌸"]

    /// The first emoji someone typed, whatever else came with it; nil for letters and numbers.
    static func first(in s: String) -> String? { s.first { c in c.unicodeScalars.contains { $0.properties.isEmojiPresentation || ($0.properties.isEmoji && $0.value > 0x2000) } }.map(String.init) }
    /// How far each face leans: from the phone's own face finder, matched to the box it belongs to.
    static func leans(_ rects: [CGRect], in cg: CGImage) -> [Double] {
        let r = VNDetectFaceRectanglesRequest(); try? VNImageRequestHandler(cgImage: cg).look([r])
        let seen = (r.results ?? []).compactMap { f -> (CGPoint, Double)? in f.roll.map { (CGPoint(x: f.boundingBox.midX, y: 1 - f.boundingBox.midY), -$0.doubleValue * 180 / .pi) } }
        return rects.map { box in seen.first { box.contains($0.0) }.map { abs($0.1) <= 60 ? $0.1 : 0 } ?? 0 }
    }

    /// Draw the covers over the photo at full resolution. `scale` grows every emoji (1 = just covers the face).
    static func render(_ image: UIImage, covers: [FaceCover], scale: CGFloat) -> UIImage {
        let base = image.normalizedUp()
        let px = CGSize(width: base.size.width * base.scale, height: base.size.height * base.scale)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        return UIGraphicsImageRenderer(size: px, format: fmt).image { _ in
            base.draw(in: CGRect(origin: .zero, size: px))
            for c in covers {
                guard let e = c.emoji else { continue }
                guard let g = UIGraphicsGetCurrentContext() else { continue }
                let f = CGRect(x: c.rect.minX * px.width, y: c.rect.minY * px.height, width: c.rect.width * px.width, height: c.rect.height * px.height)
                let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: max(f.width, f.height) * 1.2 * scale * c.size)]
                let s = (e as NSString).size(withAttributes: attrs)
                g.saveGState(); g.translateBy(x: f.midX, y: f.midY); g.rotate(by: CGFloat(c.angle * .pi / 180))
                (e as NSString).draw(at: CGPoint(x: -s.width / 2, y: -s.height / 2), withAttributes: attrs)
                g.restoreGState()
            }
        }
    }
}

/// Face Emoji — every face in a photo gets an emoji, and you decide which: tap a face to cover or uncover
/// it (cover just the kids, or everyone but you), pick a different emoji per face, make them bigger, or
/// tap anywhere to add one where the phone missed a face. The saved photo is a fresh copy with no
/// location or camera details. On device.
struct FaceEmojiView: View {
    @State private var photo: UIImage?
    @State private var pick: PhotosPickerItem?
    @State private var covers: [FaceCover] = []
    @State private var current = FaceEmoji.palette[0]
    /// The face last tapped: picking an emoji changes just that one. With none, it changes every covered face.
    @State private var focused: UUID?
    @State private var scale: Double = 1.15
    @State private var addMode = false
    static let most = 20
    @State private var ownEmoji = ""
    @State private var dragFrom: (id: UUID, rect: CGRect)?
    @State private var pinchFrom: CGFloat?
    @State private var finding = false
    @State private var resultURL: URL?
    @State private var working = false
    @State private var errorText: String?

    var body: some View {
        ToolPage(title: "Face Emoji", subtitle: "Cover faces with emoji — you choose which ones.", working: working || finding) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if let img = photo { editor(img) } else { pickCard }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(!covers.isEmpty, change: covers.count)
        .onChange(of: pick) { _, item in load(item) }
        .handoffEach("faceemoji") { use($0) }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Text("🙈").font(.nunito(size: 52))
            Text(L("Pick a photo. Tenzy finds the faces — tap to choose which get an emoji. Great for kids' photos before posting."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            SmartPhotoButton(kind: .people, max: Self.most, picked: { PickLine.open($0) { use($0) } }) {
                Label(L("Choose photos"), systemImage: "photo").frame(maxWidth: .infinity)
            }.primaryButton()
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .cardStyle(padding: HandySpacing.s16)
        .frame(maxWidth: .infinity)
    }

    private func editor(_ img: UIImage) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            GeometryReader { g in
                let fit = VideoFormat.fitRect(source: img.size, target: g.size)
                ZStack(alignment: .topLeading) {
                    Image(uiImage: img).resizable().scaledToFit().frame(width: g.size.width, height: g.size.height)
                    ForEach(covers) { c in
                        let r = CGRect(x: fit.minX + c.rect.minX * fit.width, y: fit.minY + c.rect.minY * fit.height,
                                       width: c.rect.width * fit.width, height: c.rect.height * fit.height)
                        Button { tap(c) } label: {
                            ZStack {
                                if let e = c.emoji {
                                    Text(e).font(.system(size: max(r.width, r.height) * 1.2 * scale * c.size)).fixedSize().rotationEffect(.degrees(c.angle))
                                    if focused == c.id {
                                        Circle().stroke(HandyColor.accent, lineWidth: 3).shadow(radius: 2)
                                            .frame(width: max(r.width, r.height) * 1.25 * scale * c.size, height: max(r.width, r.height) * 1.25 * scale * c.size)
                                    }
                                } else {
                                    RoundedRectangle(cornerRadius: 6).stroke(Color.white, style: StrokeStyle(lineWidth: 2, dash: [5, 4]))
                                        .shadow(radius: 2)
                                }
                            }
                            .frame(width: max(r.width, 44), height: max(r.height, 44))
                        }
                        .buttonStyle(.plain)
                        .highPriorityGesture(DragGesture(minimumDistance: 8, coordinateSpace: .named("faces")).onChanged { v in
                            guard let i = covers.firstIndex(where: { $0.id == c.id }), c.emoji != nil else { return }
                            let from = dragFrom?.id == c.id ? dragFrom!.rect : covers[i].rect; dragFrom = (c.id, from); focused = c.id; resultURL = nil
                            covers[i].rect.origin = CGPoint(x: max(-from.width / 2, min(1 - from.width / 2, from.minX + v.translation.width / fit.width)), y: max(-from.height / 2, min(1 - from.height / 2, from.minY + v.translation.height / fit.height)))
                        }.onEnded { _ in dragFrom = nil })
                        .position(x: r.midX, y: r.midY)
                        .accessibilityLabel(c.emoji == nil ? L("Face showing — tap to cover") : L("Face covered — tap to change"))
                    }
                }
                .coordinateSpace(.named("faces"))
                .contentShape(Rectangle())
                .simultaneousGesture(MagnifyGesture().onChanged { v in
                    guard let f = focused, let i = covers.firstIndex(where: { $0.id == f }) else { return }
                    let from = pinchFrom ?? covers[i].size; pinchFrom = from; covers[i].size = max(0.4, min(3, from * v.magnification)); resultURL = nil
                }.onEnded { _ in pinchFrom = nil })
                .gesture(SpatialTapGesture().onEnded { v in
                    guard addMode, fit.contains(v.location) else { return }
                    add(at: CGPoint(x: (v.location.x - fit.minX) / fit.width, y: (v.location.y - fit.minY) / fit.height))
                })
            }
            .aspectRatio(img.size.width / max(img.size.height, 1), contentMode: .fit)
            .frame(maxWidth: .infinity, maxHeight: 420)
            .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))

            let shown = covers.filter { $0.emoji == nil }.count
            Text(finding ? L("Finding faces…")
                 : (covers.isEmpty ? L("No faces found — turn on 'Add by tapping' and tap where a face is.")
                    : "\(covers.count - shown) \(L("covered")) · \(shown) \(L("showing")) — \(L(focused == nil ? "an emoji changes all" : "an emoji changes this face"))"))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)

            HandyFlow(spacing: 6) {
                    ForEach(FaceEmoji.palette, id: \.self) { e in
                        // 4 Dec (Manan): tapping an emoji changes the faces straight away — the tapped face if one is
                        // picked, otherwise every covered face.
                        Button { choose(e) } label: {
                            Text(e).font(.nunito(size: 28)).frame(width: 44, height: 44)
                                .background(current == e ? HandyColor.accent.opacity(0.2) : Color.clear, in: RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(current == e ? HandyColor.accent : Color.clear, lineWidth: 2))
                        }.buttonStyle(.plain)
                    }
                    TextField("＋", text: $ownEmoji).multilineTextAlignment(.center).font(.system(size: 26)).frame(width: 52, height: 44)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10)).overlay(RoundedRectangle(cornerRadius: 10).stroke(HandyColor.border))
                        .accessibilityLabel(L("Any other emoji")).accessibilityIdentifier("face-own-emoji")
                        .onChange(of: ownEmoji) { _, t in
                            guard !t.isEmpty else { return }
                            guard let e = FaceEmoji.first(in: String(t.reversed())) else { ownEmoji = ""; return }
                            if e != current { choose(e) }; if t != e { ownEmoji = e }
                        }
                }
            Text(L("Drag an emoji to move it. Pinch to size the picked one.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HStack {
                Text(L("Size")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(width: 44, alignment: .leading)
                Slider(value: $scale, in: 0.9...1.9).tint(HandyColor.accent)
            }
            HStack(spacing: HandySpacing.s8) {
                Button(L("Cover all")) { for i in covers.indices { covers[i].emoji = covers[i].emoji ?? current }; resultURL = nil }
                    .buttonStyle(.bordered).font(HandyFont.caption)
                Button(L("Same emoji on all")) { focused = nil; for i in covers.indices where covers[i].emoji != nil { covers[i].emoji = current }; resultURL = nil }
                    .buttonStyle(.bordered).font(HandyFont.caption)
                Toggle(L("Add by tapping"), isOn: $addMode).toggleStyle(.button).font(HandyFont.caption)
            }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let url = resultURL {
                KeepShare(url, tool: "Emoji faces")
            } else {
                Button { make(img) } label: { Label(L("Done — make the photo"), systemImage: "checkmark").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(working || covers.allSatisfy { $0.emoji == nil })
            }
            SmartPhotoButton(kind: .people, max: Self.most, picked: { PickLine.open($0) { use($0) } }) { Label(L("Choose a different photo"), systemImage: "photo") }
                .textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
            Text(L("The phone can't tell ages, so you choose which faces to cover. Saved as a fresh copy with no location data."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
        .onChange(of: scale) { _, _ in resultURL = nil }
    }

    /// Covered with a different emoji → switch to the chosen one; covered with this one → uncover; showing → cover.
    private func tap(_ c: FaceCover) {
        guard let i = covers.firstIndex(where: { $0.id == c.id }) else { return }
        if covers[i].emoji == nil { covers[i].emoji = current }
        else if covers[i].emoji != current { covers[i].emoji = current }
        else if covers[i].manual { covers.remove(at: i) }
        else { covers[i].emoji = nil }
        focused = covers.indices.contains(i) && covers[i].id == c.id && covers[i].emoji != nil ? c.id : nil
        resultURL = nil
    }

    /// An emoji from the row: the picked face takes it, or every covered face when none is picked (nothing covered yet:
    /// it covers them all).
    private func choose(_ e: String) {
        current = e
        if let f = focused, let i = covers.firstIndex(where: { $0.id == f }), covers[i].emoji != nil {
            covers[i].emoji = e
        } else {
            focused = nil
            let anyCovered = covers.contains { $0.emoji != nil }
            for i in covers.indices where covers[i].emoji != nil || !anyCovered { covers[i].emoji = e }
        }
        resultURL = nil
        HandyHaptics.light()
    }

    private func add(at p: CGPoint) {
        let sizes = covers.filter { !$0.manual }.map(\.rect.width).sorted()
        let w = sizes.isEmpty ? 0.18 : sizes[sizes.count / 2]
        let h = w * (photo.map { $0.size.width / max($0.size.height, 1) } ?? 1)
        covers.append(FaceCover(rect: CGRect(x: p.x - w / 2, y: p.y - h / 2, width: w, height: h), emoji: current, manual: true))
        resultURL = nil
    }

    private func load(_ item: PhotosPickerItem?) {
        guard let item else { return }
        errorText = nil; resultURL = nil; covers = []
        Task {
            guard let d = await item.loadData(), let raw = BigPhoto.open(d) else {
                await MainActor.run { errorText = "Couldn't open that photo." }; return
            }
            await MainActor.run { use(raw) }
        }
    }

    /// Show the photo and find its faces (shared by picking here and a hand-off).
    private func use(_ raw: UIImage) {
        errorText = nil; resultURL = nil; covers = []
        let img = raw.normalizedUp()
        photo = img; finding = true
        Task {
            let (found, leans, looked): ([CGRect], [Double], Bool) = await Task.detached(priority: .userInitiated) {
                guard let cg = img.cgImage else { return ([], [], false) }
                let f = Scrubber.everyFace(cg)
                return (f.rects.map { $0.insetBy(dx: -$0.width * 0.08, dy: -$0.height * 0.1) }, FaceEmoji.leans(f.rects, in: cg), f.looked)
            }.value
            await MainActor.run {
                guard photo === img else { return }   // a newer photo is being searched
                finding = false
                covers = zip(found, leans).map { FaceCover(rect: $0, emoji: current, angle: $1) }
                addMode = found.isEmpty || !looked
                if !looked { errorText = "Tenzy couldn't check the whole photo for faces just now. Tap any face that's still showing to cover it." }
            }
        }
    }

    private func make(_ img: UIImage) {
        working = true
        let cs = covers, sc = CGFloat(scale)
        Task {
            let url: URL? = await Task.detached(priority: .userInitiated) {
                let out = FaceEmoji.render(img, covers: cs, scale: sc)
                guard let data = out.jpegData(compressionQuality: 0.95) else { return nil }
                let u = ResultFile.spot("Faces covered.jpg")
                return (try? data.write(to: u)) != nil ? u : nil
            }.value
            await MainActor.run {
                working = false
                if let url { resultURL = url; HandyHaptics.success() } else { errorText = "Couldn't save the photo — try again." }
            }
        }
    }
}
