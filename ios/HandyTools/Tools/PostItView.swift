import SwiftUI
import PhotosUI
import AVKit

/// Social Video (6 Dec: "Post a Video" and "Make a social video" merged into one tool — Manan: "Yes. Merge them into one").
/// Pick one app or several, pick a video: Tenzy makes a version for each (tall with soft sides, the liveliest part or
/// story-length pieces when it's too long, small enough), writes what's said on screen, lets you pick the cover, then
/// each app opens ready to post. Apps with the same needs share one file. Reached from Home, the video page, every
/// finished video, and the "Get it ready to post" step in Build your own.
struct PostItView: View {
    var startURL: URL? = nil
    var startPlatform: String? = nil
    @State private var source: URL?
    @State private var pick: PhotosPickerItem?
    @State private var loading: Double?
    @State private var loadProblem: String?
    @AppStorage("post.platforms") private var chosenIDs = "tiktok"
    @AppStorage("post.captions") private var captions = true
    @State private var making = false

    private var chosen: [SocialPost.Platform] { SocialPost.chosen(chosenIDs) }

    var body: some View {
        ToolPage(title: "Social Video", subtitle: "One video, ready for every app you post on — the right shape, length and size, with captions.") {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if let u = source, making {
                    SocialReadyCard(source: u, platforms: chosen, captions: captions) { making = false; source = nil }
                        .id(u.path + chosenIDs + (captions ? "c" : ""))
                } else { pickCard }
            }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(source != nil)
        .onChange(of: pick) { _, item in if let item { load(item) } }
        .handoff("post") { p in if case .video(let u) = p { use(u) } }
        .task {
            if let p = startPlatform, SocialPost.platform(p) != nil { chosenIDs = p }
            if let u = startURL, source == nil { use(u) }
            else if Launch.sample, source == nil, let u = await SampleAssets.movie(seconds: 3, size: CGSize(width: 640, height: 360)) { use(u) }
        }
    }

    private var pickCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text(L("Where will you post it?")).font(HandyFont.bodyStrong)
            Text(L("Pick one or more")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            PlatformGrid(chosen: $chosenIDs)
            Toggle(isOn: $captions) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("Captions")).font(HandyFont.bodyStrong)
                    Text(L("What's said, written on screen")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
            }.tint(HandyColor.accent).accessibilityIdentifier("post-captions")
            LinePhotosPicker(selection: $pick, matching: .videos) {
                Label(L("Choose a video"), systemImage: "film").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("post-pick")
            CameraButton(video: true, took: { t in if case .video(let u) = t { use(u) } }) {
                Label(L("Record one now"), systemImage: "video").frame(maxWidth: .infinity)
            }.secondaryButton().accessibilityIdentifier("tool-record")
            if let f = loading { ToolProgressBar(value: f, label: "Getting it ready…") }
            if let loadProblem { Text(L(loadProblem)).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true) }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    private func load(_ item: PhotosPickerItem) {
        pick = nil; loading = 0; loadProblem = nil
        Task {
            let m = await MovieImport.load(item, progress: { f in Task { @MainActor in loading = f } })
            await MainActor.run { loading = nil; if let m { use(m.url) } else { loadProblem = "That video didn't load. If it's a large iCloud video, open it once in Photos to download it, then pick it again." } }
        }
    }

    /// 6 Dec (Manan): the apps were already picked on the first screen, so a chosen video goes straight to being
    /// made for them — no second "Where is it going?" and no extra "Get it ready" tap.
    private func use(_ u: URL) { source = u; making = true }
}

/// One platform, the same card — kept for the places that already know where the video is going (Animate, Celebrate,
/// the last step of a built tool). It is the full Social Video result: captions, cover, ready for that app.
struct PostReadyCard: View {
    let source: URL
    let platform: SocialPost.Platform
    var another: (() -> Void)? = nil
    var body: some View { SocialReadyCard(source: source, platforms: [platform], captions: false, another: another) }
}

/// The video made ready for every chosen app, then: watch each version, pick the cover, write the caption, and post —
/// each app's button saves its version to Photos, copies the caption with that app's tags, and opens the app on it
/// (Instagram straight to the new post; the others through the Share sheet into their upload screen). An app that
/// isn't on the phone says so before anything is tapped: get it, or keep the video in Photos.
struct SocialReadyCard: View {
    let source: URL
    let platforms: [SocialPost.Platform]
    var captions: Bool = false
    var another: (() -> Void)? = nil

