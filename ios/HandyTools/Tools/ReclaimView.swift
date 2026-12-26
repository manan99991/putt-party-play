import SwiftUI
import Photos
import AVKit
import QuickLookThumbnailing

/// Free up space (bulk) — Part A, the iOS mirror of the Android `ReclaimScreen`. Scans photos AND videos together,
/// pre-picks the biggest (Biggest 20 by default, Biggest 50, Pick all, or swipe to multi-select), shrinks the whole
/// batch with the frame-checked `Shrinker` (the run carries on if you leave and notifies when it's done, via
/// `Completion.run`), previews each before→after, totals the GB reclaimed through the pure `Reclaim` engine, then on
/// one tap keeps the smaller copies and moves the originals to Photos' Recently Deleted (30 days, never a hard delete,
/// with the app's "nothing is gone for good" notice). Reachable from Shrink Photos/Videos, Fit Under a Limit, Format
/// Fixer and Cleaner via `.openTool` → "reclaim", and from the tool catalog directly.
struct ReclaimView: View {
    /// One scanned candidate plus whether it's a video — the list mixes both, so each row carries its own kind.
    struct Item: Identifiable, Equatable {
        /// A photo or video in Photos, or (25 Dec, Manan: many videos and files in one go) a big file in Tenzy's files or a folder added.
        var candidate: Shrinker.Candidate? = nil
        var file: FileSpace.Item? = nil
        let isVideo: Bool
        init(candidate: Shrinker.Candidate, isVideo: Bool) { self.candidate = candidate; self.isVideo = isVideo }
        init(file: FileSpace.Item) { self.file = file; isVideo = file.kind == .video }
        var id: String { candidate?.id ?? file?.id ?? "" }
        var bytes: Int { candidate?.bytes ?? file?.bytes ?? 0 }
    }

    enum Stage { case start, scanning, picking, working, results, done }
    @Environment(\.startAgain) private var startAgain
    @State private var stage: Stage = .start
    @State private var scanned = 0
    @State private var found: [Item] = []
    @State private var only = 0          // 0 both, 1 videos, 2 photos
    @State private var strength = VideoStrength.same
    private var shown: [Item] { only == 0 ? found : found.filter { $0.isVideo == (only == 1) } }
    @State private var picked = Set<String>()
    @State private var made: [Shrinker.Made] = []
    @State private var skipped = 0
    @State private var progress = 0.0
    @State private var current = 0
    @State private var thumbs: [String: UIImage] = [:]
    @State private var note: String?
    @State private var freed = 0
    @State private var keptBoth = 0
    @State private var playing: URL?
    @State private var looking: Shrinker.Made?
    @State private var noAccess = false
    @State private var limited = false
    @State private var job: Task<Void, Never>?
    // 25 Dec: free space before/after, a byte-based time left, results as each item lands, Keep at any time, resume.
    @State private var freeBefore: Int64 = 0
    @State private var freeNow: Int64 = 0
    @State private var startedAt = Date()
    @State private var totalBytes = 0
    @State private var leftLine = ""
    @State private var kept = Set<String>()
    @State private var comparing: Shrinker.Made?
    @State private var resumable: ReclaimRun.State?
    @State private var keeping = false
    @State private var fileMade: [String: FileSpace.Made] = [:]
    /// Items that got no smaller copy, with the reason shown on their row.
    @State private var left: [String] = []
    /// How long the last run took, start to end (shown to UI tests, which time the same run in front and in the background).
    @State private var took: Double = 0
    private var fileRoots: [URL] { [FileSpace.own] + FileSpace.folders() }

