import SwiftUI
import PhotosUI
import UIKit
import UniformTypeIdentifiers

/// Privacy Scrubber — see what a photo gives away, strip it, and black out faces / text / anything
/// you draw a box around. Redactions are permanent by design: solid blocks + a fresh encode, never a
/// blur that can be reversed.
struct ScrubView: View {
    @EnvironmentObject var store: StoreManager

    private struct Box: Identifiable { let id = UUID(); let rect: CGRect; let kind: Kind; var on: Bool
        enum Kind { case face, text, manual } }

    @State private var pickedItem: PhotosPickerItem?
    @Kept("ScrubView.original") private var original: UIImage?
    @Kept("ScrubView.originalData") private var originalData: Data?
    @Kept("ScrubView.meta") private var meta = Scrubber.Metadata()
    @Kept("ScrubView.mapImage") private var mapImage: UIImage?
    @Kept("ScrubView.boxes") private var boxes: [Box] = []
    @Kept("ScrubView.detecting") private var detecting = false
    @State private var drawing: CGRect?
    @Kept("ScrubView.result") private var result: Data?
    @Kept("ScrubView.working") private var working = false
    @Kept("ScrubView.errorText") private var errorText: String?
    @Kept("ScrubView.videoInURL") private var videoInURL: URL?
    @Kept("ScrubView.videoOutURL") private var videoOutURL: URL?
    @Kept("ScrubView.videoWorking") private var videoWorking = false
    @Kept("ScrubView.videoProgress") private var videoProgress = 0.0
    @Kept("ScrubView.style") private var style: Scrubber.RedactStyle = .block
    @Kept("ScrubView.emoji") private var emoji = "😎"
    /// The photo as the clean copy will look (style, emoji and boxes applied), so what you pick is what you see.
    @Kept("ScrubView.shown") private var shown: UIImage?
    private let emojiChoices = ["😎", "🙂", "🐵", "⭐️", "❤️", "🌸"]

    private var overQuota: Bool { !Usage.hasRoom("scrub", limit: Limits.freeScrubPerDay) }
    private var faceCount: Int { boxes.filter { $0.kind == .face }.count }
    private var textCount: Int { boxes.filter { $0.kind == .text }.count }

