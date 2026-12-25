import SwiftUI
import PhotosUI

/// Collage — pick photos, choose a layout and where it's going (Story, Square, Portrait, wide), tune
/// the spacing, corners and background, and watch the collage update live. Saves full-size (1080-class)
/// ready to post. On device.
struct CollageView: View {
    @State private var photos: [UIImage] = []
    /// Where each photo's faces are, so every crop keeps them in frame (25 Nov, same as the daily collage).
    @State private var focus: [CGPoint?] = []
    @State private var picks: [PhotosPickerItem] = []
    @State private var loading = false
    @State private var layout: CollageLayout = .grid
    @State private var format: VideoFormat.Spec = VideoFormat.preset("portrait") ?? VideoFormat.presets[0]
    @State private var gap: Double = 0.015
    @State private var corner: Double = 0.02
    @State private var bgIndex = 0
    @State private var preview: UIImage?
    @State private var resultURL: URL?
    @State private var working = false
    @State private var errorText: String?
    /// An optional line along the bottom ("Lake Tahoe · December 2026").
    @State private var caption = ""
    @State private var taken: (photo: UIImage, at: Int)?          // the photo just removed, to put back
    @State private var drawing: Task<Void, Never>?

    private let backgrounds: [(String, UIColor)] = [("White", .white), ("Black", .black),
                                                    ("Cream", UIColor(red: 0.97, green: 0.94, blue: 0.88, alpha: 1)),
                                                    ("Blush", UIColor(red: 0.98, green: 0.88, blue: 0.88, alpha: 1)),
                                                    ("Sage", UIColor(red: 0.83, green: 0.88, blue: 0.80, alpha: 1))]
    private var formats: [VideoFormat.Spec] { VideoFormat.presets.filter { $0.id != "reels" } }

