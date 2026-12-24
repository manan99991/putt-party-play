import SwiftUI
import AVKit
import Photos
import ImageIO

/// What a finished video really is, read back from the file — size, length, shape, whether it has sound.
struct VideoFacts: Equatable {
    var bytes: Int
    var seconds: Double
    var size: CGSize          // as it plays (rotation applied)
    var hasSound: Bool

    static func read(_ url: URL) async -> VideoFacts? {
        let a = AVURLAsset(url: url)
        guard let d = try? await a.load(.duration) else { return nil }
        var size = CGSize.zero
        if let v = try? await a.loadTracks(withMediaType: .video).first,
           let n = try? await v.load(.naturalSize), let t = try? await v.load(.preferredTransform) {
            let r = CGRect(origin: .zero, size: n).applying(t); size = CGSize(width: abs(r.width), height: abs(r.height))
        }
        let sound = ((try? await a.loadTracks(withMediaType: .audio)) ?? []).isEmpty == false
        return VideoFacts(bytes: SizeTarget.fileSize(url) ?? 0, seconds: d.seconds.isFinite ? d.seconds : 0, size: size, hasSound: sound)
    }

    var isTall: Bool { size.height > size.width * 1.5 }

    static func clock(_ s: Double) -> String {
        let t = Int(s.rounded()); return String(format: "%d:%02d", t / 60, t % 60)
    }
}

/// What the tool promised, so the finished screen can check each promise on the file.
struct VideoPromise {
    var underBytes: Int?       // shrink: under this size (counted as the shrink step counts it)
    var maxSeconds: Double?    // trim: at most this long
    var tall = false           // made tall 9:16
    var silent = false         // sound removed
    var speed: String?         // "slow" / "fast"

    init(_ chain: Chain) {
        for s in chain.steps {
            switch s.block {
            case .videoShrink: underBytes = ChainText.bytes(ChainText.videoLimit(s.settings["mb"]))
            case .videoTrim: maxSeconds = Double(s.settings["secs"] ?? "")
            case .videoVertical: tall = true
            case .videoMute: silent = true
            case .videoSpeed: speed = s.settings["speed"]
            default: break
            }
        }
    }
    init() {}
}

/// The finish for every video job — the same card in the Video tool and in every ready-made video tool: watch it,
/// see what changed against your original (size, length, speed, shape, sound), each promise checked on the file,
/// then Save to Photos or Share.
struct VideoFinishCard: View {
    let url: URL
    var source: URL?
    var promise = VideoPromise()
    var note: String?
    /// How it ends (see KeepShare): which button leads, the tool's name for History, and — for a shrink — the Photos
    /// item it can replace.
    var lead: KeepShare.Lead = .save
    var tool = "Video"
    var record = true
    var original: String? = nil
    var originalBytes = 0
    /// False where the screen has its own way to post (the Video Studio lays every platform out below this card).
    var offersPost = true

