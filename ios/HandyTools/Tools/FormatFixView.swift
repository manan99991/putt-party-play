import SwiftUI
import PhotosUI
import AVFoundation
import AVKit
import ImageIO
import UniformTypeIdentifiers
import UIKit

/// Format Fixer — "the site won't take my iPhone photo / my video won't play on their phone."
/// Pick a batch of photos and videos; choose a target format PER TYPE (photos → JPG/PNG/HEIC/TIFF/
/// GIF/PDF, videos → MP4/MOV/M4V/GIF/Audio) and convert the whole batch at once, metadata stripped.
/// Results are labelled with their new format and videos play back inline before you save or share.
struct FormatFixView: View {
    @EnvironmentObject var store: StoreManager
    @State private var items: [PhotosPickerItem] = []
    @Kept("FormatFixView.loaded") private var loaded: [FormatFix.Entry] = []
    @Kept("FormatFixView.loading") private var loading = false
    @State private var showFiles = false
    @Kept("FormatFixView.look") private var look = FormatFix.Look()
    @Kept("FormatFixView.outputs") private var outputs: [URL] = []
    @Kept("FormatFixView.working") private var working = false
    @Kept("FormatFixView.runTask") private var runTask: Task<Void, Never>?
    @Kept("FormatFixView.progress") private var progress = ""
    @Kept("FormatFixView.progressValue") private var progressValue = 0.0
    @Kept("FormatFixView.skippedNote") private var skippedNote: String?
    @Kept("FormatFixView.errorText") private var errorText: String?
    @State private var playing: PlayerItem?

    private typealias ImageOut = FormatFix.ImageOut
    private typealias VideoOut = FormatFix.VideoOut
    private var overQuota: Bool { !Usage.hasRoom("formatfix", limit: Limits.freeConvertPerDay) }
    private var maxPick: Int { store.isPremium ? 0 : 10 }
    private func count(_ k: FormatFix.Kind) -> Int { loaded.filter { $0.kind == k }.count }

    private struct PlayerItem: Identifiable { let id = UUID(); let url: URL }

