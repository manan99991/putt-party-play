import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import UIKit

/// Fit It — hit an exact size limit. Photo, video, or PDF in; pick the limit the portal / email /
/// form demands; get a copy that lands just under it. The one thing no stock share sheet can do.
struct FitItView: View {
    @EnvironmentObject var store: StoreManager

    private enum Source: @unchecked Sendable { case image(UIImage), video(URL), pdf(Data) }
    private enum Output: KeptResult {
        case data(Data, ext: String), file(URL)
        var keep: [KeepItem] { switch self { case .data(let d, let e): return [.data(d, name: e == "pdf" ? "Fitted PDF" : "Fitted photo", ext: e)]; case .file(let u): return [.file(u)] } }
    }

    @State private var pickedItem: PhotosPickerItem?
    @State private var showFiles = false
    @Kept("FitItView.source") private var source: Source?
    @Kept("FitItView.sourceName") private var sourceName = ""
    @Kept("FitItView.sourceBytes") private var sourceBytes = 0
    /// The Photos item the source came from, so the small copy can replace it ("Save and delete the big original").
    @Kept("FitItView.originalID") private var originalID: String?
    @Kept("FitItView.targetBytes") private var targetBytes = 2_000_000
    @Kept("FitItView.customValue") private var customValue = ""
    @Kept("FitItView.customUnitMB") private var customUnitMB = true
    @Kept("FitItView.output") private var output: Output?
    @Kept("FitItView.outputBytes") private var outputBytes = 0
    @Kept("FitItView.working") private var working = false
    @Kept("FitItView.runTask") private var runTask: Task<Void, Never>?
    @Kept("FitItView.progressValue") private var progressValue = 0.0   // 0…1 for video fits; 0 means quick/unmeasured → animated bar
    @Kept("FitItView.errorText") private var errorText: String?
    @Kept("FitItView.keepsText") private var keepsText = false
    @Kept("FitItView.fitNote") private var fitNote: String?   // "smallest we could do" when a video can't reach the target
    @Kept("FitItView.fitInfo") private var fitInfo: String?   // "Full size kept · 4032 × 3024 · 88% quality"

    private var overQuota: Bool { !Usage.hasRoom("fitit", limit: Limits.freeFitPerDay) }

    /// Size targets to offer. A video can never reach the tiny photo-upload limits (50–500 KB), so
    /// those are hidden when the source is a video — don't offer a target that always fails.
    private var availablePresets: [(label: String, bytes: Int)] {
        if case .video = source { return SizeTarget.presets.filter { $0.bytes >= 1_000_000 } }
        return SizeTarget.presets
    }

