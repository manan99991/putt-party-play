import SwiftUI
import AVKit

/// Movie Trailer (26 Nov): pick or film a few clips and photos, name the film, change the narrator's three lines if you
/// like, and Tenzy makes a half-minute trailer — title cards, a deep narrator, slow motion, a montage that builds, the
/// title on a huge hit and "Coming soon". Watch it, then keep it, share it or post it.
struct TrailerView: View {
    @State private var pieces: [ClipPiece] = []
    @State private var title = ""
    @State private var lines = ["", "", ""]
    @Kept("trailer.tone") private var tone = Trailer.Tone.dramatic.rawValue
    /// The edit, ready to watch before it is saved.
    @State private var built: ReelRenderer.Built?
    @State private var saving = false
    @State private var shape: ReelShape?
    @State private var short = false
    @State private var made = ReelShape.tall
    /// What they chose, or the shape most of the clips have.
    private var form: ReelShape { shape ?? ReelShape.fitting(pieces.compactMap { $0.thumb?.size }) }
    @State private var working = false
    @State private var progress = 0.0
    @State private var result: URL?
    @State private var player = AVPlayer()
    @State private var errorText: String?
    @State private var runTask: Task<Void, Never>?

    var body: some View {
        ToolPage(title: "Movie Trailer", subtitle: "Your clips as a trailer, with a narrator and a score.", working: working || saving) {
            if built != nil && result == nil {
                VideoPlayer(player: player).aspectRatio(made.size.width / made.size.height, contentMode: .fit).frame(maxHeight: 480).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).accessibilityIdentifier("trailer-preview")
                Text(L("Narrator: ") + Trailer.voiceUsed).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                if Trailer.voiceUsed.hasSuffix("(default)") {
                    SayText(L("For a more natural narrator, add a free Premium voice: Settings › Accessibility › Read & Speak › Voices › English.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                Button { save() } label: { Label(L("Save my trailer"), systemImage: "square.and.arrow.down").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(saving).accessibilityIdentifier("trailer-save")
                if saving {
                    ToolProgressBar(value: progress > 0 ? progress : nil, label: "Saving in full quality…")
                    Button(L("Stop")) { runTask?.cancel() }.textButton().frame(maxWidth: .infinity)
                }
                Button { built = nil; player.pause() } label: { Label(L("Change the words or tone"), systemImage: "pencil").frame(maxWidth: .infinity) }
                    .textButton().disabled(saving)
            } else if let result {
                VideoPlayer(player: player).aspectRatio(made.size.width / made.size.height, contentMode: .fit).frame(maxHeight: 480).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).accessibilityIdentifier("trailer-result")
                    .onAppear { player.replaceCurrentItem(with: AVPlayerItem(url: result)); player.play() }
                KeepShare([.file(result)], lead: .share, tool: "Movie Trailer")
                Button { ToolHandoff.shared.put(.video(result), for: "post"); NotificationCenter.default.post(name: .openTool, object: "post") } label: {
                    Label(L("Post it"), systemImage: "paperplane.fill").frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("trailer-post")
                Button { self.result = nil; built = nil; player.pause() } label: { Label(L("Change the title or lines"), systemImage: "pencil").frame(maxWidth: .infinity) }
                    .textButton()
            } else {
                ClipsPicker(pieces: $pieces, prefix: "trailer")
                if !pieces.isEmpty {
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        Text(L("The film's name")).font(HandyFont.cardTitle)
                        TextField(L("The Adventure"), text: $title).textFieldStyle(.handy).accessibilityIdentifier("trailer-title")
                    }
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        Text(L("The mood")).font(HandyFont.cardTitle)
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                            ForEach(Trailer.Tone.allCases) { t in
                                Button { tone = t.rawValue } label: {
                                    VStack(spacing: 2) {
                                        Text(t.emoji).font(.nunito(size: 22))
                                        Text(L(t.name)).font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
                                    }
                                    .padding(.vertical, 8).frame(maxWidth: .infinity)
                                    .background(tone == t.rawValue ? HandyColor.accent.opacity(0.16) : HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(tone == t.rawValue ? HandyColor.accent : HandyColor.border, lineWidth: tone == t.rawValue ? 2 : 1))
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain).accessibilityIdentifier("trailer-tone-\(t.rawValue)").accessibilityAddTraits(tone == t.rawValue ? .isSelected : [])
                            }
                        }
                    }
                    VStack(alignment: .leading, spacing: HandySpacing.s8) {
                        HStack {
                            Text(L("What the narrator says")).font(HandyFont.cardTitle).lineLimit(1)
                            Spacer()
                            if lines.contains(where: { !$0.isEmpty }) {
                                Button(L("Write for me")) { lines = ["", "", ""] }.textButton().font(HandyFont.caption)
                            }
                        }
                        ForEach(short ? 0..<1 : lines.indices, id: \.self) { i in
                            TextField(L("Written from your clips"), text: $lines[i]).textFieldStyle(.handy).accessibilityIdentifier("trailer-line-\(i + 1)")
                        }
                    }
                    HStack(spacing: 6) {
                        Text(L("Shape")).font(HandyFont.bodyStrong)
                        Spacer()
                        ForEach([ReelShape.tall, .wide]) { s in HChip(text: L(s.title), selected: form == s) { shape = s }.accessibilityIdentifier("trailer-shape-\(s.rawValue)") }
                    }
                    HStack(spacing: 6) {
                        Text(L("Length")).font(HandyFont.bodyStrong)
                        Spacer()
                        HChip(text: String(format: L("%d s"), 31), selected: !short) { short = false }.accessibilityIdentifier("trailer-long")
                        HChip(text: String(format: L("%d s"), 16), selected: short) { short = true }.accessibilityIdentifier("trailer-short")
                    }
                    Button { make() } label: { Label(L("Make my trailer"), systemImage: "film.stack").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(working).accessibilityIdentifier("trailer-make")
                    if working {
                        ToolProgressBar(value: progress > 0 ? progress : nil, label: "Making your trailer…")
                        // UI tests only: which part is running, so a slow run on the simulator says where it is (9 Dec).
                        if Launch.uitest && !saving { Text("stage: \(Trailer.stage) \(Int(progress * 100))%").font(.caption2).accessibilityIdentifier("trailer-stage") }
                        Button(L("Stop")) { runTask?.cancel() }.textButton().frame(maxWidth: .infinity)
                    }
                }
            }
            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
        }
        .asksBeforeLeaving(pieces.count > 1, change: pieces.count)
        .handoffAll("trailer") { ps in let us: [URL] = ps.compactMap { if case .video(let u) = $0 { return u }; return nil }; Task { await add(us) } }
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

    private func make() {
        working = true; progress = 0; errorText = nil
        let urls = pieces.map(\.url), name = title, said = lines, how = form, quick = short, mood = Trailer.Tone(rawValue: tone) ?? .dramatic
        runTask = Task {
            let ready = await Trailer.prepare(urls, title: name, lines: said, shape: how, short: quick, tone: mood) { p in Task { @MainActor in progress = p } }
            await MainActor.run {
                working = false
                if Task.isCancelled { errorText = "Stopped. Your clips and words are kept."; return }
                guard let ready else {
                    // Never vague: say what happened and what to do; nothing they set is lost.
                    errorText = Trailer.lastProblem ?? "The trailer couldn't be made (\(BeatReel.lastProblem ?? "no reason given")). Tap Make again — your clips and words are kept."
                    return
                }
                lines = ready.lines
                made = how; built = ready.built
                player.replaceCurrentItem(with: ReelRenderer.previewItem(ready.built)); player.play()
                HandyHaptics.success()
            }
        }
    }

    private func save() {
        guard let b = built else { return }
        saving = true; progress = 0; errorText = nil; player.pause()
        runTask = Task {
            let out = await ReelRenderer.export(b) { p in Task { @MainActor in progress = p } }
            await MainActor.run {
                saving = false
                if Task.isCancelled { errorText = "Stopped. Tap Save to try again."; return }
                guard let out else { errorText = "Saving stopped (\(BeatReel.lastProblem ?? "no reason given")). Tap Save to try again — nothing is lost."; return }
                result = out; HandyHaptics.success()
            }
        }
    }
}