    var body: some View {
        ToolPage(title: "Format Fixer", subtitle: "Convert photos and videos to the format you need — a whole batch at once, so anything you share opens anywhere.", working: working) {
            HowTo("formatfix", [
                "Pick the photos and videos whose format you want to change.",
                "Choose a target format for each type — photos and videos are set separately.",
                "Convert, preview the results, then save or share.",
            ])
            ReclaimDoor()
            PhotosPicker(selection: $items, maxSelectionCount: maxPick, matching: .any(of: [.images, .videos])) {
                Label(L(loaded.isEmpty ? "Choose photos & videos" : "Choose a different batch"), systemImage: "photo.stack").frame(maxWidth: .infinity)
            }
            .secondaryButton()
            .onAppear { if Launch.sample, loaded.isEmpty, let d = SampleAssets.photo().jpegData(compressionQuality: 0.9) { take([(d, "jpg", "Photo")]) } }
            .onChange(of: items) { _, new in load(new) }
            PickUpTo(maxPick)

            Button { showFiles = true } label: { Label(L("From Files"), systemImage: "folder").frame(maxWidth: .infinity) }
                .secondaryButton().accessibilityIdentifier("formatfix-files")
            if loading { ToolProgressBar(label: "Opening…") }

            if !loaded.isEmpty {
                // One row per file type present, each with its own format picker.
                purposeChips
                if count(.image) > 0 { typeRow(icon: "photo", count: count(.image), noun: "photo") { imageMenu } }
                if count(.image) > 1, look.image == .pdf {
                    Toggle(L("All photos in one PDF"), isOn: $look.onePDF).font(HandyFont.body).tint(HandyColor.accent).accessibilityIdentifier("formatfix-onepdf")
                }
                if count(.movingGIF) > 0 { typeRow(icon: "sparkles.rectangle.stack", count: count(.movingGIF), noun: "moving GIF") { videoMenu } }
                if count(.video) > 0 { typeRow(icon: "film", count: count(.video), noun: "video") { videoMenu } }
                if count(.video) > 0, look.video == .gif {
                    HStack(spacing: HandySpacing.s8) {
                        Text(L("GIF size")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        ForEach([("Small", 320.0), ("Medium", 480.0), ("Large", 720.0)], id: \.1) { n, side in HChip(text: n, selected: look.gifSide == side) { look.gifSide = side } }
                    }
                }

                Text(L("Location and camera metadata are removed from every file.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)

                if !store.isPremium { QuotaChip(name: "formatfix", limit: Limits.freeConvertPerDay).environmentObject(store) }
                if overQuota { LimitReachedBanner(message: "You've converted today's \(Limits.freeConvertPerDay) free batches.") }
                if !store.isPremium { Text(L("Free converts up to 10 at once. Pro: unlimited.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }

                Button { convert() } label: {
                    Text(working ? (progressValue > 0 ? "\(L("Converting…")) \(Int(progressValue * 100))%" : "Converting…") : "Convert \(loaded.count)").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working || overQuota)
                if working { ToolProgressBar(value: progressValue > 0 ? progressValue : nil, label: progress); StopJob { stop() } }
            }

            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            if let skippedNote { Label(skippedNote, systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }

            if !outputs.isEmpty {
                Text(L("Converted")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                HandyFlow(spacing: HandySpacing.s8) {
                        ForEach(outputs, id: \.self) { url in
                            ResultTile(url: url) { v in playing = PlayerItem(url: v) }
                        }
                    }
                KeepShare(outputs.map(KeepItem.file), tool: "Format Fixer")
            }
        }
        .keepsWork("FormatFixView", page: "formatfix", title: "Format Fixer", has: !loaded.isEmpty)
        .toolFilesMany(isPresented: $showFiles, accepts: [.image, .movie]) { urls in adopt(urls) }
        .handoffAll("formatfix") { got in
            take(got.compactMap { p in
                switch p {
                case .file(let d, let ext): return (d, ext, "Photo")
                case .image(let img): return img.jpegData(compressionQuality: 0.95).map { ($0, "jpg", "Photo") }
                default: return nil
                }
            }, also: got.compactMap { if case .video(let u) = $0 { return u }; return nil })
        }
        .sheet(item: $playing) { item in
            VideoPlayerSheet(url: item.url)
        }
    }

    // MARK: what it's for — picks the formats for you

    /// The reason people convert, in their words. Each sets both formats; the menus below still let you change them.
    private static let purposes: [(name: String, icon: String, image: ImageOut, video: VideoOut)] = [
        ("A website, Windows or Android won't open it", "globe", .jpg, .mp4),
        ("Keep the see-through background", "square.dashed", .png, .mov),
        ("Smallest file", "arrow.down.right.and.arrow.up.left", .heic, .mp4),
        ("Print or a document", "printer", .pdf, .mp4),
        ("Make it a GIF", "sparkles.rectangle.stack", .gif, .gif),
        ("Just the sound", "waveform", .jpg, .audio),
    ]

    private var purposeChips: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L("What's it for?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: 6) {
                ForEach(Array(Self.purposes.enumerated()), id: \.offset) { _, p in
                    let on = look.image == p.image && look.video == p.video
                    Button { look.image = p.image; look.video = p.video } label: {
                        Label(L(p.name), systemImage: p.icon).font(HandyFont.caption)
                            .padding(.horizontal, 10).padding(.vertical, 7)
                            .background(on ? HandyColor.accent : HandyColor.surface, in: Capsule())
                            .foregroundStyle(on ? HandyColor.onAccent : HandyColor.textPrimary)
                            .overlay(Capsule().stroke(HandyColor.border, lineWidth: on ? 0 : 1))
                    }.buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }

    // MARK: pickers

    private func typeRow<M: View>(icon: String, count: Int, noun: String, @ViewBuilder menu: () -> M) -> some View {
        HStack(spacing: HandySpacing.s8) {
            Label("\(count) \(L(count == 1 ? noun : noun + "s"))", systemImage: icon).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Image(systemName: "arrow.right").font(.nunito(size: 11)).foregroundStyle(HandyColor.textSecondary)
            menu()
            Spacer()
        }
    }

    private var imageMenu: some View {
        Menu {
            Picker(L("Photos become"), selection: $look.image) {
                ForEach(ImageOut.allCases) { Text("\($0.rawValue) — \(L($0.note))").tag($0) }
            }
        } label: { formatPill(look.image.rawValue) }
    }
    private var videoMenu: some View {
        Menu {
            Picker(L("Videos become"), selection: $look.video) {
                ForEach(VideoOut.allCases) { Text("\($0.rawValue) — \(L($0.note))").tag($0) }
            }
        } label: { formatPill(look.video.rawValue) }
    }
    private func formatPill(_ text: String) -> some View {
        HStack(spacing: 4) {
            Text(text).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary)
            Image(systemName: "chevron.up.chevron.down").font(.nunito(size: 10)).foregroundStyle(HandyColor.accent)
        }
        .padding(.horizontal, 12).padding(.vertical, 7)
        .background(HandyColor.surface, in: Capsule())
        .overlay(Capsule().stroke(HandyColor.border, lineWidth: 1))
    }

    // MARK: load

    private func load(_ picked: [PhotosPickerItem]) {
        guard !picked.isEmpty else { return }
        outputs = []; errorText = nil; skippedNote = nil; loading = true
        Task {
            var out: [FormatFix.Entry] = []
            for item in picked {
                if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                    if let m = await item.loadMovie() { out.append(.init(kind: .video, url: m.url, name: "Video \(out.count + 1)")) }
                } else if let f = await Deadline.run(90, { try? await item.loadTransferable(type: PhotoFileImport.self) }) ?? nil, let e = await offMain({ FormatFix.entry(f.url) }) {
                    out.append(e)
                } else if let d = await item.loadData(), let e = await offMain({ Self.write(d, "img", "Photo \(out.count + 1)") }) { out.append(e) }
            }
            loaded = out; loading = false
        }
    }
    /// From Files: each keeps its own name.
    private func adopt(_ urls: [URL]) {
        outputs = []; errorText = nil; skippedNote = nil; loading = true
        let most = store.isPremium ? urls.count : min(10, urls.count)
        Task {
            loaded = await offMain { urls.prefix(most).compactMap { FormatFix.entry($0) } }; loading = false
            if loaded.count < urls.count { skippedNote = String(format: L("%1$d of %2$d are here. The rest couldn't be opened, or are over today's 10."), loaded.count, urls.count) }
        }
    }
    /// Handed over from Home, a share or a file's page.
    private func take(_ got: [(Data, String, String)], also urls: [URL] = []) {
        guard !got.isEmpty || !urls.isEmpty else { return }
        loading = true
        Task {
            loaded = await offMain { got.enumerated().compactMap { Self.write($1.0, $1.1, got.count > 1 ? "\($1.2) \($0 + 1)" : $1.2) } + urls.compactMap { FormatFix.entry($0) } }
            loading = false
            if loaded.isEmpty { errorText = L("That file couldn't be opened. It may be damaged.") }
        }
    }
    nonisolated private static func write(_ d: Data, _ ext: String, _ name: String) -> FormatFix.Entry? {
        let u = ResultFile.spot("\(name).\(ext)"); return (try? d.write(to: u)) != nil ? FormatFix.entry(u) : nil
    }

    // MARK: convert

    /// Stop: the page is free at once and what was picked stays; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progressValue = 0; progress = ""; HandyHaptics.light() }

    private func convert() {
        guard Usage.hasRoom("formatfix", limit: Limits.freeConvertPerDay) else { return }
        working = true; progressValue = 0; outputs = []; errorText = nil; skippedNote = nil
        let batch = loaded, how = look
        runTask = Task {
            let done = await FormatFix.run(batch, look: how) { i, part in
                Task { @MainActor in
                    guard working else { return }
                    progressValue = part; progress = batch.count == 1 ? "Converting your file…" : "Converting \(i + 1) of \(batch.count)…"
                }
            }
            if Task.isCancelled { return }
            outputs = done; working = false; progress = ""
            // Photos put together in one PDF count as made.
            let joined = how.image == .pdf && how.onePDF && done.contains { $0.pathExtension == "pdf" } ? max(0, batch.filter { $0.kind == .image }.count - 1) : 0
            let made = done.isEmpty ? 0 : min(batch.count, done.count + joined)
            if done.isEmpty { errorText = "Nothing could be converted. Try a different batch or format." }
            else {
                _ = Usage.use("formatfix", limit: Limits.freeConvertPerDay); HandyHaptics.success()
                if made < batch.count { skippedNote = "Converted \(made) of \(batch.count). \(batch.count - made) couldn't be read in that format and were skipped." }
            }
        }
    }

    /// A photo as a GIF that other apps accept. A bare one-frame GIF with no timing is not an animation, and WhatsApp
    /// refuses it ("This item can't be shared", Manan's recording, 1 Dec). So it is written as a real looping GIF:
    /// the same picture twice, a moment each, with the loop count set.
    nonisolated static func gifData(_ cg: CGImage) -> Data? {
        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.gif.identifier as CFString, 2, nil) else { return nil }
        CGImageDestinationSetProperties(dest, [kCGImagePropertyGIFDictionary as String: [kCGImagePropertyGIFLoopCount as String: 0]] as CFDictionary)
        let frame: [String: Any] = [kCGImagePropertyGIFDictionary as String: [kCGImagePropertyGIFDelayTime as String: 1.0, kCGImagePropertyGIFUnclampedDelayTime as String: 1.0]]
        CGImageDestinationAddImage(dest, cg, frame as CFDictionary)
        CGImageDestinationAddImage(dest, cg, frame as CFDictionary)
        return CGImageDestinationFinalize(dest) ? out as Data : nil
    }
}

/// One converted result: thumbnail, its new format label, and tap-to-play for videos.
private struct ResultTile: View {
    let url: URL
    let onPlay: (URL) -> Void
    @State private var image: UIImage?
    private var ext: String { url.pathExtension.uppercased() }
    private var isVideo: Bool { ["MP4", "MOV", "M4V"].contains(ext) }
    private var isAudio: Bool { ext == "M4A" }
    var body: some View {
        VStack(spacing: 6) {
            ZStack {
                HandyColor.surface
                if let image {
                    Image(uiImage: image).resizable().scaledToFill()
                } else {
                    Image(systemName: isAudio ? "waveform" : isVideo ? "film" : "doc.fill").foregroundStyle(HandyColor.textSecondary)
                }
                if isVideo {
                    Image(systemName: "play.circle.fill").font(.nunito(size: 24)).foregroundStyle(.white.opacity(0.95)).shadow(radius: 2)
                }
            }
            .frame(width: 84, height: 84)
            .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            .contentShape(Rectangle())
            .onTapGesture { if isVideo { onPlay(url) } }
            Text(url.lastPathComponent).font(HandyFont.micro).lineLimit(1).truncationMode(.middle).frame(maxWidth: 84).foregroundStyle(HandyColor.textSecondary)
        }
        .task(id: url) { image = await Self.thumbnail(url) }
    }
    private static func thumbnail(_ url: URL) async -> UIImage? {
        let ext = url.pathExtension.lowercased()
        if ["jpg", "jpeg", "png", "heic", "heif", "gif", "tiff"].contains(ext) {
            return await Task.detached { UIImage(contentsOfFile: url.path)?.resized(maxDimension: 240) }.value
        }
        if ext == "pdf" {
            return await Task.detached { () -> UIImage? in
                guard let doc = CGPDFDocument(url as CFURL), let page = doc.page(at: 1) else { return nil }
                let rect = page.getBoxRect(.mediaBox)
                guard rect.width > 0, rect.height > 0 else { return nil }
                let scale = 240 / max(rect.width, rect.height)
                let size = CGSize(width: rect.width * scale, height: rect.height * scale)
                let fmt = UIGraphicsImageRendererFormat.default(); fmt.scale = 1
                return UIGraphicsImageRenderer(size: size, format: fmt).image { c in
                    UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
                    c.cgContext.translateBy(x: 0, y: size.height); c.cgContext.scaleBy(x: scale, y: -scale)
                    c.cgContext.drawPDFPage(page)
                }
            }.value
        }
        if ext == "m4a" { return nil }
        return await Task.detached { () -> UIImage? in
            let gen = AVAssetImageGenerator(asset: AVURLAsset(url: url))
            gen.appliesPreferredTrackTransform = true
            gen.maximumSize = CGSize(width: 240, height: 240)
            guard let cg = try? gen.copyCGImage(at: CMTime(seconds: 0.1, preferredTimescale: 600), actualTime: nil) else { return nil }
            return UIImage(cgImage: cg)
        }.value
    }
}

/// A plain player sheet that autoplays the converted clip so the user can check it before sharing.
private struct VideoPlayerSheet: View {
    let url: URL
    @StateObject private var playerHold = PlayerHold()
    private var player: AVPlayer { get { playerHold.player } nonmutating set { playerHold.player = newValue } }
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        VideoPlayer(player: player)
            .ignoresSafeArea()
            .sheetCloseButton { dismiss() }
            .onAppear { player.replaceCurrentItem(with: AVPlayerItem(url: url)); player.play() }
            .onDisappear { player.pause() }
    }
}
