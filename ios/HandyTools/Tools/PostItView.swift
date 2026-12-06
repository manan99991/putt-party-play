import SwiftUI
import PhotosUI
import AVKit

/// Post it — pick where the video is going; Tenzy shows exactly what it will do (tall with soft sides, the
/// liveliest part or story-length pieces if it's too long, small enough), makes it, then one tap saves it, copies
/// the caption with the platform's tags, and opens the app on it. Reached from the video page ("Post it"), the
/// Video tool, every finished video (Video effects too), and a "Get it ready to post" step in Build your own.
struct PostItView: View {
    var startURL: URL? = nil
    var startPlatform: String? = nil
    @State private var source: URL?
    @State private var facts: VideoFacts?
    @State private var poster: UIImage?
    @State private var pick: PhotosPickerItem?
    @State private var loading: Double?
    @AppStorage("post.platform") private var platformID = "tiktok"
    @State private var making: SocialPost.Platform?

    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]
    private var platform: SocialPost.Platform { SocialPost.platform(platformID) ?? SocialPost.platforms[0] }

    var body: some View {
        ToolPage(title: "Post a Video", subtitle: "Ready for TikTok, Reels, Shorts and more — the right shape, length and size, then straight into the app.") {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if source == nil { pickCard } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s12)
        }
        .onChange(of: pick) { _, item in if let item { load(item) } }
        .onChange(of: platformID) { _, _ in if source != nil, making == nil { making = platform } }
        .handoff("post") { p in if case .video(let u) = p { Task { await use(u) } } }
        .task {
            if let p = startPlatform, SocialPost.platform(p) != nil { platformID = p }
            if let u = startURL, source == nil { await use(u) }
            else if Launch.sample, source == nil, let u = await SampleAssets.movie(seconds: 3, size: CGSize(width: 640, height: 360)) { await use(u) }
        }
    }

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            platformGrid
            Text(L("Pick a video. Tenzy makes it the right shape, length and size for where it's going, then opens the app with it ready to post."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            PhotosPicker(selection: $pick, matching: .videos) {
                Label(L("Choose a video"), systemImage: "film").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("post-pick")
            CameraButton(video: true, took: { t in if case .video(let u) = t { Task { await use(u) } } }) {
                Label(L("Record one now"), systemImage: "video").frame(maxWidth: .infinity)
            }.secondaryButton().accessibilityIdentifier("tool-record")
            if let f = loading { ToolProgressBar(value: f, label: "Getting it ready…") }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    @ViewBuilder private var editor: some View {
        if let p = making, let u = source {
            PostReadyCard(source: u, platform: p) { making = nil }.id(u.path + p.id)
        } else {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                HStack(spacing: HandySpacing.s12) {
                    ZStack { if let poster { Image(uiImage: poster).resizable().scaledToFill() } else { HandyColor.surface } }
                        .frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous)).contentShape(Rectangle())
                    VStack(alignment: .leading, spacing: 3) {
                        Text(L("Your video")).font(HandyFont.bodyStrong)
                        if let f = facts {
                            Text("\(VideoFacts.clock(f.seconds)) · \(SizeTarget.format(f.bytes)) · \(L(f.isTall ? "Tall" : f.size.width > f.size.height ? "Sideways" : "Square"))")
                                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                    Spacer(minLength: 0)
                    PhotosPicker(selection: $pick, matching: .videos) { Text(L("Change")) }.font(HandyFont.caption)
                }
                Text(L("Post it somewhere else?")).font(HandyFont.title)
                platformGrid
                plan
                Button { making = platform } label: {
                    Label("\(L("Post on")) \(L(platform.name))", systemImage: "sparkles").frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("post-make")
            }
        }
    }

    private var platformGrid: some View { PlatformGrid(selected: $platformID) }

    /// Exactly what will happen to this video for this platform.
    @ViewBuilder private var plan: some View {
        if let f = facts {
            let pl = SocialPost.plan(platform, seconds: f.seconds, bytes: f.bytes, size: f.size)
            VStack(alignment: .leading, spacing: 6) {
                Text("\(L("For")) \(L(platform.name))").font(HandyFont.bodyStrong)
                ForEach(pl.steps, id: \.self) { s in
                    Label { Text(s).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true) } icon: {
                        Image(systemName: pl.nothingToChange ? "checkmark.circle.fill" : "wand.and.stars").foregroundStyle(pl.nothingToChange ? HandyColor.success : HandyColor.accent)
                    }
                }
                Label { Text(L("Then: saved to Photos, caption copied, and the app opens on it — you tap Post.")).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true) } icon: {
                    Image(systemName: "arrow.up.forward.app.fill").foregroundStyle(HandyColor.accent)
                }
            }
            .cardStyle(padding: HandySpacing.s12)
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("post-plan")
        }
    }

    private func load(_ item: PhotosPickerItem) {
        pick = nil; loading = 0
        Task {
            let m = await MovieImport.load(item, progress: { f in Task { @MainActor in loading = f } })
            await MainActor.run { loading = nil }
            if let m { await use(m.url) }
        }
    }

    private func use(_ u: URL) async {
        let f = await VideoFacts.read(u)
        let img = await VideoEngine.thumbnail(u, at: min(1, (f?.seconds ?? 0) / 3), maxDim: 240)
        // 6 Dec (Manan): the platform was already picked on the first screen, so a chosen video goes straight to being
        // made for it — no second "Where is it going?" and no extra "Get it ready" tap.
        await MainActor.run { source = u; facts = f; poster = img; making = platform }
    }
}

