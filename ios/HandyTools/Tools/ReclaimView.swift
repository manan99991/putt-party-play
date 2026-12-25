import SwiftUI
import Photos
import AVKit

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
        let candidate: Shrinker.Candidate
        let isVideo: Bool
        var id: String { candidate.id }
        var bytes: Int { candidate.bytes }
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
            if let note { Label(L(note), systemImage: "info.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
        }
        .sheet(item: Binding(get: { playing.map { ReclaimPlay(url: $0) } }, set: { playing = $0?.url })) { MediaPlayerSheet(url: $0.url) }
        .sheet(item: $looking) { m in PhotoCompare(made: m) }
        .onDisappear { if stage != .working { job?.cancel() } }
    }

    // MARK: Stages

    private var start: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L("Scan your phone for the biggest photos and videos, shrink a whole batch at once without losing the picture, and get the space back. You see every before and after first, and the originals go to Recently Deleted in Photos for 30 days — nothing is deleted for good."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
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

    private var working: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            ToolProgressBar(value: progress, label: "\(L("Item")) \(min(current + 1, picked.count)) \(L("of")) \(picked.count)")
            Text(L("Keep Tenzy open for the fastest result. If you leave, it carries on as long as iPhone allows and tells you when it's done."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button(L("Stop")) { job?.cancel() }.compactButton()
        }
        .cardStyle()
    }

    private var results: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            let total = Reclaim.summary(outcomes(made.filter(\.keepNew)))
            Text(made.isEmpty ? L("None of these could get smaller without a visible change, so they're left as they are.")
                              : String(format: L("You'll get back %@."), Reclaim.human(total.reclaimed)))
                .font(HandyFont.title).fixedSize(horizontal: false, vertical: true)
            if skipped > 0 {
                Text("\(skipped) \(L("left as they are — smaller copies would have looked different, lost something or saved too little."))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            ForEach($made) { $m in
                let isVid = found.first { $0.id == m.id }?.isVideo ?? false
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    HStack(spacing: HandySpacing.s12) {
                        Button { if isVid { playing = m.file } else { looking = m } } label: {
                            ZStack { thumb(m.id); Image(systemName: isVid ? "play.circle.fill" : "eye.circle.fill").font(.title2).foregroundStyle(.white).shadow(radius: 3) }
                        }
                        .buttonStyle(.plain).accessibilityLabel(L("Preview the new copy")).accessibilityIdentifier("reclaim-preview")
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(Shrinker.size(m.before)) → \(Shrinker.size(m.after))").font(HandyFont.bodyStrong)
                            Text(m.savingLine).font(HandyFont.caption).foregroundStyle(HandyColor.success)
                        }
                        Spacer(minLength: 0)
                        if isVid { PlayOriginal(id: m.id) { playing = $0 } }
                    }
                    Segments("", selection: $m.keepNew) {
                        Text(L("Keep new")).tag(true)
                        Text(L("Keep original")).tag(false)
                    }.accessibilityIdentifier("reclaim-keep")
                }
                .padding(HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            if made.contains(where: \.keepNew) {
                Button { Task { await keep() } } label: {
                    Label("\(L("Keep")) \(made.filter(\.keepNew).count) \(L("smaller copies"))", systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .primaryButton().accessibilityIdentifier("reclaim-keep-all")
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
                Text(L("The originals are in Recently Deleted in Photos for 30 days, so you can get them back. Empty it there to get the space back right away."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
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
        let c = it.candidate
        let when = c.asset.creationDate?.formatted(date: .abbreviated, time: .omitted) ?? ""
        let kind = L(it.isVideo ? "Video" : "Photo")
        let detail = it.isVideo ? GeoFormat.duration(c.seconds) : "\(c.asset.pixelWidth)×\(c.asset.pixelHeight)"
        return [kind, when, detail].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func loadThumb(_ id: String) async {
        guard thumbs[id] == nil, let a = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return }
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
                    let photos = Shrinker.candidates(.photos) { n in Task { @MainActor in scanned = n } }
                    let videos = Shrinker.candidates(.videos) { n in Task { @MainActor in scanned = photos.count + n } }
                    // Merge and order with the SAME pure engine the Android screen uses, so the pick is identical and tested.
                    let order = Reclaim.biggest(photos: photos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: false) },
                                                videos: videos.map { Reclaim.Pick(id: $0.id, bytes: $0.bytes, isVideo: true) },
                                                n: photos.count + videos.count)
                    var byID: [String: Item] = [:]
                    photos.forEach { byID[$0.id] = Item(candidate: $0, isVideo: false) }
                    videos.forEach { byID[$0.id] = Item(candidate: $0, isVideo: true) }
                    let list = order.compactMap { byID[$0.id] }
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
        let chosen = found.filter { picked.contains($0.id) }
        stage = .working; made = []; skipped = 0; current = 0; progress = 0
        let how = strength
        job = Task {
            let out: [Shrinker.Made] = await Completion.run("Free up space",
                                                            ok: { !$0.isEmpty },
                                                            body: { (r: [Shrinker.Made]) in r.isEmpty ? L("Nothing could get smaller without a visible change.") : String(format: L("%@ ready to save — tap to choose what to keep."), Reclaim.human(Reclaim.summary(outcomes(r)).reclaimed)) },
                                                            open: "reclaim") {
                let out = await BatchRun.run(chosen, atOnce: BatchRun.comfortable, weight: { Double($0.bytes) },
                                             report: { p, n in Task { @MainActor in JobLive.report(p); progress = max(progress, p); current = min(chosen.count - 1, max(current, n)) } }) { it, part in
                    if it.isVideo { return await Shrinker.video(it.candidate, strength: how, progress: part) }
                    return await Shrinker.photo(it.candidate)
                }
                return out.compactMap { $0 }
            }
            await MainActor.run {
                made = out
                skipped = max(0, chosen.count - out.count)
                progress = 1; stage = .results
                if Task.isCancelled { note = "Stopped. Here's what was finished." }
            }
        }
    }

    @MainActor private func keep() async {
        let r = await Shrinker.keep(made)
        freed = r.freed; keptBoth = r.deleted ? 0 : r.kept
        if r.kept == 0 && !r.deleted { note = "Photos didn't take the new copies, so nothing changed. Try again."; return }
        HandyHaptics.success()
        stage = .done
    }

    private func reset() {
        for m in made { try? FileManager.default.removeItem(at: m.file) }
        made = []; found = []; picked = []; only = 0; freed = 0; keptBoth = 0; note = nil; stage = .start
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
