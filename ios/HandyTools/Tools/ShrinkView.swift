import SwiftUI
import Photos
import AVKit

/// Shrink Photos / Shrink Videos (29 Nov, Manan): find what's big, shrink a batch without losing quality, see every
/// result, keep the new copy or the original one by one, and see the space you got back. Originals go to Recently
/// Deleted in Photos for 30 days — iPhone asks first.
struct ShrinkView: View {
    let media: Shrinker.Media

    enum Stage { case start, picking, working, results, done }
    @Environment(\.startAgain) private var startAgain
    @State private var stage: Stage = .start
    @State private var found: [Shrinker.Candidate] = []
    @State private var strength = VideoStrength.same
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
    @State private var job: Task<Void, Never>?

    private var videos: Bool { media == .videos }
    private var noun: String { videos ? "video" : "photo" }
    private var nouns: String { videos ? "videos" : "photos" }

    var body: some View {
        ToolPage(title: videos ? "Shrink Videos" : "Shrink Photos",
                 subtitle: videos ? "Make big videos smaller with the same picture, and get the space back."
                                  : "Make big photos smaller with the same picture, and get the space back.",
                 working: stage == .working) {
            HowTo(videos ? "shrinkvideos" : "shrinkphotos", [
                videos ? "Tap Find big videos — the biggest come first." : "Tap Find big photos — the biggest come first.",
                "Pick the ones to shrink (all are picked), then tap Shrink.",
                "Look at each result: keep the new copy or the original.",
                "Tap Keep — iPhone asks before the originals go to Recently Deleted.",
            ])
            switch stage {
            case .start: start
            case .picking: picking
            case .working: working
            case .results: results
            case .done: doneCard
            }
            if let note { Label(L(note), systemImage: "info.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
            if videos, stage == .start || stage == .done { SmartAlertCard(kind: .gigVideos) }
        }
        .sheet(item: Binding(get: { playing.map { PlayURL(url: $0) } }, set: { playing = $0?.url })) { MediaPlayerSheet(url: $0.url) }
        .sheet(item: $looking) { m in PhotoCompare(made: m) }
        .onDisappear { if stage != .working { job?.cancel() } }
    }

    // MARK: Stages

    private var start: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L(videos ? "Videos are saved again with less data, then checked against the original. Play both, then choose. Slow motion, cinematic and 3D videos are left as they are."
                          : "JPEG and PNG photos are saved again as HEIC with their date, place, HDR and depth, then checked over the whole picture. Live Photos are left as they are, so they keep moving."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button { find() } label: { Label(L(videos ? "Find big videos" : "Find big photos"), systemImage: "magnifyingglass").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("shrink-find")
            ReclaimDoor()
            if noAccess {
                Text(L("Tenzy needs access to your Photos to find and shrink them.")).font(HandyFont.caption).foregroundStyle(HandyColor.amber)
                if let u = URL(string: UIApplication.openSettingsURLString) { Link(L("Open Settings"), destination: u).font(HandyFont.bodyStrong) }
            }
        }
        .cardStyle()
    }

    private var picking: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if found.isEmpty {
                Label(L(videos ? "No videos big enough to shrink — they're already small." : "No JPEG or PNG photos big enough to shrink — your photos are already small."),
                      systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Look again")) { find() }.compactButton()
            } else {
                HStack {
                    Text("\(found.count) \(L(found.count == 1 ? noun : nouns)) · \(Shrinker.size(found.reduce(0) { $0 + $1.bytes }))").font(HandyFont.bodyStrong)
                    Spacer()
                    Button(L(picked.count == found.count ? "Pick none" : "Pick all")) { picked = picked.count == found.count ? [] : Set(found.map(\.id)) }
                        .font(HandyFont.caption.weight(.semibold)).frame(minHeight: 44)
                }
                if videos, !picked.isEmpty { StrengthPicker(strength: $strength, bytes: found.filter { picked.contains($0.id) }.reduce(0) { $0 + $1.bytes }) }
                // 11 Dec, Manan's iPhone: 200 videos (104 GB) were all picked and the Shrink button sat below all of them.
                // The biggest few are picked; the button is right here too.
                if found.count > 6 {
                    Text("\(picked.count) \(L("picked")) · \(Shrinker.size(found.filter { picked.contains($0.id) }.reduce(0) { $0 + $1.bytes }))")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    shrinkButton
                }
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                ForEach(found) { c in
                    Button { if picked.contains(c.id) { picked.remove(c.id) } else { picked.insert(c.id) } } label: {
                        HStack(spacing: HandySpacing.s12) {
                            Image(systemName: picked.contains(c.id) ? "checkmark.circle.fill" : "circle").font(.title3).foregroundStyle(HandyColor.accent)
                            thumb(c.id)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(Shrinker.size(c.bytes)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                                Text(line(c)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                            }
                            Spacer(minLength: 0)
                        }
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("shrink-pick")
                    .accessibilityValue(picked.contains(c.id) ? "picked" : "not picked")
                    .swipeCell(c.id, in: "shrink-list")
                }
                }
                .swipeToSelect(found.map(\.id), selected: $picked, in: "shrink-list")
                Text(L("Tip: swipe across the list to pick several at once.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                if found.count <= 6 { shrinkButton }
            }
        }
        .cardStyle()
    }

    private var shrinkButton: some View {
        Button { run() } label: { Label("\(L("Shrink")) \(picked.count) \(L(picked.count == 1 ? noun : nouns))", systemImage: "arrow.down.right.and.arrow.up.left").frame(maxWidth: .infinity) }
            .primaryButton().disabled(picked.isEmpty).accessibilityIdentifier("shrink-run")
    }

    private var working: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            ToolProgressBar(value: progress, label: "\(L(videos ? "Video" : "Photo")) \(min(current + 1, picked.count)) \(L("of")) \(picked.count)")
            Text(L("Keep Tenzy open for the fastest result. If you leave, it carries on as long as iPhone allows and tells you when it's done."))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button(L("Stop")) { job?.cancel() }.compactButton()
        }
        .cardStyle()
    }

    private var results: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            let saving = made.filter(\.keepNew).reduce(0) { $0 + $1.saving }
            Text(made.isEmpty ? L("None of these could get smaller without a visible change, so they're left as they are.")
                              : String(format: L("You'll get back %@."), Shrinker.size(saving)))
                .font(HandyFont.title).fixedSize(horizontal: false, vertical: true)
            if skipped > 0 {
                Text("\(skipped) \(L(skipped == 1 ? noun : nouns)) \(L("left as they are — smaller copies would have looked different, lost something or saved too little."))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            ForEach($made) { $m in
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    HStack(spacing: HandySpacing.s12) {
                        Button { if videos { playing = m.file } else { looking = m } } label: {
                            ZStack { thumb(m.id); Image(systemName: videos ? "play.circle.fill" : "eye.circle.fill").font(.title2).foregroundStyle(.white).shadow(radius: 3) }
                        }
                        .buttonStyle(.plain).accessibilityLabel(L("Preview the new copy")).accessibilityIdentifier("shrink-preview")
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(Shrinker.size(m.before)) → \(Shrinker.size(m.after))").font(HandyFont.bodyStrong)
                            Text(m.savingLine).font(HandyFont.caption).foregroundStyle(HandyColor.success)
                        }
                        Spacer(minLength: 0)
                        if videos { PlayOriginal(id: m.id) { playing = $0 } }
                    }
                    Segments("", selection: $m.keepNew) {
                        Text(L("Keep new")).tag(true)
                        Text(L("Keep original")).tag(false)
                    }.accessibilityIdentifier("shrink-keep")
                }
                .padding(HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            if made.contains(where: \.keepNew) {
                Button { Task { await keep() } } label: {
                    Label("\(L("Keep")) \(made.filter(\.keepNew).count) \(L("smaller copies"))", systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .primaryButton().accessibilityIdentifier("shrink-keep-all")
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
                Label(String(format: L("Done — %@ saved."), Shrinker.size(freed)), systemImage: "checkmark.seal.fill")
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
            Button { reset(); find() } label: { Label(L("Shrink more"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton()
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

    private func line(_ c: Shrinker.Candidate) -> String {
        let when = c.asset.creationDate?.formatted(date: .abbreviated, time: .omitted) ?? ""
        if videos { return [when, GeoFormat.duration(c.seconds)].filter { !$0.isEmpty }.joined(separator: " · ") }
        return [when, "\(c.asset.pixelWidth)×\(c.asset.pixelHeight)"].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func loadThumb(_ id: String) async {
        guard thumbs[id] == nil, let a = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject else { return }
        if let img = await PhotoFetch.picture(a, size: CGSize(width: 160, height: 160), fill: true) { thumbs[id] = img }
    }

    // MARK: Work

    private func find() {
        note = nil
        PHPhotoLibrary.requestAuthorization(for: .readWrite) { s in
            DispatchQueue.main.async {
                guard s == .authorized || s == .limited else { noAccess = true; return }
                noAccess = false
                let m = media
                Task.detached(priority: .userInitiated) {
                    let list = Shrinker.candidates(m)
                    await MainActor.run {
                        // Videos take minutes each: the five biggest are picked, the rest are a tap away. Photos are quick: all.
                        found = list; picked = Set((m == .videos ? Array(list.prefix(5)) : list).map(\.id)); stage = .picking
                        note = Shrinker.leftNote([m])
                        if list.count == Shrinker.most { note = "These are the 200 biggest. When they're done, look again for the next ones." }
                        if s == .limited { note = "Tenzy can only see the photos you chose. Allow full access in Settings to find everything." }
                    }
                }
            }
        }
    }

    private func run() {
        let chosen = found.filter { picked.contains($0.id) }
        stage = .working; made = []; skipped = 0; current = 0; progress = 0
        let m = media, how = strength
        job = Task {
            let out: [Shrinker.Made] = await Completion.run(videos ? "Shrink Videos" : "Shrink Photos",
                                                             ok: { !$0.isEmpty },
                                                             body: { r in r.isEmpty ? L("Nothing could get smaller without a visible change.") : String(format: L("%@ ready to save — tap to choose what to keep."), Shrinker.size(r.reduce(0) { $0 + $1.saving })) },
                                                             open: m == .videos ? "shrinkvideos" : "shrinkphotos") {
                let out = await BatchRun.run(chosen, atOnce: BatchRun.comfortable, weight: { Double($0.bytes) },
                                             report: { p, n in Task { @MainActor in JobLive.report(p); progress = max(progress, p); current = min(chosen.count - 1, max(current, n)) } }) { c, part in
                    if m == .videos { return await Shrinker.video(c, strength: how, progress: part) }
                    return await Shrinker.photo(c)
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
        if r.kept == 0 && !r.deleted { note = "Photos didn't take the new copies, so nothing changed. Try again." ; return }
        HandyHaptics.success()
        stage = .done
    }

    private func reset() {
        for m in made { try? FileManager.default.removeItem(at: m.file) }
        made = []; found = []; picked = []; freed = 0; keptBoth = 0; note = nil; stage = .start
    }
}

/// How much smaller, for videos: three strengths, what each one means, and about how big they'll be. (Shared with ReclaimView.)
struct StrengthPicker: View {
    @Binding var strength: VideoStrength
    let bytes: Int
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Segments(L("How much smaller"), selection: $strength) { ForEach(VideoStrength.allCases) { Text(L($0.title)).tag($0) } }.accessibilityIdentifier("shrink-strength")
            Text("\(L(strength.line)) \(Shrinker.size(bytes)) → \(L("about")) \(Shrinker.size(Int(Double(bytes) * strength.share(hevc: true))))")
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// The original beside its smaller copy, to play both before choosing.
struct PlayOriginal: View {
    let id: String
    let play: (URL) -> Void
    @State private var loading = false
    var body: some View {
        Button {
            loading = true
            Task {
                let a = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject
                var v: AVAsset?; if let a { v = await PhotoFetch.video(a) }
                loading = false
                if let u = (v as? AVURLAsset)?.url { play(u) }
            }
        } label: { if loading { ProgressView() } else { Label(L("Original"), systemImage: "play.circle") } }
            .compactButton().disabled(loading).accessibilityIdentifier("shrink-play-original")
    }
}

private struct PlayURL: Identifiable { let url: URL; var id: String { url.path } }

/// A shrunk photo next to its original, to see they look the same before keeping it. (Shared with ReclaimView.)
struct PhotoCompare: View {
    let made: Shrinker.Made
    @Environment(\.dismiss) private var dismiss
    @State private var showNew = true
    @State private var original: UIImage?

    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s12) {
                Segments("", selection: $showNew) {
                    Text("\(L("New")) · \(Shrinker.size(made.after))").tag(true)
                    Text("\(L("Original")) · \(Shrinker.size(made.before))").tag(false)
                }
                Group {
                    if showNew, let i = UIImage(contentsOfFile: made.file.path) { Image(uiImage: i).resizable().scaledToFit() }
                    else if let o = original { Image(uiImage: o).resizable().scaledToFit() }
                    else { ProgressView() }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .padding(HandySpacing.gutter)
            .background(Ground())
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { dismiss() } } }
        }
        .task {
            // The original at full screen size, so the two are compared fairly.
            guard let a = PHAsset.fetchAssets(withLocalIdentifiers: [made.id], options: nil).firstObject else { return }
            original = await PhotoFetch.picture(a, size: CGSize(width: 2000, height: 2000))
        }
    }
}