    var body: some View {
        ToolPage(title: "Privacy Scrubber", subtitle: "Strip hidden location data and black out faces or text — in a photo or a video, permanently.",
                 footer: original == nil || result != nil ? nil : AnyView(makeButton.padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8).background(.ultraThinMaterial)), working: working) {
            HowTo("scrub", [
                "Pick a photo or video to clean before you share it.",
                "It strips location and camera data and auto-selects faces plus personal text — plates, phone numbers, emails, IDs.",
                "Save or share the scrubbed copy — your original stays untouched.",
            ])
            if original == nil && videoInURL == nil {
                HStack(spacing: HandySpacing.s8) {
                    CameraButton(took: { t in
                        if case .photo(let img) = t, let d = img.jpegData(compressionQuality: 0.95) { Task { await adopt(d) } }
                    }) { Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("tool-camera")
                    LinePhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) {
                        Label(L("From Photos"), systemImage: "photo").frame(maxWidth: .infinity)
                    }.secondaryButton()
                }
                Text(L("Blur can be undone. Our blocks can't — the pixels underneath are gone in the copy."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }

            if let vurl = videoInURL { videoPanel(vurl) }

            if let original {
                metadataCard
                if !missed.isEmpty { missedCard }
                canvas(original)
                controls
                LinePhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) {
                    Label(L("Choose a different photo or video"), systemImage: "photo.on.rectangle.angled")
                }.textButton()
            }

            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }

            if let result {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    if byHand {
                        Label(L("Copy ready. What you covered is gone for good, and so is the location. Tenzy couldn't check for anything else, so look it over before you send it."), systemImage: "exclamationmark.triangle.fill")
                            .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("scrub-by-hand")
                    } else {
                    Label(L(covered > 0 ? "Clean copy ready — no location, no metadata, redactions permanent." : "Clean copy ready: the location and other hidden details are gone. Nothing in the picture was covered."), systemImage: covered > 0 ? "checkmark.shield.fill" : "exclamationmark.shield")
                        .font(HandyFont.caption).foregroundStyle(covered > 0 ? HandyColor.success : HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true)
                    }
                    if let img = BigPhoto.open(result) {
                        Image(uiImage: img).resizable().scaledToFit().frame(maxHeight: 300).frame(maxWidth: .infinity)
                            .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                            .accessibilityLabel(L(byHand ? "Photo" : "The clean copy")).accessibilityIdentifier("scrub-result")
                    }
                    KeepShare([.data(result, name: byHand ? "Covered by hand" : "Clean copy", ext: "jpg")], lead: .share, tool: "Privacy Scrubber")
                }
            }
            if original == nil && videoInURL == nil { AlsoInThisTool(hub: "scrub") }
        }
        .keepsWork("ScrubView", page: "scrub", title: "Privacy Scrubber", has: original != nil || videoInURL != nil)
        .onAppear {
            if Launch.uitest, Launch.args.contains("-silentfinder") { Scrubber.silent = { _ in true } }     // a finder that never answers
            if Launch.sample, original == nil, let d = SampleAssets.photo().jpegData(compressionQuality: 0.9) { Task { await adopt(d) } }
        }
        .onChange(of: pickedItem) { _, item in load(item) }
        .task(id: previewKey) { await refreshPreview() }
        .handoff("scrub") { p in
            if case .file(let d, _) = p { Task { await adopt(d) } }
            else if let img = ToolHandoff.image(p), let d = img.jpegData(compressionQuality: 0.95) { Task { await adopt(d) } }
        }
        .task(id: meta.coordinate?.latitude) {
            guard let c = meta.coordinate else { mapImage = nil; return }
            mapImage = await Scrubber.mapSnapshot(c)
        }
    }

    // MARK: live preview

    private var previewKey: String {
        "\(original?.size.width ?? 0)-\(style.rawValue)-\(emoji)-" + boxes.map { "\($0.id.uuidString.prefix(4))\($0.on ? 1 : 0)" }.joined()
    }
    private func refreshPreview() async {
        guard let o = original else { shown = nil; return }
        let rects = boxes.filter { $0.on }.map { $0.rect }, st = style, em = emoji
        try? await Task.sleep(nanoseconds: 80_000_000)
        if Task.isCancelled { return }
        let img = await Task.detached(priority: .userInitiated) { Scrubber.redacted(o, rects: rects, style: st, emoji: em, maxSide: 1000) }.value
        if !Task.isCancelled { shown = img }
    }

    // MARK: pieces

    private var metadataCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if meta.hasGPS {
                Label(L("This photo contains your location"), systemImage: "location.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.danger)
                if let mapImage {
                    Image(uiImage: mapImage).resizable().aspectRatio(contentMode: .fill).frame(height: 110)
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                }
            } else {
                Label(L("No location data in this photo"), systemImage: "location.slash").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
            }
            HStack(spacing: HandySpacing.s16) {
                if let d = meta.device { Label(d, systemImage: "camera").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                if let t = meta.taken { Label(t, systemImage: "calendar").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            Text(L("All of this is removed from the clean copy.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private func canvas(_ img: UIImage) -> some View {
        GeometryReader { geo in
            let fit = fitRect(image: img.size, in: geo.size)
            ZStack(alignment: .topLeading) {
                Image(uiImage: shown ?? img).resizable().scaledToFit().frame(width: geo.size.width, height: geo.size.height)
                ForEach(boxes) { b in
                    let r = denorm(b.rect, fit)
                    Rectangle()
                        .fill(Color.clear)
                        .overlay(Rectangle().stroke(b.on ? HandyColor.accent : HandyColor.textSecondary.opacity(0.6), style: StrokeStyle(lineWidth: 1.5, dash: b.on ? [] : [4, 3])))
                        .frame(width: r.width, height: r.height)
                        .offset(x: r.minX, y: r.minY)
                        .onTapGesture { toggle(b.id) }
                }
                if let d = drawing {
                    let r = denorm(d, fit)
                    Rectangle().fill(Color.black.opacity(0.5)).overlay(Rectangle().stroke(HandyColor.accent, lineWidth: 1.5))
                        .frame(width: r.width, height: r.height).offset(x: r.minX, y: r.minY)
                }
                if detecting { BusySpinner().frame(maxWidth: .infinity, maxHeight: .infinity).accessibilityIdentifier("scrub-detecting") }
            }
            .contentShape(Rectangle())
            .accessibilityElement(children: .contain).accessibilityIdentifier("scrub-page")
            .gesture(DragGesture(minimumDistance: 6)
                .onChanged { v in drawing = normRect(from: v.startLocation, to: v.location, fit) }
                .onEnded { v in
                    let r = normRect(from: v.startLocation, to: v.location, fit)
                    if r.width > 0.01 && r.height > 0.01 { boxes.append(Box(rect: r, kind: .manual, on: true)) }
                    drawing = nil
                })
        }
        .frame(height: 320)
        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }

    private var controls: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Tap a box to toggle it. Drag on the photo to add your own.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HStack(spacing: HandySpacing.s8) {
                HChip(text: "Faces (\(faceCount))", selected: boxes.contains { $0.kind == .face && $0.on }) { setAll(.face, on: !boxes.contains { $0.kind == .face && $0.on }) }
                HChip(text: "Text (\(textCount))", selected: boxes.contains { $0.kind == .text && $0.on }) { setAll(.text, on: !boxes.contains { $0.kind == .text && $0.on }) }
                if boxes.contains(where: { $0.kind == .manual }) {
                    Button(L("Clear drawn")) { boxes.removeAll { $0.kind == .manual } }.textButton().font(HandyFont.caption)
                }
                Spacer()
            }
            Segments(L("Style"), selection: $style) {
                ForEach(Scrubber.RedactStyle.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            if style == .emoji {
                HStack(spacing: HandySpacing.s8) {
                    ForEach(emojiChoices, id: \.self) { e in
                        Text(e).font(.nunito(size: 24)).padding(6)
                            .background(emoji == e ? HandyColor.accentSoft : HandyColor.surface, in: Circle())
                            .overlay(Circle().stroke(emoji == e ? HandyColor.accent : HandyColor.border, lineWidth: 1))
                            .onTapGesture { emoji = e }
                    }
                    Spacer()
                }
            }
            Text(style == .block ? "Block is the most private — the pixels are gone." : style == .pixelate ? "Pixelate keeps the shape but removes the detail." : "A sticker over each face — fun, and the face underneath is gone.")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)

            if !store.isPremium { QuotaChip(name: "scrub", limit: Limits.freeScrubPerDay).environmentObject(store) }
            if overQuota { LimitReachedBanner(message: "You've scrubbed today's \(Limits.freeScrubPerDay) free photos.") }
            if result != nil { makeButton }
        }
    }
    /// Kept in reach under the page until there is a copy: a finger on the photo draws, and the photo fills the width.
    private var makeButton: some View {
        Button { make() } label: {
            HStack {
                if working { BusySpinner().tint(.white) }
                Label(L(!missed.isEmpty ? "Cover what I marked" : boxes.contains { $0.on } ? "Redact & make clean copy" : "Make clean copy (strip data)"), systemImage: missed.isEmpty ? "checkmark.shield" : "hand.draw")
            }.frame(maxWidth: .infinity)
        }.primaryButton().disabled(overQuota || detecting || working || (!missed.isEmpty && !drawn)).accessibilityIdentifier("scrub-run")
    }

    @ViewBuilder private func videoPanel(_ url: URL) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Faces and personal text (plates, phone numbers, emails) are found and blacked out automatically across the whole clip, and location/metadata is stripped. Best-effort — check the result before you share."),
                  systemImage: "video.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            ResultPreview(kind: .videoURL(videoOutURL ?? url))
            if !store.isPremium { QuotaChip(name: "scrub", limit: Limits.freeScrubPerDay).environmentObject(store) }
            if overQuota { LimitReachedBanner(message: "You've scrubbed today's \(Limits.freeScrubPerDay) free files.") }
            if let out = videoOutURL {
                Label(L(videoFound ? "Clean video ready — faces & personal text hidden, metadata stripped." : "No faces or personal text were found to hide. The location and other hidden details are gone. Watch it before you share it."),
                      systemImage: videoFound ? "checkmark.shield.fill" : "exclamationmark.shield")
                    .font(HandyFont.caption).foregroundStyle(videoFound ? HandyColor.success : HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true)
                KeepShare(out, lead: .share, tool: "Privacy Scrubber")
            } else {
                Button { scrubVideo(url) } label: {
                    HStack {
                        if videoWorking { BusySpinner().tint(.white) }
                        Label(videoWorking ? "\(L("Scrubbing…")) \(Int(videoProgress * 100))%" : L(videoMissed ? "Try again" : "Black out faces & personal info"), systemImage: "checkmark.shield")
                    }.frame(maxWidth: .infinity)
                }.primaryButton().disabled(overQuota || videoWorking)
                if videoWorking { ToolProgressBar(value: videoProgress > 0 ? videoProgress : nil, label: "Looking through every moment…"); StopJob { videoTask?.cancel(); videoWorking = false } }
            }
            LinePhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) {
                Label(L("Choose a different photo or video"), systemImage: "photo.on.rectangle.angled")
            }.textButton()
        }
    }

    // MARK: geometry

    private func fitRect(image: CGSize, in c: CGSize) -> CGRect {
        let s = min(c.width / image.width, c.height / image.height)
        let w = image.width * s, h = image.height * s
        return CGRect(x: (c.width - w) / 2, y: (c.height - h) / 2, width: w, height: h)
    }
    private func denorm(_ r: CGRect, _ fit: CGRect) -> CGRect {
        CGRect(x: fit.minX + r.minX * fit.width, y: fit.minY + r.minY * fit.height, width: r.width * fit.width, height: r.height * fit.height)
    }
    private func normRect(from a: CGPoint, to b: CGPoint, _ fit: CGRect) -> CGRect {
        func n(_ p: CGPoint) -> CGPoint { CGPoint(x: min(max((p.x - fit.minX) / fit.width, 0), 1), y: min(max((p.y - fit.minY) / fit.height, 0), 1)) }
        let p = n(a), q = n(b)
        return CGRect(x: min(p.x, q.x), y: min(p.y, q.y), width: abs(p.x - q.x), height: abs(p.y - q.y))
    }

    // MARK: actions

    private func toggle(_ id: UUID) { if let i = boxes.firstIndex(where: { $0.id == id }) { boxes[i].on.toggle(); HandyHaptics.light() } }
    private func setAll(_ kind: Box.Kind, on: Bool) { for i in boxes.indices where boxes[i].kind == kind { boxes[i].on = on } }

    private func load(_ item: PhotosPickerItem?) {
        guard let item else { return }
        result = nil; errorText = nil; boxes = []; videoOutURL = nil
        Task {
            // Video → the automatic whole-clip scrub flow; photo → the box editor.
            if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                let m = await item.loadMovie()
                await MainActor.run { original = nil; originalData = nil; meta = Scrubber.Metadata(); mapImage = nil; videoInURL = m?.url }
                return
            }
            guard let d = await item.loadData() else { return }
            await adopt(d)
        }
    }

    /// A photo's file (picked here or handed over), hidden details intact so they can be shown and stripped.
    private func adopt(_ d: Data) async {
        guard let img = BigPhoto.open(d) else { await MainActor.run { errorText = "That picture couldn't be read." }; return }
        await MainActor.run {
            videoInURL = nil; result = nil; errorText = nil; missed = []; boxes = []
            originalData = d; original = img.normalizedUp(); meta = Scrubber.metadata(in: d); detecting = true
        }
        // Off the main thread (26 Nov): run on it, face and text detection froze the screen before the photo could show —
        // a photo handed over from "Got something?" looked as if it had never arrived. The same as PhotoResultInsight.
        await look()
    }
    private func look() async {
        guard let img = original else { return }
        detecting = true
        let mine = boxes.filter { $0.kind == .manual }      // drawn while it couldn't look: they stay
        let found = await Task.detached(priority: .userInitiated) { Scrubber.detect(img) }.value
        await MainActor.run {
            guard original === img else { return }
            missed = found.missed
            boxes = mine + found.faces.map { Box(rect: $0, kind: .face, on: true) } + found.text.map { Box(rect: $0.rect, kind: .text, on: $0.personal) }
            detecting = false
        }
    }

    @Kept("ScrubView.videoTask") private var videoTask: Task<Void, Never>?
    @Kept("ScrubView.videoFound") private var videoFound = true

    private func scrubVideo(_ url: URL) {
        guard Usage.hasRoom("scrub", limit: Limits.freeScrubPerDay) else { return }
        videoWorking = true; videoProgress = 0; errorText = nil
        videoTask = Task { @MainActor in
            videoMissed = false
            let out = await Scrubber.clean(url, progress: { f in Task { @MainActor in videoProgress = f } })
            if Task.isCancelled { return }
            videoWorking = false
            if case .clean(let u, let found) = out { _ = Usage.use("scrub", limit: Limits.freeScrubPerDay); videoOutURL = u; videoFound = found; HandyHaptics.success() }
            else if case .unchecked = out { videoMissed = true; errorText = "Tenzy couldn't check every moment of this video for faces and numbers, so no copy was made. Try again in a moment." }
            else { errorText = "Couldn't scrub that video — it may be protected or in an unusual format." }
        }
    }

    @Kept("ScrubView.covered") private var covered = 0
    /// What the finder gave no answer for in this photo. While it's not empty the photo is never called clean.
    @Kept("ScrubView.missed") private var missed: Set<Scrubber.Missed> = []
    @Kept("ScrubView.byHand") private var byHand = false             // the copy was made without the finder: said on it
    @Kept("ScrubView.videoMissed") private var videoMissed = false
    private var drawn: Bool { boxes.contains { $0.kind == .manual && $0.on } }

    /// It couldn't look: said in plain words, with another try and hiding by hand. Not "0 faces".
    private var missedCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(missed == [.text] ? "Tenzy couldn't check this photo for numbers and other text" : missed == [.faces] ? "Tenzy couldn't check this photo for faces" : "Tenzy couldn't check this photo for faces and text"), systemImage: "exclamationmark.triangle.fill")
                .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
            Text(L("Your iPhone's finder didn't answer. Try again, or drag on the photo to hide things yourself.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button { Task { await look() } } label: { Label(L("Try again"), systemImage: "arrow.clockwise") }.compactButton().disabled(detecting).accessibilityIdentifier("scrub-look-again")
        }
        .cardStyle(padding: HandySpacing.s12).accessibilityElement(children: .contain).accessibilityIdentifier("scrub-missed")
    }

    private func make() {
        guard let original else { return }
        guard Usage.hasRoom("scrub", limit: Limits.freeScrubPerDay) else { return }
        let rects = boxes.filter { $0.on }.map { $0.rect }
        let st = style, em = emoji
        working = true; errorText = nil
        Task { @MainActor in
            // Full-size re-draw + JPEG encode runs off the main thread so a large photo can't freeze it.
            let d = await Task.detached(priority: .userInitiated) { Scrubber.render(original, rects: rects, style: st, emoji: em) }.value
            working = false
            if let d { _ = Usage.use("scrub", limit: Limits.freeScrubPerDay); result = d; covered = rects.count; byHand = !missed.isEmpty; HandyHaptics.success() }
            else { errorText = "Couldn't make the clean copy. Try another photo." }
        }
    }
}