    @State private var facts: VideoFacts?
    @State private var before: VideoFacts?
    @State private var player: AVPlayer?
    @State private var saved: String?
    @State private var posting = false

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Label(L("Your video is ready"), systemImage: "film").font(HandyFont.bodyStrong)
            if let player {
                VideoPlayer(player: player).frame(maxWidth: .infinity).frame(height: 240)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
            }
            if let f = facts {
                VStack(alignment: .leading, spacing: HandySpacing.s8) { rows(f) }
            } else {
                BusySpinner().frame(maxWidth: .infinity)
            }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.accent).fixedSize(horizontal: false, vertical: true) }
            KeepShare(url, lead: lead, tool: tool, original: original, originalBytes: originalBytes, record: record)
            // Straight on to TikTok, Reels, Shorts… made the right shape, length and size first.
            if offersPost { Button { posting = true } label: {
                HStack(spacing: 8) {
                    Image(systemName: "paperplane.circle.fill").font(.nunito(size: 22)).foregroundStyle(HandyColor.accent)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(L("Social Video")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        Text(L("TikTok, Reels, Shorts and more")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }
                .padding(10).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }.buttonStyle(.plain).accessibilityIdentifier("video-post") }
        }
        .cardStyle(padding: HandySpacing.s12)
        .sheet(isPresented: $posting) {
            NavigationStack {
                PostItView(startURL: url)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { posting = false } } }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("video-finish")
        .task(id: url) {
            // Always the video this card is about. Its tracks are read off the main thread first (5 Dec: AVPlayer(url:)
            // made straight away held the main thread most of a second each time this card appeared).
            let p = await AVPlayer.loaded(url)
            if Task.isCancelled { return }
            player?.pause(); player = p
            facts = await VideoFacts.read(url)
            if let source { before = await VideoFacts.read(source) }
        }
        .onDisappear { player?.pause() }
    }

    @ViewBuilder private func rows(_ f: VideoFacts) -> some View {
        // Size, against the original and against the limit it was made for.
        if let b = before, b.bytes > f.bytes, b.bytes > 0 {
            row(true, "\(SizeTarget.format(f.bytes)) — \(L("down from")) \(SizeTarget.format(b.bytes)) · \(Int((1 - Double(f.bytes) / Double(b.bytes)) * 100))% \(L("smaller"))")
        } else {
            row(true, "\(SizeTarget.format(f.bytes)) · MP4")
        }
        if let limit = promise.underBytes {
            let ok = f.bytes <= limit
            row(ok, ok ? "\(L("Under")) \(SizeTarget.format(limit)) — \(L("fits where you're sending it"))" : "\(L("Still over")) \(SizeTarget.format(limit)) — \(L("trim it shorter to fit"))")
                .accessibilityIdentifier("video-size-check")
        }
        // Length and speed.
        if let s = promise.speed, let b = before, b.seconds > 0, f.seconds > 0 {
            let ratio = b.seconds / f.seconds
            let ok = s == "fast" ? ratio > 1.05 : ratio < 0.95
            row(ok, "\(L("Plays in")) \(VideoFacts.clock(f.seconds)) (\(L("was")) \(VideoFacts.clock(b.seconds))) — " +
                (ratio >= 1 ? String(format: "%.1f× %@", ratio, L("faster")) : String(format: "%.1f× %@", 1 / ratio, L("slower"))))
                .accessibilityIdentifier("video-speed-check")
        } else if let max = promise.maxSeconds {
            row(f.seconds <= max + 0.6, "\(VideoFacts.clock(f.seconds)) \(L("long"))" + (before.map { " (\(L("from")) \(VideoFacts.clock($0.seconds)))" } ?? ""))
        } else {
            row(true, "\(VideoFacts.clock(f.seconds)) \(L("long"))")
        }
        if promise.tall {
            row(f.isTall, f.isTall ? "\(L("Tall 9:16 for Stories and Reels")) · \(Int(f.size.width))×\(Int(f.size.height))" : "\(L("Not tall")) · \(Int(f.size.width))×\(Int(f.size.height))")
        } else if f.size != .zero {
            row(true, "\(Int(f.size.width))×\(Int(f.size.height))")
        }
        if promise.silent {
            row(!f.hasSound, f.hasSound ? L("Sound is still in it") : L("No sound in it — checked"))
                .accessibilityIdentifier("video-sound-check")
        }
    }

    private func row(_ ok: Bool, _ text: String) -> some View {
        Label { Text(text).font(HandyFont.caption).fixedSize(horizontal: false, vertical: true) } icon: {
            Image(systemName: ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill").foregroundStyle(ok ? Color.green : Color.orange)
        }
        .accessibilityElement(children: .combine)   // one element per check, so a test (and VoiceOver) reads it once
    }
}

/// Facts about a finished GIF read from the file: how many frames, how long one loop takes, its size.
struct GIFFacts: Equatable {
    var frames: Int, seconds: Double, bytes: Int, size: CGSize
    static func read(_ d: Data) -> GIFFacts? {
        guard let src = CGImageSourceCreateWithData(d as CFData, nil) else { return nil }
        let n = CGImageSourceGetCount(src)
        guard n > 0 else { return nil }
        var total = 0.0
        for i in 0..<n {
            let p = CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [String: Any]
            let g = p?[kCGImagePropertyGIFDictionary as String] as? [String: Any]
            let delay = (g?[kCGImagePropertyGIFUnclampedDelayTime as String] as? Double) ?? (g?[kCGImagePropertyGIFDelayTime as String] as? Double) ?? 0.1
            total += delay > 0.011 ? delay : 0.1
        }
        let first = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [String: Any]
        let w = first?[kCGImagePropertyPixelWidth as String] as? Int ?? 0, h = first?[kCGImagePropertyPixelHeight as String] as? Int ?? 0
        return GIFFacts(frames: n, seconds: total, bytes: d.count, size: CGSize(width: w, height: h))
    }
}

/// The finish for a GIF: it plays, the facts from the file, Save to Photos (it stays animated) or Share.
struct GIFFinishCard: View {
    let data: Data
    let shareURL: URL?
    var tool = "GIF"
    var record = true
    @State private var saved: String?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Label(L("Your GIF is ready"), systemImage: "photo.stack").font(HandyFont.bodyStrong)
            AnimatedGIFView(data: data).frame(maxWidth: .infinity).frame(maxHeight: 360)
            if let f = GIFFacts.read(data) {
                Text("\(f.frames) \(L("frames")) · \(String(format: "%.1f", f.seconds)) s \(L("a loop")) · \(Int(f.size.width))×\(Int(f.size.height)) · \(SizeTarget.format(f.bytes))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .accessibilityIdentifier("gif-facts")
            }
            // Saved as a GIF file, so Photos keeps it animated (it plays in the Animated album).
            KeepShare(shareURL.map { [KeepItem.file($0)] } ?? [KeepItem.data(data, name: "Tenzy GIF", ext: "gif")], lead: .share, tool: tool, record: record)
            Text(L("In Messages and WhatsApp, share it from here so it stays animated.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("gif-finish")
    }
}

/// Photos played as a GIF: the GIF, and every other look (slow, fast, back and forth, fading) one tap away on the
/// same photos — remade on the phone in a moment.
struct PhotosGIFFinishCard: View {
    let photos: [UIImage]
    @State var data: Data
    var tool = "GIF"
    @State private var look = ChainText.gifLooks[0].id
    @State private var busy: String?
    @State private var problem: String?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            GIFFinishCard(data: data, shareURL: nil, tool: tool, record: false).id(data.hashValue)
            Text(L("Try another look")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: 8) {
                ForEach(ChainText.gifLooks, id: \.id) { o in
                    Button { change(o.id) } label: {
                        HStack(spacing: 4) {
                            if busy == o.id { ProgressView().controlSize(.mini) }
                            Text(L(o.name)).font(HandyFont.caption)
                        }
                        .padding(.horizontal, 10).padding(.vertical, 7)
                        .background(look == o.id ? HandyColor.accent : HandyColor.surface, in: Capsule())
                        .foregroundStyle(look == o.id ? Color.white : HandyColor.textPrimary)
                    }.buttonStyle(.plain).disabled(busy != nil)
                }
            }
            .accessibilityIdentifier("gif-looks")
            if let problem { SayText(problem).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
        }
    }

    private func change(_ id: String) {
        guard id != look else { return }
        busy = id
        let pics = photos
        Task.detached {
            let d = ChainCombine.gif(pics, look: id)
            await MainActor.run {
                busy = nil
                if let d { data = d; look = id; problem = nil } else { problem = L("That look couldn't be made from these photos.") }
            }
        }
    }
}

/// A boomerang's finish: the GIF, and every other style one tap away on the same moment (the frames are kept, so a
/// switch takes a moment, not another trip through the video).
struct BoomerangFinishCard: View {
    let source: URL
    @State var data: Data
    @State var style: String
    var tool = "Boomerang"
    @State private var busy: String?
    @State private var problem: String?

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            GIFFinishCard(data: data, shareURL: nil, tool: tool, record: false).id(data.hashValue)
            Text(L("Try another style")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: 8) {
                    ForEach(Boomerang.styles) { st in
                        Button { change(st.id) } label: {
                            HStack(spacing: 4) {
                                if busy == st.id { ProgressView().controlSize(.mini) } else { Text(st.emoji) }
                                Text(L(st.name)).font(HandyFont.caption)
                            }
                            .padding(.horizontal, 12).padding(.vertical, 8)
                            .background(style == st.id ? HandyColor.accent : HandyColor.surface, in: Capsule())
                            .foregroundStyle(style == st.id ? Color.white : HandyColor.textPrimary)
                        }
                        .buttonStyle(.plain).disabled(busy != nil)
                        .accessibilityIdentifier("boomerang-\(st.id)")
                    }
                }
            .accessibilityIdentifier("boomerang-styles")
            Text(L(Boomerang.style(style).line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            if let problem { SayText(problem).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
    }

    private func change(_ id: String) {
        guard id != style else { return }
        busy = id; problem = nil
        Task {
            let out = await Boomerang.make(source, style: id)
            let d = out.flatMap { try? Data(contentsOf: $0) }
            await MainActor.run {
                busy = nil
                if let d { data = d; style = id } else { problem = "That style couldn't be made from this video." }
            }
        }
    }
}

enum VideoSaver {
    static func save(_ url: URL) async -> Bool {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else { return false }
        do {
            try await PHPhotoLibrary.shared().performChanges { PHAssetCreationRequest.forAsset().addResource(with: .video, fileURL: url, options: nil) }
            return true
        } catch { return false }
    }
}

/// Shown while a video job runs: a frame from the video, its length and size, and what it's being made into.
struct RunningOnVideoCard: View {
    let url: URL
    let goal: String
    @State private var thumb: UIImage?
    @State private var facts: VideoFacts?

    var body: some View {
        HStack(spacing: HandySpacing.s12) {
            ZStack {
                RoundedRectangle(cornerRadius: 10).fill(HandyColor.surface)
                if let thumb { Image(uiImage: thumb).resizable().scaledToFill() }
            }
            .frame(width: 72, height: 72).clipShape(RoundedRectangle(cornerRadius: 10)).contentShape(Rectangle())
            VStack(alignment: .leading, spacing: 4) {
                Text(L("Your video")).font(HandyFont.bodyStrong)
                if let f = facts {
                    Text("\(VideoFacts.clock(f.seconds)) · \(SizeTarget.format(f.bytes)) · \(Int(f.size.width))×\(Int(f.size.height))")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).monospacedDigit()
                }
                Text(L(goal)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
            }
            Spacer(minLength: 0)
        }
        .cardStyle(padding: HandySpacing.s12)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("running-on-video")
        .task(id: url) {
            facts = await VideoFacts.read(url)
            thumb = await VideoEngine.thumbnail(url, at: 0.5)
        }
    }
}

/// The finish for a speed change: the video at the chosen speed, with the sound kept at natural pitch, and every
/// other speed one tap away on the same clip — so you can find the one that feels right without starting over.
struct SpeedFinishCard: View {
    let source: URL?
    @State var url: URL
    @State var rate: Double
    @State private var busy: Double?
    @State private var problem: String?
    @ObservedObject private var prog = RunProgress.shared
    @State private var bar: Double?
    @State private var sourceSeconds: Double = 0

    /// One speed bar (Manan, 5 Dec): the middle is the video as recorded, right is faster up to 100×, left is slower
    /// down to 10× (slower than that is just still frames). The bar moves in even steps on a log scale and lands on
    /// round speeds (1.5×, 2×, 3×…), and the clip is remade when you let go.
    static let niceRates: [Double] = [0.1, 0.125, 0.2, 0.25, 1.0 / 3, 0.5, 0.75, 1, 1.25, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10, 12, 16, 20, 25, 32, 40, 50, 64, 80, 100]
    static func rate(at p: Double) -> Double {
        let raw = p >= 0 ? pow(100, p / 100) : pow(10, p / 100)
        return niceRates.min { abs(log($0) - log(raw)) < abs(log($1) - log(raw)) } ?? 1
    }
    static func position(of r: Double) -> Double { r >= 1 ? 100 * log(r) / log(100) : 100 * log(r) / log(10) }
    static func words(_ r: Double) -> String {
        if r == 1 { return L("Normal speed") }
        let n = r > 1 ? r : 1 / r
        let shown = n == n.rounded() ? String(Int(n)) : n.formatted(.number.precision(.fractionLength(0...2)))
        return "\(shown)× \(L(r > 1 ? "faster" : "slower"))"
    }

    private var speedBar: some View {
        let shown = Self.rate(at: bar ?? Self.position(of: rate))
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(Self.words(shown)).font(HandyFont.bodyStrong).monospacedDigit()
                Spacer()
                if sourceSeconds > 0 {
                    Text("\(L("Plays in")) \(VideoFacts.clock(sourceSeconds / shown))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).monospacedDigit()
                }
            }
            Slider(value: Binding(get: { bar ?? Self.position(of: rate) }, set: { bar = $0 }), in: -100...100) { editing in
                if !editing, let p = bar { change(Self.rate(at: p)) }
            }
            .tint(HandyColor.accent).disabled(busy != nil)
            .accessibilityIdentifier("speed-bar")
            .accessibilityValue(Self.words(shown))
            HStack {
                Text(L("10× slower")); Spacer()
                Button(L("Normal")) { bar = 0; change(1) }.font(HandyFont.caption.weight(.semibold)).disabled(busy != nil)
                Spacer(); Text(L("100× faster"))
            }.font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            if shown < 0.25 || shown > 4 {
                Text(L("At this speed the clip plays without sound.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .task { if let s = source, let d = try? await AVURLAsset(url: s).load(.duration) { sourceSeconds = d.seconds } }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            VideoFinishCard(url: url, source: source, promise: { var p = VideoPromise(); p.speed = rate > 1 ? "fast" : (rate < 1 ? "slow" : nil); return p }()).id(url)
            if source != nil {
                speedBar
                if rate < 1 {
                    // The slow-mo ramp phones do: normal, then the busiest moment slowed right down, then normal.
                    Button { slowMoment() } label: {
                        Label(moment.map { "\(L("Slow just the best moment")) (\(VideoFacts.clock($0.lowerBound))–\(VideoFacts.clock($0.upperBound)))" } ?? L("Slow just the best moment"),
                              systemImage: "sparkles").frame(maxWidth: .infinity)
                    }.secondaryButton().disabled(busy != nil).accessibilityIdentifier("speed-moment")
                }
                if busy != nil { ToolProgressBar(value: prog.fraction, label: "Changing the speed…"); StopJob { speedTask?.cancel(); busy = nil; bar = nil; RunProgress.shared.end() } }
            }
            if let problem { SayText(problem).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
    }

    @State private var moment: ClosedRange<Double>?

    @State private var speedTask: Task<Void, Never>?

    private func slowMoment() {
        guard let s = source else { return }
        busy = -1; problem = nil
        speedTask = Task {
            let m = await VideoJoin.busiestMoment(s)
            if Task.isCancelled { return }
            guard let m else { await MainActor.run { busy = nil; problem = "Nothing stands out as moving in this clip — the whole clip is slowed instead." }; return }
            await MainActor.run { moment = m }
            let out = await VideoJoin.ramp(s, moment: m, rate: rate < 1 ? rate : 0.25)
            await MainActor.run { if Task.isCancelled { return }; busy = nil; if let out { url = out } else { problem = "That couldn't be made from this video." } }
        }
    }

    private func change(_ r: Double) {
        guard r != rate, let s = source else { return }
        if r == 1 { url = s; rate = 1; bar = nil; return }   // the video as recorded
        busy = r; problem = nil
        speedTask = Task {
            let out = await ChainMedia.respeed(s, rate: r)
            await MainActor.run {
                if Task.isCancelled { return }
                busy = nil; bar = nil
                if let out { url = out; rate = r } else { problem = "That speed couldn't be made from this video." }
            }
        }
    }
}

extension AVPlayer {
    /// A player whose video has been read off the main thread first. `AVPlayer(url:)` made in a view's appear/task held
    /// the main thread most of a second (5 Dec, the freeze checker on the Mac mini). Use this wherever a view shows a clip.
    @MainActor static func loaded(_ url: URL) async -> AVPlayer {
        let asset = AVURLAsset(url: url)
        _ = try? await asset.load(.duration, .tracks)
        return AVPlayer(playerItem: AVPlayerItem(asset: asset))
    }
}