    var body: some View {
        ToolPage(title: "Free up space",
                 subtitle: "Shrink the biggest photos and videos in one batch — same picture, space back.",
                 working: stage == .working) {
            HowTo("reclaim", [
                "Tap Find the biggest — your largest photos and videos come first.",
                "Keep the Biggest 20, choose Biggest 50 or Pick all, or swipe to pick your own.",
                "Tap Shrink. It carries on if you leave and tells you when it's done.",
                "Look at each before and after, then tap Keep — iPhone moves the originals to Recently Deleted for 30 days.",
            ])
            // Beyond Photos: big videos, PDFs and recordings in Tenzy's own files and in folders added.
            if stage == .start || stage == .done {
                NavigationLink { FileSpaceView() } label: { Label(L("Files too: PDFs, recordings, videos in folders"), systemImage: "folder").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("reclaim-files")
            }
            switch stage {
            case .start: start
            case .scanning: scanningCard
            case .picking: picking
            case .working: working
            case .results: results
            case .done: doneCard
            }
            if Launch.uitest, took > 0 { Text(verbatim: String(format: "%.1f", took)).font(.system(size: 1)).opacity(0.01).accessibilityIdentifier("reclaim-took") }
            if let note { Label(L(note), systemImage: "info.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
        }
        .sheet(item: Binding(get: { playing.map { ReclaimPlay(url: $0) } }, set: { playing = $0?.url })) { MediaPlayerSheet(url: $0.url) }
        .sheet(item: $looking) { m in PhotoCompare(made: m) }
        .sheet(item: $comparing) { m in VideoSideBySide(made: m, originalFile: fileMade[m.id]?.item.url, roots: fileRoots) }
        .onAppear {
            Task { @MainActor in freeNow = await OffPool.run { ReclaimRun.freeBytes() } }
            if stage == .start, job == nil { resumable = ReclaimRun.unfinished }
        }
        .onDisappear { if stage != .working { job?.cancel() } }
    }

    // MARK: Stages

    private var start: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L("Scan your phone for the biggest photos and videos, shrink a whole batch at once without losing the picture, and get the space back. You see every before and after first, and the originals go to Recently Deleted in Photos for 30 days — nothing is deleted for good."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            freeLine
            if let r = resumable {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Label(L("Your last run stopped part way."), systemImage: "arrow.uturn.forward.circle.fill").font(HandyFont.bodyStrong)
                    Text(String(format: L("%d ready to review, %d still to do."), r.done.filter { !r.kept.contains($0.id) }.count, r.todo.count))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Button { resume(r) } label: { Label(L("Carry on where it stopped"), systemImage: "play.fill").frame(maxWidth: .infinity) }
                        .primaryButton().accessibilityIdentifier("reclaim-resume")
                    Button(L("Start fresh")) { discardSaved(r); resumable = nil }.compactButton()
                }
                .padding(HandySpacing.s12)
                .background(HandyColor.accentSoft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            Button { find() } label: { Label(L("Find the biggest photos & videos"), systemImage: "magnifyingglass").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("reclaim-find")
            if noAccess {
                Text(L("Tenzy needs access to your Photos to find and shrink them.")).font(HandyFont.caption).foregroundStyle(HandyColor.amber)
                if let u = URL(string: UIApplication.openSettingsURLString) { Link(L("Open Settings"), destination: u).font(HandyFont.bodyStrong) }
            }
        }
        .cardStyle()
    }

    private var scanningCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                ProgressView()
                Text(L("Looking through your photos and videos…")).font(HandyFont.bodyStrong)
            }
            Text(scanned > 0 ? "\(L("Checked")) \(scanned)…" : L("Starting…"))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                .accessibilityIdentifier("reclaim-scanning")
        }
        .cardStyle()
    }

    private var picking: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if found.isEmpty {
                Label(L("Nothing big enough to shrink — your photos and videos are already small."),
                      systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Look again")) { find() }.compactButton()
            } else {
                HStack {
                    Text("\(shown.count) \(L("items")) · \(Shrinker.size(shown.reduce(0) { $0 + $1.bytes })) \(L("in all"))").font(HandyFont.bodyStrong)
                    Spacer()
                }
                if found.contains(where: \.isVideo), found.contains(where: { !$0.isVideo }) {
                    Segments(L("Show"), selection: $only) { Text(L("All")).tag(0); Text(L("Videos")).tag(1); Text(L("Photos")).tag(2) }
                        .accessibilityIdentifier("reclaim-only").onChange(of: only) { _, _ in pickBiggest(20) }
                }
                // The one-tap picks and the Shrink button sit right here, above the long list, so a 200-item scan never
                // buries the controls (the lesson from Shrink Videos, 11 Dec).
                HStack(spacing: HandySpacing.s8) {
                    chip("Biggest 20", on: isBiggest(20)) { pickBiggest(20) }.accessibilityIdentifier("reclaim-biggest20")
                    chip("Biggest 50", on: isBiggest(50)) { pickBiggest(50) }.accessibilityIdentifier("reclaim-biggest50")
                    Button(L(picked.count == shown.count ? "Pick none" : "Pick all")) { picked = picked.count == shown.count ? [] : Set(shown.map(\.id)) }
                        .font(HandyFont.caption.weight(.semibold)).frame(minHeight: 44)
                }
                Text("\(picked.count) \(L("picked")) · \(Shrinker.size(shown.filter { picked.contains($0.id) }.reduce(0) { $0 + $1.bytes }))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if shown.contains(where: { $0.isVideo && picked.contains($0.id) }) { StrengthPicker(strength: $strength, bytes: shown.filter { $0.isVideo && picked.contains($0.id) }.reduce(0) { $0 + $1.bytes }) }
                shrinkButton
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    ForEach(shown) { it in
                        Button { if picked.contains(it.id) { picked.remove(it.id) } else { picked.insert(it.id) } } label: {
                            HStack(spacing: HandySpacing.s12) {
                                Image(systemName: picked.contains(it.id) ? "checkmark.circle.fill" : "circle").font(.title3).foregroundStyle(HandyColor.accent)
                                thumb(it.id)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(Shrinker.size(it.bytes)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                    Text(line(it)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                                }
                                Spacer(minLength: 0)
                            }
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("reclaim-pick")
                        .accessibilityValue(picked.contains(it.id) ? "picked" : "not picked")
                        .swipeCell(it.id, in: "reclaim-list")
                    }
                }
                .swipeToSelect(shown.map(\.id), selected: $picked, in: "reclaim-list")
                Text(L("Tip: swipe across the list to pick several at once.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .cardStyle()
    }

    private func chip(_ title: String, on: Bool, _ tap: @escaping () -> Void) -> some View {
        Button(L(title)) { tap() }
            .font(HandyFont.caption.weight(.semibold))
            .padding(.horizontal, HandySpacing.s12).frame(minHeight: 44)
            .background(on ? HandyColor.accent.opacity(0.18) : HandyColor.surface, in: Capsule())
            .foregroundStyle(on ? HandyColor.accent : HandyColor.textPrimary)
    }

    private var shrinkButton: some View {
        Button { run() } label: { Label("\(L("Shrink")) \(picked.count)", systemImage: "arrow.down.right.and.arrow.up.left").frame(maxWidth: .infinity) }
            .primaryButton().disabled(picked.isEmpty).accessibilityIdentifier("reclaim-run")
    }

    @ViewBuilder private var working: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            ToolProgressBar(value: progress, label: String(format: L("%d of %d done"), made.count + skipped, max(1, totalCount)), showsTime: false)
            HStack {
                Label(leftLine.isEmpty ? L("Working out the time left…") : leftLine, systemImage: "clock").font(HandyFont.caption.weight(.semibold))
                    .accessibilityIdentifier("reclaim-eta")
                Spacer()
                Text(String(format: L("%@ of %@"), Shrinker.size(Int(progress * Double(totalBytes))), Shrinker.size(totalBytes)))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            Text(L("It carries on if you leave Tenzy, at the same speed, and tells you when it's done. Each finished one is saved, so nothing is lost if it stops."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button(L("Stop")) { job?.cancel() }.compactButton()
        }
        .cardStyle()
        if !made.isEmpty { liveResults }
    }

    private var totalCount: Int { made.count + skipped + pending }
    @State private var pending = 0

    /// Results as they land: each one can be compared and kept now, while the rest are still being made.
    private var liveResults: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            let ready = made.filter { $0.keepNew && !kept.contains($0.id) }
            Text(String(format: L("Ready so far: %@ back"), Reclaim.human(Reclaim.summary(outcomes(ready)).reclaimed))).font(HandyFont.bodyStrong)
                .accessibilityIdentifier("reclaim-live")
            ForEach($made) { $m in row($m) }
            ForEach(left, id: \.self) { id in
                HStack(spacing: HandySpacing.s12) {
                    thumb(id)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L("Left as it is")).font(HandyFont.bodyStrong)
                        Text(L(Shrinker.why[id] ?? FileSpace.whyFor[id] ?? "A smaller copy would look different or save too little")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                }
                .padding(HandySpacing.s12).background(HandyColor.surface.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .accessibilityIdentifier("reclaim-left")
            }
            if !ready.isEmpty {
                Button { Task { await keep(ready) } } label: {
                    Label(String(format: L("Keep these %d now"), ready.count), systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .primaryButton().disabled(keeping).accessibilityIdentifier("reclaim-keep-now")
            }
        }
        .cardStyle()
    }

    /// One result: its picture, the sizes, a side-by-side look, and keep new or keep original.
    @ViewBuilder private func row(_ m: Binding<Shrinker.Made>) -> some View {
        let it = m.wrappedValue
        let isVid = found.first { $0.id == it.id }?.isVideo ?? ["mov", "mp4", "m4v"].contains(it.file.pathExtension.lowercased())
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s12) {
                Button { if isVid { comparing = it } else if fileMade[it.id] == nil { looking = it } else { playing = it.file } } label: {
                    ZStack { thumb(it.id); Image(systemName: "rectangle.split.2x1.fill").font(.title3).foregroundStyle(.white).shadow(radius: 3) }
                }
                .buttonStyle(.plain).accessibilityLabel(L("Compare with the original")).accessibilityIdentifier("reclaim-preview")
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(Shrinker.size(it.before)) → \(Shrinker.size(it.after))").font(HandyFont.bodyStrong)
                    Text(it.savingLine).font(HandyFont.caption).foregroundStyle(HandyColor.success).lineLimit(1)
                    if let t = it.newType { Text(String(format: L("Won't shrink as PNG. Pick Keep new to save it as %@."), t)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                }
                Spacer(minLength: 0)
                if kept.contains(it.id) { Label(L("Kept"), systemImage: "checkmark.circle.fill").font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.success) }
            }
            if !kept.contains(it.id) {
                Segments("", selection: m.keepNew) {
                    Text(L("Keep new")).tag(true)
                    Text(L("Keep original")).tag(false)
                }.accessibilityIdentifier("reclaim-keep")
            }
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private var freeLine: some View {
        Label(String(format: L("Free on this phone: %@"), Shrinker.size(Int(freeNow))), systemImage: "internaldrive")
            .font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary).accessibilityIdentifier("reclaim-free")
    }

    private var results: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            let total = Reclaim.summary(outcomes(made.filter { $0.keepNew && !kept.contains($0.id) }))
            Text(made.isEmpty ? L("None of these could get smaller without a visible change, so they're left as they are.")
                              : String(format: L("You'll get back %@."), Reclaim.human(total.reclaimed)))
                .font(HandyFont.title).fixedSize(horizontal: false, vertical: true)
            if skipped > 0 {
                Text("\(skipped) \(L("left as they are — smaller copies would have looked different, lost something or saved too little."))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            ForEach($made) { $m in row($m) }
            let ready = made.filter { $0.keepNew && !kept.contains($0.id) }
            if !ready.isEmpty {
                Button { Task { await keep(ready) } } label: {
                    Label("\(L("Keep")) \(ready.count) \(L("smaller copies"))", systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .primaryButton().disabled(keeping).accessibilityIdentifier("reclaim-keep-all")
                Text(L("The new copies go into Photos with the same date and place. iPhone then asks to delete the originals — they wait in Recently Deleted for 30 days."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            Button(L("Start over")) { reset(); startAgain?() }.compactButton()
        }
        .cardStyle()
    }

    private var doneCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if freed > 0 {
                Label(String(format: L("Done — %@ reclaimed."), Reclaim.human(freed)), systemImage: "checkmark.seal.fill")
                    .font(HandyFont.title).foregroundStyle(HandyColor.success)
                HStack(spacing: HandySpacing.s12) {
                    VStack(alignment: .leading) { Text(L("Free before")).font(HandyFont.micro); Text(Shrinker.size(Int(freeBefore))).font(HandyFont.bodyStrong) }
                    Image(systemName: "arrow.right")
                    VStack(alignment: .leading) { Text(L("Free now")).font(HandyFont.micro); Text(Shrinker.size(Int(freeNow))).font(HandyFont.bodyStrong) }
                }
                .accessibilityElement(children: .combine).accessibilityIdentifier("reclaim-before-after")
                Text(L("The originals are in Recently Deleted in Photos for 30 days, so you can get them back. Space is freed when Recently Deleted is emptied."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("reclaim-honest")
            } else {
                Label(L("Your originals were kept."), systemImage: "info.circle.fill").font(HandyFont.bodyStrong)
                if keptBoth > 0 {
                    Text(L("The smaller copies are in Photos too, next to them — delete either one in Photos."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
            Button { reset(); find() } label: { Label(L("Free up more"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton()
        }
        .cardStyle()
    }

    // MARK: Pieces

    private func thumb(_ id: String) -> some View {
        Group {
            if let t = thumbs[id] { Image(uiImage: t).resizable().scaledToFill() } else { HandyColor.surface }
        }
        .frame(width: 56, height: 56).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .task { await loadThumb(id) }
    }

    private func line(_ it: Item) -> String {
        if let f = it.file { return [L("File"), f.url.lastPathComponent].joined(separator: " · ") }
        guard let c = it.candidate else { return "" }
        let when = c.asset.creationDate?.formatted(date: .abbreviated, time: .omitted) ?? ""
        let kind = L(it.isVideo ? "Video" : "Photo")
        let detail = it.isVideo ? GeoFormat.duration(c.seconds) : "\(c.asset.pixelWidth)×\(c.asset.pixelHeight)"
        return [kind, when, detail].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func loadThumb(_ id: String) async {
        guard thumbs[id] == nil else { return }
        if id.hasPrefix("/") {
            // A file: Quick Look draws its first page or frame.
            let r = QLThumbnailGenerator.Request(fileAt: URL(fileURLWithPath: id), size: CGSize(width: 80, height: 80), scale: 2, representationTypes: .thumbnail)
            if let t = try? await QLThumbnailGenerator.shared.generateBestRepresentation(for: r) { thumbs[id] = t.uiImage }
            return
        }
        guard let a = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return }
        if let img = await PhotoFetch.picture(a, size: CGSize(width: 160, height: 160), fill: true) { thumbs[id] = img }
    }

    private func outcomes(_ ms: [Shrinker.Made]) -> [Reclaim.Outcome] {
        ms.map { Reclaim.Outcome(id: $0.id, before: $0.before, after: $0.after, qualityDb: $0.worstDB, isVideo: $0.file.pathExtension.lowercased() == "mp4") }
    }

    private func isBiggest(_ n: Int) -> Bool {
        let want = Set(shown.prefix(n).map(\.id))
        return !want.isEmpty && picked == want
    }

    // MARK: Work

    private func find() {
        note = nil
        PHPhotoLibrary.requestAuthorization(for: .readWrite) { s in
            DispatchQueue.main.async {
                guard s == .authorized || s == .limited else { noAccess = true; return }
                noAccess = false
                scanned = 0
                stage = .scanning   // show progress the instant they tap; never a dead button
                Task.detached(priority: .userInitiated) {
                    // UI tests: a real heavy clip goes into the library first, so the whole run is proven on a real file.
                    if Launch.uitest, Launch.args.contains("-seedheavyvideo") { await SmartRunsView.seedHeavyVideo() }
                    let photos = Shrinker.candidates(.photos) { n in Task { @MainActor in scanned = n } }
                    let videos = Shrinker.candidates(.videos) { n in Task { @MainActor in scanned = photos.count + n } }
                    // Merge and order with the SAME pure engine the Android screen uses, so the pick is identical and tested.
                    let order = Reclaim.biggest(photos: photos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: false) },
                                                videos: videos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: true) },
                                                n: photos.count + videos.count)
                    var byID: [String: Item] = [:]
                    photos.forEach { byID[$0.id] = Item(candidate: $0, isVideo: false) }
                    videos.forEach { byID[$0.id] = Item(candidate: $0, isVideo: true) }
                    // Big files too (videos, PDFs, recordings in Tenzy's files and folders added), in the same batch, biggest first.
                    let roots = await MainActor.run { fileRoots }
                    let files = FileSpace.scan(roots).filter { $0.kind != .old }.map { Item(file: $0) }
                    let list = ReclaimRun.order(order.compactMap { byID[$0.id] } + files) { $0.bytes }
                    let big = Set(Reclaim.biggest(photos: photos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: false) },
                                                  videos: videos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: true) },
                                                  n: 20).map(\.id))
                    await MainActor.run {
                        found = list; picked = big; stage = .picking; note = Shrinker.leftNote([.photos, .videos])
                        if s == .limited { note = "Tenzy can only see the photos you chose. Allow full access in Settings to find everything." }
                    }
                }
            }
        }
    }

    private func pickBiggest(_ n: Int) { picked = Set(shown.prefix(n).map(\.id)) }

    private func run() {
        let chosen = ReclaimRun.order(found.filter { picked.contains($0.id) }) { $0.bytes }
        let state = ReclaimRun.State(todo: chosen.map(\.id), bytes: Dictionary(chosen.map { ($0.id, $0.bytes) }, uniquingKeysWith: { a, _ in a }),
                                     done: [], skipped: [], strength: strength.rawValue, started: Date())
        ReclaimRun.save(state)
        made = []; skipped = 0; kept = []; left = []
        freeBefore = ReclaimRun.freeBytes()
        go(chosen)
    }

    /// Runs the given items (biggest first), two or three at once. Each one lands on the screen and is saved the moment it's done.
    private func go(_ chosen: [Item]) {
        stage = .working; current = 0; progress = 0; pending = chosen.count; startedAt = Date(); leftLine = ""
        totalBytes = chosen.reduce(0) { $0 + $1.bytes }
        let how = strength, total = Double(max(1, totalBytes)), roots = fileRoots
        let lanes = ReclaimRun.atOnce(lowPower: ProcessInfo.processInfo.isLowPowerModeEnabled, thermal: ProcessInfo.processInfo.thermalState, cores: ProcessInfo.processInfo.activeProcessorCount)
        job = Task {
            let out: [Shrinker.Made] = await Completion.run("Free up gigabytes",
                                                            ok: { !$0.isEmpty },
                                                            body: { (r: [Shrinker.Made]) in r.isEmpty ? L("Nothing could get smaller without a visible change.") : String(format: L("%@ ready to save — tap to choose what to keep."), Reclaim.human(Reclaim.summary(outcomes(r)).reclaimed)) },
                                                            open: "reclaim") {
                let out = await BatchRun.run(chosen, atOnce: lanes, weight: { Double($0.bytes) },
                                             report: { p, n in Task { @MainActor in
                                                 JobLive.report(p); progress = max(progress, p); current = min(chosen.count - 1, max(current, n))
                                                 leftLine = ReclaimRun.leftLine(ReclaimRun.secondsLeft(doneBytes: progress * total, totalBytes: total, elapsed: Date().timeIntervalSince(startedAt)))
                                             } }) { it, part in
                    var r: Shrinker.Made?
                    if let f = it.file {
                        let m0 = await FileSpace.shrink(f, roots: roots, progress: part)
                        if m0 == nil { FileSpace.whyFor[f.id] = FileSpace.why.isEmpty ? nil : FileSpace.why }
                        if let m = m0 {
                            r = Shrinker.Made(id: f.id, file: m.copy, before: f.bytes, after: m.after, worstDB: Reclaim.samePictureDB)
                            await MainActor.run { fileMade[f.id] = m }
                        }
                    } else if let c = it.candidate {
                        r = it.isVideo ? await Shrinker.video(c, strength: how, progress: part) : await Shrinker.photo(c)
                    }
                    // Saved at once, so a stopped run carries on from here; and shown at once, so it can be kept now.
                    ReclaimRun.update { ReclaimRun.finish($0, id: it.id, made: r.map { ReclaimRun.Done(id: $0.id, file: $0.file.path, before: $0.before, after: $0.after, worstDB: $0.worstDB, isVideo: it.isVideo) }) }
                    await MainActor.run { pending -= 1; if let r { made.append(r) } else { skipped += 1; left.append(it.id) } }
                    return r
                }
                return out.compactMap { $0 }
            }
            await MainActor.run {
                _ = out
                took = Date().timeIntervalSince(startedAt)
                progress = 1; stage = .results; freeNow = ReclaimRun.freeBytes()
                if !made.isEmpty { finishIfDecided() }
                if Task.isCancelled { note = "Stopped. Here's what was finished — tap Carry on next time to do the rest." }
            }
        }
    }

    /// Picks a stopped run up again: its finished ones come back for review, and only the rest are made.
    private func resume(_ r: ReclaimRun.State) {
        resumable = nil
        strength = VideoStrength(rawValue: r.strength) ?? .same
        kept = Set(r.kept); freeBefore = ReclaimRun.freeBytes()
        made = r.done.filter { !r.kept.contains($0.id) && FileManager.default.fileExists(atPath: $0.file) }
            .map { Shrinker.Made(id: $0.id, file: URL(fileURLWithPath: $0.file), before: $0.before, after: $0.after, worstDB: $0.worstDB) }
        skipped = r.skipped.count
        var items: [Item] = []
        let fetched = PHAsset.fetchAssets(withLocalIdentifiers: r.todo, options: nil)
        var byID: [String: PHAsset] = [:]
        fetched.enumerateObjects { a, _, _ in byID[a.localIdentifier] = a }
        let fileIDs = Set((r.todo + r.done.map(\.id)).filter { $0.hasPrefix("/") })
        let files = fileIDs.isEmpty ? [:] : Dictionary(FileSpace.scan(fileRoots).filter { fileIDs.contains($0.id) }.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        for d in r.done where !r.kept.contains(d.id) { if let f = files[d.id], FileManager.default.fileExists(atPath: d.file) { fileMade[d.id] = FileSpace.Made(item: f, copy: URL(fileURLWithPath: d.file), after: d.after, note: "") } }
        made.removeAll { $0.id.hasPrefix("/") && fileMade[$0.id] == nil }
        for id in r.todo { if let f = files[id] { items.append(Item(file: f)); continue }; if let a = byID[id] { items.append(Item(candidate: Shrinker.Candidate(asset: a, bytes: r.bytes[id] ?? Shrinker.bytes(a)), isVideo: a.mediaType == .video)) } }
        found = items + found.filter { f in !items.contains { $0.id == f.id } }
        picked = Set(items.map(\.id))
        if items.isEmpty { stage = .results; return }
        go(ReclaimRun.order(items) { $0.bytes })
    }

    private func discardSaved(_ r: ReclaimRun.State) {
        for d in r.done where !r.kept.contains(d.id) { try? FileManager.default.removeItem(atPath: d.file) }
        ReclaimRun.clear()
    }

    /// Keeps the given smaller copies (any time, even while the rest are still being made). The originals go to Recently Deleted.
    @MainActor private func keep(_ these: [Shrinker.Made]) async {
        keeping = true; defer { keeping = false }
        // Files: the copy goes next to the original, and the original to Files' Recently Deleted (or Tenzy's bin for 30 days).
        let files = these.compactMap { m in fileMade[m.id].map { f -> FileSpace.Made in var x = f; x.keep = true; return x } }
        if !files.isEmpty {
            let o = FileSpace.keep(files, roots: fileRoots)
            let done = files.prefix(o.kept).map(\.id)
            for id in files.map(\.id) where !(FileManager.default.fileExists(atPath: id)) || done.contains(id) { kept.insert(id) }
            freed += o.freed
            if o.kept > 0 { DeletedNote.show(.app) }
        }
        let media = these.filter { fileMade[$0.id] == nil }
        if media.isEmpty { freeNow = ReclaimRun.freeBytes(); HandyHaptics.success(); finishIfDecided(); return }
        let r = await Shrinker.keep(media)
        freeNow = ReclaimRun.freeBytes()
        if r.kept == 0 && !r.deleted { note = "Photos didn't take the new copies, so nothing changed. Try again."; return }
        if r.deleted {
            for m in media { kept.insert(m.id) }
            ReclaimRun.update { var s = $0; s.kept = Array(Set(s.kept).union(media.map(\.id))); return s }
            freed += r.freed
        } else { keptBoth += r.kept }
        HandyHaptics.success()
        // Everything finished is decided and nothing is still running: done.
        finishIfDecided()
    }

    /// Everything finished is decided and nothing is still running: the done card, with free space before and after.
    private func finishIfDecided() {
        if stage == .results, !made.contains(where: { $0.keepNew && !kept.contains($0.id) }) { ReclaimRun.clear(); stage = .done }
    }

    private func reset() {
        for m in made where !kept.contains(m.id) { try? FileManager.default.removeItem(at: m.file) }
        made = []; found = []; picked = []; only = 0; freed = 0; keptBoth = 0; note = nil; kept = []; took = 0; stage = .start
        ReclaimRun.clear()
    }
}

private struct ReclaimPlay: Identifiable { let url: URL; var id: String { url.path } }

/// The shared "door" into Free up space, placed in Shrink Photos/Videos, Fit Under a Limit, Format Fixer and Cleaner —
/// the exact mirror of the Android `HSecondaryButton("Free up space in bulk (photos + videos)")` on those screens.
struct ReclaimDoor: View {
    var body: some View {
        Button(L("Free up space in bulk (photos + videos)")) {
            NotificationCenter.default.post(name: .openTool, object: "reclaim")
        }
        .secondaryButton()
        .accessibilityIdentifier("reclaim-door")
    }
}

/// The reduced video next to its original, playing in step (25 Dec, Manan): see both before the new one takes its place.
/// One play button runs both from the same moment; scrubbing one moves the other.
struct VideoSideBySide: View {
    let made: Shrinker.Made
    /// A file's original (Files too); nil for a video in Photos.
    var originalFile: URL? = nil
    var roots: [URL] = []
    @Environment(\.dismiss) private var dismiss
    @State private var original: AVPlayer?
    @State private var opened: [URL] = []
    @State private var smaller: AVPlayer?
    @State private var playing = false

    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s12) {
                HStack(spacing: 8) {
                    side(original, title: "\(L("Original")) · \(Shrinker.size(made.before))", id: "compare-original")
                    side(smaller, title: "\(L("New")) · \(Shrinker.size(made.after))", id: "compare-new")
                }
                .frame(maxHeight: .infinity)
                Text(made.savingLine).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button { toggle() } label: { Label(L(playing ? "Pause both" : "Play both"), systemImage: playing ? "pause.fill" : "play.fill").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(original == nil || smaller == nil).accessibilityIdentifier("compare-play")
            }
            .padding(HandySpacing.gutter)
            .background(Ground())
            .navigationTitle(L("Compare"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() }.accessibilityIdentifier("compare-done") } }
        }
        .task {
            smaller = AVPlayer(url: made.file); smaller?.isMuted = true
            if let f = originalFile {
                opened = roots.filter { $0.startAccessingSecurityScopedResource() }
                original = AVPlayer(url: f)
            } else if let a = PHAsset.fetchAssets(withLocalIdentifiers: [made.id], options: nil).firstObject, let v = await PhotoFetch.video(a) {
                original = AVPlayer(playerItem: AVPlayerItem(asset: v))
            }
        }
        .onDisappear { original?.pause(); smaller?.pause(); opened.forEach { $0.stopAccessingSecurityScopedResource() } }
    }

    private func side(_ p: AVPlayer?, title: String, id: String) -> some View {
        VStack(spacing: 4) {
            Group { if let p { VideoPlayer(player: p) } else { ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity) } }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(title).font(HandyFont.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .accessibilityIdentifier(id)
    }

    private func toggle() {
        guard let o = original, let s = smaller else { return }
        if playing { o.pause(); s.pause() } else {
            s.seek(to: o.currentTime(), toleranceBefore: .zero, toleranceAfter: .zero)
            o.play(); s.play()
        }
        playing.toggle()
    }
}
