import SwiftUI
import AVKit

/// Beat Reel (26 Nov): pick a few clips and photos (or film them now), pick the music's style, and Tenzy cuts a tall
/// reel to the beat — every cut on a beat, a slow-motion moment where the music drops, a punch on every beat, the
/// style's look on top. Watch it, then keep it, share it or post it.
struct BeatReelView: View {
    @State private var pieces: [ClipPiece] = []
    @State private var style = "upbeat"
    @State private var length: Double? = nil
    @Kept("reel.shape") private var shape = ReelShape.tall.rawValue
    /// Their own song instead of Tenzy's music.
    @State private var song: MusicTrack.Pick?
    @State private var pickingSong = false
    @State private var readingSong = false
    @State private var made = ReelShape.tall
    @State private var working = false
    @State private var progress = 0.0
    @State private var result: URL?
    @StateObject private var playerHold = PlayerHold()
    private var player: AVPlayer { get { playerHold.player } nonmutating set { playerHold.player = newValue } }
    @State private var errorText: String?
    @State private var runTask: Task<Void, Never>?

    private let two = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]
    private let lengths: [(String, Double?)] = [("Auto", nil), ("15 s", 15), ("30 s", 30), ("60 s", 60)]

    var body: some View {
        ToolPage(title: "Beat Reel", subtitle: "Your clips, cut to the beat of your song or ours.", working: working) {
            if let result {
                VideoPlayer(player: player).aspectRatio(made.size.width / made.size.height, contentMode: .fit).frame(maxHeight: 480).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).accessibilityIdentifier("reel-result")
                    .onAppear { player.replaceCurrentItem(with: AVPlayerItem(url: result)); player.play() }
                KeepShare([.file(result)], lead: .share, tool: "Beat Reel")
                Button { ToolHandoff.shared.put(.video(result), for: "post"); NotificationCenter.default.post(name: .openTool, object: "post") } label: {
                    Label(L("Post it"), systemImage: "paperplane.fill").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("reel-post")
                Button { self.result = nil; player.pause() } label: { Label(L("Change the music or length"), systemImage: "slider.horizontal.3").frame(maxWidth: .infinity) }
                    .textButton()
            } else {
                ClipsPicker(pieces: $pieces, prefix: "reel")
                if !pieces.isEmpty {
                    Text(L("The music")).font(HandyFont.cardTitle)
                    songRow
                    LazyVGrid(columns: two, spacing: 8) {
                        ForEach(Synth.styles) { s in
                            Button { style = s.id; song = nil } label: {
                                HStack(spacing: 8) {
                                    Text(s.emoji).font(.nunito(size: 24))
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(L(s.name)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                                        Text("\(Int(s.bpm)) BPM").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(10).frame(maxWidth: .infinity)
                                .background(song == nil && style == s.id ? HandyColor.accent.opacity(0.16) : HandyColor.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(song == nil && style == s.id ? HandyColor.accent : HandyColor.border, lineWidth: song == nil && style == s.id ? 2 : 1))
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain).accessibilityIdentifier("reel-style-\(s.id)").accessibilityAddTraits(song == nil && style == s.id ? .isSelected : [])
                        }
                    }
                    HStack(spacing: 6) {
                        Text(L("Shape")).font(HandyFont.bodyStrong)
                        Spacer()
                        ForEach(ReelShape.allCases) { s in HChip(text: L(s.title), selected: shape == s.rawValue) { shape = s.rawValue }.accessibilityIdentifier("reel-shape-\(s.rawValue)") }
                    }
                    HStack(spacing: 6) {
                        Text(L("Length")).font(HandyFont.bodyStrong)
                        Spacer()
                        ForEach(lengths, id: \.0) { l in
                            HChip(text: L(l.0), selected: length == l.1) { length = l.1 }.accessibilityIdentifier("reel-length-\(l.0)")
                        }
                    }
                    Button { make() } label: { Label(L("Make my reel"), systemImage: "music.note").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(working || readingSong || pieces.isEmpty).accessibilityIdentifier("reel-make")
                    if working {
                        ToolProgressBar(value: progress > 0 ? progress : nil, label: "Cutting to the beat…")
                        Button(L("Stop")) { runTask?.cancel() }.textButton().frame(maxWidth: .infinity)
                    }
                }
            }
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .sheet(isPresented: $pickingSong) { MusicPickerSheet { s in useSong(s) } }
        .asksBeforeLeaving(pieces.count > 1, change: pieces.count)
        .handoffAll("beatreel") { ps in let us: [URL] = ps.compactMap { if case .video(let u) = $0 { return u }; return nil }; Task { await add(us) } }
        .task {
            if Launch.uitest, Launch.sample, pieces.isEmpty {
                let a = await SampleAssets.movie(seconds: 4), b = await SampleAssets.movie(seconds: 3, size: CGSize(width: 360, height: 640))
                await add([a, b].compactMap { $0 })
            }
        }
        .onDisappear { player.pause() }
    }

    private func add(_ urls: [URL]) async {
        let new = await ClipPiece.make(urls)
        await MainActor.run { pieces.append(contentsOf: new) }
    }

    /// Their own song: pick it, choose where it starts, or go back to Tenzy's.
    @ViewBuilder private var songRow: some View {
        if let s = song {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(s.song.title).font(HandyFont.bodyStrong).lineLimit(1)
                        Text(s.beat.map { "\(Int((60 / $0).rounded())) BPM" } ?? L("No steady beat found, so there's a cut every second.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer()
                    Button { song = nil } label: { Image(systemName: "xmark.circle.fill").font(.nunito(size: 22)).foregroundStyle(HandyColor.textSecondary) }
                        .buttonStyle(.plain).accessibilityLabel(L("Remove the music")).accessibilityIdentifier("reel-song-remove")
                }
                if s.song.seconds > 20 {
                    HStack {
                        Text(L("Starts at")).font(HandyFont.caption); Spacer()
                        Text(VideoFacts.clock(s.start)).font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.accent)
                    }
                    Slider(value: Binding(get: { s.start }, set: { v in song?.start = s.beat.map { MusicTrack.snap(v, period: $0, phase: s.start.truncatingRemainder(dividingBy: $0)) } ?? v }), in: 0...max(1, s.song.seconds - 10))
                        .tint(HandyColor.accent).accessibilityIdentifier("reel-song-start")
                }
            }
            .cardStyle(padding: HandySpacing.s12)
        } else {
            Button { pickingSong = true } label: { Label(L(readingSong ? "Finding the beat…" : "Use my own song"), systemImage: "music.note.list").frame(maxWidth: .infinity) }
                .secondaryButton().disabled(readingSong || working).accessibilityIdentifier("reel-song")
        }
    }
    private func useSong(_ s: MusicTrack.Song) {
        readingSong = true; errorText = nil
        let about = length ?? 30
        Task {
            let pick = await MusicTrack.prepare(s, videoLength: about)
            await MainActor.run { readingSong = false; song = pick; if pick == nil { errorText = "That song couldn't be read — try another." } }
        }
    }

    private func make() {
        working = true; progress = 0; errorText = nil
        let urls = pieces.map(\.url), st = style, len = length, form = ReelShape(rawValue: shape) ?? .tall, own = song
        runTask = Task {
            let out = await BeatReel.make(urls, style: st, seconds: len, shape: form, song: own) { p in Task { @MainActor in progress = p } }
            await MainActor.run {
                working = false
                if Task.isCancelled { errorText = "Stopped."; return }
                guard let out else {
                    errorText = "Couldn't make the reel — try other clips."
                    if Launch.uitest, let why = BeatReel.lastProblem { errorText = (errorText ?? "") + " [\(why)]" }   // for the test's report
                    return
                }
                made = form; result = out; HandyHaptics.success()
            }
        }
    }
}
