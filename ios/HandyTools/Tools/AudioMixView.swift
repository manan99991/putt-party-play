import SwiftUI
import AVFoundation
import UniformTypeIdentifiers

/// Join & Speed — two everyday audio jobs in one tool. Join: pick several clips (or videos), put them
/// in order, add an optional pause between them → one file. Speed: play a lecture or voice memo faster
/// or slower without the chipmunk effect. Live progress, then play the result before Save or Share.
struct AudioMixView: View {
    enum Mode: Hashable { case join, speed }
    struct Clip: Identifiable, Equatable { let id = UUID(); let url: URL; let name: String; var seconds: Double = 0; var unreadable = false; var why: String? = nil; var isVideo = false; var hasSound = true }

    @State private var mode: Mode = .join
    @State private var clips: [Clip] = []
    @State private var gap: Double = 0            // seconds of silence; -1 = each clip fades into the next
    @State private var even = true
    @State private var rate: Double = 1.5
    /// The speed that was asked for in words, for the page about to open.
    static var wanted: Double?
    /// 0.33 for "slow my recording down 3 times"; nil when the words are about joining.
    static func speed(in ask: String) -> Double? {
        let s = PlanKeep.clean(ask)
        if let r = PlanKeep.rate(s) { return min(Respeed.soundMost, max(Respeed.least, r)) }
        return Rx.of(#"\bslow"#).hit(s) ? 0.5 : Rx.of(#"\bspeed\w* (?:\w+ ){0,3}up\b|\bfaster\b"#).hit(s) ? 2 : nil
    }
    @State private var progress: Double = 0
    @State private var working = false
    @State private var runTask: Task<Void, Never>?
    @State private var resultURL: URL?
    @State private var resultSeconds: Double = 0
    /// Speed results, one per clip, in the same order — every clip you picked is kept.
    @State private var speedResults: [(name: String, url: URL, seconds: Double)] = []
    @State private var alsoJoin = false
    @State private var errorText: String?
    @State private var showFiles = false
    /// When every clip is a video: make a video (true) or keep just the sound.
    @State private var keepPicture = true
    @State private var resultIsVideo = false
    private var allVideos: Bool { !clips.isEmpty && clips.allSatisfy(\.isVideo) }
    private var makeVideo: Bool { allVideos && keepPicture }

    /// Videos in → choose a video out (default) or just the sound.
    @ViewBuilder private var outputChoice: some View {
        if allVideos {
            Segments("", selection: $keepPicture) {
                Label(L("Video"), systemImage: "film").tag(true)
                Label(L("Sound only"), systemImage: "waveform").tag(false)
            }.accessibilityIdentifier("mix-output")
        }
    }

    private let gaps: [Double] = [0, 0.5, 1, 2, -1]

    var body: some View {
        ToolPage(title: "Join & Speed",
                 subtitle: "Join clips into one, or speed up / slow down without chipmunk voices.",
                 working: working) {
            VStack(alignment: .leading, spacing: HandySpacing.s16) {
                if let url = resultURL { result(url) }
                else if !speedResults.isEmpty { speedResultList }
                else {
                    Segments("", selection: $mode) {
                        Text(L("Join clips")).tag(Mode.join)
                        Text(L("Change speed")).tag(Mode.speed)
                    }
                    if mode == .join { joinEditor } else { speedEditor }
                    if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                    if working { ToolProgressBar(value: progress, label: mode == .join ? "Joining…" : "Changing speed…") ; StopJob { stop() } }
                }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(clips.count > 1, change: clips.count)
        .toolFilesMany(isPresented: $showFiles, accepts: [.audio, .movie]) { urls in add(urls) }
        // The clips you picked stay picked on both sides — switching to Change speed never drops any.
        .onChange(of: mode) { _, _ in errorText = nil }
        // "Slow this recording down 3 times" opens here with that speed picked.
        .onAppear { if let r = Self.wanted { Self.wanted = nil; mode = .speed; rate = r } }
        .handoffAll("audiomix") { ps in add(ps.compactMap { ToolHandoff.fileURL($0) }) }
    }

    // MARK: - Join

    private var joinEditor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if clips.isEmpty {
                Text(L("Pick two or more recordings, songs or videos. They play one after another in the order shown."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
            }
            ForEach(Array(clips.enumerated()), id: \.element.id) { i, c in
                HStack(spacing: HandySpacing.s8) {
                    Text("\(i + 1)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(width: 18)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(c.name).font(HandyFont.bodyStrong).lineLimit(1)
                        if c.unreadable {
                            Text(c.why ?? L("No sound Tenzy can read in this file — remove it")).font(HandyFont.micro).foregroundStyle(HandyColor.danger)
                                .fixedSize(horizontal: false, vertical: true)
                        } else {
                            Text(AudioCompressView.duration(c.seconds)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                    Spacer()
                    iconButton("arrow.up", L("Move up"), disabled: i == 0) { clips.swapAt(i, i - 1) }
                    iconButton("arrow.down", L("Move down"), disabled: i == clips.count - 1) { clips.swapAt(i, i + 1) }
                    iconButton("trash", L("Remove"), disabled: false) { clips.remove(at: i) }
                }
                .cardStyle(padding: HandySpacing.s12)
            }
            HStack(spacing: HandySpacing.s8) {
                Button { showFiles = true } label: {
                    Label(clips.isEmpty ? L("From Files") : L("Add from Files"), systemImage: "folder").frame(maxWidth: .infinity)
                }.secondaryButton()
                FromVideosButton(title: clips.isEmpty ? "From my videos" : "Add videos", multiple: true) { add($0) }
            }
            if clips.count >= 2 {
                outputChoice
                if !makeVideo {
                    Text(L("Pause between clips")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Segments("", selection: $gap) {
                        ForEach(gaps, id: \.self) { g in Text(g == 0 ? L("None") : g < 0 ? L("Blend") : "\(g.formatted()) s").tag(g) }
                    }
                    if gap < 0 { Text(L("Each clip fades into the next over two seconds.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                    Toggle(isOn: $even) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L("Same loudness")).font(HandyFont.body)
                            Text(L("A quiet clip is brought up to the others.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        }
                    }.tint(HandyColor.accent).accessibilityIdentifier("audiomix-even")
                }
                let total = clips.reduce(0) { $0 + $1.seconds } + (makeVideo ? 0 : (gap < 0 ? -2 : gap) * Double(clips.count - 1))
                Text("\(L("Total")) \(AudioCompressView.duration(max(0, total)))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Button { runJoin() } label: {
                    Label(L("Join into one"), systemImage: "link").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working)
            }
        }
    }

    // MARK: - Speed

    private var speedEditor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if clips.isEmpty {
                Text(L("Pick lectures, podcasts or voice memos — one or several — to play faster or slower."))
                    .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary)
                Button { showFiles = true } label: {
                    Label(L("From Files"), systemImage: "folder").frame(maxWidth: .infinity)
                }.primaryButton()
                PickAnyFileButton(accepts: [.audio, .movie]) { add([$0]) }
                FromVideosButton(multiple: true) { add($0) }
            } else {
                ForEach(clips) { c in
                    HStack {
                        Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
                        Text(c.name).font(HandyFont.bodyStrong).lineLimit(1)
                        Spacer()
                        Text("\(AudioCompressView.duration(c.seconds)) → \(AudioCompressView.duration(c.seconds / rate))")
                            .font(HandyFont.caption).monospacedDigit().foregroundStyle(HandyColor.textSecondary)
                        Button { clips.removeAll { $0.id == c.id } } label: { Image(systemName: "trash").frame(width: 32, height: 32) }
                            .buttonStyle(.plain).foregroundStyle(HandyColor.accent).accessibilityLabel(L("Remove"))
                    }
                    .cardStyle(padding: HandySpacing.s12)
                }
                HStack(spacing: HandySpacing.s8) {
                    Button { showFiles = true } label: { Label(L("Add from Files"), systemImage: "folder").frame(maxWidth: .infinity) }.secondaryButton()
                    FromVideosButton(title: "Add videos", multiple: true) { add($0) }
                }
                let total = clips.reduce(0) { $0 + $1.seconds }
                SpeedRows(rate: $rate, seconds: total, most: makeVideo ? Respeed.most : Respeed.soundMost, video: makeVideo)
                Text(L("Voices keep their natural pitch.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                outputChoice
                if clips.count > 1 {
                    Toggle(L("Also join them into one file"), isOn: $alsoJoin).font(HandyFont.body).tint(HandyColor.accent)
                }
                Button { runSpeed() } label: {
                    Label(clips.count == 1 ? L("Change speed") : "\(L("Change speed of all")) \(clips.count)", systemImage: "speedometer").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working)
            }
        }
    }

    /// Every sped-up clip, each playable and shareable, plus Save all — the same number of files you picked.
    private var speedResultList: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label("\(speedResults.count) \(L(speedResults.count == 1 ? "file" : "files")) \(L("at")) \(SpeedRows.words(rate))", systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
            ForEach(speedResults, id: \.url) { r in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(r.name).font(HandyFont.bodyStrong).lineLimit(1)
                        Spacer()
                        Text(AudioCompressView.duration(r.seconds)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        ShareButton(item: r.url) { Image(systemName: "square.and.arrow.up") }.shareTarget().accessibilityLabel(L("Share"))
                    }
                    if r.url.pathExtension.lowercased() == "mp4" { VideoFinishCard(url: r.url) } else { AudioPlayBar(url: r.url) }
                }
                .cardStyle(padding: HandySpacing.s12)
            }
            ShareButton(items: speedResults.map(\.url)) {
                Label(speedResults.count == 1 ? L("Save or share") : "\(L("Save or share all")) (\(speedResults.count))", systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
            }.primaryButton()
            Button(L("Back to editing")) { speedResults = []; progress = 0 }.textButton().font(HandyFont.caption)
        }
    }

    private func iconButton(_ icon: String, _ label: String, disabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).frame(width: 36, height: 36)
        }
        .buttonStyle(.plain)
        .foregroundStyle(disabled ? HandyColor.textSecondary.opacity(0.4) : HandyColor.accent)
        .disabled(disabled)
        .accessibilityLabel(label)
    }

    // MARK: - Result

    @ViewBuilder private func result(_ url: URL) -> some View {
        if resultIsVideo {
            // Same finish as the Video tool: watch it, size, length, speed, Save to Photos / Share.
            VideoFinishCard(url: url, source: mode == .speed ? clips.first?.url : nil)
            Button(L("Back to editing")) { resultURL = nil; progress = 0 }.textButton().font(HandyFont.caption)
        } else {
            audioResult(url)
        }
    }

    private func audioResult(_ url: URL) -> some View {
        VStack(spacing: HandySpacing.s8) {
            Label("\(mode == .join ? L("Joined") : L("Speed changed")) — \(AudioCompressView.duration(resultSeconds))",
                  systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            AudioPlayBar(url: url)
            KeepShare(url, tool: "Audio mix")
            Button(L("Back to editing")) { resultURL = nil; progress = 0 }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    /// Stop: the page is free at once, what was picked stays, and whatever the stopped job still hands back is ignored.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; errorText = nil; HandyHaptics.light() }

    private func add(_ urls: [URL]) {
        errorText = nil
        var added: [Clip] = []
        for url in urls {
            guard let took = AudioIntake.local(url) else { continue }
            added.append(Clip(url: took.url, name: took.name))
        }
        if added.count < urls.count { errorText = "Some files couldn't be opened." }
        clips += added
        for c in added {
            Task {
                let asset = AVURLAsset(url: c.url)
                let d = (try? await asset.load(.duration))?.seconds ?? 0
                let hasSound = !((try? await asset.loadTracks(withMediaType: .audio)) ?? []).isEmpty
                let hasPicture = !((try? await asset.loadTracks(withMediaType: .video)) ?? []).isEmpty
                await MainActor.run {
                    if let i = clips.firstIndex(where: { $0.id == c.id }) {
                        clips[i].seconds = d.isFinite ? d : 0; clips[i].isVideo = hasPicture; clips[i].hasSound = hasSound
                        // A silent video still joins or speeds up as a video; only sound-only output needs sound.
                        clips[i].unreadable = !hasSound && !hasPicture
                        if !hasSound, let t = AudioIntake.textInstead(c.url) {
                            clips[i].why = "\(L("This isn't a recording — the file only holds text, so the download probably failed. It says:")) \(t)"
                        }
                    }
                }
            }
        }
    }

    private func runJoin() {
        if makeVideo { startVideo(clips.map(\.url), rate: 1, name: "Joined"); return }
        if let bad = clips.first(where: { $0.unreadable || !$0.hasSound }) {
            errorText = "“\(bad.name)” has no sound Tenzy can read — remove it to join the others."; return
        }
        let urls = clips.map(\.url), g = gap, e = even
        start { p in await AudioMix.merge(urls, gap: max(0, g), blend: g < 0 ? 2 : 0, even: e, progress: p) }
    }

    private func runSpeed() {
        if makeVideo { runVideoSpeed(); return }
        let items = clips.filter { !$0.unreadable }, r = rate, join = alsoJoin && clips.count > 1
        guard !items.isEmpty else { errorText = "None of these files has sound Tenzy can read."; return }
        working = true; errorText = nil; progress = 0
        runTask = Task {
            var out: [(name: String, url: URL, seconds: Double)] = []
            var failed = 0
            for (i, c) in items.enumerated() {
                if Task.isCancelled { return }
                let outcome = await AudioMix.speed(c.url, rate: r) { p in
                    Task { @MainActor in progress = (Double(i) + p) / Double(items.count + (join ? 1 : 0)) }
                }
                guard case .success(let tmp) = outcome else { failed += 1; continue }
                let name = "\(c.name) (\(SpeedRows.words(r)))".components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
                let named = ResultFile.spot("\(String(name.prefix(60))).m4a")
                let u = (try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp
                let d = (try? await AVURLAsset(url: u).load(.duration))?.seconds ?? 0
                out.append((name, u, d))
            }
            if join, out.count > 1, case .success(let j) = await AudioMix.merge(out.map(\.url), gap: 0, even: false, progress: { p in Task { @MainActor in progress = (Double(items.count) + p) / Double(items.count + 1) } }) {
                let d = (try? await AVURLAsset(url: j).load(.duration))?.seconds ?? 0
                out.append(("All joined (\(SpeedRows.words(r)))", j, d))
            }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false
                speedResults = out
                if failed > 0 { errorText = "\(failed) of \(items.count) couldn't be changed — the others are ready." }
                if !out.isEmpty { HandyHaptics.success() }
            }
        }
    }

    private func start(_ job: @escaping (@escaping (Double) -> Void) async -> Result<URL, AudioMix.Failure>) {
        working = true; errorText = nil; progress = 0
        let base = mode == .join ? "Joined" : "\(clips.first?.name ?? "Audio") (\(SpeedRows.words(rate)))"
        let name = base.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        runTask = Task {
            let outcome = await job { p in Task { @MainActor in progress = p } }
            var secs = 0.0
            if case .success(let u) = outcome { secs = (try? await AVURLAsset(url: u).load(.duration))?.seconds ?? 0 }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false
                switch outcome {
                case .success(let tmp):
                    resultIsVideo = false
                    let named = ResultFile.spot("\(String(name.prefix(60))).m4a")
                    resultURL = (try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp
                    resultSeconds = secs
                    HandyHaptics.success()
                case .failure(let f):
                    errorText = f.message
                }
            }
        }
    }

    // MARK: - Videos stay videos

    private func startVideo(_ urls: [URL], rate: Double, name: String) {
        working = true; errorText = nil; progress = 0
        runTask = Task {
            let out = await VideoJoin.join(urls, rate: rate) { p in Task { @MainActor in progress = p } }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false
                if let out {
                    let named = ResultFile.spot("\(String(name.prefix(60))).mp4")
                    resultURL = (try? FileManager.default.moveItem(at: out, to: named)) != nil ? named : out
                    resultIsVideo = true
                    HandyHaptics.success()
                } else {
                    errorText = "Couldn't make the video on this phone. Try Sound only, or fewer clips."
                }
            }
        }
    }

    private func runVideoSpeed() {
        let items = clips, r = rate, join = alsoJoin && clips.count > 1
        if items.count == 1 { startVideo([items[0].url], rate: r, name: "\(items[0].name) (\(SpeedRows.words(r)))"); return }
        working = true; errorText = nil; progress = 0
        runTask = Task {
            var out: [(name: String, url: URL, seconds: Double)] = []
            var failed = 0
            let steps = Double(items.count + (join ? 1 : 0))
            for (i, c) in items.enumerated() {
                if Task.isCancelled { return }
                guard let u = await VideoJoin.join([c.url], rate: r, progress: { p in Task { @MainActor in progress = (Double(i) + p) / steps } }) else { failed += 1; continue }
                let d = (try? await AVURLAsset(url: u).load(.duration))?.seconds ?? 0
                out.append(("\(c.name) (\(SpeedRows.words(r)))", u, d))
            }
            if join, let j = await VideoJoin.join(items.map(\.url), rate: r, progress: { p in Task { @MainActor in progress = (Double(items.count) + p) / steps } }) {
                let d = (try? await AVURLAsset(url: j).load(.duration))?.seconds ?? 0
                out.append(("All joined (\(SpeedRows.words(r)))", j, d))
            }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false; speedResults = out
                if failed > 0 { errorText = "\(failed) of \(items.count) couldn't be changed — the others are ready." }
                if !out.isEmpty { HandyHaptics.success() }
            }
        }
    }
}