    var body: some View {
        ToolPage(title: "Fit Under a Limit", subtitle: "Shrink a photo, video, or PDF to land just under the size limit you need.", working: working) {
            HowTo("fitit", [
                "Pick a photo or PDF that is too big to send.",
                "Choose the size it must come under, or type a custom limit.",
                "Fit It shrinks it just under the limit and keeps it sharp — then share.",
            ])
            ReclaimDoor()
            if source == nil {
                HStack(spacing: HandySpacing.s8) {
                    CameraButton(took: { t in
                        guard case .photo(let img) = t else { return }
                        reset(); originalID = nil
                        source = .image(img); sourceName = "Photo"; sourceBytes = img.jpegData(compressionQuality: 0.95)?.count ?? 0
                    }) { Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("tool-camera")
                    LinePhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) {
                        Label(L("From Photos"), systemImage: "photo.on.rectangle.angled").frame(maxWidth: .infinity)
                    }.secondaryButton()
                }
                Button { showFiles = true } label: { Label(L("From Files"), systemImage: "folder").frame(maxWidth: .infinity) }.secondaryButton()
                PickAnyFileButton(accepts: Self.kinds) { loadFile($0) }
                Text(L("Typical limits: email 25 MB, most portals 2 MB, government photo uploads 50–200 KB."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            } else {
                sourceCard
                targetPicker

                if !store.isPremium { QuotaChip(name: "fitit", limit: Limits.freeFitPerDay).environmentObject(store) }
                if overQuota { LimitReachedBanner(message: "You've used today's \(Limits.freeFitPerDay) free fits.") }

                Button { run() } label: {
                    Text(working ? (progressValue > 0 ? "Fitting… \(Int(progressValue * 100))%" : "Fitting…") : "Fit under \(SizeTarget.format(targetBytes))").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working || overQuota || targetBytes <= 0)
                if working { ToolProgressBar(value: progressValue > 0 ? progressValue : nil, label: "Working…"); StopJob { stop() } }

                HStack {
                    LinePhotosPicker(selection: $pickedItem, matching: .any(of: [.images, .videos])) { Label(L("Different photo/video"), systemImage: "photo") }.textButton()
                    Button { showFiles = true } label: { Label(L("From Files"), systemImage: "folder") }.textButton()
                    Spacer()
                }
            }

            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }

            if output != nil { resultCard }
            if source == nil { AlsoInThisTool(hub: "fitit") }
        }
        .keepsWork("FitItView", page: "fitit", title: "Fit Under a Limit", has: source != nil)
        .onChange(of: pickedItem) { _, item in loadPhotoItem(item) }
        .handoff("fitit") { p in
            reset(); originalID = nil
            if case .file(let d, let e) = p, ChainPayload.isPhoto(e), let img = BigPhoto.open(d) { source = .image(img); sourceName = "Photo"; sourceBytes = d.count }
            else if case .file(let d, let e) = p, e.lowercased() == "pdf" { source = .pdf(d); sourceName = "PDF"; sourceBytes = d.count }
            else if case .video(let u) = p { source = .video(u); sourceName = "Video"; sourceBytes = SizeTarget.fileSize(u) ?? 0 }
            else if let img = ToolHandoff.image(p) { source = .image(img); sourceName = "Photo"; sourceBytes = img.jpegData(compressionQuality: 0.95)?.count ?? 0 }
        }
        .onAppear { if Launch.sample, source == nil { let img = SampleAssets.photo(); source = .image(img); sourceName = "Sample photo"; sourceBytes = img.jpegData(compressionQuality: 0.95)?.count ?? 0; targetBytes = 200_000 } }
        .toolFiles(isPresented: $showFiles, accepts: Self.kinds) { loadFile($0) }
    }

    // MARK: pieces

    private var sourceCard: some View {
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: sourceIcon).font(.nunito(size: 22)).foregroundStyle(HandyColor.accent).frame(width: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(sourceName).font(HandyFont.bodyStrong).lineLimit(1)
                Text(L("Now \(SizeTarget.format(sourceBytes))")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Spacer()
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private var sourceIcon: String {
        switch source { case .image: return "photo"; case .video: return "film"; case .pdf: return "doc.fill"; case .none: return "questionmark" }
    }

    /// Where it's going — tap the place, the right limit is set for you.
    private var destinations: [(name: String, bytes: Int, icon: String)] {
        if case .video = source { return SizeTarget.destinations.filter { $0.bytes >= 1_000_000 } }
        return SizeTarget.destinations
    }

    private var targetPicker: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Where is it going?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(Array(destinations.enumerated()), id: \.offset) { _, d in
                    let on = targetBytes == d.bytes && customValue.isEmpty
                    Button { targetBytes = d.bytes; customValue = ""; errorText = nil } label: {
                        Label("\(L(d.name)) · \(SizeTarget.format(d.bytes))", systemImage: d.icon).font(HandyFont.caption)
                            .padding(.horizontal, 10).padding(.vertical, 7)
                            .background(on ? HandyColor.accent : HandyColor.surface, in: Capsule())
                            .foregroundStyle(on ? HandyColor.onAccent : HandyColor.textPrimary)
                            .overlay(Capsule().stroke(HandyColor.border, lineWidth: on ? 0 : 1))
                    }.buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            Text(L("Or the exact limit:")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, 4)
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(availablePresets, id: \.bytes) { p in
                    HChip(text: p.label, selected: targetBytes == p.bytes && customValue.isEmpty) { targetBytes = p.bytes; customValue = ""; errorText = nil }
                }
            }
            HStack(spacing: HandySpacing.s8) {
                TextField(L("Custom"), text: $customValue)
                    .keyboardType(.decimalPad)
                    .padding(HandySpacing.s12)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                    .onChange(of: customValue) { _, _ in applyCustom() }
                Segments(L("Unit"), selection: $customUnitMB) { Text(L("MB")).tag(true); Text(L("KB")).tag(false) }.frame(width: 120)
                    .onChange(of: customUnitMB) { _, _ in applyCustom() }
            }
        }
    }

    private var resultCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: fitNote == nil ? "checkmark.circle.fill" : "exclamationmark.circle.fill").foregroundStyle(fitNote == nil ? HandyColor.success : HandyColor.accent).font(.nunito(size: 22))
                VStack(alignment: .leading, spacing: 2) {
                    Text(fitNote == nil ? "Fits — \(SizeTarget.format(outputBytes))" : "Smallest — \(SizeTarget.format(outputBytes))").font(HandyFont.bodyStrong)
                    Text(L("Down from \(SizeTarget.format(sourceBytes)) · \(savingsText)")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    if let fitNote { Text(fitNote).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
                    if let fitInfo { Text(fitInfo).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
                Spacer()
            }
            if let previewKind { ResultPreview(kind: previewKind) }   // show the fitted result, don't just describe it
            if case .pdf = source {
                Text(L(keepsText ? "The words can still be selected and searched." : "To reach this size the pages became pictures, so the words can't be selected in the copy."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            shareButton
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    private var previewKind: ResultPreview.Kind? {
        switch output {
        case .data(let d, let ext) where ext == "pdf": return .pdfData(d)
        case .data(let d, _):                          return .imageData(d)
        case .file(let url):                           return .videoURL(url)
        case .none:                                    return nil
        }
    }

    private var savingsText: String {
        guard sourceBytes > 0 else { return "" }
        let pct = Int((1 - Double(outputBytes) / Double(sourceBytes)) * 100)
        return "\(max(0, pct))% smaller"
    }

    /// Fit It is for sending, so Share leads; Save sits beside it, and a photo or video from Photos can replace its big original.
    @ViewBuilder private var shareButton: some View {
        switch output {
        case .data(let d, let ext) where ext == "pdf":
            KeepShare([.data(d, name: "Fitted PDF", ext: "pdf")], lead: .share, tool: "Fit Under a Limit")
        case .data(let d, _):
            KeepShare([.data(d, name: "Fitted photo", ext: "jpg")], lead: .share, tool: "Fit Under a Limit", original: originalID, originalBytes: sourceBytes)
        case .file(let url):
            KeepShare(url, lead: .share, tool: "Fit Under a Limit", original: originalID, originalBytes: sourceBytes)
        case .none:
            EmptyView()
        }
    }

    // MARK: loading

    private func reset() { output = nil; outputBytes = 0; errorText = nil; fitNote = nil; fitInfo = nil }

    private func loadPhotoItem(_ item: PhotosPickerItem?) {
        guard let item else { return }
        reset()
        originalID = item.itemIdentifier
        Task {
            if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                if let movie = await item.loadMovie() {
                    await MainActor.run {
                        source = .video(movie.url); sourceName = "Video"; sourceBytes = SizeTarget.fileSize(movie.url) ?? 0
                        if targetBytes < 1_000_000 { targetBytes = 2_000_000 }   // a photo-size target can't fit a video
                    }
                }
            } else if let d = await item.loadData(), let img = BigPhoto.open(d) {
                await MainActor.run { source = .image(img); sourceName = "Photo"; sourceBytes = d.count }
            }
        }
    }

    private static let kinds: [UTType] = [.pdf, .image, .movie]
    /// A PDF, photo or video from Files, read off the main thread.
    private func loadFile(_ url: URL) {
        reset(); originalID = nil
        let name = url.lastPathComponent
        Task {
            let got = await offMain { () -> (source: Source?, bytes: Int, problem: String?) in
                let ok = url.startAccessingSecurityScopedResource()
                defer { if ok { url.stopAccessingSecurityScopedResource() } }
                let type = UTType(filenameExtension: url.pathExtension)
                if type?.conforms(to: .movie) == true { return (.video(url), SizeTarget.fileSize(url) ?? 0, nil) }
                let d = try? Data(contentsOf: url)
                if type?.conforms(to: .image) == true, let d, let img = BigPhoto.open(d) { return (.image(img), d.count, nil) }
                guard let d, PageImages(d) != nil else { return (nil, 0, PDFOpen.problem(d)) }
                return (.pdf(d), d.count, nil)
            }
            source = got.source; sourceBytes = got.bytes; errorText = got.problem
            if source != nil { sourceName = name }
            if case .video = source, targetBytes < 1_000_000 { targetBytes = 2_000_000 }
        }
    }

    private func applyCustom() {
        let cleaned = customValue.replacingOccurrences(of: ",", with: ".")
        guard let v = Double(cleaned), v > 0 else { return }
        targetBytes = Int(v * (customUnitMB ? 1_000_000 : 1_000))
        errorText = nil
    }

    // MARK: run

    /// Stop: the page is free at once and what was picked stays; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progressValue = 0; HandyHaptics.light() }

    private func run() {
        guard let source else { return }
        guard Usage.hasRoom("fitit", limit: Limits.freeFitPerDay) else { return }   // gate only — charge on success
        working = true; progressValue = 0; errorText = nil; fitNote = nil; fitInfo = nil; output = nil
        let target = targetBytes
        runTask = Task { @MainActor in
            defer { if !Task.isCancelled { working = false } }
            switch source {
            case .image(let img):
                let box = UncheckedImage(img)
                guard let f = await offMain({ SizeTarget.imageFit(box.image, targetBytes: target) }) else { if Task.isCancelled { return };  errorText = "Couldn't get this photo under \(SizeTarget.format(target)) without ruining it. Try a slightly larger limit."; return }
                if Task.isCancelled { return }
                output = .data(f.data, ext: "jpg"); outputBytes = f.data.count
                let full = Int(img.size.width * img.scale) == f.width || Int(img.size.height * img.scale) == f.height
                fitInfo = "\(full ? L("Full size kept") : L("Resized to fit")) · \(f.width) × \(f.height) · \(Int(f.quality * 100))% \(L("quality"))"
            case .pdf(let data):
                guard let d = await SizeTarget.pdf(data, targetBytes: target) else { if Task.isCancelled { return };  errorText = "Couldn't get this PDF under \(SizeTarget.format(target)). Try a larger limit or fewer pages."; return }
                if Task.isCancelled { return }
                keepsText = await offMain { PDFSearchable.hasText(d) }
                output = .data(d, ext: "pdf"); outputBytes = d.count
            case .video(let url):
                // Best-effort: always hand back the smallest we can make, and say so if it's still over.
                guard let r = await SizeTarget.videoBestEffort(url: url, targetBytes: target, progress: { f in Task { @MainActor in progressValue = f } }) else { if Task.isCancelled { return };  errorText = "Couldn't process this video — it may be DRM-protected or damaged."; return }
                if Task.isCancelled { return }
                output = .file(r.url); outputBytes = SizeTarget.fileSize(r.url) ?? 0
                if !r.fits { fitNote = "Smallest without wrecking it. To get under \(SizeTarget.format(target)), trim it shorter first." }
            }
            _ = Usage.use("fitit", limit: Limits.freeFitPerDay)   // only now, on a real result
            HandyHaptics.success()
        }
    }
}


/// Lets a picture cross into a background task (it is only read there).
struct UncheckedImage: @unchecked Sendable { let image: UIImage; init(_ i: UIImage) { image = i } }