/// The video being made ready for one platform, then: watch it, add a caption, and one tap into the app — saved to
/// Photos (every piece, in order), the caption copied with the platform's tags, the app opened (Instagram straight
/// to the new post). The same card in Post it and at the end of a built tool with "Get it ready to post".
struct PostReadyCard: View {
    let source: URL
    let platform: SocialPost.Platform
    var another: (() -> Void)? = nil
    @State private var parts: [URL] = []
    @State private var working = false
    @State private var step = ""
    @State private var problem: String?
    @State private var caption = ""
    @State private var note: String?
    @State private var player: AVPlayer?
    @ObservedObject private var prog = RunProgress.shared
    /// Re-checked whenever Tenzy comes back to the front, so installing the app from the App Store flips this card at once.
    @State private var installed = true
    @Environment(\.scenePhase) private var phase

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if parts.isEmpty {
                if let problem {
                    Text(L(problem)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    Button { Task { await make() } } label: { Label(L("Try again"), systemImage: "arrow.clockwise").frame(maxWidth: .infinity) }.secondaryButton()
                } else {
                    Label("\(L("Getting it ready for")) \(L(platform.name))", systemImage: "sparkles").font(HandyFont.bodyStrong)
                    ToolProgressBar(value: prog.fraction, label: step.isEmpty ? "Getting it ready…" : step)
                }
            } else {
                Label("\(L("Ready for")) \(L(platform.name))\(parts.count > 1 ? " · \(parts.count) \(L("parts, in order"))" : "")", systemImage: "checkmark.circle.fill")
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                if let player {
                    VideoPlayer(player: player).frame(maxWidth: .infinity).frame(height: 320)
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
                }
                VStack(alignment: .leading, spacing: 6) {
                    Text(L("Caption (copied for you)")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                    TextField("", text: $caption, prompt: Text(L("Say something about it…")).foregroundStyle(HandyColor.textSecondary), axis: .vertical)
                        .lineLimit(1...4).foregroundStyle(HandyColor.textPrimary)
                        .padding(HandySpacing.s12)
                        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                        .accessibilityIdentifier("post-caption")
                    if !platform.tags.isEmpty {
                        Text("\(L("Adds")) \(platform.tags.joined(separator: " "))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                if !installed {
                    // 6 Dec (Manan): the app isn't on the phone — say so plainly before anything is tapped, and offer the
                    // two sensible ways on: get the app, or keep the ready video in Photos for later.
                    VStack(alignment: .leading, spacing: 8) {
                        Label("\(L(platform.name)) \(L("isn't on this phone"))", systemImage: "exclamationmark.circle.fill")
                            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        Text(L("Your video is ready. Get the app and come back, or keep the video in Photos and post it later."))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        Button { if let u = URL(string: platform.store) { UIApplication.shared.open(u) } } label: {
                            Label("\(L("Get")) \(L(platform.name))", systemImage: "arrow.down.app.fill").frame(maxWidth: .infinity)
                        }.primaryButton().accessibilityIdentifier("post-getapp")
                        Button { Task { await keepInPhotos() } } label: {
                            Label(L("Keep it in Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                        }.secondaryButton().accessibilityIdentifier("post-keep")
                    }
                    .padding(HandySpacing.s12)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .accessibilityElement(children: .contain).accessibilityIdentifier("post-notinstalled")
                } else {
                Button { Task { await post() } } label: {
                    Label("\(L("Post on")) \(L(platform.name))", systemImage: "arrow.up.forward.app.fill").frame(maxWidth: .infinity)
                }.primaryButton().accessibilityIdentifier("post-open")
                Text(L(SocialPost.landsOnComposer(platform)
                       ? (parts.count > 1
                          ? "Saves every part to Photos in order, copies your caption, and opens the app — add the parts one after another, paste the caption, tap Post."
                          : "Saves it to Photos, copies your caption, and opens the app — pick the video if it asks, paste the caption, tap Post.")
                       : (parts.count > 1
                          ? "Saves every part to Photos in order, copies your caption, and opens your Share sheet — tap the app, add the parts one after another, paste the caption, tap Post."
                          : "Saves it to Photos, copies your caption, and opens your Share sheet — tap the app and your video is already in its upload screen. Paste the caption, tap Post.")))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
                if let note { Label(note, systemImage: "info.circle").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                KeepShare(parts.map { KeepItem.file($0) }, lead: .share, tool: "Post a Video")
                if let another { Button(L("Post it somewhere else")) { player?.pause(); another() }.textButton().frame(maxWidth: .infinity) }
            }
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityElement(children: .contain).accessibilityIdentifier("post-ready")
        .task { installed = Launch.uitest || SocialPost.installed(platform); await make() }
        .onChange(of: phase) { _, p in if p == .active { installed = Launch.uitest || SocialPost.installed(platform) } }
        .onDisappear { player?.pause() }
    }

    @MainActor private func make() async {
        guard parts.isEmpty, !working else { return }
        working = true; problem = nil; step = ""
        RunProgress.shared.begin()
        let out = await SocialPost.prepare(source, for: platform) { s in Task { @MainActor in step = s } }
        RunProgress.shared.end(); working = false
        guard !out.isEmpty else { problem = "That couldn't be made from this video — try another."; return }
        parts = out
        player = await AVPlayer.loaded(out[0]); player?.play()
        HandyHaptics.success()
    }

    @MainActor private func keepInPhotos() async {
        for u in parts { if !(await SocialPost.saveToPhotos(u)).ok { note = L("Tenzy isn't allowed to add to Photos, so share it from the button below instead."); return } }
        let words = SocialPost.caption(caption, for: platform)
        if !words.isEmpty { UIPasteboard.general.string = words }
        note = L(words.isEmpty ? "Saved to Photos." : "Saved to Photos · caption copied — paste it in.")
        HandyHaptics.success()
    }

    /// Save every piece, copy the caption, open the app (or its App Store page if it isn't on the phone).
    @MainActor private func post() async {
        var firstID: String?, savedAll = true
        for u in parts {
            let r = await SocialPost.saveToPhotos(u)
            if !r.ok { savedAll = false; break }
            if firstID == nil { firstID = r.id }
        }
        let words = SocialPost.caption(caption, for: platform)
        if !words.isEmpty { UIPasteboard.general.string = words }
        guard savedAll else { note = L("Tenzy isn't allowed to add to Photos, so share it from the button below instead."); return }
        note = L(words.isEmpty ? "Saved to Photos." : "Saved to Photos · caption copied — paste it in.")
        // The apps with no new-post link (TikTok, YouTube, Facebook, X…) get the video through the Share sheet, which puts it
        // in their upload screen — opening the app alone only showed its home feed.
        guard SocialPost.landsOnComposer(platform) else { SharePresenter.present(parts); return }
        guard let target = SocialPost.openURL(platform, assetID: parts.count == 1 ? firstID : nil) else { return }
        if !(await UIApplication.shared.open(target)), let store = URL(string: platform.store) {
            note = "\(L(platform.name)) — \(L("isn't on this phone, so the App Store opens. The video is in Photos when you're ready."))"
            await UIApplication.shared.open(store)
        }
    }
}


/// Every place a video can go — TikTok, Instagram (Reels, Stories, posts), YouTube (Shorts and wide), Facebook (Reels
/// and posts), Snapchat, WhatsApp Status, X, Threads, LinkedIn, Pinterest — all laid out at once, each in its own
/// colour with the shape it takes. The same grid wherever Tenzy asks "Where will you post it?".
struct PlatformGrid: View {
    @Binding var selected: String
    var showsShape = false
    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

    var body: some View {
        LazyVGrid(columns: cols, spacing: 8) {
            ForEach(SocialPost.platforms) { p in
                let on = p.id == selected
                Button { selected = p.id } label: {
                    VStack(spacing: 5) {
                        Image(systemName: p.icon).font(.system(size: 18, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Color(hex: p.tint), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).stroke(.white.opacity(0.25), lineWidth: 1))
                        Text(L(p.name)).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary).lineLimit(2).multilineTextAlignment(.center).minimumScaleFactor(0.8)
                        if showsShape {
                            Text(p.ratio).font(HandyFont.micro.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: showsShape ? 96 : 84).padding(.vertical, 4)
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