    var body: some View {
        ToolPage(title: "Collage", subtitle: "Photos into one designed picture — sized for Stories, posts or wide.", working: working) {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if photos.isEmpty { pickCard } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(photos.count > 1, change: photos.count)
        .onChange(of: picks) { _, items in load(items) }
        // Whenever the photos change, find their faces (off the main thread), then redraw with every face in frame.
        .task(id: photos.count) {
            let p = photos
            focus = []
            let found = await Task.detached(priority: .userInitiated) { p.map { SmartCollage.faceFocus($0) } }.value
            if p.count == photos.count { focus = found; refresh() }
        }
        .handoffPhotos("collage") { imgs in
            let p = imgs.prefix(12).map { $0.resized(maxDimension: 1600).normalizedUp() }
            photos = p; layout = p.count >= 5 ? .mosaic : (p.count == 3 ? .hero : .grid); refresh()
            if imgs.count > 12 { errorText = String(format: L("The first %d of %d photos are here."), 12, imgs.count) }
        }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "square.grid.3x3.square").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Pick 2 to 12 photos — Grid, Hero, Mosaic or a photo strip, ready for Stories or a post."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            SmartPhotoButton(kind: .photo, max: 12, picked: { imgs in let p = imgs.prefix(12).map { $0.resized(maxDimension: 1600).normalizedUp() }; photos = p; layout = p.count >= 5 ? .mosaic : (p.count == 3 ? .hero : .grid); refresh() }) {
                Label(L("Choose photos"), systemImage: "photo.on.rectangle.angled").frame(maxWidth: .infinity)
            }.primaryButton()
            if loading { ToolProgressBar(label: "Getting your photos…", showsTime: false) }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .cardStyle(padding: HandySpacing.s16)
        .frame(maxWidth: .infinity)
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            ZStack {
                RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).fill(HandyColor.surface)
                if let p = preview { Image(uiImage: p).resizable().scaledToFit().opensFullSize(p) }
            }
            .aspectRatio(format.size.width / format.size.height, contentMode: .fit)
            .frame(maxWidth: .infinity, maxHeight: 380)

            // 11 Dec deep pass: the order was fixed to the order picked, so the hero was whichever came first.
            // Tap a photo to put it first (the big one in Hero layouts); hold it to take it out.
            if photos.count > 1 {
                Text(L("Tap a photo to make it the big one · hold to remove")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    Group {
                        ForEach(photos.indices, id: \.self) { i in
                            Button { moveFirst(i) } label: {
                                Image(uiImage: photos[i]).resizable().scaledToFill().frame(width: 56, height: 56)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous)).contentShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(i == 0 ? HandyColor.accent : HandyColor.border, lineWidth: i == 0 ? 3 : 1))
                            }
                            .buttonStyle(.plain)
                            .contextMenu { if photos.count > 2 { Button(role: .destructive) { remove(i) } label: { Label(L("Remove"), systemImage: "trash") } } }
                            .accessibilityLabel(i == 0 ? L("First photo") : String(format: L("Photo %d — make it first"), i + 1))
                        }
                        Button { shuffle() } label: { Image(systemName: "shuffle").frame(width: 56, height: 56) }
                            .buttonStyle(.plain).foregroundStyle(HandyColor.accent)
                            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .accessibilityLabel(L("Shuffle"))
                    }
                }
            }
            if taken != nil { Button { putBack() } label: { Label(L("Put it back"), systemImage: "arrow.uturn.backward") }.compactButton().accessibilityIdentifier("collage-undo") }
            HStack(spacing: HandySpacing.s8) {
                TextField(L("Add a caption (optional)"), text: $caption).submitLabel(.done)
                    .padding(.horizontal, HandySpacing.s12).frame(height: 44)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .accessibilityIdentifier("collage-caption")
                if caption.isEmpty {
                    Button(L("Today")) { caption = Date().formatted(.dateTime.day().month(.wide).year()) }.compactButton()
                } else {
                    Button { caption = "" } label: { Image(systemName: "xmark.circle.fill") }.foregroundStyle(HandyColor.textSecondary)
                        .frame(width: 44, height: 44).accessibilityLabel(L("Clear"))
                }
            }

            HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(CollageLayout.allCases) { l in
                        Button { layout = l } label: {
                            VStack(spacing: 4) {
                                Image(systemName: l.icon).font(.nunito(size: 20))
                                Text(L(l.title)).font(HandyFont.caption).lineLimit(1)
                            }
                            .frame(width: 84, height: 60)
                            .foregroundStyle(layout == l ? HandyColor.accent : HandyColor.textPrimary)
                            .background(layout == l ? HandyColor.accent.opacity(0.15) : HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(layout == l ? HandyColor.accent : HandyColor.border, lineWidth: 1))
                        }.buttonStyle(.plain)
                    }
                }
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(formats) { f in HChip(text: "\(f.name) · \(f.ratio)", selected: format == f) { format = f } }
            }
            HStack {
                Text(L("Spacing")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(width: 70, alignment: .leading)
                Slider(value: $gap, in: 0...0.05).tint(HandyColor.accent)
            }
            HStack {
                Text(L("Corners")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(width: 70, alignment: .leading)
                Slider(value: $corner, in: 0...0.08).tint(HandyColor.accent)
            }
            HStack(spacing: HandySpacing.s8) {
                ForEach(backgrounds.indices, id: \.self) { i in
                    Button { bgIndex = i } label: {
                        Circle().fill(Color(backgrounds[i].1)).frame(width: 32, height: 32)
                            .overlay(Circle().stroke(bgIndex == i ? HandyColor.accent : HandyColor.border, lineWidth: bgIndex == i ? 3 : 1))
                    }
                    .buttonStyle(.plain)
                    .frame(width: 44, height: 44)
                    .accessibilityLabel(L(backgrounds[i].0))
                    .accessibilityAddTraits(bgIndex == i ? .isSelected : [])
                }
            }
            if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let url = resultURL {
                KeepShare(url, tool: "Collage")
            } else {
                Button { make() } label: {
                    Label(L("Make collage"), systemImage: "checkmark").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working)
            }
            SmartPhotoButton(kind: .photo, max: 12, picked: { imgs in let p = imgs.prefix(12).map { $0.resized(maxDimension: 1600).normalizedUp() }; photos = p; layout = p.count >= 5 ? .mosaic : (p.count == 3 ? .hero : .grid); refresh() }) {
                Label(L("Choose different photos"), systemImage: "photo.on.rectangle")
            }.textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
        }
        .onChange(of: layout) { _, _ in refresh() }
        .onChange(of: format) { _, _ in refresh() }
        .onChange(of: gap) { _, _ in refresh() }
        .onChange(of: corner) { _, _ in refresh() }
        .onChange(of: bgIndex) { _, _ in refresh() }
        .onChange(of: caption) { _, t in if t.count > 48 { caption = String(t.prefix(48)) } else { refresh() } }
    }

    private var footer: String? {
        let t = caption.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }

    /// Put photo `i` first — with its face focus — so it becomes the hero.
    private func moveFirst(_ i: Int) {
        guard i > 0, i < photos.count else { return }
        photos.insert(photos.remove(at: i), at: 0)
        if focus.count == photos.count { focus.insert(focus.remove(at: i), at: 0) }
        HandyHaptics.light(); refresh()
    }
    private func remove(_ i: Int) {
        guard photos.count > 2, i < photos.count else { return }
        taken = (photos.remove(at: i), i)
        if focus.count == photos.count + 1 { focus.remove(at: i) }
        refresh()
    }
    private func putBack() {
        guard let t = taken else { return }
        photos.insert(t.photo, at: min(t.at, photos.count)); taken = nil
    }
    private func shuffle() {
        let order = Array(photos.indices).shuffled()
        let fx = focus.count == photos.count ? order.map { focus[$0] } : focus
        photos = order.map { photos[$0] }; focus = fx
        HandyHaptics.light(); refresh()
    }

    private func load(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        taken = nil; loading = true; errorText = nil
        Task {
            var imgs: [UIImage] = []
            for item in items.prefix(12) {
                if let d = await item.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) {
                    imgs.append(img.resized(maxDimension: 1600).normalizedUp())
                }
            }
            await MainActor.run {
                loading = false
                guard !imgs.isEmpty else { errorText = "Couldn't open those photos — try others."; return }
                photos = imgs
                let missed = min(items.count, 12) - imgs.count
                if missed > 0 { errorText = String(format: L("%d of those photos couldn't be opened. The rest are here."), missed) }
                layout = imgs.count >= 5 ? .mosaic : (imgs.count == 3 ? .hero : .grid)
                refresh()
            }
        }
    }

    /// A quick low-res redraw for the live preview.
    private func refresh() {
        resultURL = nil
        guard !photos.isEmpty else { return }
        // Off the main thread, newest wins: dragging Spacing with twelve photos used to draw all of them on every step.
        let small = CGSize(width: format.size.width / 3, height: format.size.height / 3), imgs = photos, l = layout, g = gap, c = corner, bg = backgrounds[bgIndex].1
        let fx = focus.count == photos.count ? focus : nil, foot = footer
        drawing?.cancel()
        drawing = Task {
            let made = await offMain { CollageLayout.render(imgs, layout: l, canvas: small, gapRatio: g, cornerRatio: c, background: bg, focus: fx, footer: foot) }
            if !Task.isCancelled { preview = made }
        }
    }

    private func make() {
        working = true; errorText = nil
        let imgs = photos, l = layout, size = format.size, g = gap, c = corner, bg = backgrounds[bgIndex].1, name = format.ratio
        let fx = focus.count == photos.count ? focus : nil
        let foot = footer
        Task {
            let url: URL? = await Task.detached(priority: .userInitiated) {
                let img = CollageLayout.render(imgs, layout: l, canvas: size, gapRatio: g, cornerRatio: c, background: bg, focus: fx, footer: foot)
                guard let data = img.jpegData(compressionQuality: 0.92) else { return nil }
                let u = ResultFile.spot("Tenzy collage \(name.replacingOccurrences(of: ":", with: "x")).jpg")
                return (try? data.write(to: u)) != nil ? u : nil
            }.value
            await MainActor.run {
                working = false
                guard let url else { errorText = "Couldn't save the collage — try again."; return }
                resultURL = url
                HandyHaptics.success()
            }
        }
    }
}