    struct Version { let apps: [SocialPost.Platform]; var base: [URL]; var parts: [URL] }
    @State private var versions: [Version] = []
    @State private var working = false
    @State private var step = ""
    @State private var problem: String?
    @State private var captionNote: String?
    @State private var caption = ""
    @State private var note: String?
    @State private var player: AVPlayer?
    @State private var showing: String = ""
    @State private var frames: [UIImage] = []
    @State private var cover: Int? = nil
    @State private var covering = false
    /// Changed after seeing it: the shape, the part, the numbers. Each makes it again.
    @State private var wishes = SocialPost.Wishes()
    @State private var facts: VideoFacts?
    @State private var strip: [UIImage] = []
    @State private var picking = false
    @State private var from = 0.0
    @State private var to = 0.0
    @State private var part: ClosedRange<Double>?
    @State private var said: URL?          // the video with its captions, written once
    @State private var installed: [String: Bool] = [:]
    @ObservedObject private var prog = RunProgress.shared
    @Environment(\.scenePhase) private var phase
    @Environment(\.scrollUpTo) private var scrollUpTo

    private var current: SocialPost.Platform { platforms.first { $0.id == showing } ?? platforms[0] }
    private var currentParts: [URL] { versions.first { v in v.apps.contains { $0.id == current.id } }?.parts ?? [] }
    private var names: String { ListFormatter.localizedString(byJoining: platforms.map { L($0.name) }) }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if versions.isEmpty {
                if let problem {
                    Text(L(problem)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    Button { Task { await make() } } label: { Label(L("Try again"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton()
                } else {
                    Label("\(L("Getting it ready for")) \(names)", systemImage: "sparkles").font(HandyFont.bodyStrong)
                    ToolProgressBar(value: prog.fraction, label: step.isEmpty ? "Getting it ready…" : step)
                    if let another { StopJob { another() } }   // leaving the card ends its work
                }
            } else { ready }
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityElement(children: .contain).accessibilityIdentifier("post-ready")
        .task { showing = platforms[0].id; checkInstalled(); await make() }
        .onChange(of: phase) { _, p in if p == .active { checkInstalled() } }
        .onDisappear { player?.pause() }
        // "Ready" is what they waited for: it comes to the top, wherever the page was.
        .onChange(of: versions.isEmpty) { _, none in if !none { scrollUpTo?("social-ready") } }
    }

    @ViewBuilder private var ready: some View {
        let parts = currentParts
        Color.clear.frame(height: 1).id("social-ready").accessibilityHidden(true)
        Label("\(L("Ready for")) \(names)", systemImage: "checkmark.circle.fill")
            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("post-is-ready")
        if platforms.count > 1 {
            // Which version is playing — every chosen app at once, no sideways scrolling.
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 6)], spacing: 6) {
                ForEach(platforms) { p in
                    let on = p.id == current.id
                    Button { Task { await show(p) } } label: {
                        HStack(spacing: 5) {
                            Image(systemName: p.icon).font(.nunito(size: 11, weight: .bold)).foregroundStyle(.white)
                                .frame(width: 20, height: 20).background(Color(hex: p.tint), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                            Text(L(p.name)).font(HandyFont.micro).lineLimit(1).minimumScaleFactor(0.75).foregroundStyle(HandyColor.textPrimary)
                        }
                        .frame(maxWidth: .infinity, minHeight: 36).padding(.horizontal, 6)
                        .background(on ? HandyColor.accentSoft : HandyColor.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(on ? HandyColor.accent : HandyColor.border, lineWidth: on ? 2 : 1))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                    .accessibilityIdentifier("post-show-\(p.id)")
                }
            }
        }
        if let player {
            VideoPlayer(player: player).frame(maxWidth: .infinity).frame(height: 320)
                .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
        }
        if parts.count > 1 {
            Text("\(parts.count) \(L("parts, in order — post them one after another"))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
        if let captionNote { Label(L(captionNote), systemImage: "captions.bubble").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
        if facts != nil { changes }
        if !frames.isEmpty { coverPicker }
        VStack(alignment: .leading, spacing: 6) {
            Text(L("Caption (copied for you)")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
            TextField("", text: $caption, prompt: Text(L("Say something about it…")).foregroundStyle(HandyColor.textSecondary), axis: .vertical)
                .lineLimit(1...4).foregroundStyle(HandyColor.textPrimary)
                .padding(HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                .accessibilityIdentifier("post-caption")
            if !current.tags.isEmpty {
                Text("\(L("Adds")) \(current.tags.joined(separator: " "))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }
        if installed[current.id] == false { notInstalled } else {
            Button { Task { await post() } } label: {
                Label("\(L("Post on")) \(L(current.name))", systemImage: "arrow.up.forward.app.fill").frame(maxWidth: .infinity)
            }.primaryButton().disabled(covering).accessibilityIdentifier("post-open")
            Text(L(SocialPost.landsOnComposer(current)
                   ? (parts.count > 1
                      ? "Saves every part to Photos in order, copies your caption, and opens the app — add the parts one after another, paste the caption, tap Post."
                      : "Saves it to Photos, copies your caption, and opens the app — pick the video if it asks, paste the caption, tap Post.")
                   : (parts.count > 1
                      ? "Saves every part to Photos in order, copies your caption, and opens your Share sheet — tap the app, add the parts one after another, paste the caption, tap Post."
                      : "Saves it to Photos, copies your caption, and opens your Share sheet — tap the app and your video is already in its upload screen. Paste the caption, tap Post.")))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        if let note { Label(L(note), systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
        KeepShare(parts.map { KeepItem.file($0) }, lead: .share, tool: "Social Video")
        if let another { Button(L("Post it somewhere else")) { player?.pause(); another() }.textButton().frame(maxWidth: .infinity) }
    }

    /// What can still be changed, only where it makes a difference.
    @ViewBuilder private var changes: some View {
        let f = facts!, plan = SocialPost.plan(current, seconds: part.map { $0.upperBound - $0.lowerBound } ?? f.seconds, bytes: f.bytes, size: f.size)
        if plan.makeTall {
            Segments(L("Shape"), selection: $wishes.fill) { Text(L("Whole picture")).tag(false); Text(L("Fill the frame")).tag(true) }
                .accessibilityIdentifier("post-fill").onChange(of: wishes.fill) { _, _ in again() }
        }
        if (plan.parts?.count ?? 0) > 1 {
            Toggle(L("Write 1/3, 2/3… on the parts"), isOn: $wishes.numbers).font(HandyFont.caption).tint(HandyColor.accent).accessibilityIdentifier("post-numbers").onChange(of: wishes.numbers) { _, _ in again() }
        }
        if f.seconds > 2 {
            if picking {
                PartPicker(url: source, frames: strip, length: f.seconds, maxSeconds: f.seconds, start: $from, end: $to) { picking = false; part = to - from < f.seconds - 0.1 ? from...to : nil; again() }
            } else {
                Button {
                    from = part?.lowerBound ?? 0; to = part?.upperBound ?? f.seconds; picking = true; player?.pause()
                    if strip.isEmpty { Task { strip = await VideoEngine.filmstrip(source) } }
                } label: { Label(part.map { "\(VideoClock.text($0.lowerBound)) – \(VideoClock.text($0.upperBound))" } ?? L("Pick the part myself"), systemImage: "scissors") }
                    .compactButton().accessibilityIdentifier("post-part")
            }
        }
    }
    private func again() { player?.pause(); player = nil; versions = []; cover = nil; frames = []; note = nil; Task { await make() } }

    /// The cover: the frame the video opens on, which most apps show before it plays. "Start" keeps it as filmed.
    private var coverPicker: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(L("Cover")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                if covering { ProgressView().controlSize(.mini) }
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: frames.count + 1), spacing: 6) {
                Button { Task { await setCover(nil) } } label: {
                    Text(L("Start")).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary)
                        .frame(maxWidth: .infinity).frame(height: 64)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(cover == nil ? HandyColor.accent : HandyColor.border, lineWidth: cover == nil ? 2 : 1))
                }.buttonStyle(.plain).accessibilityIdentifier("post-cover-none")
                ForEach(frames.indices, id: \.self) { i in
                    Button { Task { await setCover(i) } } label: {
                        Image(uiImage: frames[i]).resizable().scaledToFill()
                            .frame(maxWidth: .infinity).frame(height: 64).clipped()
                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous)).contentShape(Rectangle())
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(cover == i ? HandyColor.accent : HandyColor.border, lineWidth: cover == i ? 2 : 1))
                    }.buttonStyle(.plain).accessibilityIdentifier("post-cover-\(i)")
                }
            }
            .disabled(covering)
        }
        .accessibilityElement(children: .contain).accessibilityIdentifier("post-cover")
    }

    private var notInstalled: some View {
        // 6 Dec (Manan): the app isn't on the phone — say so plainly before anything is tapped, and offer the two
        // sensible ways on: get the app, or keep the ready video in Photos for later.
        VStack(alignment: .leading, spacing: 8) {
            Label("\(L(current.name)) \(L("isn't on this phone"))", systemImage: "exclamationmark.circle.fill")
                .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            Text(L("Your video is ready. Get the app and come back, or keep the video in Photos and post it later."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            Button { if let u = URL(string: current.store) { UIApplication.shared.open(u) } } label: {
                Label("\(L("Get")) \(L(current.name))", systemImage: "arrow.down.app.fill").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("post-getapp")
            Button { Task { await keepInPhotos() } } label: {
                Label(L("Keep it in Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
            }.secondaryButton().accessibilityIdentifier("post-keep")
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .accessibilityElement(children: .contain).accessibilityIdentifier("post-notinstalled")
    }

    @MainActor private func checkInstalled() {
        for p in platforms { installed[p.id] = Launch.uitest || SocialPost.installed(p) }
    }

    @MainActor private func make() async {
        guard versions.isEmpty, !working else { return }
        working = true; problem = nil; step = ""; captionNote = nil
        RunProgress.shared.begin()
        defer { RunProgress.shared.end(); working = false }
        if facts == nil { facts = await VideoFacts.read(source) }
        var src = said ?? source
        if captions, said == nil {
            step = L("Writing what's said on screen…")
            switch await ChainMedia.captioned(source) {
            case .success(let u): src = u; said = u
            case .failure(let no): captionNote = no.why
            }
        }
        if let part { guard let t = await VideoEngine.trim(src, start: part.lowerBound, end: part.upperBound) else { problem = "That couldn't be made from this video — try another."; return }; src = t }
        guard let f = await VideoFacts.read(src) else { problem = "That couldn't be made from this video — try another."; return }
        let groups = SocialPost.groups(platforms, seconds: f.seconds, bytes: f.bytes, size: f.size)
        var out: [Version] = []
        for (i, g) in groups.enumerated() {
            let label = "\(L("Making it for")) \(ListFormatter.localizedString(byJoining: g.map { L($0.name) }))"
            step = groups.count > 1 ? "\(label) · \(i + 1) / \(groups.count)" : label
            RunProgress.shared.set(Double(i) / Double(groups.count))
            let parts = await SocialPost.prepare(src, for: g[0], wishes: wishes) { s in Task { @MainActor in step = s } }
            if parts.isEmpty { continue }   // one app failing never stops the others
            out.append(Version(apps: g, base: parts, parts: parts))
        }
        guard !out.isEmpty else { problem = "That couldn't be made from this video — try another."; return }
        let missing = platforms.filter { p in !out.contains { $0.apps.contains(p) } }
        if !missing.isEmpty { note = "\(L("Couldn't be made for")) \(ListFormatter.localizedString(byJoining: missing.map { L($0.name) }))" }
        versions = out
        if let first = out.first?.base.first, let ff = await VideoFacts.read(first) {
            var imgs: [UIImage] = []
            for k in 1...4 { if let im = await VideoEngine.thumbnail(first, at: ff.seconds * Double(k) / 5, maxDim: 360) { imgs.append(im) } }
            frames = imgs
        }
        if !platforms.contains(where: { p in p.id == showing && out.contains { v in v.apps.contains(p) } }), let p = out.first?.apps.first { showing = p.id }
        await play()
        HandyHaptics.success()
    }

    @MainActor private func show(_ p: SocialPost.Platform) async { guard p.id != showing else { return }; showing = p.id; note = nil; await play() }

    @MainActor private func play() async {
        player?.pause()
        guard let u = currentParts.first else { player = nil; return }
        player = await AVPlayer.loaded(u); player?.play()
    }

    /// The chosen frame shown first in every version (only the first part of a split video).
    @MainActor private func setCover(_ i: Int?) async {
        guard i != cover, !covering else { return }
        covering = true; defer { covering = false }
        var next = versions
        for k in next.indices {
            var parts = next[k].base
            if let i, i < frames.count, let first = parts.first, let c = await SocialPost.withCover(first, cover: frames[i]) { parts[0] = c }
            next[k].parts = parts
        }
        versions = next; cover = i
        await play()
    }

    @MainActor private func keepInPhotos() async {
        for u in currentParts { if !(await SocialPost.saveToPhotos(u)).ok { note = L("Tenzy isn't allowed to add to Photos, so share it from the button below instead."); return } }
        let words = SocialPost.caption(caption, for: current)
        if !words.isEmpty { UIPasteboard.general.string = words }
        note = L(words.isEmpty ? "Saved to Photos." : "Saved to Photos · caption copied — paste it in.")
        HandyHaptics.success()
    }

    /// Save every piece, copy the caption, open the app (or its App Store page if it isn't on the phone).
    @MainActor private func post() async {
        let p = current, parts = currentParts
        var firstID: String?, savedAll = true
        for u in parts {
            let r = await SocialPost.saveToPhotos(u)
            if !r.ok { savedAll = false; break }
            if firstID == nil { firstID = r.id }
        }
        let words = SocialPost.caption(caption, for: p)
        if !words.isEmpty { UIPasteboard.general.string = words }
        guard savedAll else { note = L("Tenzy isn't allowed to add to Photos, so share it from the button below instead."); return }
        note = L(words.isEmpty ? "Saved to Photos." : "Saved to Photos · caption copied — paste it in.")
        // The apps with no new-post link (TikTok, YouTube, Facebook, X…) get the video through the Share sheet, which puts it
        // in their upload screen — opening the app alone only showed its home feed.
        guard SocialPost.landsOnComposer(p) else { SharePresenter.present(parts); return }
        guard let target = SocialPost.openURL(p, assetID: parts.count == 1 ? firstID : nil) else { return }
        if !(await UIApplication.shared.open(target)) { installed[p.id] = false }
    }
}


/// Every place a video can go — TikTok, Instagram (Reels, Stories, posts), YouTube (Shorts and wide), Facebook (Reels
/// and posts), Snapchat, WhatsApp Status, X, Threads, LinkedIn, Pinterest — all laid out at once, each in its own
/// colour with the shape it takes. The same grid wherever Tenzy asks "Where will you post it?".
struct PlatformGrid: View {
    @Binding var selected: String
    var showsShape = false
    /// Several at once (Social Video): `selected` holds the chosen ids, comma-separated; tapping one adds or removes it,
    /// never leaving none.
    var multi = false

    init(selected: Binding<String>, showsShape: Bool = false) { _selected = selected; self.showsShape = showsShape }
    init(chosen: Binding<String>) { _selected = chosen; multi = true }

    private func isOn(_ id: String) -> Bool { multi ? selected.split(separator: ",").contains { $0 == id } : selected == id }
    private func tap(_ id: String) {
        guard multi else { selected = id; return }
        var ids = selected.split(separator: ",").map(String.init)
        if let i = ids.firstIndex(of: id) { if ids.count > 1 { ids.remove(at: i) } } else { ids.append(id) }
        selected = ids.joined(separator: ",")
    }
    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

    var body: some View {
        LazyVGrid(columns: cols, spacing: 8) {
            ForEach(SocialPost.platforms) { p in
                let on = isOn(p.id)
                Button { tap(p.id) } label: {
                    VStack(spacing: 5) {
                        Image(systemName: p.icon).font(.nunito(size: 18, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Color(hex: p.tint), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).stroke(.white.opacity(0.25), lineWidth: 1))
                        Text(L(p.name)).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary).lineLimit(2).multilineTextAlignment(.center).minimumScaleFactor(0.8)
                        if showsShape {
                            Text(p.ratio).font(HandyFont.micro.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: showsShape ? 96 : (multi ? 74 : 84)).padding(.vertical, multi ? 2 : 4)
                    .overlay(alignment: .topTrailing) {
                        if multi && on {
                            Image(systemName: "checkmark.circle.fill").font(.nunito(size: 15, weight: .bold))
                                .foregroundStyle(.white, HandyColor.accent).padding(5)
                        }
                    }
                    .background(on ? HandyColor.accentSoft : HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(on ? HandyColor.accent : HandyColor.border, lineWidth: on ? 2 : 1))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                .accessibilityIdentifier("post-\(p.id)")
            }
        }
    }
}
